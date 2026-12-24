package com.example.core.export.intelligence

import kotlinx.serialization.Serializable

/**
 * Internal export processing path selected strictly by device hardware characteristics.
 * NEVER alters any user-configured export setting (resolution, FPS, bitrate, codec, etc.).
 */
@Serializable
enum class ExportPipelineType(val label: String) {
    /** Hardware H.264 encoder with Surface input and zero-copy bitmap blit when supported. */
    HARDWARE_SURFACE_AVC("Hardware Surface AVC"),

    /** Native platform H.264 encoder with Surface input (used when hardware encoder is absent). */
    SOFTWARE_SURFACE_AVC("Native Surface AVC"),

    /** Native H.264 encoder using a reusable YUV420 byte-buffer pool (fallback for surface limits). */
    NATIVE_BYTEBUFFER_AVC("Reusable Buffer AVC")
}

@Serializable
enum class PipelineBottleneck {
    SOFTWARE_GPU_RENDERER,
    NO_HARDWARE_AVC_ENCODER,
    NO_HARDWARE_AVC_DECODER,
    NO_HARDWARE_AAC_ENCODER,
    NO_SURFACE_INPUT_SUPPORT,
    SLOW_SURFACE_TRANSFER,
    HIGH_BUFFER_ALLOC_OVERHEAD,
    LOW_MEMORY_DEVICE,
    LOW_CPU_CORE_COUNT,
    HIGH_SCHEDULING_JITTER
}

@Serializable
enum class InitializationStage(val label: String, val defaultProgress: Float) {
    IDLE("Idle", 0f),
    GPU_IDENTIFICATION("Identifying GPU", 0.12f),
    CODEC_IDENTIFICATION("Identifying hardware codecs", 0.28f),
    GPU_PERFORMANCE("Analyzing GPU processing", 0.48f),
    SURFACE_TRANSFER("Measuring surface transfer", 0.66f),
    MEMORY_BUFFERS("Analyzing memory & buffers", 0.80f),
    PIPELINE_SELECTION("Selecting export pipeline", 0.92f),
    SAVING_PROFILE("Saving hardware profile", 0.98f),
    COMPLETE("Optimization ready", 1.0f)
}

@Serializable
data class DeviceFingerprint(
    val sdkInt: Int,
    val buildFingerprint: String,
    val manufacturer: String,
    val model: String,
    val hardware: String,
    val board: String,
    val glRenderer: String = "",
    val glVersion: String = ""
)

@Serializable
data class GpuCharacteristics(
    val vendor: String = "Unknown",
    val renderer: String = "Unknown",
    val glVersion: String = "Unknown",
    val glEsVersionCode: Int = 0,
    val maxTextureSize: Int = 0,
    val isSoftwareRenderer: Boolean = true,
    val eglAvailable: Boolean = false,
    val syntheticGpuDrawMs: Float = 0f,
    val renderingEfficiencyScore: Int = 0
)

@Serializable
data class CodecEngineInventory(
    val preferredAvcEncoderName: String? = null,
    val isAvcEncoderHardware: Boolean = false,
    val supportsAvcSurfaceInput: Boolean = false,
    val preferredAvcDecoderName: String? = null,
    val isAvcDecoderHardware: Boolean = false,
    val preferredAacEncoderName: String? = null,
    val isAacEncoderHardware: Boolean = false,
    val preferredAacDecoderName: String? = null,
    val isAacDecoderHardware: Boolean = false,
    val identifiedAvcEncoderCount: Int = 0,
    val identifiedAvcDecoderCount: Int = 0
)

@Serializable
data class PipelineMetrics(
    val surfaceTransferMs: Float = 0f,
    val bufferAllocFreshMs: Float = 0f,
    val bufferReuseMs: Float = 0f,
    val schedulingJitterMs: Float = 0f,
    val totalRamMb: Long = 0L,
    val availableRamMb: Long = 0L,
    val isLowRamDevice: Boolean = false,
    val cpuCoreCount: Int = 1,
    val overallEfficiencyScore: Int = 0
)

@Serializable
data class DeviceHardwareProfile(
    val profileVersion: Int = CURRENT_PROFILE_VERSION,
    val initializedAtMillis: Long = 0L,
    val fingerprint: DeviceFingerprint,
    val gpu: GpuCharacteristics,
    val codecs: CodecEngineInventory,
    val metrics: PipelineMetrics,
    val bottlenecks: List<PipelineBottleneck> = emptyList(),
    val selectedPipeline: ExportPipelineType = ExportPipelineType.SOFTWARE_SURFACE_AVC,
    val preferBufferReusePool: Boolean = true,
    val preferHardwareAvcEncoder: Boolean = false
) {
    companion object {
        const val CURRENT_PROFILE_VERSION = 1
    }
}

@Serializable
data class InitializationCheckpoint(
    val stage: InitializationStage = InitializationStage.IDLE,
    val progress: Float = 0f,
    val message: String = "",
    val inProgress: Boolean = false,
    val updatedAtMillis: Long = 0L,
    val fingerprint: DeviceFingerprint? = null,
    val gpu: GpuCharacteristics? = null,
    val codecs: CodecEngineInventory? = null,
    val metrics: PipelineMetrics? = null
)

sealed interface InitializationState {
    data object NotStarted : InitializationState
    data object NeedsRefresh : InitializationState
    data class Running(
        val stage: InitializationStage,
        val progress: Float,
        val message: String
    ) : InitializationState
    data class Completed(val profile: DeviceHardwareProfile) : InitializationState
    data class Failed(val message: String) : InitializationState
}

/**
 * Lightweight export-time telemetry snapshot captured without re-running benchmarks
 * or changing any user-selected export setting.
 */
data class ExportTelemetrySnapshot(
    val pipelineUsed: ExportPipelineType,
    val encoderName: String?,
    val avgFrameMs: Float,
    val effectiveFps: Float,
    val slowFrameCount: Int,
    val thermalStatus: Int,
    val lowMemoryWarning: Boolean
)

sealed interface ExportConfigValidationResult {
    data class Valid(
        val encoderName: String?,
        val isHardwareEncoder: Boolean
    ) : ExportConfigValidationResult

    data class Incompatible(val reason: String) : ExportConfigValidationResult
}
