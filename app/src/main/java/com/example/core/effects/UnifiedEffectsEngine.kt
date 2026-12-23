package com.example.core.effects

import android.graphics.Bitmap
import com.example.core.depth.processing.AlphaMaskGenerator
import com.example.core.depth.processing.CPUImageCompositor
import com.example.core.depth.processing.RenderedEffectFrame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Reusable pure-CPU engine coordinating all 12 unified effects with:
 * - Pooled IntArray/FloatArray buffers (avoids GC churn during live slider drags)
 * - Software ARGB_8888 Bitmap safety
 * - Coroutine cancellation + Mutex synchronization on Dispatchers.Default
 * - Unscaled outward bleed expansion when casting shadows/relief outside opaque objects
 * - PREVIEW / THUMBNAIL / FINAL resolution tiers
 */
class UnifiedEffectsEngine {

    private val mutex = Mutex()
    private var srcPixels: IntArray = IntArray(0)
    private var outPixels: IntArray = IntArray(0)
    private var fgPixels: IntArray = IntArray(0)
    private var alphaMask: FloatArray = FloatArray(0)
    private var fgAlpha: FloatArray = FloatArray(0)
    private var bufA: FloatArray = FloatArray(0)
    private var bufB: FloatArray = FloatArray(0)
    private var bufC: FloatArray = FloatArray(0)
    private var bufD: FloatArray = FloatArray(0)
    private var bufE: FloatArray = FloatArray(0)
    private var bufF: FloatArray = FloatArray(0)
    private var temp: FloatArray = FloatArray(0)

    private fun ensureSrcCapacity(srcCount: Int) {
        if (srcPixels.size < srcCount) {
            srcPixels = IntArray(srcCount)
            alphaMask = FloatArray(srcCount)
        }
    }

    private fun ensureOutCapacity(outCount: Int) {
        if (outPixels.size < outCount) {
            outPixels = IntArray(outCount)
            fgPixels = IntArray(outCount)
            fgAlpha = FloatArray(outCount)
            bufA = FloatArray(outCount)
            bufB = FloatArray(outCount)
            bufC = FloatArray(outCount)
            bufD = FloatArray(outCount)
            bufE = FloatArray(outCount)
            bufF = FloatArray(outCount)
            temp = FloatArray(outCount)
        }
    }

    /**
     * Executes the requested CPU effect on [sourceBitmap] at the specified [quality] tier,
     * returning both the rendered Bitmap and any outward pad ratios so the canvas keeps the
     * original object 100% fixed in size, shape, and position.
     */
    suspend fun processFrame(
        sourceBitmap: Bitmap,
        effect: UnifiedEffectData,
        quality: EffectRenderQuality = EffectRenderQuality.PREVIEW
    ): RenderedEffectFrame = withContext(Dispatchers.Default) {
        currentCoroutineContext().ensureActive()
        val type = effect.type
            ?: return@withContext RenderedEffectFrame(CPUImageCompositor.ensureSoftwareBitmap(sourceBitmap))

        val rawWorking = CPUImageCompositor.prepareWorkingBitmap(sourceBitmap, quality.maxDimension)
        val rawCount = rawWorking.width * rawWorking.height
        if (rawCount == 0) return@withContext RenderedEffectFrame(rawWorking)

        val working = if (quality == EffectRenderQuality.FINAL && rawCount > MAX_SAFE_PIXELS) {
            val scale = sqrt(MAX_SAFE_PIXELS.toFloat() / rawCount.toFloat())
            val sw = (rawWorking.width * scale).toInt().coerceAtLeast(1)
            val sh = (rawWorking.height * scale).toInt().coerceAtLeast(1)
            CPUImageCompositor.ensureSoftwareBitmap(Bitmap.createScaledBitmap(rawWorking, sw, sh, true))
        } else {
            rawWorking
        }
        val srcW = working.width
        val srcH = working.height
        val srcCount = srcW * srcH
        if (srcCount == 0) return@withContext RenderedEffectFrame(working)

        currentCoroutineContext().ensureActive()

        mutex.withLock {
            currentCoroutineContext().ensureActive()
            ensureSrcCapacity(srcCount)
            working.getPixels(srcPixels, 0, srcW, 0, 0, srcW, srcH)
            val hasAlphaMask = AlphaMaskGenerator.extractAlphaMask(srcPixels, srcW, srcH, alphaMask)
            val intensity = effect.clampedIntensity()

            // At 0% intensity, return untouched source size/pixels with zero outward bleed
            if (intensity <= 0.5f) {
                ensureOutCapacity(srcCount)
                System.arraycopy(srcPixels, 0, outPixels, 0, srcCount)
                val outBmp = CPUImageCompositor.createOutputBitmap(outPixels, srcW, srcH)
                return@withLock RenderedEffectFrame(outBmp, 0f, 0f)
            }

            // Determine symmetric outward bleed padding ONLY when opaque foreground needs room outside bounds
            val padRatio = when {
                hasAlphaMask -> 0f
                type == UnifiedEffectType.PERSPECTIVE_DEPTH -> 0.16f
                type in OUTWARD_SHADOW_OR_RELIEF_TYPES -> 0.30f
                else -> 0f
            }
            val padPx = if (padRatio > 0f) {
                (min(srcW, srcH) * padRatio).roundToInt().coerceIn(14, 240)
            } else {
                0
            }

            val outW = srcW + 2 * padPx
            val outH = srcH + 2 * padPx
            val outCount = outW * outH
            ensureOutCapacity(outCount)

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

            val refScale = UnifiedEffectsProcessor.referenceScale(srcW, srcH)
            val refMinDim = min(srcW, srcH).toFloat().coerceAtLeast(1f)
            val refMaxDim = max(srcW, srcH).toFloat().coerceAtLeast(1f)

            when (type) {
                UnifiedEffectType.MULTI_SOFT_SHADOW -> ShadowEffectsRenderer.renderMultiSoftShadow(
                    fgPixels = activeFg,
                    fgAlpha = activeAlpha,
                    width = outW,
                    height = outH,
                    refScale = refScale,
                    intensity = intensity,
                    bufA = bufA,
                    bufB = bufB,
                    bufC = bufC,
                    temp = temp,
                    outPixels = outPixels
                )

                UnifiedEffectType.PERSPECTIVE_SHADOW -> ShadowEffectsRenderer.renderPerspectiveShadow(
                    fgPixels = activeFg,
                    fgAlpha = activeAlpha,
                    width = outW,
                    height = outH,
                    refHeight = srcH,
                    refScale = refScale,
                    intensity = intensity,
                    shadowBuf = bufA,
                    temp = temp,
                    outPixels = outPixels
                )

                UnifiedEffectType.COLORED_SHADOW -> ShadowEffectsRenderer.renderColoredShadow(
                    fgPixels = activeFg,
                    fgAlpha = activeAlpha,
                    width = outW,
                    height = outH,
                    refScale = refScale,
                    intensity = intensity,
                    shadowColorArgb = effect.shadowColorArgb,
                    shadowBuf = bufA,
                    temp = temp,
                    outPixels = outPixels
                )

                UnifiedEffectType.CONTACT_SHADOW -> ShadowEffectsRenderer.renderContactShadow(
                    fgPixels = activeFg,
                    fgAlpha = activeAlpha,
                    width = outW,
                    height = outH,
                    refScale = refScale,
                    intensity = intensity,
                    distBuf = bufA,
                    temp = temp,
                    outPixels = outPixels
                )

                UnifiedEffectType.AMBIENT_SHADOW -> ShadowEffectsRenderer.renderAmbientShadow(
                    fgPixels = activeFg,
                    fgAlpha = activeAlpha,
                    width = outW,
                    height = outH,
                    refScale = refScale,
                    intensity = intensity,
                    expandedBuf = bufA,
                    temp = temp,
                    outPixels = outPixels
                )

                UnifiedEffectType.LONG_SHADOW -> ShadowEffectsRenderer.renderLongShadow(
                    fgPixels = activeFg,
                    fgAlpha = activeAlpha,
                    width = outW,
                    height = outH,
                    refMinDim = refMinDim,
                    intensity = intensity,
                    seedAlpha = bufA,
                    trailDist = bufB,
                    outPixels = outPixels
                )

                UnifiedEffectType.SOFT_DROP_SHADOW -> ShadowEffectsRenderer.renderSoftDropShadow(
                    fgPixels = activeFg,
                    fgAlpha = activeAlpha,
                    width = outW,
                    height = outH,
                    refScale = refScale,
                    intensity = intensity,
                    shadowBuf = bufA,
                    temp = temp,
                    outPixels = outPixels
                )

                UnifiedEffectType.GLASS_DEPTH -> SurfaceDepthEffectsRenderer.renderGlassDepth(
                    srcPixels = activeFg,
                    alphaMask = activeAlpha,
                    width = outW,
                    height = outH,
                    hasAlphaMask = hasAlphaMask,
                    intensity = intensity,
                    heightMap = bufA,
                    gx = bufB,
                    gy = bufC,
                    nx = bufD,
                    ny = bufE,
                    nz = bufF,
                    temp = temp,
                    outPixels = outPixels
                )

                UnifiedEffectType.NEUMORPHISM -> SurfaceDepthEffectsRenderer.renderNeumorphism(
                    fgPixels = activeFg,
                    fgAlpha = activeAlpha,
                    width = outW,
                    height = outH,
                    refMinDim = refMinDim,
                    refScale = refScale,
                    intensity = intensity,
                    lightBuf = bufA,
                    darkBuf = bufB,
                    heightMap = bufC,
                    temp = temp,
                    outPixels = outPixels
                )

                UnifiedEffectType.GLOSSY_PLASTIC -> SurfaceDepthEffectsRenderer.renderGlossyPlastic(
                    srcPixels = activeFg,
                    alphaMask = activeAlpha,
                    width = outW,
                    height = outH,
                    hasAlphaMask = hasAlphaMask,
                    intensity = intensity,
                    heightMap = bufA,
                    gx = bufB,
                    gy = bufC,
                    nx = bufD,
                    ny = bufE,
                    nz = bufF,
                    temp = temp,
                    outPixels = outPixels
                )

                UnifiedEffectType.CHROME_DEPTH -> SurfaceDepthEffectsRenderer.renderChromeDepth(
                    srcPixels = activeFg,
                    alphaMask = activeAlpha,
                    width = outW,
                    height = outH,
                    hasAlphaMask = hasAlphaMask,
                    intensity = intensity,
                    heightMap = bufA,
                    gx = bufB,
                    gy = bufC,
                    nx = bufD,
                    ny = bufE,
                    nz = bufF,
                    temp = temp,
                    outPixels = outPixels
                )

                UnifiedEffectType.PERSPECTIVE_DEPTH -> SurfaceDepthEffectsRenderer.renderPerspectiveDepth(
                    fgPixels = activeFg,
                    width = outW,
                    height = outH,
                    refMaxDim = refMaxDim,
                    intensity = intensity,
                    outPixels = outPixels
                )
            }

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
        effect: UnifiedEffectData,
        quality: EffectRenderQuality = EffectRenderQuality.PREVIEW
    ): Bitmap = processFrame(sourceBitmap, effect, quality).bitmap

    /** Generates a compact sample thumbnail for one effect card in the unified Effect gallery. */
    suspend fun generateThumbnail(
        sourceBitmap: Bitmap,
        type: UnifiedEffectType
    ): Bitmap = processFrame(
        sourceBitmap = sourceBitmap,
        effect = UnifiedEffectData(
            type = type,
            intensity = 65f,
            shadowColorArgb = UnifiedEffectData.DEFAULT_SHADOW_COLOR_ARGB
        ),
        quality = EffectRenderQuality.THUMBNAIL
    ).bitmap

    fun releaseBuffers() {
        srcPixels = IntArray(0)
        outPixels = IntArray(0)
        fgPixels = IntArray(0)
        alphaMask = FloatArray(0)
        fgAlpha = FloatArray(0)
        bufA = FloatArray(0)
        bufB = FloatArray(0)
        bufC = FloatArray(0)
        bufD = FloatArray(0)
        bufE = FloatArray(0)
        bufF = FloatArray(0)
        temp = FloatArray(0)
    }

    companion object {
        private const val MAX_SAFE_PIXELS = 720_000 // Leaves ample heap even after symmetric outward pad expansion

        private val OUTWARD_SHADOW_OR_RELIEF_TYPES = setOf(
            UnifiedEffectType.MULTI_SOFT_SHADOW,
            UnifiedEffectType.PERSPECTIVE_SHADOW,
            UnifiedEffectType.COLORED_SHADOW,
            UnifiedEffectType.CONTACT_SHADOW,
            UnifiedEffectType.AMBIENT_SHADOW,
            UnifiedEffectType.LONG_SHADOW,
            UnifiedEffectType.SOFT_DROP_SHADOW,
            UnifiedEffectType.NEUMORPHISM
        )
    }
}
