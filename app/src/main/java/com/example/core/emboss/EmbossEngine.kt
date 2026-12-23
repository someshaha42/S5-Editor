package com.example.core.emboss

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Single reusable native Kotlin CPU-based Emboss & Deboss processing engine.
 *
 * Implements all 8 predefined mathematical presets using a unified Height Map pipeline:
 *   H(x,y) = D × P(x,y)
 *   Gx = H(x+1,y) - H(x-1,y)
 *   Gy = H(x,y+1) - H(x,y)
 *   N = normalize(-Gx, -Gy, 1)
 *
 * Strictly CPU-only (Android Bitmap API + Kotlin Coroutines + FloatArray/IntArray buffers).
 * Caches normalized profile P(x,y) and intermediate buffers for responsive interactive Depth dragging.
 */
class EmbossEngine {

    private val mutex = Mutex()
    private val pool = CPUImageProcessor.BufferPool()

    // Cached source + normalized height profile for zero-recompute Depth slider updates
    private var cachedFingerprint: Long = 0L
    private var cachedWidth: Int = 0
    private var cachedHeight: Int = 0
    private var cachedStyle: EmbossStyle? = null
    private var cachedHasAlpha: Boolean = false
    private var cachedSourcePixels: IntArray = IntArray(0)
    private var cachedProfile: FloatArray = FloatArray(0)
    private var cachedOuterRim: FloatArray = FloatArray(0)
    private var cachedKernelResponse: FloatArray = FloatArray(0)
    private var cachedHasKernel: Boolean = false

    /**
     * Renders the selected [style] onto [sourceBitmap] at [depth] (0..100).
     * Runs entirely on [Dispatchers.Default] and honors coroutine cancellation.
     *
     * @param quality [EmbossRenderQuality.PREVIEW] for reduced resolution interactive updates,
     *                [EmbossRenderQuality.FINAL] for full original image resolution.
     * @param reuseOutput optional mutable Bitmap to overwrite in-place to reduce allocations.
     */
    suspend fun process(
        sourceBitmap: Bitmap,
        style: EmbossStyle,
        depth: Float = EmbossEffectData.DEFAULT_DEPTH,
        quality: EmbossRenderQuality = EmbossRenderQuality.PREVIEW,
        reuseOutput: Bitmap? = null
    ): Bitmap = withContext(Dispatchers.Default) {
        currentCoroutineContext().ensureActive()

        val clampedDepth = depth.coerceIn(EmbossEffectData.MIN_DEPTH, EmbossEffectData.MAX_DEPTH)
        val depthNorm = clampedDepth / EmbossEffectData.MAX_DEPTH
        val profile = EmbossProfile.forStyle(style)

        // Ensure software-safe bitmap and optional preview downscaling
        val working = CPUImageProcessor.prepareWorkingBitmap(sourceBitmap, quality.maxDimension)
        val width = working.width.coerceAtLeast(1)
        val height = working.height.coerceAtLeast(1)
        val pixelCount = width * height

        currentCoroutineContext().ensureActive()

        // Guard against extreme memory requests on very large final images (>16 MP -> safe soft cap)
        val safeWorking = if (quality == EmbossRenderQuality.FINAL && pixelCount > MAX_SAFE_PIXELS) {
            val scale = kotlin.math.sqrt(MAX_SAFE_PIXELS.toFloat() / pixelCount.toFloat())
            val sw = (width * scale).toInt().coerceAtLeast(1)
            val sh = (height * scale).toInt().coerceAtLeast(1)
            CPUImageProcessor.ensureSoftwareBitmap(Bitmap.createScaledBitmap(working, sw, sh, true))
        } else {
            working
        }
        val w = safeWorking.width
        val h = safeWorking.height
        val count = w * h

        mutex.withLock {
            currentCoroutineContext().ensureActive()
            pool.ensureCapacity(count)

            CPUImageProcessor.readPixels(safeWorking, pool.srcPixels)
            val fingerprint = CPUImageProcessor.computeFastFingerprint(pool.srcPixels, w, h)

            // Depth == 0 short-circuit: exact unaltered image copy
            if (depthNorm <= 0.0005f) {
                return@withContext CPUImageProcessor.createOutputBitmap(
                    pixels = pool.srcPixels,
                    width = w,
                    height = h,
                    recycleTarget = reuseOutput
                )
            }

            currentCoroutineContext().ensureActive()

            val canReuseProfile = cachedFingerprint == fingerprint &&
                cachedWidth == w &&
                cachedHeight == h &&
                cachedStyle == style &&
                cachedProfile.size == count &&
                cachedSourcePixels.size == count

            if (!canReuseProfile) {
                val hasAlpha = CPUImageProcessor.detectAlphaMask(pool.srcPixels, w, h)
                currentCoroutineContext().ensureActive()

                val rimTarget = if (profile.mode == HeightProfileMode.OUTWARD_RAISED_BEVEL) pool.outerRim else null
                HeightMapGenerator.generateProfile(
                    srcPixels = pool.srcPixels,
                    width = w,
                    height = h,
                    profile = profile,
                    hasAlphaMask = hasAlpha,
                    lumBuffer = pool.lum,
                    alphaBuffer = pool.alpha,
                    tempBufferA = pool.tempA,
                    tempBufferB = pool.tempB,
                    outProfile = pool.profile,
                    outOuterRimMask = rimTarget
                )

                currentCoroutineContext().ensureActive()

                // Precompute 3x3 directional convolution response when required
                val needsKernel = profile.mode == HeightProfileMode.KERNEL_CONVOLUTION
                if (needsKernel) {
                    GradientCalculator.convolve3x3(
                        profile = pool.profile,
                        width = w,
                        height = h,
                        kernel = profile.kernel,
                        outResponse = pool.tempB
                    )
                }

                // Store cache arrays sized strictly for this image so future Depth drags skip profile math
                if (cachedSourcePixels.size != count) cachedSourcePixels = IntArray(count)
                System.arraycopy(pool.srcPixels, 0, cachedSourcePixels, 0, count)

                if (cachedProfile.size != count) cachedProfile = FloatArray(count)
                System.arraycopy(pool.profile, 0, cachedProfile, 0, count)

                if (needsKernel) {
                    if (cachedKernelResponse.size != count) cachedKernelResponse = FloatArray(count)
                    System.arraycopy(pool.tempB, 0, cachedKernelResponse, 0, count)
                    cachedHasKernel = true
                } else {
                    cachedHasKernel = false
                }

                if (rimTarget != null) {
                    if (cachedOuterRim.size != count) cachedOuterRim = FloatArray(count)
                    System.arraycopy(rimTarget, 0, cachedOuterRim, 0, count)
                }

                cachedFingerprint = fingerprint
                cachedWidth = w
                cachedHeight = h
                cachedStyle = style
                cachedHasAlpha = hasAlpha
            }

            currentCoroutineContext().ensureActive()

            if (profile.mode == HeightProfileMode.KERNEL_CONVOLUTION && cachedHasKernel) {
                EmbossLighting.applyClassicKernelLighting(
                    srcPixels = cachedSourcePixels,
                    kernelResponse = cachedKernelResponse,
                    profile = profile,
                    depthNorm = depthNorm,
                    outPixels = pool.outPixels
                )
            } else {
                // Common height pipeline: H(x,y) = D * P(x,y)
                HeightMapGenerator.scaleHeightMap(
                    profileBuffer = cachedProfile,
                    depthNorm = depthNorm,
                    depthScale = profile.depthScale,
                    outHeight = pool.heightMap
                )

                currentCoroutineContext().ensureActive()

                // Surface gradients & normals: N = normalize(-Gx, -Gy, 1)
                GradientCalculator.computeNormals(
                    heightMap = pool.heightMap,
                    width = w,
                    height = h,
                    invertNormals = profile.invertNormals,
                    outNx = pool.nx,
                    outNy = pool.ny,
                    outNz = pool.nz
                )

                currentCoroutineContext().ensureActive()

                // Fixed directional lighting & shading
                EmbossLighting.applyLighting(
                    srcPixels = cachedSourcePixels,
                    nx = pool.nx,
                    ny = pool.ny,
                    nz = pool.nz,
                    profile = profile,
                    depthNorm = depthNorm,
                    hasAlphaMask = cachedHasAlpha,
                    outerRimMask = if (profile.mode == HeightProfileMode.OUTWARD_RAISED_BEVEL) cachedOuterRim else null,
                    outPixels = pool.outPixels
                )
            }

            currentCoroutineContext().ensureActive()

            CPUImageProcessor.createOutputBitmap(
                pixels = pool.outPixels,
                width = w,
                height = h,
                recycleTarget = reuseOutput
            )
        }
    }

    /**
     * Generates a compact sample preview thumbnail for the Effect selection grid.
     */
    suspend fun generateThumbnail(
        sourceBitmap: Bitmap,
        style: EmbossStyle,
        thumbMaxDim: Int = 180,
        previewDepth: Float = 68f
    ): Bitmap = withContext(Dispatchers.Default) {
        currentCoroutineContext().ensureActive()
        val thumbSource = CPUImageProcessor.prepareWorkingBitmap(sourceBitmap, thumbMaxDim)
        val tempPool = CPUImageProcessor.BufferPool()
        val w = thumbSource.width.coerceAtLeast(1)
        val h = thumbSource.height.coerceAtLeast(1)
        val count = w * h
        tempPool.ensureCapacity(count)

        CPUImageProcessor.readPixels(thumbSource, tempPool.srcPixels)
        val profile = EmbossProfile.forStyle(style)
        val hasAlpha = CPUImageProcessor.detectAlphaMask(tempPool.srcPixels, w, h)
        val depthNorm = (previewDepth / EmbossEffectData.MAX_DEPTH).coerceIn(0f, 1f)
        val rimTarget = if (profile.mode == HeightProfileMode.OUTWARD_RAISED_BEVEL) tempPool.outerRim else null

        HeightMapGenerator.generateProfile(
            srcPixels = tempPool.srcPixels,
            width = w,
            height = h,
            profile = profile,
            hasAlphaMask = hasAlpha,
            lumBuffer = tempPool.lum,
            alphaBuffer = tempPool.alpha,
            tempBufferA = tempPool.tempA,
            tempBufferB = tempPool.tempB,
            outProfile = tempPool.profile,
            outOuterRimMask = rimTarget
        )

        currentCoroutineContext().ensureActive()

        if (profile.mode == HeightProfileMode.KERNEL_CONVOLUTION) {
            GradientCalculator.convolve3x3(
                profile = tempPool.profile,
                width = w,
                height = h,
                kernel = profile.kernel,
                outResponse = tempPool.tempB
            )
            EmbossLighting.applyClassicKernelLighting(
                srcPixels = tempPool.srcPixels,
                kernelResponse = tempPool.tempB,
                profile = profile,
                depthNorm = depthNorm,
                outPixels = tempPool.outPixels
            )
        } else {
            HeightMapGenerator.scaleHeightMap(
                profileBuffer = tempPool.profile,
                depthNorm = depthNorm,
                depthScale = profile.depthScale,
                outHeight = tempPool.heightMap
            )
            GradientCalculator.computeNormals(
                heightMap = tempPool.heightMap,
                width = w,
                height = h,
                invertNormals = profile.invertNormals,
                outNx = tempPool.nx,
                outNy = tempPool.ny,
                outNz = tempPool.nz
            )
            EmbossLighting.applyLighting(
                srcPixels = tempPool.srcPixels,
                nx = tempPool.nx,
                ny = tempPool.ny,
                nz = tempPool.nz,
                profile = profile,
                depthNorm = depthNorm,
                hasAlphaMask = hasAlpha,
                outerRimMask = rimTarget,
                outPixels = tempPool.outPixels
            )
        }

        CPUImageProcessor.createOutputBitmap(tempPool.outPixels, w, h)
    }

    /**
     * Releases cached buffers and arrays when no longer needed.
     */
    fun releaseCaches() {
        cachedFingerprint = 0L
        cachedStyle = null
        cachedSourcePixels = IntArray(0)
        cachedProfile = FloatArray(0)
        cachedOuterRim = FloatArray(0)
        cachedKernelResponse = FloatArray(0)
        cachedHasKernel = false
        pool.clear()
    }

    companion object {
        // 4 MP cap protects mobile heaps on ultra-high-resolution camera images while preserving crisp output
        private const val MAX_SAFE_PIXELS = 4_000_000
    }
}
