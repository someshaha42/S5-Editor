package com.example.core.effects

import android.graphics.Bitmap
import com.example.core.depth.processing.AlphaMaskGenerator
import com.example.core.depth.processing.CPUImageCompositor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.sqrt

/**
 * Reusable pure-CPU engine coordinating all 12 unified effects with:
 * - Pooled IntArray/FloatArray buffers (avoids GC churn during live slider drags)
 * - Software ARGB_8888 Bitmap safety
 * - Coroutine cancellation + Mutex synchronization on Dispatchers.Default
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
    private var bufG: FloatArray = FloatArray(0)
    private var temp: FloatArray = FloatArray(0)

    private fun ensureCapacity(count: Int) {
        if (srcPixels.size < count) {
            srcPixels = IntArray(count)
            outPixels = IntArray(count)
            fgPixels = IntArray(count)
            alphaMask = FloatArray(count)
            fgAlpha = FloatArray(count)
            bufA = FloatArray(count)
            bufB = FloatArray(count)
            bufC = FloatArray(count)
            bufD = FloatArray(count)
            bufE = FloatArray(count)
            bufF = FloatArray(count)
            bufG = FloatArray(count)
            temp = FloatArray(count)
        }
    }

    /**
     * Executes the requested CPU effect on [sourceBitmap] at the specified [quality] tier.
     */
    suspend fun process(
        sourceBitmap: Bitmap,
        effect: UnifiedEffectData,
        quality: EffectRenderQuality = EffectRenderQuality.PREVIEW
    ): Bitmap = withContext(Dispatchers.Default) {
        currentCoroutineContext().ensureActive()
        val type = effect.type ?: return@withContext CPUImageCompositor.ensureSoftwareBitmap(sourceBitmap)
        val rawWorking = CPUImageCompositor.prepareWorkingBitmap(sourceBitmap, quality.maxDimension)
        val rawCount = rawWorking.width * rawWorking.height
        if (rawCount == 0) return@withContext rawWorking

        val working = if (quality == EffectRenderQuality.FINAL && rawCount > MAX_SAFE_PIXELS) {
            val scale = sqrt(MAX_SAFE_PIXELS.toFloat() / rawCount.toFloat())
            val sw = (rawWorking.width * scale).toInt().coerceAtLeast(1)
            val sh = (rawWorking.height * scale).toInt().coerceAtLeast(1)
            CPUImageCompositor.ensureSoftwareBitmap(Bitmap.createScaledBitmap(rawWorking, sw, sh, true))
        } else {
            rawWorking
        }
        val width = working.width
        val height = working.height
        val count = width * height
        if (count == 0) return@withContext working

        currentCoroutineContext().ensureActive()

        mutex.withLock {
            currentCoroutineContext().ensureActive()
            ensureCapacity(count)
            working.getPixels(srcPixels, 0, width, 0, 0, width, height)
            val hasAlphaMask = AlphaMaskGenerator.extractAlphaMask(srcPixels, width, height, alphaMask)
            val intensity = effect.clampedIntensity()

            when (type) {
                UnifiedEffectType.MULTI_SOFT_SHADOW -> ShadowEffectsRenderer.renderMultiSoftShadow(
                    srcPixels = srcPixels,
                    alphaMask = alphaMask,
                    width = width,
                    height = height,
                    hasAlphaMask = hasAlphaMask,
                    intensity = intensity,
                    bufA = bufA,
                    bufB = bufB,
                    bufC = bufC,
                    temp = temp,
                    fgPixels = fgPixels,
                    fgAlpha = fgAlpha,
                    outPixels = outPixels
                )

                UnifiedEffectType.PERSPECTIVE_SHADOW -> ShadowEffectsRenderer.renderPerspectiveShadow(
                    srcPixels = srcPixels,
                    alphaMask = alphaMask,
                    width = width,
                    height = height,
                    hasAlphaMask = hasAlphaMask,
                    intensity = intensity,
                    shadowBuf = bufA,
                    temp = temp,
                    fgPixels = fgPixels,
                    fgAlpha = fgAlpha,
                    outPixels = outPixels
                )

                UnifiedEffectType.COLORED_SHADOW -> ShadowEffectsRenderer.renderColoredShadow(
                    srcPixels = srcPixels,
                    alphaMask = alphaMask,
                    width = width,
                    height = height,
                    hasAlphaMask = hasAlphaMask,
                    intensity = intensity,
                    shadowColorArgb = effect.shadowColorArgb,
                    shadowBuf = bufA,
                    temp = temp,
                    fgPixels = fgPixels,
                    fgAlpha = fgAlpha,
                    outPixels = outPixels
                )

                UnifiedEffectType.CONTACT_SHADOW -> ShadowEffectsRenderer.renderContactShadow(
                    srcPixels = srcPixels,
                    alphaMask = alphaMask,
                    width = width,
                    height = height,
                    hasAlphaMask = hasAlphaMask,
                    intensity = intensity,
                    distBuf = bufA,
                    temp = temp,
                    fgPixels = fgPixels,
                    fgAlpha = fgAlpha,
                    outPixels = outPixels
                )

                UnifiedEffectType.AMBIENT_SHADOW -> ShadowEffectsRenderer.renderAmbientShadow(
                    srcPixels = srcPixels,
                    alphaMask = alphaMask,
                    width = width,
                    height = height,
                    hasAlphaMask = hasAlphaMask,
                    intensity = intensity,
                    expandedBuf = bufA,
                    temp = temp,
                    fgPixels = fgPixels,
                    fgAlpha = fgAlpha,
                    outPixels = outPixels
                )

                UnifiedEffectType.LONG_SHADOW -> ShadowEffectsRenderer.renderLongShadow(
                    srcPixels = srcPixels,
                    alphaMask = alphaMask,
                    width = width,
                    height = height,
                    hasAlphaMask = hasAlphaMask,
                    intensity = intensity,
                    fgPixels = fgPixels,
                    fgAlpha = fgAlpha,
                    outPixels = outPixels
                )

                UnifiedEffectType.SOFT_DROP_SHADOW -> ShadowEffectsRenderer.renderSoftDropShadow(
                    srcPixels = srcPixels,
                    alphaMask = alphaMask,
                    width = width,
                    height = height,
                    hasAlphaMask = hasAlphaMask,
                    intensity = intensity,
                    shadowBuf = bufA,
                    temp = temp,
                    fgPixels = fgPixels,
                    fgAlpha = fgAlpha,
                    outPixels = outPixels
                )

                UnifiedEffectType.GLASS_DEPTH -> SurfaceDepthEffectsRenderer.renderGlassDepth(
                    srcPixels = srcPixels,
                    alphaMask = alphaMask,
                    width = width,
                    height = height,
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
                    srcPixels = srcPixels,
                    alphaMask = alphaMask,
                    width = width,
                    height = height,
                    hasAlphaMask = hasAlphaMask,
                    intensity = intensity,
                    lightBuf = bufA,
                    darkBuf = bufB,
                    heightMap = bufC,
                    temp = temp,
                    fgPixels = fgPixels,
                    fgAlpha = fgAlpha,
                    outPixels = outPixels
                )

                UnifiedEffectType.GLOSSY_PLASTIC -> SurfaceDepthEffectsRenderer.renderGlossyPlastic(
                    srcPixels = srcPixels,
                    alphaMask = alphaMask,
                    width = width,
                    height = height,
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
                    srcPixels = srcPixels,
                    alphaMask = alphaMask,
                    width = width,
                    height = height,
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
                    srcPixels = srcPixels,
                    width = width,
                    height = height,
                    intensity = intensity,
                    outPixels = outPixels
                )
            }

            CPUImageCompositor.createOutputBitmap(outPixels, width, height)
        }
    }

    /** Generates a compact sample thumbnail for one effect card in the unified Effect gallery. */
    suspend fun generateThumbnail(
        sourceBitmap: Bitmap,
        type: UnifiedEffectType
    ): Bitmap = process(
        sourceBitmap = sourceBitmap,
        effect = UnifiedEffectData(
            type = type,
            intensity = 65f,
            shadowColorArgb = UnifiedEffectData.DEFAULT_SHADOW_COLOR_ARGB
        ),
        quality = EffectRenderQuality.THUMBNAIL
    )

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
        bufG = FloatArray(0)
        temp = FloatArray(0)
    }

    companion object {
        private const val MAX_SAFE_PIXELS = 921_600 // ~720x1280 cap keeps CPU heap safe and fast
    }
}
