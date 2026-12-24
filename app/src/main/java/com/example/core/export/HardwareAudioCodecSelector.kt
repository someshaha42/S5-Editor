package com.example.core.export

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build

/**
 * Thrown when the device processor does not expose a compatible hardware audio
 * encoder or decoder for the requested MIME type (software codecs are disallowed).
 */
class HardwareAudioCodecUnavailableException(message: String) : IllegalStateException(message)

/**
 * Selects strictly processor/DSP hardware audio codecs from [MediaCodecList].
 * Software codecs (e.g., `c2.android.*`, `OMX.google.*`, `.sw.`, `ffmpeg`, or codecs
 * marked `isSoftwareOnly` / `!isHardwareAccelerated` on API 29+) are never selected.
 */
internal object HardwareAudioCodecSelector {

    private val softwareTokens = listOf(
        "omx.google.",
        "c2.android.",
        ".google.",
        ".sw.",
        "ffmpeg"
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

    fun findHardwareAudioCodecs(mime: String, isEncoder: Boolean): List<MediaCodecInfo> {
        val targetMime = mime.lowercase()
        val infos = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        return infos.filter { info ->
            if (info.isEncoder != isEncoder) return@filter false
            if (!isStrictHardwareCodec(info)) return@filter false
            info.supportedTypes.any { it.equals(targetMime, ignoreCase = true) }
        }.sortedBy { info -> vendorPriority(info.name) }
    }

    fun isHardwareAudioCodecAvailable(mime: String, isEncoder: Boolean): Boolean {
        return findHardwareAudioCodecs(mime, isEncoder).isNotEmpty()
    }

    fun ensureHardwareAudioEncoderAvailable(mime: String) {
        if (!isHardwareAudioCodecAvailable(mime, isEncoder = true)) {
            throw HardwareAudioCodecUnavailableException(
                "No processor hardware audio encoder available for $mime. Software audio encoding is disabled."
            )
        }
    }

    fun createAndConfigureHardwareEncoder(
        mime: String,
        format: MediaFormat
    ): MediaCodec {
        return createAndConfigure(mime = mime, format = format, isEncoder = true)
    }

    fun createAndConfigureHardwareDecoder(
        mime: String,
        format: MediaFormat
    ): MediaCodec {
        return createAndConfigure(mime = mime, format = format, isEncoder = false)
    }

    private fun createAndConfigure(
        mime: String,
        format: MediaFormat,
        isEncoder: Boolean
    ): MediaCodec {
        val role = if (isEncoder) "encoder" else "decoder"
        val candidates = findHardwareAudioCodecs(mime, isEncoder)
        if (candidates.isEmpty()) {
            throw HardwareAudioCodecUnavailableException(
                "No processor hardware audio $role available for $mime. Software audio codecs are disabled."
            )
        }
        var lastError: Exception? = null
        val flags = if (isEncoder) MediaCodec.CONFIGURE_FLAG_ENCODE else 0
        for (info in candidates) {
            var codec: MediaCodec? = null
            try {
                codec = MediaCodec.createByCodecName(info.name)
                codec.configure(format, null, null, flags)
                return codec
            } catch (e: Exception) {
                lastError = e
                runCatching { codec?.release() }
            }
        }
        val detail = lastError?.message?.let { " ($it)" }.orEmpty()
        throw HardwareAudioCodecUnavailableException(
            "Processor hardware audio $role failed to initialize for $mime$detail. Software audio codecs are disabled."
        )
    }

    private fun isStrictHardwareCodec(info: MediaCodecInfo): Boolean {
        val nameLower = info.name.lowercase()
        if (softwareTokens.any { nameLower.contains(it) }) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (info.isSoftwareOnly || !info.isHardwareAccelerated) return false
        }
        return true
    }

    private fun vendorPriority(codecName: String): Int {
        val lower = codecName.lowercase()
        val idx = preferredVendorTokens.indexOfFirst { lower.contains(it) }
        return if (idx >= 0) idx else preferredVendorTokens.size
    }
}
