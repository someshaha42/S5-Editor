package com.example.core.depth

import android.graphics.Bitmap
import com.example.core.depth.extrusion.ExtrusionEngine
import com.example.core.depth.inflated.Inflated3DEngine
import com.example.core.depth.inset.InsetDepthEngine
import com.example.core.depth.processing.AlphaMaskGenerator
import com.example.core.depth.processing.CPUImageCompositor
import com.example.core.depth.shadow.DropShadowEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Unified native Kotlin CPU-based 3D Depth Effects Engine.
 * Dispatches to:
 *  - [ExtrusionEngine] (Solid Color Extrusion)
 *  - [InsetDepthEngine] (Inset Depth)
 *  - [Inflated3DEngine] (Inflated 3D)
 *  - [DropShadowEngine] (3D Drop Shadow)
 *
 * Uses reusable IntArray/FloatArray buffers, runs exclusively on Dispatchers.Default,
 * and honors coroutine cancellation for instant slider responsiveness.
 */
class DepthEffectEngine {

    private val mutex = Mutex()

    private var capacity = 0
    private var srcPixels = IntArray(0)
    private var outPixels = IntArray(0)
    private var alphaMask = FloatArray(0)
    private var lumBuffer = FloatArray(0)
    private var distBuffer = FloatArray(0)
    private var tempBuffer = FloatArray(0)
    private var heightBuffer = FloatArray(0)
    private var gxBuffer = FloatArray(0)
    private var gyBuffer = FloatArray(0)
    private var nxBuffer = FloatArray(0)
    private var nyBuffer = FloatArray(0)
    private var nzBuffer = FloatArray(0)

    private fun ensureCapacity(count: Int) {
        if (count <= capacity) return
        capacity = count
        srcPixels = IntArray(count)
        outPixels = IntArray(count)
        alphaMask = FloatArray(count)
        lumBuffer = FloatArray(count)
        distBuffer = FloatArray(count)
        tempBuffer = FloatArray(count)
        heightBuffer = FloatArray(count)
        gxBuffer = FloatArray(count)
        gyBuffer = FloatArray(count)
        nxBuffer = FloatArray(count)
        nyBuffer = FloatArray(count)
        nzBuffer = FloatArray(count)
    }

    suspend fun process(
        sourceBitmap: Bitmap,
        effect: DepthEffectData,
        quality: DepthRenderQuality = DepthRenderQuality.PREVIEW
    ): Bitmap = withContext(Dispatchers.Default) {
        currentCoroutineContext().ensureActive()

        val type = effect.type ?: return@withContext CPUImageCompositor.ensureSoftwareBitmap(sourceBitmap)
        val working = CPUImageCompositor.prepareWorkingBitmap(sourceBitmap, quality.maxDimension)
        val w = working.width.coerceAtLeast(1)
        val h = working.height.coerceAtLeast(1)
        val rawCount = w * h

        val safeWorking = if (quality == DepthRenderQuality.FINAL && rawCount > MAX_SAFE_PIXELS) {
            val scale = kotlin.math.sqrt(MAX_SAFE_PIXELS.toFloat() / rawCount.toFloat())
            val sw = (w * scale).toInt().coerceAtLeast(1)
            val sh = (h * scale).toInt().coerceAtLeast(1)
            CPUImageCompositor.ensureSoftwareBitmap(Bitmap.createScaledBitmap(working, sw, sh, true))
        } else {
            working
        }

        val width = safeWorking.width
        val height = safeWorking.height
        val count = width * height
        val profile = DepthEffectProfile.forType(type)

        mutex.withLock {
            currentCoroutineContext().ensureActive()
            ensureCapacity(count)
            safeWorking.getPixels(srcPixels, 0, width, 0, 0, width, height)
            val hasAlpha = AlphaMaskGenerator.extractAlphaMask(srcPixels, width, height, alphaMask)

            currentCoroutineContext().ensureActive()

            when (type) {
                DepthEffectType.SOLID_COLOR_EXTRUSION -> ExtrusionEngine.render(
                    srcPixels = srcPixels,
                    alphaMask = alphaMask,
                    width = width,
                    height = height,
                    hasAlphaMask = hasAlpha,
                    profile = profile,
                    depth = effect.clampedDepth(),
                    colorBlend = effect.clampedColorBlend(),
                    solidColorArgb = effect.solidColorArgb,
                    outPixels = outPixels
                )

                DepthEffectType.INSET_DEPTH -> InsetDepthEngine.render(
                    srcPixels = srcPixels,
                    alphaMask = alphaMask,
                    width = width,
                    height = height,
                    hasAlphaMask = hasAlpha,
                    profile = profile,
                    depth = effect.clampedDepth(),
                    lumBuffer = lumBuffer,
                    distBuffer = distBuffer,
                    tempBuffer = tempBuffer,
                    heightBuffer = heightBuffer,
                    gxBuffer = gxBuffer,
                    gyBuffer = gyBuffer,
                    nxBuffer = nxBuffer,
                    nyBuffer = nyBuffer,
                    nzBuffer = nzBuffer,
                    outPixels = outPixels
                )

                DepthEffectType.INFLATED_3D -> Inflated3DEngine.render(
                    srcPixels = srcPixels,
                    alphaMask = alphaMask,
                    width = width,
                    height = height,
                    hasAlphaMask = hasAlpha,
                    profile = profile,
                    depth = effect.clampedDepth(),
                    lumBuffer = lumBuffer,
                    distBuffer = distBuffer,
                    tempBuffer = tempBuffer,
                    heightBuffer = heightBuffer,
                    gxBuffer = gxBuffer,
                    gyBuffer = gyBuffer,
                    nxBuffer = nxBuffer,
                    nyBuffer = nyBuffer,
                    nzBuffer = nzBuffer,
                    outPixels = outPixels
                )

                DepthEffectType.DROP_SHADOW_3D -> DropShadowEngine.render(
                    srcPixels = srcPixels,
                    alphaMask = alphaMask,
                    width = width,
                    height = height,
                    hasAlphaMask = hasAlpha,
                    profile = profile,
                    depth = effect.clampedDepth(),
                    shadowBuffer = distBuffer,
                    tempBuffer = tempBuffer,
                    outPixels = outPixels
                )
            }

            currentCoroutineContext().ensureActive()
            CPUImageCompositor.createOutputBitmap(outPixels, width, height)
        }
    }

    /**
     * Generates a compact sample thumbnail for the Effect gallery grid using a local buffer set
     * so parallel preview jobs never contend on the main engine mutex.
     */
    suspend fun generateThumbnail(
        sourceBitmap: Bitmap,
        type: DepthEffectType,
        thumbMaxDim: Int = 180,
        previewDepth: Float = 72f
    ): Bitmap = withContext(Dispatchers.Default) {
        currentCoroutineContext().ensureActive()
        val thumbSource = CPUImageCompositor.prepareWorkingBitmap(sourceBitmap, thumbMaxDim)
        val w = thumbSource.width.coerceAtLeast(1)
        val h = thumbSource.height.coerceAtLeast(1)
        val count = w * h

        val tSrc = IntArray(count)
        val tOut = IntArray(count)
        val tAlpha = FloatArray(count)
        val tLum = FloatArray(count)
        val tDist = FloatArray(count)
        val tTemp = FloatArray(count)
        val tHeight = FloatArray(count)
        val tGx = FloatArray(count)
        val tGy = FloatArray(count)
        val tNx = FloatArray(count)
        val tNy = FloatArray(count)
        val tNz = FloatArray(count)

        thumbSource.getPixels(tSrc, 0, w, 0, 0, w, h)
        val hasAlpha = AlphaMaskGenerator.extractAlphaMask(tSrc, w, h, tAlpha)
        val profile = DepthEffectProfile.forType(type)

        currentCoroutineContext().ensureActive()

        when (type) {
            DepthEffectType.SOLID_COLOR_EXTRUSION -> ExtrusionEngine.render(
                srcPixels = tSrc,
                alphaMask = tAlpha,
                width = w,
                height = h,
                hasAlphaMask = hasAlpha,
                profile = profile,
                depth = previewDepth,
                colorBlend = 0f,
                solidColorArgb = DepthEffectData.DEFAULT_SOLID_COLOR,
                outPixels = tOut
            )
            DepthEffectType.INSET_DEPTH -> InsetDepthEngine.render(
                srcPixels = tSrc,
                alphaMask = tAlpha,
                width = w,
                height = h,
                hasAlphaMask = hasAlpha,
                profile = profile,
                depth = previewDepth,
                lumBuffer = tLum,
                distBuffer = tDist,
                tempBuffer = tTemp,
                heightBuffer = tHeight,
                gxBuffer = tGx,
                gyBuffer = tGy,
                nxBuffer = tNx,
                nyBuffer = tNy,
                nzBuffer = tNz,
                outPixels = tOut
            )
            DepthEffectType.INFLATED_3D -> Inflated3DEngine.render(
                srcPixels = tSrc,
                alphaMask = tAlpha,
                width = w,
                height = h,
                hasAlphaMask = hasAlpha,
                profile = profile,
                depth = previewDepth,
                lumBuffer = tLum,
                distBuffer = tDist,
                tempBuffer = tTemp,
                heightBuffer = tHeight,
                gxBuffer = tGx,
                gyBuffer = tGy,
                nxBuffer = tNx,
                nyBuffer = tNy,
                nzBuffer = tNz,
                outPixels = tOut
            )
            DepthEffectType.DROP_SHADOW_3D -> DropShadowEngine.render(
                srcPixels = tSrc,
                alphaMask = tAlpha,
                width = w,
                height = h,
                hasAlphaMask = hasAlpha,
                profile = profile,
                depth = previewDepth,
                shadowBuffer = tDist,
                tempBuffer = tTemp,
                outPixels = tOut
            )
        }

        CPUImageCompositor.createOutputBitmap(tOut, w, h)
    }

    fun releaseCaches() {
        capacity = 0
        srcPixels = IntArray(0)
        outPixels = IntArray(0)
        alphaMask = FloatArray(0)
        lumBuffer = FloatArray(0)
        distBuffer = FloatArray(0)
        tempBuffer = FloatArray(0)
        heightBuffer = FloatArray(0)
        gxBuffer = FloatArray(0)
        gyBuffer = FloatArray(0)
        nxBuffer = FloatArray(0)
        nyBuffer = FloatArray(0)
        nzBuffer = FloatArray(0)
    }

    companion object {
        private const val MAX_SAFE_PIXELS = 4_000_000
    }
}
