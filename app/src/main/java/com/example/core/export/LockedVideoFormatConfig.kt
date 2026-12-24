package com.example.core.export

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import com.example.core.model.ProjectExportConfig

/**
 * Applies the locked video encoding parameters across all H.264 encoder paths:
 * - Keyframe Interval (GOP): 5 sec
 * - Bitrate Mode: VBR
 * - Color Depth: 8-bit YUV420
 * - Color Standard: BT.709 (SDR)
 * - Color Range: Limited 16-235
 * - Chroma Subsampling: YUV 4:2:0
 */
internal object LockedVideoFormatConfig {

    const val VIDEO_MIME = "video/avc"
    const val KEYFRAME_INTERVAL_SEC = ProjectExportConfig.DEFAULT_KEYFRAME_INTERVAL_SEC // 5 sec
    const val COLOR_STANDARD = MediaFormat.COLOR_STANDARD_BT709
    const val COLOR_TRANSFER = MediaFormat.COLOR_TRANSFER_SDR_VIDEO
    const val COLOR_RANGE = MediaFormat.COLOR_RANGE_LIMITED
    const val BITRATE_MODE = MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR

    /**
     * Configures [encoder] with locked GOP, VBR, BT.709 SDR, and Limited 16-235 8-bit YUV420 metadata.
     * Tries fastest scheduling hints first, then strictly retains all locked metadata without hints,
     * and only drops optional keys if a device codec explicitly rejects them during configure().
     */
    fun configureEncoder(
        encoder: MediaCodec,
        width: Int,
        height: Int,
        colorFormat: Int,
        bitrateBps: Int,
        fps: Int,
        encoderCaps: MediaCodecInfo.EncoderCapabilities? = null
    ) {
        val supportsVbr = encoderCaps?.isBitrateModeSupported(BITRATE_MODE) ?: true

        val attempts = buildList {
            if (supportsVbr) {
                add(
                    createFormat(
                        width = width,
                        height = height,
                        colorFormat = colorFormat,
                        bitrateBps = bitrateBps,
                        fps = fps,
                        includeBitrateModeVbr = true,
                        includeColorMetadata = true,
                        includeTransfer = true,
                        includePerfHints = true
                    )
                )
                add(
                    createFormat(
                        width = width,
                        height = height,
                        colorFormat = colorFormat,
                        bitrateBps = bitrateBps,
                        fps = fps,
                        includeBitrateModeVbr = true,
                        includeColorMetadata = true,
                        includeTransfer = true,
                        includePerfHints = false
                    )
                )
            }
            add(
                createFormat(
                    width = width,
                    height = height,
                    colorFormat = colorFormat,
                    bitrateBps = bitrateBps,
                    fps = fps,
                    includeBitrateModeVbr = false,
                    includeColorMetadata = true,
                    includeTransfer = true,
                    includePerfHints = true
                )
            )
            add(
                createFormat(
                    width = width,
                    height = height,
                    colorFormat = colorFormat,
                    bitrateBps = bitrateBps,
                    fps = fps,
                    includeBitrateModeVbr = false,
                    includeColorMetadata = true,
                    includeTransfer = false,
                    includePerfHints = false
                )
            )
            add(
                createFormat(
                    width = width,
                    height = height,
                    colorFormat = colorFormat,
                    bitrateBps = bitrateBps,
                    fps = fps,
                    includeBitrateModeVbr = false,
                    includeColorMetadata = false,
                    includeTransfer = false,
                    includePerfHints = false
                )
            )
        }

        var lastError: Exception? = null
        for (idx in attempts.indices) {
            try {
                encoder.configure(attempts[idx], null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                return
            } catch (e: Exception) {
                lastError = e
                if (idx < attempts.lastIndex) {
                    runCatching { encoder.reset() }
                }
            }
        }
        throw lastError ?: IllegalStateException("Failed to configure H.264 encoder for ${width}×${height}.")
    }

    private fun createFormat(
        width: Int,
        height: Int,
        colorFormat: Int,
        bitrateBps: Int,
        fps: Int,
        includeBitrateModeVbr: Boolean,
        includeColorMetadata: Boolean,
        includeTransfer: Boolean,
        includePerfHints: Boolean
    ): MediaFormat = MediaFormat.createVideoFormat(VIDEO_MIME, width, height).apply {
        setInteger(MediaFormat.KEY_COLOR_FORMAT, colorFormat)
        setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
        setInteger(MediaFormat.KEY_FRAME_RATE, fps)
        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, KEYFRAME_INTERVAL_SEC)
        if (includeBitrateModeVbr) {
            setInteger(MediaFormat.KEY_BITRATE_MODE, BITRATE_MODE)
        }
        if (includeColorMetadata) {
            setInteger(MediaFormat.KEY_COLOR_STANDARD, COLOR_STANDARD)
            setInteger(MediaFormat.KEY_COLOR_RANGE, COLOR_RANGE)
            if (includeTransfer) {
                setInteger(MediaFormat.KEY_COLOR_TRANSFER, COLOR_TRANSFER)
            }
        }
        if (includePerfHints) {
            setInteger(MediaFormat.KEY_PRIORITY, 0)
            setInteger(MediaFormat.KEY_OPERATING_RATE, Short.MAX_VALUE.toInt())
        }
    }
}
