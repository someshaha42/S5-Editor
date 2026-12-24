package com.example.core.export

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build

/**
 * The four completely independent codec pipelines in the hybrid export engine.
 */
enum class PipelineRole {
    VIDEO_DECODER,
    VIDEO_ENCODER,
    AUDIO_DECODER,
    AUDIO_ENCODER;

    val isEncoder: Boolean
        get() = this == VIDEO_ENCODER || this == AUDIO_ENCODER

    val isVideo: Boolean
        get() = this == VIDEO_DECODER || this == VIDEO_ENCODER
}

enum class CodecTier {
    HARDWARE,
    SOFTWARE
}

data class CodecCandidate(
    val name: String,
    val tier: CodecTier,
    val supportsSurfaceInput: Boolean = false
)

data class PipelineStatus(
    val role: PipelineRole,
    val activeCodecName: String?,
    val activeTier: CodecTier?,
    val triedCount: Int,
    val failureCount: Int,
    val hardwareExhausted: Boolean,
    val softwareFallbackTriggered: Boolean,
    val lastCommittedPtsUs: Long,
    val lastFailureReason: String?
)

/**
 * Pure Kotlin codec classifier and priority sorter (unit-testable on JVM without Android framework).
 */
object HybridCodecClassifier {

    private val softwareTokens = listOf(
        "omx.google.",
        "c2.android.",
        ".google.",
        ".sw.",
        "ffmpeg",
        "soft."
    )

    private val preferredVendorTokens = listOf(
        "qti",
        "qcom",
        "mtk",
        "exynos",
        "unisoc",
        "sec",
        "hisilicon",
        "kirin"
    )

    fun classifyTier(
        codecName: String,
        hasApi29Flags: Boolean = false,
        isHardwareAccelerated: Boolean = false,
        isSoftwareOnly: Boolean = false
    ): CodecTier {
        val lower = codecName.lowercase()
        val matchesSoftwareName = softwareTokens.any { lower.contains(it) }
        if (matchesSoftwareName) return CodecTier.SOFTWARE
        if (hasApi29Flags) {
            return if (isHardwareAccelerated && !isSoftwareOnly) CodecTier.HARDWARE else CodecTier.SOFTWARE
        }
        return CodecTier.HARDWARE
    }

    fun vendorPriority(codecName: String): Int {
        val lower = codecName.lowercase()
        val idx = preferredVendorTokens.indexOfFirst { lower.contains(it) }
        return if (idx >= 0) idx else preferredVendorTokens.size
    }

    /**
     * Sorts candidates strictly Hardware-first (preferred vendor DSP first), then Software.
     */
    fun sortHardwareFirst(candidates: List<CodecCandidate>): List<CodecCandidate> {
        return candidates.sortedWith(
            compareBy<CodecCandidate>(
                { if (it.tier == CodecTier.HARDWARE) 0 else 1 },
                { vendorPriority(it.name) },
                { it.name.lowercase() }
            )
        )
    }
}

/**
 * Thread-safe, per-pipeline state machine managing hardware-first selection,
 * automatic software fallback (at init or runtime), monotonic timestamp tracking,
 * duplicate suppression, and strict anti-loop guarantees.
 */
class PipelineCodecState(val role: PipelineRole) {
    private val triedCodecNames = LinkedHashSet<String>()
    private var activeCandidate: CodecCandidate? = null
    private var failureCount = 0
    private var hardwareExhausted = false
    private var softwareFallbackTriggered = false
    private var lastCommittedPtsUs = Long.MIN_VALUE
    private var lastCommittedFrameIndex = -1L
    private var lastFailureReason: String? = null

    @Synchronized
    fun selectNextCandidate(
        allCandidates: List<CodecCandidate>,
        forceSoftware: Boolean = false,
        requireSurfaceInput: Boolean? = null
    ): CodecCandidate? {
        val ordered = HybridCodecClassifier.sortHardwareFirst(allCandidates)
        val filtered = ordered.filter { candidate ->
            if (triedCodecNames.contains(candidate.name)) return@filter false
            if ((forceSoftware || hardwareExhausted) && candidate.tier != CodecTier.SOFTWARE) return@filter false
            if (requireSurfaceInput == true && !candidate.supportsSurfaceInput) return@filter false
            true
        }
        val next = filtered.firstOrNull() ?: run {
            if (!hardwareExhausted) {
                hardwareExhausted = true
            }
            return null
        }
        triedCodecNames.add(next.name)
        activeCandidate = next
        if (next.tier == CodecTier.SOFTWARE && hardwareExhausted) {
            softwareFallbackTriggered = true
        }
        return next
    }

    @Synchronized
    fun hasUntriedSoftwareCandidate(allCandidates: List<CodecCandidate>): Boolean {
        return allCandidates.any {
            it.tier == CodecTier.SOFTWARE && !triedCodecNames.contains(it.name)
        }
    }

    @Synchronized
    fun markCandidateFailed(codecName: String, reason: String, isRuntimeFailure: Boolean) {
        triedCodecNames.add(codecName)
        failureCount++
        lastFailureReason = reason
        val wasHardware = activeCandidate?.name == codecName && activeCandidate?.tier == CodecTier.HARDWARE
        if (wasHardware) {
            // Once a hardware codec fails at runtime or config, advance to software cleanly.
            if (isRuntimeFailure) {
                hardwareExhausted = true
                softwareFallbackTriggered = true
            }
        }
        if (activeCandidate?.name == codecName) {
            activeCandidate = null
        }
    }

    @Synchronized
    fun markHardwareExhausted(reason: String) {
        hardwareExhausted = true
        softwareFallbackTriggered = true
        lastFailureReason = reason
    }

    @Synchronized
    fun commitPts(ptsUs: Long, frameIndex: Long = -1L): Boolean {
        if (ptsUs < 0L) return false
        if (lastCommittedPtsUs != Long.MIN_VALUE && ptsUs <= lastCommittedPtsUs) {
            return false
        }
        lastCommittedPtsUs = ptsUs
        if (frameIndex > lastCommittedFrameIndex) {
            lastCommittedFrameIndex = frameIndex
        }
        return true
    }

    @Synchronized
    fun isDuplicateOrOlderPts(ptsUs: Long): Boolean {
        return lastCommittedPtsUs != Long.MIN_VALUE && ptsUs <= lastCommittedPtsUs
    }

    @Synchronized
    fun lastCommittedPtsOrZero(): Long = lastCommittedPtsUs.coerceAtLeast(0L)

    @Synchronized
    fun lastCommittedPtsUsRaw(): Long = lastCommittedPtsUs

    @Synchronized
    fun lastCommittedFrame(): Long = lastCommittedFrameIndex

    @Synchronized
    fun resetPtsForFreshRestart() {
        lastCommittedPtsUs = Long.MIN_VALUE
        lastCommittedFrameIndex = -1L
    }

    @Synchronized
    fun snapshot(): PipelineStatus = PipelineStatus(
        role = role,
        activeCodecName = activeCandidate?.name,
        activeTier = activeCandidate?.tier,
        triedCount = triedCodecNames.size,
        failureCount = failureCount,
        hardwareExhausted = hardwareExhausted,
        softwareFallbackTriggered = softwareFallbackTriggered,
        lastCommittedPtsUs = lastCommittedPtsUs,
        lastFailureReason = lastFailureReason
    )
}

/**
 * Immutable compressed packet passed from async MediaCodec callback threads
 * through bounded queues to dedicated muxer writer threads.
 */
internal class EncodedPacket(
    val data: ByteArray,
    val size: Int,
    val ptsUs: Long,
    val flags: Int,
    val isEos: Boolean = false
)

/**
 * Thrown when a surface-based video encoder cannot be used for the selected codec
 * (for example, a Software Video Encoder that does not advertise COLOR_FormatSurface)
 * so the caller transitions cleanly to the ByteBuffer YUV420 input path.
 */
internal class SurfaceInputUnsupportedException(message: String) : IllegalStateException(message)

/**
 * Thrown when an active codec encounters an unrecoverable runtime failure and
 * the pipeline should automatically fall back to the next candidate.
 */
internal class CodecRuntimeFallbackException(
    val role: PipelineRole,
    val failedCodecName: String,
    message: String,
    cause: Throwable? = null
) : RuntimeException(message, cause)

internal data class SelectedMediaCodec(
    val codec: MediaCodec,
    val candidate: CodecCandidate,
    val colorFormat: Int = -1,
    val capabilities: MediaCodecInfo.CodecCapabilities? = null
)

/**
 * Discovers and initializes Hardware-first, Software-fallback codecs independently
 * for all four pipelines (Video Decoder, Video Encoder, Audio Decoder, Audio Encoder).
 */
internal object HybridCodecSelector {

    fun discoverCandidates(mime: String, role: PipelineRole): List<CodecCandidate> {
        val targetMime = mime.lowercase()
        val codecInfos = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        val discovered = ArrayList<CodecCandidate>()
        for (info in codecInfos) {
            if (info.isEncoder != role.isEncoder) continue
            if (!info.supportedTypes.any { it.equals(targetMime, ignoreCase = true) }) continue

            val tier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                HybridCodecClassifier.classifyTier(
                    codecName = info.name,
                    hasApi29Flags = true,
                    isHardwareAccelerated = info.isHardwareAccelerated,
                    isSoftwareOnly = info.isSoftwareOnly
                )
            } else {
                HybridCodecClassifier.classifyTier(codecName = info.name)
            }

            val supportsSurface = if (role == PipelineRole.VIDEO_ENCODER) {
                runCatching {
                    info.getCapabilitiesForType(targetMime)
                        .colorFormats
                        .contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                }.getOrDefault(false)
            } else {
                false
            }

            discovered.add(
                CodecCandidate(
                    name = info.name,
                    tier = tier,
                    supportsSurfaceInput = supportsSurface
                )
            )
        }
        return HybridCodecClassifier.sortHardwareFirst(discovered)
    }

    fun getCodecInfoByName(name: String): MediaCodecInfo? {
        return MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            .firstOrNull { it.name == name }
    }

    fun selectYuv420ColorFormat(caps: MediaCodecInfo.CodecCapabilities?): Int? {
        val formats = caps?.colorFormats ?: return null
        return when {
            formats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible) ->
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
            formats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar) ->
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar
            formats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar) ->
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar
            else -> null
        }
    }

    /**
     * Safely attempts to create and configure a non-async decoder (used by sequential readers)
     * following HW-first -> SW-fallback without repeating failed codecs.
     */
    fun createAndConfigureDecoder(
        mime: String,
        format: MediaFormat,
        surface: android.view.Surface?,
        state: PipelineCodecState,
        allCandidates: List<CodecCandidate> = discoverCandidates(mime, state.role)
    ): SelectedMediaCodec {
        var lastError: Exception? = null
        while (true) {
            val candidate = state.selectNextCandidate(allCandidates) ?: break
            var codec: MediaCodec? = null
            try {
                codec = MediaCodec.createByCodecName(candidate.name)
                configureDecoderSafe(codec, format, surface)
                return SelectedMediaCodec(
                    codec = codec,
                    candidate = candidate,
                    capabilities = runCatching { codec.codecInfo.getCapabilitiesForType(mime) }.getOrNull()
                )
            } catch (e: Exception) {
                lastError = e
                state.markCandidateFailed(candidate.name, e.message ?: "decoder init failed", isRuntimeFailure = false)
                runCatching { codec?.release() }
            }
        }
        throw lastError ?: IllegalStateException("No compatible ${state.role} found for $mime.")
    }

    private fun configureDecoderSafe(
        codec: MediaCodec,
        baseFormat: MediaFormat,
        surface: android.view.Surface?
    ) {
        val withHints = cloneFormat(baseFormat).apply {
            setInteger(MediaFormat.KEY_PRIORITY, 0)
            setInteger(MediaFormat.KEY_OPERATING_RATE, Short.MAX_VALUE.toInt())
        }
        try {
            codec.configure(withHints, surface, null, 0)
            return
        } catch (_: Exception) {
            runCatching { codec.reset() }
        }
        codec.configure(cloneFormat(baseFormat), surface, null, 0)
    }

    /**
     * Clones basic MediaFormat keys safely across API 26–36 without calling API-29-only removeKey().
     */
    fun cloneFormat(source: MediaFormat): MediaFormat {
        val copy = MediaFormat()
        val stringKeys = listOf(MediaFormat.KEY_MIME)
        for (k in stringKeys) {
            if (source.containsKey(k)) source.getString(k)?.let { copy.setString(k, it) }
        }
        val intKeys = listOf(
            MediaFormat.KEY_WIDTH,
            MediaFormat.KEY_HEIGHT,
            MediaFormat.KEY_COLOR_FORMAT,
            MediaFormat.KEY_FRAME_RATE,
            MediaFormat.KEY_ROTATION,
            MediaFormat.KEY_MAX_INPUT_SIZE,
            MediaFormat.KEY_SAMPLE_RATE,
            MediaFormat.KEY_CHANNEL_COUNT,
            MediaFormat.KEY_CHANNEL_MASK,
            MediaFormat.KEY_BIT_RATE,
            MediaFormat.KEY_AAC_PROFILE,
            MediaFormat.KEY_IS_ADTS,
            MediaFormat.KEY_COLOR_STANDARD,
            MediaFormat.KEY_COLOR_RANGE,
            MediaFormat.KEY_COLOR_TRANSFER,
            MediaFormat.KEY_PROFILE,
            MediaFormat.KEY_LEVEL
        )
        for (k in intKeys) {
            if (source.containsKey(k)) {
                runCatching { copy.setInteger(k, source.getInteger(k)) }
            }
        }
        if (source.containsKey(MediaFormat.KEY_DURATION)) {
            runCatching { copy.setLong(MediaFormat.KEY_DURATION, source.getLong(MediaFormat.KEY_DURATION)) }
        }
        for (i in 0..3) {
            val csdKey = "csd-$i"
            if (source.containsKey(csdKey)) {
                source.getByteBuffer(csdKey)?.let { buf ->
                    val dup = buf.duplicate()
                    val bytes = ByteArray(dup.remaining())
                    dup.get(bytes)
                    copy.setByteBuffer(csdKey, java.nio.ByteBuffer.wrap(bytes))
                }
            }
        }
        return copy
    }
}
