package com.example.core.emboss

import android.graphics.Bitmap
import android.os.Build
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Reusable CPU Bitmap & array-buffer utility using strictly Android Bitmap APIs
 * (getPixels / setPixels / createBitmap). Zero GPU APIs, zero per-pixel getPixel/setPixel calls.
 */
object CPUImageProcessor {

    /**
     * Reusable pre-allocated buffers for fast zero-GC repeated slider processing.
     */
    class BufferPool {
        var capacity: Int = 0
            private set

        var srcPixels: IntArray = IntArray(0)
            private set
        var outPixels: IntArray = IntArray(0)
            private set
        var lum: FloatArray = FloatArray(0)
            private set
        var alpha: FloatArray = FloatArray(0)
            private set
        var tempA: FloatArray = FloatArray(0)
            private set
        var tempB: FloatArray = FloatArray(0)
            private set
        var profile: FloatArray = FloatArray(0)
            private set
        var heightMap: FloatArray = FloatArray(0)
            private set
        var outerRim: FloatArray = FloatArray(0)
            private set
        var nx: FloatArray = FloatArray(0)
            private set
        var ny: FloatArray = FloatArray(0)
            private set
        var nz: FloatArray = FloatArray(0)
            private set

        fun ensureCapacity(pixelCount: Int) {
            if (pixelCount <= capacity) return
            capacity = pixelCount
            srcPixels = IntArray(pixelCount)
            outPixels = IntArray(pixelCount)
            lum = FloatArray(pixelCount)
            alpha = FloatArray(pixelCount)
            tempA = FloatArray(pixelCount)
            tempB = FloatArray(pixelCount)
            profile = FloatArray(pixelCount)
            heightMap = FloatArray(pixelCount)
            outerRim = FloatArray(pixelCount)
            nx = FloatArray(pixelCount)
            ny = FloatArray(pixelCount)
            nz = FloatArray(pixelCount)
        }

        fun clear() {
            capacity = 0
            srcPixels = IntArray(0)
            outPixels = IntArray(0)
            lum = FloatArray(0)
            alpha = FloatArray(0)
            tempA = FloatArray(0)
            tempB = FloatArray(0)
            profile = FloatArray(0)
            heightMap = FloatArray(0)
            outerRim = FloatArray(0)
            nx = FloatArray(0)
            ny = FloatArray(0)
            nz = FloatArray(0)
        }
    }

    /**
     * Converts any input Bitmap (including HARDWARE-configured Bitmaps) into a safe
     * software ARGB_8888 Bitmap suitable for CPU getPixels() / setPixels() access.
     */
    fun ensureSoftwareBitmap(source: Bitmap): Bitmap {
        if (source.isRecycled) {
            throw IllegalArgumentException("Cannot process a recycled Bitmap")
        }
        val isHardware = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            source.config == Bitmap.Config.HARDWARE
        if (!isHardware && source.config == Bitmap.Config.ARGB_8888) {
            return source
        }
        return source.copy(Bitmap.Config.ARGB_8888, false)
            ?: throw IllegalStateException("Failed to convert Bitmap to software ARGB_8888")
    }

    /**
     * Returns a working bitmap capped to [maxDimension] for preview mode while preserving
     * aspect ratio, or the original software bitmap when [maxDimension] is >= image dimensions.
     */
    fun prepareWorkingBitmap(source: Bitmap, maxDimension: Int): Bitmap {
        val soft = ensureSoftwareBitmap(source)
        val w = soft.width
        val h = soft.height
        val longest = max(w, h)
        if (maxDimension <= 0 || longest <= maxDimension) {
            return soft
        }
        val scale = maxDimension.toFloat() / longest.toFloat()
        val targetW = (w * scale).roundToInt().coerceAtLeast(1)
        val targetH = (h * scale).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(soft, targetW, targetH, true)
        return ensureSoftwareBitmap(scaled)
    }

    /**
     * Reads all pixels into [outBuffer] using a single bulk Bitmap.getPixels() call.
     */
    fun readPixels(bitmap: Bitmap, outBuffer: IntArray) {
        val w = bitmap.width
        val h = bitmap.height
        bitmap.getPixels(outBuffer, 0, w, 0, 0, w, h)
    }

    /**
     * Creates a software ARGB_8888 Bitmap and populates it via a single bulk setPixels() call.
     */
    fun createOutputBitmap(pixels: IntArray, width: Int, height: Int, recycleTarget: Bitmap? = null): Bitmap {
        val target = if (
            recycleTarget != null &&
            !recycleTarget.isRecycled &&
            recycleTarget.isMutable &&
            recycleTarget.config == Bitmap.Config.ARGB_8888 &&
            recycleTarget.width == width &&
            recycleTarget.height == height
        ) {
            recycleTarget
        } else {
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        }
        target.setPixels(pixels, 0, width, 0, 0, width, height)
        return target
    }

    /**
     * Determines whether an image carries meaningful transparency (text/logo/PNG shape)
     * versus being an opaque photographic image. Uses fast strided sampling.
     */
    fun detectAlphaMask(pixels: IntArray, width: Int, height: Int): Boolean {
        val total = width * height
        if (total == 0) return false
        val step = max(1, total / 2048)
        var transparentCount = 0
        var sampled = 0
        var idx = 0
        while (idx < total) {
            val a = (pixels[idx] ushr 24) and 0xFF
            if (a < 235) {
                transparentCount++
            }
            sampled++
            idx += step
        }
        return transparentCount > max(2, sampled / 40)
    }

    /**
     * Creates a fast lightweight signature of a bitmap's pixel content so cached height profiles
     * can be safely reused across slider updates without hashing every pixel.
     */
    fun computeFastFingerprint(pixels: IntArray, width: Int, height: Int): Long {
        val total = width * height
        if (total == 0) return 0L
        var hash = 1125899906842597L
        hash = 31L * hash + width
        hash = 31L * hash + height
        val step = max(1, total / 64)
        var i = 0
        while (i < total) {
            hash = 31L * hash + pixels[i].toLong()
            i += step
        }
        return hash
    }
}
