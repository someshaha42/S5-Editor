package com.example.core.depth

import android.graphics.Bitmap
import com.example.core.depth.extrusion.ExtrusionEngine
import com.example.core.depth.inflated.Inflated3DEngine
import com.example.core.depth.inset.InsetDepthEngine
import com.example.core.depth.processing.AlphaMaskGenerator
import com.example.core.depth.processing.CPUImageCompositor
import com.example.core.depth.processing.RenderedEffectFrame
import com.example.core.depth.shadow.DropShadowEngine
import com.example.core.effects.UnifiedEffectsProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Unified native Kotlin CPU-based 3D Depth Effects Engine.
 * Dispatches to:
 *  - [ExtrusionEngine] (Solid Color Extrusion)
 *  - [InsetDepthEngine] (Inset Depth)
 *  - [Inflated3DEngine] (Inflated 3D)
 *  - [DropShadowEngine] (3D Drop Shadow)
 *
 * Keeps foreground size & position 100% locked via outward canvas expansion on opaque layers,
 * uses reusable IntArray/FloatArray buffers on Dispatchers.Default, and honors cancellation.
 */
class DepthEffectEngine {

    private val mutex = Mutex()

    private var srcCapacity = 0
    private var srcPixels = IntArray(0)
    private var alphaMask = FloatArray(0)

    private var outCapacity = 0
    private var outPixels = IntArray(0)
    private var fgPixels = IntArray(0)
    private var fgAlpha = FloatArray(0)
    private var lumBuffer = FloatArray(0)
    private var distBuffer = FloatArray(0)
    private var tempBuffer = FloatArray(0)
    private var heightBuffer = FloatArray(0)
    private var gxBuffer = FloatArray(0)
    private var gyBuffer = FloatArray(0)
    private var nxBuffer = FloatArray(0)
    private var nyBuffer = FloatArray(0)
    private var nzBuffer = FloatArray(0)

    private fun ensureSrcCapacity(srcCount: Int) {
        if (srcCount <= srcCapacity) return
        srcCapacity = srcCount
        srcPixels = IntArray(srcCount)
        alphaMask = FloatArray(srcCount)
    }

    private fun ensureOutCapacity(outCount: Int) {
        if (outCount <= outCapacity) return
        outCapacity = outCount
        outPixels = IntArray(outCount)
        fgPixels = IntArray(outCount)
        fgAlpha = FloatArray(outCount)
        lumBuffer = FloatArray(outCount)
        distBuffer = FloatArray(outCount)
        tempBuffer = FloatArray(outCount)
        heightBuffer = FloatArray(outCount)
        gxBuffer = FloatArray(outCount)
        gyBuffer = FloatArray(outCount)
        nxBuffer = FloatArray(outCount)
        nyBuffer = FloatArray(outCount)
        nzBuffer = FloatArray(outCount)
    }

    suspend fun processFrame(
        sourceBitmap: Bitmap,
        effect: DepthEffectData,
        quality: DepthRenderQuality = DepthRenderQuality.PREVIEW
    ): RenderedEffectFrame = withContext(Dispatchers.Default) {
        currentCoroutineContext().ensureActive()

        val type = effect.type
            ?: return@withContext RenderedEffectFrame(CPUImageCompositor.ensureSoftwareBitmap(sourceBitmap))
        val working = CPUImageCompositor.prepareWorkingBitmap(sourceBitmap, quality.maxDimension)
        val w = working.width.coerceAtLeast(1)
        val h = working.height.coerceAtLeast(1)
        val rawCount = w * h

        val safeWorking = if (quality == DepthRenderQuality.FINAL && rawCount > MAX_SAFE_PIXELS) {
            val scale = sqrt(MAX_SAFE_PIXELS.toFloat() / rawCount.toFloat())
            val sw = (w * scale).toInt().coerceAtLeast(1)
            val sh = (h * scale).toInt().coerceAtLeast(1)
            CPUImageCompositor.ensureSoftwareBitmap(Bitmap.createScaledBitmap(working, sw, sh, true))
        } else {
            working
        }

        val srcW = safeWorking.width
        val srcH = safeWorking.height
        val srcCount = srcW * srcH
        val profile = DepthEffectProfile.forType(type)

        mutex.withLock {
            currentCoroutineContext().ensureActive()
            ensureSrcCapacity(srcCount)
            safeWorking.getPixels(srcPixels, 0, srcW, 0, 0, srcW, srcH)
            val hasAlpha = AlphaMaskGenerator.extractAlphaMask(srcPixels, srcW, srcH, alphaMask)
            val clampedDepth = effect.clampedDepth()

            if (clampedDepth <= 0.05f) {
                ensureOutCapacity(srcCount)
                System.arraycopy(srcPixels, 0, outPixels, 0, srcCount)
                val outBmp = CPUImageCompositor.createOutputBitmap(outPixels, srcW, srcH)
                return@withLock RenderedEffectFrame(outBmp, 0f, 0f)
            }

            val needsOutwardExpand = !hasAlpha && (
                type == DepthEffectType.SOLID_COLOR_EXTRUSION ||
                    type == DepthEffectType.DROP_SHADOW_3D
                )
            val padPx = if (needsOutwardExpand) {
                (min(srcW, srcH) * 0.24f).roundToInt().coerceIn(16, 220)
            } else {
                0
            }

            val outW = srcW + 2 * padPx
            val outH = srcH + 2 * padPx
            val outCount = outW * outH
            ensureOutCapacity(outCount)

            currentCoroutineContext().ensureActive()

            when (type) {
                DepthEffectType.SOLID_COLOR_EXTRUSION -> ExtrusionEngine.render(
                    srcPixels = srcPixels,
                    alphaMask = alphaMask,
                    srcWidth = srcW,
                    srcHeight = srcH,
                    padPx = padPx,
                    hasAlphaMask = hasAlpha,
                    profile = profile,
                    depth = clampedDepth,
                    colorBlend = effect.clampedColorBlend(),
                    solidColorArgb = effect.solidColorArgb,
                    outPixels = outPixels
                )

                DepthEffectType.INSET_DEPTH -> InsetDepthEngine.render(
                    srcPixels = srcPixels,
                    alphaMask = alphaMask,
                    width = srcW,
                    height = srcH,
                    hasAlphaMask = hasAlpha,
                    profile = profile,
                    depth = clampedDepth,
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
                    width = srcW,
                    height = srcH,
                    hasAlphaMask = hasAlpha,
                    profile = profile,
                    depth = clampedDepth,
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

                DepthEffectType.DROP_SHADOW_3D -> {
                    val activeFg: IntArray
                    val activeAlpha: FloatArray
                    if (padPx > 0) {
                        UnifiedEffectsProcessor.expandOpaqueFrameUnscaled(
                            srcPixels = srcPixels,
                            srcWidth = srcW,
                            srcHeight = srcH,
                            padPx = padPx,
                            outFgPixels = fgPixels,
                            outFgAlpha = fgAlpha
                        )
                        activeFg = fgPixels
                        activeAlpha = fgAlpha
                    } else {
                        activeFg = srcPixels
                        activeAlpha = alphaMask
                    }
                    DropShadowEngine.render(
                        fgPixels = activeFg,
                        fgAlpha = activeAlpha,
                        outWidth = outW,
                        outHeight = outH,
                        refWidth = srcW,
                        refHeight = srcH,
                        profile = profile,
                        depth = clampedDepth,
                        shadowBuffer = distBuffer,
                        tempBuffer = tempBuffer,
                        outPixels = outPixels
                    )
                }
            }

            currentCoroutineContext().ensureActive()
            val bmp = CPUImageCompositor.createOutputBitmap(outPixels, outW, outH)
            RenderedEffectFrame(
                bitmap = bmp,
                padFracX = if (padPx > 0) padPx.toFloat() / srcW.toFloat() else 0f,
                padFracY = if (padPx > 0) padPx.toFloat() / srcH.toFloat() else 0f
            )
        }
    }

    suspend fun process(
        sourceBitmap: Bitmap,
        effect: DepthEffectData,
        quality: DepthRenderQuality = DepthRenderQuality.PREVIEW
    ): Bitmap = processFrame(sourceBitmap, effect, quality).bitmap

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
                srcWidth = w,
                srcHeight = h,
                padPx = 0,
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
                fgPixels = tSrc,
                fgAlpha = tAlpha,
                outWidth = w,
                outHeight = h,
                refWidth = w,
                refHeight = h,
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
        srcCapacity = 0
        outCapacity = 0
        srcPixels = IntArray(0)
        alphaMask = FloatArray(0)
        outPixels = IntArray(0)
        fgPixels = IntArray(0)
        fgAlpha = FloatArray(0)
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
        private const val MAX_SAFE_PIXELS = 720_000
    }
}
