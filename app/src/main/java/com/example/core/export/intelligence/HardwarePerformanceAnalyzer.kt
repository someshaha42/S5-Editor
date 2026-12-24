package com.example.core.export.intelligence

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pure hardware processing performance analyzer used exclusively by the Export Engine.
 *
 * STRICT CONSTRAINTS:
 * - Never tests multiple resolutions, FPS values, codecs, or bitrates.
 * - Never touches user media or user export settings.
 * - Identifies available hardware engines and runs brief controlled synthetic workloads only.
 */
object HardwarePerformanceAnalyzer {

    private const val VIDEO_AVC_MIME = MediaFormat.MIMETYPE_VIDEO_AVC
    private const val AUDIO_AAC_MIME = MediaFormat.MIMETYPE_AUDIO_AAC
    private const val SYNTHETIC_SURFACE_DIM = 256
    private const val SYNTHETIC_PASSES = 6

    fun identifyGpuAndMeasurePerformance(context: Context): GpuCharacteristics {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val glEsVersionCode = am?.deviceConfigurationInfo?.reqGlEsVersion ?: 0

        var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
        var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        var surface: EGLSurface = EGL14.EGL_NO_SURFACE
        return try {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == EGL14.EGL_NO_DISPLAY) {
                return fallbackGpu(glEsVersionCode)
            }
            val version = IntArray(2)
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) {
                return fallbackGpu(glEsVersionCode)
            }
            val configAttribs = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            if (!EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1, numConfigs, 0) ||
                numConfigs[0] <= 0 || configs[0] == null
            ) {
                return fallbackGpu(glEsVersionCode)
            }
            val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            eglContext = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            if (eglContext == EGL14.EGL_NO_CONTEXT) {
                return fallbackGpu(glEsVersionCode)
            }
            val surfaceAttribs = intArrayOf(
                EGL14.EGL_WIDTH, SYNTHETIC_SURFACE_DIM,
                EGL14.EGL_HEIGHT, SYNTHETIC_SURFACE_DIM,
                EGL14.EGL_NONE
            )
            surface = EGL14.eglCreatePbufferSurface(display, configs[0], surfaceAttribs, 0)
            if (surface == EGL14.EGL_NO_SURFACE ||
                !EGL14.eglMakeCurrent(display, surface, surface, eglContext)
            ) {
                return fallbackGpu(glEsVersionCode)
            }

            val vendor = GLES20.glGetString(GLES20.GL_VENDOR).orEmpty().ifBlank { "Unknown" }
            val renderer = GLES20.glGetString(GLES20.GL_RENDERER).orEmpty().ifBlank { "Unknown" }
            val glVersion = GLES20.glGetString(GLES20.GL_VERSION).orEmpty().ifBlank { "Unknown" }
            val maxTexArr = IntArray(1)
            GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, maxTexArr, 0)
            val maxTex = maxTexArr[0].coerceAtLeast(0)
            val isSoftware = isSoftwareGlRenderer(renderer)

            // Lightweight controlled synthetic offscreen GPU clear + scissor + glFinish timing
            val startNs = SystemClock.elapsedRealtimeNanos()
            val pixelBuf = ByteBuffer.allocateDirect(4 * 16 * 16).order(ByteOrder.nativeOrder())
            GLES20.glViewport(0, 0, SYNTHETIC_SURFACE_DIM, SYNTHETIC_SURFACE_DIM)
            for (i in 0 until SYNTHETIC_PASSES) {
                val c = (i + 1).toFloat() / SYNTHETIC_PASSES.toFloat()
                GLES20.glClearColor(c, 0.25f, 1f - c, 1f)
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
                GLES20.glFinish()
            }
            // Small readback to estimate GPU-to-CPU sync overhead
            pixelBuf.rewind()
            GLES20.glReadPixels(0, 0, 16, 16, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixelBuf)
            val totalMs = (SystemClock.elapsedRealtimeNanos() - startNs) / 1_000_000f
            val avgDrawMs = (totalMs / SYNTHETIC_PASSES.toFloat()).coerceAtLeast(0.05f)

            val efficiencyScore = computeGpuScore(isSoftware, maxTex, avgDrawMs)
            GpuCharacteristics(
                vendor = vendor,
                renderer = renderer,
                glVersion = glVersion,
                glEsVersionCode = glEsVersionCode,
                maxTextureSize = maxTex,
                isSoftwareRenderer = isSoftware,
                eglAvailable = true,
                syntheticGpuDrawMs = avgDrawMs,
                renderingEfficiencyScore = efficiencyScore
            )
        } catch (_: Exception) {
            fallbackGpu(glEsVersionCode)
        } finally {
            runCatching {
                if (display != EGL14.EGL_NO_DISPLAY) {
                    EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                    if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
                    if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, eglContext)
                    EGL14.eglTerminate(display)
                }
            }
        }
    }

    private fun fallbackGpu(glEsVersionCode: Int): GpuCharacteristics = GpuCharacteristics(
        vendor = "Unknown",
        renderer = "Unavailable",
        glVersion = "Unavailable",
        glEsVersionCode = glEsVersionCode,
        maxTextureSize = 0,
        isSoftwareRenderer = true,
        eglAvailable = false,
        syntheticGpuDrawMs = 0f,
        renderingEfficiencyScore = 20
    )

    fun isSoftwareGlRenderer(renderer: String): Boolean {
        val lower = renderer.lowercase()
        return lower.contains("swiftshader") ||
            lower.contains("llvmpipe") ||
            lower.contains("softpipe") ||
            lower.contains("emulator") ||
            lower.contains("software") ||
            lower.contains("android emulator opengl es translator") ||
            lower.isBlank() ||
            lower == "unavailable"
    }

    private fun computeGpuScore(isSoftware: Boolean, maxTex: Int, avgDrawMs: Float): Int {
        var score = if (isSoftware) 35 else 75
        if (maxTex >= 8192) score += 15 else if (maxTex >= 4096) score += 10
        when {
            avgDrawMs < 2.0f -> score += 10
            avgDrawMs < 6.0f -> score += 5
            avgDrawMs > 20.0f -> score -= 15
        }
        return score.coerceIn(10, 100)
    }

    /**
     * Identifies available hardware/software encoder and decoder components required by the
     * existing Export Engine (`video/avc` and `audio/mp4a-latm`).
     * Does NOT benchmark alternative codecs, resolutions, FPS, or bitrates.
     */
    fun identifyExportCodecs(): CodecEngineInventory {
        val codecInfos = runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        }.getOrDefault(emptyArray())

        var hwAvcEnc: MediaCodecInfo? = null
        var swAvcEnc: MediaCodecInfo? = null
        var avcEncSupportsSurface = false
        var avcEncCount = 0

        var hwAvcDec: MediaCodecInfo? = null
        var swAvcDec: MediaCodecInfo? = null
        var avcDecCount = 0

        var hwAacEnc: MediaCodecInfo? = null
        var swAacEnc: MediaCodecInfo? = null

        var hwAacDec: MediaCodecInfo? = null
        var swAacDec: MediaCodecInfo? = null

        for (info in codecInfos) {
            val isHw = isHardwareCodec(info)
            val types = info.supportedTypes

            if (types.any { it.equals(VIDEO_AVC_MIME, ignoreCase = true) }) {
                if (info.isEncoder) {
                    avcEncCount++
                    val caps = runCatching { info.getCapabilitiesForType(VIDEO_AVC_MIME) }.getOrNull()
                    val hasSurface = caps?.colorFormats?.contains(
                        MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface
                    ) == true
                    if (isHw && hwAvcEnc == null) {
                        hwAvcEnc = info
                        if (hasSurface) avcEncSupportsSurface = true
                    } else if (!isHw && swAvcEnc == null) {
                        swAvcEnc = info
                        if (hasSurface) avcEncSupportsSurface = true
                    } else if (hasSurface) {
                        avcEncSupportsSurface = true
                    }
                } else {
                    avcDecCount++
                    if (isHw && hwAvcDec == null) hwAvcDec = info
                    else if (!isHw && swAvcDec == null) swAvcDec = info
                }
            }

            if (types.any { it.equals(AUDIO_AAC_MIME, ignoreCase = true) }) {
                if (info.isEncoder) {
                    if (isHw && hwAacEnc == null) hwAacEnc = info
                    else if (!isHw && swAacEnc == null) swAacEnc = info
                } else {
                    if (isHw && hwAacDec == null) hwAacDec = info
                    else if (!isHw && swAacDec == null) swAacDec = info
                }
            }
        }

        val chosenAvcEnc = hwAvcEnc ?: swAvcEnc
        val chosenAvcDec = hwAvcDec ?: swAvcDec
        val chosenAacEnc = hwAacEnc ?: swAacEnc
        val chosenAacDec = hwAacDec ?: swAacDec

        return CodecEngineInventory(
            preferredAvcEncoderName = chosenAvcEnc?.name,
            isAvcEncoderHardware = hwAvcEnc != null,
            supportsAvcSurfaceInput = avcEncSupportsSurface,
            preferredAvcDecoderName = chosenAvcDec?.name,
            isAvcDecoderHardware = hwAvcDec != null,
            preferredAacEncoderName = chosenAacEnc?.name,
            isAacEncoderHardware = hwAacEnc != null,
            preferredAacDecoderName = chosenAacDec?.name,
            isAacDecoderHardware = hwAacDec != null,
            identifiedAvcEncoderCount = avcEncCount,
            identifiedAvcDecoderCount = avcDecCount
        )
    }

    fun isHardwareCodec(info: MediaCodecInfo): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return info.isHardwareAccelerated && !info.isSoftwareOnly
        }
        val name = info.name.lowercase()
        val isSoftware = name.startsWith("omx.google.") ||
            name.startsWith("c2.android.") ||
            name.contains(".sw.") ||
            name.contains("software")
        return !isSoftware
    }

    /**
     * Measures lightweight synthetic surface-blit & frame transfer overhead (no user media).
     */
    fun measureSurfaceTransferMs(): Float {
        var src: Bitmap? = null
        var dst: Bitmap? = null
        return try {
            src = Bitmap.createBitmap(SYNTHETIC_SURFACE_DIM, SYNTHETIC_SURFACE_DIM, Bitmap.Config.ARGB_8888)
            dst = Bitmap.createBitmap(SYNTHETIC_SURFACE_DIM, SYNTHETIC_SURFACE_DIM, Bitmap.Config.ARGB_8888)
            val srcCanvas = Canvas(src)
            val dstCanvas = Canvas(dst)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            paint.color = Color.rgb(64, 148, 255)
            srcCanvas.drawRect(0f, 0f, SYNTHETIC_SURFACE_DIM.toFloat(), SYNTHETIC_SURFACE_DIM.toFloat(), paint)

            val startNs = SystemClock.elapsedRealtimeNanos()
            repeat(SYNTHETIC_PASSES) {
                dstCanvas.drawBitmap(src, 0f, 0f, null)
            }
            val elapsedMs = (SystemClock.elapsedRealtimeNanos() - startNs) / 1_000_000f
            (elapsedMs / SYNTHETIC_PASSES.toFloat()).coerceAtLeast(0.02f)
        } catch (_: Exception) {
            0f
        } finally {
            src?.takeIf { !it.isRecycled }?.recycle()
            dst?.takeIf { !it.isRecycled }?.recycle()
        }
    }

    /**
     * Measures memory availability, fresh buffer allocation cost vs buffer reuse cost,
     * and basic frame scheduling jitter.
     */
    fun measureMemoryAndBufferMetrics(
        context: Context,
        surfaceTransferMs: Float
    ): PipelineMetrics {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val totalRamMb = memInfo.totalMem / (1024L * 1024L)
        val availRamMb = memInfo.availMem / (1024L * 1024L)
        val isLowRam = am?.isLowRamDevice == true
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)

        val bufSize = SYNTHETIC_SURFACE_DIM * SYNTHETIC_SURFACE_DIM * 4
        val freshStart = SystemClock.elapsedRealtimeNanos()
        var sink = 0
        repeat(4) {
            val fresh = ByteArray(bufSize)
            fresh[0] = it.toByte()
            sink += fresh[0].toInt()
        }
        val freshMs = ((SystemClock.elapsedRealtimeNanos() - freshStart) / 1_000_000f / 4f).coerceAtLeast(0.01f)

        val reusable = ByteArray(bufSize)
        val reuseStart = SystemClock.elapsedRealtimeNanos()
        repeat(4) {
            reusable[0] = (it + sink).toByte()
            sink += reusable[0].toInt()
        }
        val reuseMs = ((SystemClock.elapsedRealtimeNanos() - reuseStart) / 1_000_000f / 4f).coerceAtLeast(0.005f)

        // Lightweight thread scheduling jitter check (4 x 4ms sleeps)
        val targetSleepMs = 4L
        var maxDeltaMs = 0f
        repeat(4) {
            val t0 = SystemClock.elapsedRealtimeNanos()
            runCatching { Thread.sleep(targetSleepMs) }
            val actualMs = (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000f
            val delta = abs(actualMs - targetSleepMs.toFloat())
            if (delta > maxDeltaMs) maxDeltaMs = delta
        }

        val score = computeOverallPipelineScore(isLowRam, cores, surfaceTransferMs, freshMs, maxDeltaMs)
        return PipelineMetrics(
            surfaceTransferMs = surfaceTransferMs,
            bufferAllocFreshMs = freshMs,
            bufferReuseMs = reuseMs,
            schedulingJitterMs = maxDeltaMs,
            totalRamMb = totalRamMb,
            availableRamMb = availRamMb,
            isLowRamDevice = isLowRam,
            cpuCoreCount = cores,
            overallEfficiencyScore = score
        )
    }

    private fun computeOverallPipelineScore(
        isLowRam: Boolean,
        cores: Int,
        surfaceMs: Float,
        freshAllocMs: Float,
        jitterMs: Float
    ): Int {
        var score = 70
        if (isLowRam) score -= 20
        score += when {
            cores >= 8 -> 15
            cores >= 4 -> 8
            else -> -10
        }
        if (surfaceMs in 0.01f..3.0f) score += 10 else if (surfaceMs > 12f) score -= 12
        if (freshAllocMs > 6f) score -= 8
        if (jitterMs > 12f) score -= 8
        return score.coerceIn(10, 100)
    }

    fun analyzeBottlenecks(
        gpu: GpuCharacteristics,
        codecs: CodecEngineInventory,
        metrics: PipelineMetrics
    ): List<PipelineBottleneck> {
        val list = mutableListOf<PipelineBottleneck>()
        if (gpu.isSoftwareRenderer) list.add(PipelineBottleneck.SOFTWARE_GPU_RENDERER)
        if (!codecs.isAvcEncoderHardware) list.add(PipelineBottleneck.NO_HARDWARE_AVC_ENCODER)
        if (!codecs.isAvcDecoderHardware) list.add(PipelineBottleneck.NO_HARDWARE_AVC_DECODER)
        if (!codecs.isAacEncoderHardware) list.add(PipelineBottleneck.NO_HARDWARE_AAC_ENCODER)
        if (!codecs.supportsAvcSurfaceInput) list.add(PipelineBottleneck.NO_SURFACE_INPUT_SUPPORT)
        if (metrics.surfaceTransferMs > 10f) list.add(PipelineBottleneck.SLOW_SURFACE_TRANSFER)
        if (metrics.bufferAllocFreshMs > max(0.25f, metrics.bufferReuseMs * 4f)) {
            list.add(PipelineBottleneck.HIGH_BUFFER_ALLOC_OVERHEAD)
        }
        if (metrics.isLowRamDevice || (metrics.totalRamMb in 1L..3072L)) {
            list.add(PipelineBottleneck.LOW_MEMORY_DEVICE)
        }
        if (metrics.cpuCoreCount <= 2) list.add(PipelineBottleneck.LOW_CPU_CORE_COUNT)
        if (metrics.schedulingJitterMs > 12f) list.add(PipelineBottleneck.HIGH_SCHEDULING_JITTER)
        return list
    }

    /**
     * Deterministic Adaptive Export Pipeline Selector.
     * Selects the most efficient internal processing path strictly from hardware capability
     * and measured transfer performance — NEVER modifies any user export setting.
     */
    fun selectOptimalPipeline(
        gpu: GpuCharacteristics,
        codecs: CodecEngineInventory,
        metrics: PipelineMetrics
    ): ExportPipelineType {
        if (codecs.isAvcEncoderHardware && codecs.supportsAvcSurfaceInput) {
            return ExportPipelineType.HARDWARE_SURFACE_AVC
        }
        if (codecs.supportsAvcSurfaceInput && (metrics.surfaceTransferMs <= 16f || !gpu.eglAvailable)) {
            return ExportPipelineType.SOFTWARE_SURFACE_AVC
        }
        return ExportPipelineType.NATIVE_BYTEBUFFER_AVC
    }

    fun readThermalStatus(context: Context): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            return runCatching { pm?.currentThermalStatus ?: 0 }.getOrDefault(0)
        }
        return 0
    }

    fun isLowMemory(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return info.lowMemory
    }

    /**
     * Quick configuration-time compatibility check for the EXACT user-requested video settings.
     * Does NOT test alternative resolutions, FPS, codecs, or bitrates.
     */
    fun validateExactVideoConfiguration(
        width: Int,
        height: Int,
        fps: Int,
        bitrateBps: Int,
        preferredEncoderName: String?
    ): ExportConfigValidationResult {
        return try {
            val infos = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            val encoders = infos.filter { info ->
                info.isEncoder && info.supportedTypes.any { it.equals(VIDEO_AVC_MIME, ignoreCase = true) }
            }
            if (encoders.isEmpty()) {
                return ExportConfigValidationResult.Incompatible(
                    "No H.264/AVC video encoder is available on this device."
                )
            }
            val ordered = if (!preferredEncoderName.isNullOrBlank()) {
                encoders.sortedByDescending { it.name == preferredEncoderName }
            } else {
                encoders.sortedByDescending { isHardwareCodec(it) }
            }
            for (info in ordered) {
                val caps = runCatching { info.getCapabilitiesForType(VIDEO_AVC_MIME) }.getOrNull() ?: continue
                val videoCaps = caps.videoCapabilities ?: continue
                val sizeSupported = videoCaps.isSizeSupported(width, height)
                if (!sizeSupported) continue
                val fpsOk = runCatching {
                    videoCaps.areSizeAndRateSupported(width, height, fps.toDouble())
                }.getOrDefault(true)
                val bitrateOk = videoCaps.bitrateRange.contains(bitrateBps)
                if (fpsOk && bitrateOk) {
                    return ExportConfigValidationResult.Valid(
                        encoderName = info.name,
                        isHardwareEncoder = isHardwareCodec(info)
                    )
                }
            }
            val firstVideoCaps = ordered.firstNotNullOfOrNull {
                runCatching { it.getCapabilitiesForType(VIDEO_AVC_MIME)?.videoCapabilities }.getOrNull()
            }
            val reason = when {
                firstVideoCaps != null && !firstVideoCaps.isSizeSupported(width, height) ->
                    "Resolution ${width}×${height} is not supported by this device's H.264 encoder. Your settings were kept unchanged."
                firstVideoCaps != null && !firstVideoCaps.bitrateRange.contains(bitrateBps) ->
                    "Video bitrate ${(bitrateBps / 1_000_000f).let { "%.1f".format(it) }} Mbps is outside the encoder's supported range. Your settings were kept unchanged."
                else ->
                    "Configuration ${width}×${height} @ ${fps} FPS is not supported by this device's H.264 encoder. Your settings were kept unchanged."
            }
            ExportConfigValidationResult.Incompatible(reason)
        } catch (_: Exception) {
            ExportConfigValidationResult.Valid(encoderName = preferredEncoderName, isHardwareEncoder = false)
        }
    }

    /**
     * Quick configuration-time compatibility check for the EXACT user-requested audio settings.
     */
    fun validateExactAudioConfiguration(
        sampleRateHz: Int,
        channels: Int,
        bitrateBps: Int
    ): ExportConfigValidationResult {
        return try {
            val infos = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            val encoders = infos.filter { info ->
                info.isEncoder && info.supportedTypes.any { it.equals(AUDIO_AAC_MIME, ignoreCase = true) }
            }
            if (encoders.isEmpty()) {
                return ExportConfigValidationResult.Incompatible(
                    "No AAC-LC audio encoder is available on this device."
                )
            }
            for (info in encoders) {
                val caps = runCatching { info.getCapabilitiesForType(AUDIO_AAC_MIME) }.getOrNull() ?: continue
                val audioCaps = caps.audioCapabilities ?: continue
                val rateOk = audioCaps.supportedSampleRates?.contains(sampleRateHz) ?: true
                val chOk = channels in 1..audioCaps.maxInputChannelCount
                val brOk = audioCaps.bitrateRange.contains(bitrateBps)
                if (rateOk && chOk && brOk) {
                    return ExportConfigValidationResult.Valid(
                        encoderName = info.name,
                        isHardwareEncoder = isHardwareCodec(info)
                    )
                }
            }
            ExportConfigValidationResult.Incompatible(
                "AAC-LC configuration ($sampleRateHz Hz, $channels ch, ${bitrateBps / 1000} kbps) is not supported by this device's encoder. Your settings were kept unchanged."
            )
        } catch (_: Exception) {
            ExportConfigValidationResult.Valid(encoderName = null, isHardwareEncoder = false)
        }
    }
}
