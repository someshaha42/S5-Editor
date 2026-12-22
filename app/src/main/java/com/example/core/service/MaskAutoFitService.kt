package com.example.core.service

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.example.R
import com.example.core.model.EditorLayer
import com.example.core.model.LayerMaskData
import com.example.core.model.LayerMaskShape
import com.example.core.model.LayerType
import com.example.features.editor.VideoThumbnailCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure-Kotlin + lightweight Android bitmap object edge & surface auto-fit engine
 * for Round Square, Circle, and Oval masks.
 *
 * Detects the dominant foreground subject using:
 *  1. Alpha-channel tight bounds (for PNG/cutout assets)
 *  2. Combined Sobel edge magnitude + border-background color-distance saliency
 *  3. Center-prior weighting and robust percentile bounding box (ignores stray noise)
 *  4. Surface fill-ratio heuristic for initial corner roundness
 */
object MaskAutoFitService {

    data class DetectedObjectBounds(
        val centerX: Float,
        val centerY: Float,
        val widthFrac: Float,
        val heightFrac: Float,
        val suggestedCornerRadiusFrac: Float,
        val confidence: Float
    )

    /**
     * Pure-JVM pixel analyzer (easy to unit test without Android emulator).
     */
    fun detectObjectBoundsFromPixels(
        argbPixels: IntArray,
        width: Int,
        height: Int
    ): DetectedObjectBounds {
        if (width < 4 || height < 4 || argbPixels.size < width * height) {
            return fallbackBounds()
        }

        val total = width * height
        val r = FloatArray(total)
        val g = FloatArray(total)
        val b = FloatArray(total)
        val luma = FloatArray(total)
        var transparentCount = 0

        for (i in 0 until total) {
            val px = argbPixels[i]
            val a = (px ushr 24) and 0xFF
            if (a < 40) transparentCount++
            val ri = (px ushr 16) and 0xFF
            val gi = (px ushr 8) and 0xFF
            val bi = px and 0xFF
            r[i] = ri / 255f
            g[i] = gi / 255f
            b[i] = bi / 255f
            luma[i] = 0.299f * r[i] + 0.587f * g[i] + 0.114f * b[i]
        }

        // 1. Cutout / PNG alpha shortcut
        if (transparentCount > total * 0.08f && transparentCount < total * 0.96f) {
            var minX = width
            var maxX = -1
            var minY = height
            var maxY = -1
            var opaqueCount = 0
            for (y in 0 until height) {
                val row = y * width
                for (x in 0 until width) {
                    val a = (argbPixels[row + x] ushr 24) and 0xFF
                    if (a >= 60) {
                        opaqueCount++
                        if (x < minX) minX = x
                        if (x > maxX) maxX = x
                        if (y < minY) minY = y
                        if (y > maxY) maxY = y
                    }
                }
            }
            if (opaqueCount > total * 0.02f && maxX > minX && maxY > minY) {
                val bw = (maxX - minX + 1).toFloat()
                val bh = (maxY - minY + 1).toFloat()
                val fillRatio = (opaqueCount / (bw * bh)).coerceIn(0f, 1f)
                return DetectedObjectBounds(
                    centerX = ((minX + maxX) * 0.5f / width).coerceIn(0.15f, 0.85f),
                    centerY = ((minY + maxY) * 0.5f / height).coerceIn(0.15f, 0.85f),
                    widthFrac = (bw / width * 1.04f).coerceIn(0.22f, 0.96f),
                    heightFrac = (bh / height * 1.04f).coerceIn(0.22f, 0.96f),
                    suggestedCornerRadiusFrac = estimateCornerRadius(fillRatio),
                    confidence = 0.95f
                )
            }
        }

        // 2. Estimate background color from outer border strips
        val marginX = max(1, (width * 0.07f).toInt())
        val marginY = max(1, (height * 0.07f).toInt())
        var bgR = 0f
        var bgG = 0f
        var bgB = 0f
        var bgCount = 0
        for (y in 0 until height) {
            for (x in 0 until width) {
                if (x < marginX || x >= width - marginX || y < marginY || y >= height - marginY) {
                    val idx = y * width + x
                    bgR += r[idx]
                    bgG += g[idx]
                    bgB += b[idx]
                    bgCount++
                }
            }
        }
        if (bgCount > 0) {
            bgR /= bgCount
            bgG /= bgCount
            bgB /= bgCount
        }

        // 3. Combined Sobel edge magnitude + background surface color distance
        val rawSaliency = FloatArray(total)
        var maxEdge = 1e-4f
        var maxDist = 1e-4f
        val edges = FloatArray(total)
        val dists = FloatArray(total)

        for (y in 1 until height - 1) {
            val row = y * width
            for (x in 1 until width - 1) {
                val idx = row + x
                val gx = -luma[idx - width - 1] + luma[idx - width + 1] -
                    2f * luma[idx - 1] + 2f * luma[idx + 1] -
                    luma[idx + width - 1] + luma[idx + width + 1]
                val gy = -luma[idx - width - 1] - 2f * luma[idx - width] - luma[idx - width + 1] +
                    luma[idx + width - 1] + 2f * luma[idx + width] + luma[idx + width + 1]
                val edge = sqrt(gx * gx + gy * gy)
                edges[idx] = edge
                if (edge > maxEdge) maxEdge = edge

                val dr = r[idx] - bgR
                val dg = g[idx] - bgG
                val db = b[idx] - bgB
                val dist = sqrt(dr * dr + dg * dg + db * db)
                dists[idx] = dist
                if (dist > maxDist) maxDist = dist
            }
        }

        // If the image is nearly flat/solid color, fall back safely
        if (maxEdge < 0.05f && maxDist < 0.06f) {
            return fallbackBounds()
        }

        for (y in 1 until height - 1) {
            val ny = (y.toFloat() / (height - 1) - 0.5f) * 2f
            val row = y * width
            for (x in 1 until width - 1) {
                val nx = (x.toFloat() / (width - 1) - 0.5f) * 2f
                val idx = row + x
                val edgeNorm = edges[idx] / maxEdge
                val distNorm = dists[idx] / maxDist
                // Mild center prior suppresses edge framing / corner watermarks
                val centerBias = (1.12f - 0.34f * (nx * nx + ny * ny) * 0.5f).coerceIn(0.65f, 1.12f)
                rawSaliency[idx] = (0.50f * edgeNorm + 0.50f * distNorm) * centerBias
            }
        }

        // 4. 3x3 box smooth to connect object interior surface with its boundary edges
        val smoothed = FloatArray(total)
        var sum = 0f
        var sumSq = 0f
        var count = 0
        for (y in 1 until height - 1) {
            for (x in 1 until width - 1) {
                var acc = 0f
                for (dy in -1..1) {
                    val rOff = (y + dy) * width
                    for (dx in -1..1) {
                        acc += rawSaliency[rOff + x + dx]
                    }
                }
                val v = acc / 9f
                val idx = y * width + x
                smoothed[idx] = v
                sum += v
                sumSq += v * v
                count++
            }
        }

        if (count == 0) return fallbackBounds()
        val mean = sum / count
        val variance = (sumSq / count - mean * mean).coerceAtLeast(0f)
        val std = sqrt(variance)
        val threshold = (mean + 0.62f * std).coerceAtLeast(0.18f)

        // 5. Collect weighted pixel coordinates above threshold using robust percentiles
        val xHist = IntArray(width)
        val yHist = IntArray(height)
        var activeCount = 0
        for (y in 1 until height - 1) {
            val row = y * width
            for (x in 1 until width - 1) {
                if (smoothed[row + x] >= threshold) {
                    xHist[x]++
                    yHist[y]++
                    activeCount++
                }
            }
        }

        if (activeCount < count * 0.03f) {
            return fallbackBounds()
        }

        val lowCut = (activeCount * 0.06f).toInt()
        val highCut = (activeCount * 0.94f).toInt()

        val xMin = findHistogramPercentile(xHist, lowCut)
        val xMax = findHistogramPercentile(xHist, highCut)
        val yMin = findHistogramPercentile(yHist, lowCut)
        val yMax = findHistogramPercentile(yHist, highCut)

        if (xMax <= xMin + 2 || yMax <= yMin + 2) {
            return fallbackBounds()
        }

        val boxW = (xMax - xMin + 1).toFloat()
        val boxH = (yMax - yMin + 1).toFloat()
        val fillRatio = (activeCount / (boxW * boxH)).coerceIn(0f, 1f)

        // Add slight comfortable breathing margin around detected object edge
        val wFrac = (boxW / width * 1.12f).coerceIn(0.24f, 0.94f)
        val hFrac = (boxH / height * 1.12f).coerceIn(0.24f, 0.94f)
        val cx = ((xMin + xMax) * 0.5f / width).coerceIn(0.16f, 0.84f)
        val cy = ((yMin + yMax) * 0.5f / height).coerceIn(0.16f, 0.84f)
        val confidence = ((activeCount.toFloat() / count) * 2.2f).coerceIn(0.2f, 0.92f)

        return DetectedObjectBounds(
            centerX = cx,
            centerY = cy,
            widthFrac = wFrac,
            heightFrac = hFrac,
            suggestedCornerRadiusFrac = estimateCornerRadius(fillRatio),
            confidence = confidence
        )
    }

    /**
     * Applies detected object bounds to a specific mask shape without overwriting
     * unrelated properties (inverted, feather, border).
     */
    fun applyBoundsToMask(
        current: LayerMaskData,
        shape: LayerMaskShape,
        bounds: DetectedObjectBounds,
        aspectRatio: Float = 1f
    ): LayerMaskData {
        val safeAspect = aspectRatio.coerceIn(0.25f, 4f)
        val updated = when (shape) {
            LayerMaskShape.ROUND_SQUARE -> current.copy(
                shape = shape,
                centerX = bounds.centerX,
                centerY = bounds.centerY,
                widthFrac = bounds.widthFrac,
                heightFrac = bounds.heightFrac,
                rotationDeg = 0f,
                cornerRadiusFrac = bounds.suggestedCornerRadiusFrac
            )
            LayerMaskShape.CIRCLE -> {
                // Convert detected box dimensions into a single true circle diameter in min(w,h) units
                val normDiam = if (safeAspect >= 1f) {
                    max(bounds.widthFrac * safeAspect, bounds.heightFrac)
                } else {
                    max(bounds.widthFrac, bounds.heightFrac / safeAspect)
                }.coerceIn(0.26f, 0.96f)
                current.copy(
                    shape = shape,
                    centerX = bounds.centerX,
                    centerY = bounds.centerY,
                    widthFrac = normDiam,
                    heightFrac = normDiam,
                    rotationDeg = 0f
                )
            }
            LayerMaskShape.OVAL -> {
                val baseH = bounds.heightFrac.coerceIn(0.20f, 0.72f)
                val baseW = max(bounds.widthFrac, baseH * 1.35f).coerceIn(0.36f, 0.94f)
                current.copy(
                    shape = shape,
                    centerX = bounds.centerX,
                    centerY = bounds.centerY,
                    widthFrac = baseW,
                    heightFrac = baseH,
                    rotationDeg = 0f,
                    leftEndCurvature = 1.0f,
                    rightEndCurvature = 1.0f
                )
            }
            else -> current.copy(shape = shape)
        }
        return updated.copy(autoFittedShapes = current.autoFittedShapes + shape)
    }

    suspend fun detectBoundsForLayer(
        context: Context,
        layer: EditorLayer,
        currentTimeUs: Long
    ): DetectedObjectBounds {
        val bitmap = loadSampleBitmapForLayer(context, layer, currentTimeUs) ?: return fallbackBounds()
        return withContext(Dispatchers.Default) {
            try {
                val w = bitmap.width
                val h = bitmap.height
                val pixels = IntArray(w * h)
                bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
                detectObjectBoundsFromPixels(pixels, w, h)
            } catch (_: Throwable) {
                fallbackBounds()
            }
        }
    }

    private suspend fun loadSampleBitmapForLayer(
        context: Context,
        layer: EditorLayer,
        currentTimeUs: Long
    ): Bitmap? = withContext(Dispatchers.IO) {
        when (layer.type) {
            LayerType.VIDEO -> {
                val uri = layer.mediaUri ?: return@withContext null
                val localUs = (currentTimeUs - layer.startTimeUs).coerceAtLeast(0L)
                val frame = VideoThumbnailCache.loadFrame(context, uri, localUs)
                    ?: VideoThumbnailCache.loadFrame(context, uri, 0L)
                    ?: return@withContext null
                scaleDownForAnalysis(frame, maxDim = 140)
            }
            LayerType.PHOTO, LayerType.PNG, LayerType.VECTOR -> {
                val uriStr = layer.mediaUri
                if (!uriStr.isNullOrBlank()) {
                    decodeSampledUri(context, Uri.parse(uriStr), maxDim = 140)
                } else if (layer.useDemoArt) {
                    decodeSampledResource(context, R.drawable.img_demo_scene, maxDim = 140)
                } else {
                    null
                }
            }
            else -> {
                if (layer.useDemoArt) {
                    decodeSampledResource(context, R.drawable.img_demo_scene, maxDim = 140)
                } else {
                    null
                }
            }
        }
    }

    private fun decodeSampledUri(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        return runCatching {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, boundsOpts)
            }
            val sampleSize = computeInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, maxDim)
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bmp = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return@runCatching null
            scaleDownForAnalysis(bmp, maxDim)
        }.getOrNull()
    }

    private fun decodeSampledResource(context: Context, resId: Int, maxDim: Int): Bitmap? {
        return runCatching {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeResource(context.resources, resId, boundsOpts)
            val sampleSize = computeInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, maxDim)
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bmp = BitmapFactory.decodeResource(context.resources, resId, decodeOpts)
                ?: return@runCatching null
            scaleDownForAnalysis(bmp, maxDim)
        }.getOrNull()
    }

    private fun scaleDownForAnalysis(src: Bitmap, maxDim: Int): Bitmap {
        val w = src.width
        val h = src.height
        if (w <= maxDim && h <= maxDim) return src
        val ratio = w.toFloat() / h.toFloat().coerceAtLeast(1f)
        val tw = if (ratio >= 1f) maxDim else max(8, (maxDim * ratio).toInt())
        val th = if (ratio >= 1f) max(8, (maxDim / ratio).toInt()) else maxDim
        return Bitmap.createScaledBitmap(src, tw, th, true)
    }

    private fun computeInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var sample = 1
        val largest = max(width, height)
        while (largest / (sample * 2) >= maxDim) {
            sample *= 2
        }
        return sample
    }

    private fun findHistogramPercentile(hist: IntArray, targetCount: Int): Int {
        var acc = 0
        for (i in hist.indices) {
            acc += hist[i]
            if (acc >= targetCount) return i
        }
        return hist.lastIndex.coerceAtLeast(0)
    }

    private fun estimateCornerRadius(fillRatio: Float): Float {
        // Rectangular objects have fillRatio closer to 0.80+; circular/organic objects ~0.50-0.65
        return when {
            fillRatio < 0.45f -> 0.24f
            fillRatio < 0.65f -> 0.16f
            else -> 0.08f
        }
    }

    fun fallbackBounds(): DetectedObjectBounds = DetectedObjectBounds(
        centerX = 0.5f,
        centerY = 0.5f,
        widthFrac = 0.58f,
        heightFrac = 0.58f,
        suggestedCornerRadiusFrac = 0.14f,
        confidence = 0f
    )
}
