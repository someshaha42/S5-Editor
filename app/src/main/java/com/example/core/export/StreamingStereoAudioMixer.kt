package com.example.core.export

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.example.core.model.EditorLayer
import com.example.core.model.ProjectExportConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min

/**
 * Memory-efficient, chunked streaming audio mixer and hardware AAC-LC encoder.
 *
 * Strictly outputs:
 * - Audio Channels: Stereo (2 Channels: L/R)
 * - Sample Rate: 44,100 Hz (44 kHz)
 * - Audio Bitrate: 96 kbps
 * - Processor hardware-only audio encoder and decoder (software codecs disabled)
 * - Preserves exact stereo separation and original loudness (1.0x gain).
 *
 * Unlike loading the full timeline into a massive FloatArray (~317 MB for 15 min @ 44.1 kHz Stereo),
 * this processes 1-second windows (~353 KB working buffer) so long exports have near-zero RAM/GC
 * overhead and start encoding immediately.
 */
internal object StreamingStereoAudioMixer {

    private const val AUDIO_MIME = "audio/mp4a-latm"
    private const val TARGET_SAMPLE_RATE = ProjectExportConfig.DEFAULT_SAMPLE_RATE_HZ // 44,100 Hz
    private const val TARGET_CHANNELS = 2 // Strictly Stereo (L/R)
    private const val CHUNK_FRAMES = 44_100 // 1 second per mix window (~353 KB FloatArray)
    private const val ENCODER_FRAME_BATCH = 1024

    data class AudioLayerSource(
        val layer: EditorLayer,
        val uri: Uri
    )

    suspend fun encodeStreamingMixToM4a(
        context: Context,
        audioLayers: List<AudioLayerSource>,
        projectDurationUs: Long,
        audioBitrateKbps: Int,
        outputFile: File,
        onAudioProgress: (Float) -> Unit
    ) {
        val targetBitrate = ProjectExportConfig.DEFAULT_AUDIO_BITRATE_KBPS * 1000 // Locked: 96 kbps
        val totalFrames = ((projectDurationUs.toDouble() / 1_000_000.0) * TARGET_SAMPLE_RATE)
            .toLong()
            .coerceAtLeast(1L)

        val tracks = audioLayers.mapNotNull { entry ->
            val startFrame = ((entry.layer.startTimeUs.toDouble() / 1_000_000.0) * TARGET_SAMPLE_RATE)
                .toLong()
                .coerceAtLeast(0L)
            val durFrames = ((entry.layer.durationUs.toDouble() / 1_000_000.0) * TARGET_SAMPLE_RATE)
                .toLong()
                .coerceAtLeast(0L)
            if (durFrames <= 0L || startFrame >= totalFrames) return@mapNotNull null
            TrackStreamState(
                context = context,
                uri = entry.uri,
                startOutFrame = startFrame,
                maxOutFrames = durFrames,
                volume = entry.layer.audio.volume.coerceIn(0f, 2f),
                fadeInFrames = (entry.layer.audio.fadeInSec * TARGET_SAMPLE_RATE).toLong().coerceAtLeast(0L),
                fadeOutFrames = (entry.layer.audio.fadeOutSec * TARGET_SAMPLE_RATE).toLong().coerceAtLeast(0L),
                maxDecodeDurationUs = entry.layer.durationUs.coerceAtLeast(50_000L)
            )
        }

        val format = MediaFormat.createAudioFormat(AUDIO_MIME, TARGET_SAMPLE_RATE, TARGET_CHANNELS).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, targetBitrate)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
        }
        val encoder = HardwareAudioCodecSelector.createAndConfigureHardwareEncoder(AUDIO_MIME, format)

        val muxer = StreamingM4aMuxer(outputFile)
        val bufferInfo = MediaCodec.BufferInfo()
        val mixBuffer = FloatArray(CHUNK_FRAMES * TARGET_CHANNELS)
        val pcmBytes = ByteArray(ENCODER_FRAME_BATCH * TARGET_CHANNELS * 2)
        val pcmShortBuf = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)

        try {
            encoder.start()
            var chunkStartFrame = 0L
            var lastEmitMs = 0L

            while (chunkStartFrame < totalFrames) {
                currentCoroutineContext().ensureActive()
                val framesInChunk = min(CHUNK_FRAMES.toLong(), totalFrames - chunkStartFrame).toInt()
                val samplesInChunk = framesInChunk * TARGET_CHANNELS
                mixBuffer.fill(0f, 0, samplesInChunk)

                val chunkEndFrame = chunkStartFrame + framesInChunk
                for (track in tracks) {
                    if (track.finished) continue
                    val trackEnd = track.startOutFrame + track.maxOutFrames
                    if (trackEnd <= chunkStartFrame) {
                        track.release()
                        continue
                    }
                    if (track.startOutFrame >= chunkEndFrame) continue
                    track.mixInto(
                        mixBuffer = mixBuffer,
                        chunkStartFrame = chunkStartFrame,
                        framesInChunk = framesInChunk
                    )
                }

                // Stream mixed chunk directly into AAC encoder
                var chunkCursor = 0
                var consecutiveStalls = 0
                while (chunkCursor < framesInChunk) {
                    currentCoroutineContext().ensureActive()
                    var inIndex = encoder.dequeueInputBuffer(2_000L)
                    var waitAttempts = 0
                    while (inIndex < 0 && waitAttempts < 12) {
                        drainAudioEncoder(encoder, muxer, bufferInfo, endOfStream = false)
                        inIndex = encoder.dequeueInputBuffer(10_000L)
                        waitAttempts++
                    }
                    if (inIndex >= 0) {
                        consecutiveStalls = 0
                        val inBuf = encoder.getInputBuffer(inIndex)
                        if (inBuf != null) {
                            inBuf.clear()
                            val maxFramesInBuf = (inBuf.remaining() / (TARGET_CHANNELS * 2)).coerceAtLeast(1)
                            val framesToWrite = min(
                                ENCODER_FRAME_BATCH,
                                min(framesInChunk - chunkCursor, maxFramesInBuf)
                            )
                            val sampleBase = chunkCursor * TARGET_CHANNELS
                            val sampleCount = framesToWrite * TARGET_CHANNELS
                            pcmShortBuf.clear()
                            for (i in 0 until sampleCount) {
                                val s = (mixBuffer[sampleBase + i].coerceIn(-1f, 1f) * 32767f)
                                    .toInt()
                                    .toShort()
                                pcmShortBuf.putShort(s)
                            }
                            val bytesToWrite = sampleCount * 2
                            val ptsUs = ((chunkStartFrame + chunkCursor) * 1_000_000L) / TARGET_SAMPLE_RATE.toLong()
                            inBuf.put(pcmBytes, 0, bytesToWrite)
                            encoder.queueInputBuffer(inIndex, 0, bytesToWrite, ptsUs, 0)
                            chunkCursor += framesToWrite
                        } else {
                            chunkCursor += min(ENCODER_FRAME_BATCH, framesInChunk - chunkCursor)
                        }
                    } else {
                        consecutiveStalls++
                        if (consecutiveStalls > 80) {
                            throw IllegalStateException("Audio encoder input stalled.")
                        }
                    }
                    drainAudioEncoder(encoder, muxer, bufferInfo, endOfStream = false)
                }

                chunkStartFrame += framesInChunk
                val nowMs = System.currentTimeMillis()
                if (nowMs - lastEmitMs >= 80L || chunkStartFrame >= totalFrames) {
                    onAudioProgress((chunkStartFrame.toFloat() / totalFrames.toFloat()).coerceIn(0f, 1f))
                    lastEmitMs = nowMs
                }
            }

            var eosSent = false
            var attempts = 0
            while (!eosSent && attempts < 25) {
                val inIndex = encoder.dequeueInputBuffer(15_000L)
                if (inIndex >= 0) {
                    val ptsUs = (totalFrames * 1_000_000L) / TARGET_SAMPLE_RATE.toLong()
                    encoder.queueInputBuffer(inIndex, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    eosSent = true
                } else {
                    drainAudioEncoder(encoder, muxer, bufferInfo, endOfStream = false)
                    attempts++
                }
            }
            drainAudioEncoder(encoder, muxer, bufferInfo, endOfStream = true)
            if (muxer.samplesWritten == 0) {
                throw IllegalStateException("Audio encoder produced no samples.")
            }
        } finally {
            tracks.forEach { it.release() }
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            muxer.stopAndRelease()
        }
    }

    private fun drainAudioEncoder(
        encoder: MediaCodec,
        muxer: StreamingM4aMuxer,
        bufferInfo: MediaCodec.BufferInfo,
        endOfStream: Boolean
    ) {
        var emptyLoops = 0
        var iterations = 0
        val timeoutUs = if (endOfStream) 10_000L else 0L
        while (iterations < 3000) {
            iterations++
            val outIndex = encoder.dequeueOutputBuffer(bufferInfo, timeoutUs)
            when {
                outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                    emptyLoops++
                    if (emptyLoops > 150) break
                }
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    emptyLoops++
                    if (!muxer.started && muxer.pendingFormat == null) {
                        muxer.pendingFormat = encoder.outputFormat
                    }
                    if (endOfStream && emptyLoops > 150) break
                }
                outIndex >= 0 -> {
                    emptyLoops = 0
                    val encodedData = encoder.getOutputBuffer(outIndex)
                    if (encodedData != null) {
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                            bufferInfo.size = 0
                        }
                        if (bufferInfo.size > 0) {
                            muxer.writeSample(encodedData, bufferInfo)
                        }
                    }
                    encoder.releaseOutputBuffer(outIndex, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break
                    }
                }
                else -> {
                    if (!endOfStream) break
                    emptyLoops++
                    if (emptyLoops > 150) break
                }
            }
        }
    }

    /**
     * Lazy streaming PCM reader for a single audio/video layer.
     * Opens its decoder only while the mix window overlaps the layer, keeps only a tiny
     * rolling ShortArray ring buffer (~64 KB), and releases immediately when finished.
     */
    private class TrackStreamState(
        private val context: Context,
        private val uri: Uri,
        val startOutFrame: Long,
        val maxOutFrames: Long,
        private val volume: Float,
        private val fadeInFrames: Long,
        private val fadeOutFrames: Long,
        private val maxDecodeDurationUs: Long
    ) {
        private var extractor: MediaExtractor? = null
        private var decoder: MediaCodec? = null
        private var opened = false
        var finished = false
            private set

        private var srcRate = TARGET_SAMPLE_RATE
        private var srcCh = TARGET_CHANNELS
        private var inputDone = false
        private var outputDone = false
        private val bufInfo = MediaCodec.BufferInfo()

        // Rolling interleaved PCM buffer containing frames starting at [baseSrcFrame].
        private var pcmBuf = ShortArray(0)
        private var pcmFrameCount = 0
        private var baseSrcFrame = 0L
        private var srcPos = 0.0 // absolute source frame index

        private val fadeInInv = if (fadeInFrames > 0L) 1f / fadeInFrames.toFloat() else 0f
        private val fadeOutInv = if (fadeOutFrames > 0L) 1f / fadeOutFrames.toFloat() else 0f

        private fun openIfNeeded() {
            if (opened || finished) return
            opened = true
            val ext = MediaExtractor()
            try {
                ext.setDataSource(context, uri, null)
                val trackIdx = (0 until ext.trackCount).firstOrNull { idx ->
                    ext.getTrackFormat(idx).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
                } ?: run {
                    runCatching { ext.release() }
                    finished = true
                    return
                }
                val trackFormat = ext.getTrackFormat(trackIdx)
                val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: run {
                    runCatching { ext.release() }
                    finished = true
                    return
                }
                srcRate = trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8_000)
                srcCh = trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                ext.selectTrack(trackIdx)

                val dec = HardwareAudioCodecSelector.createAndConfigureHardwareDecoder(mime, trackFormat)
                dec.start()
                extractor = ext
                decoder = dec
            } catch (ce: CancellationException) {
                runCatching { ext.release() }
                throw ce
            } catch (hwErr: HardwareAudioCodecUnavailableException) {
                runCatching { ext.release() }
                release()
                throw hwErr
            } catch (_: Exception) {
                runCatching { ext.release() }
                release()
            }
        }

        private fun ensureFramesAvailable(neededUpToSrcFrame: Long) {
            val dec = decoder ?: return
            val ext = extractor ?: return
            var stallLoops = 0
            while (!outputDone && (baseSrcFrame + pcmFrameCount) <= neededUpToSrcFrame + 1L) {
                // Keep decoder input fed
                while (!inputDone) {
                    val inIdx = dec.dequeueInputBuffer(0L)
                    if (inIdx < 0) break
                    val inBuf = dec.getInputBuffer(inIdx) ?: break
                    val size = ext.readSampleData(inBuf, 0)
                    val pts = ext.sampleTime
                    if (size < 0 || pts < 0L || pts > maxDecodeDurationUs + 250_000L) {
                        dec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        dec.queueInputBuffer(inIdx, 0, size, pts, 0)
                        ext.advance()
                    }
                }

                val outIdx = dec.dequeueOutputBuffer(bufInfo, 2_500L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        stallLoops = 0
                        val fmt = dec.outputFormat
                        if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            srcRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8_000)
                        }
                        if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            val newCh = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                            if (newCh != srcCh) {
                                srcCh = newCh
                                pcmFrameCount = 0
                            }
                        }
                    }
                    outIdx >= 0 -> {
                        stallLoops = 0
                        val outBuf = dec.getOutputBuffer(outIdx)
                        val isConfig = (bufInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                        if (outBuf != null && bufInfo.size > 0 && !isConfig) {
                            outBuf.position(bufInfo.offset)
                            outBuf.limit(bufInfo.offset + bufInfo.size)
                            val newShorts = bufInfo.size / 2
                            val newFrames = newShorts / srcCh
                            if (newFrames > 0) {
                                compactAndAppend(outBuf.order(ByteOrder.LITTLE_ENDIAN), newFrames * srcCh, newFrames)
                            }
                        }
                        dec.releaseOutputBuffer(outIdx, false)
                        if ((bufInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                    else -> {
                        stallLoops++
                        if (stallLoops > 200) {
                            outputDone = true
                            break
                        }
                        if (inputDone) {
                            // Give decoder a few extra polls after EOS
                            val retryIdx = dec.dequeueOutputBuffer(bufInfo, 10_000L)
                            if (retryIdx >= 0) {
                                stallLoops = 0
                                val outBuf = dec.getOutputBuffer(retryIdx)
                                val isConfig = (bufInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                                if (outBuf != null && bufInfo.size > 0 && !isConfig) {
                                    outBuf.position(bufInfo.offset)
                                    outBuf.limit(bufInfo.offset + bufInfo.size)
                                    val newShorts = bufInfo.size / 2
                                    val newFrames = newShorts / srcCh
                                    if (newFrames > 0) {
                                        compactAndAppend(outBuf.order(ByteOrder.LITTLE_ENDIAN), newFrames * srcCh, newFrames)
                                    }
                                }
                                dec.releaseOutputBuffer(retryIdx, false)
                                if ((bufInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                    outputDone = true
                                }
                            } else {
                                outputDone = true
                            }
                        }
                    }
                }
            }
        }

        private fun compactAndAppend(buf: ByteBuffer, newShorts: Int, newFrames: Int) {
            val dropFrames = (srcPos.toLong() - baseSrcFrame).coerceIn(0L, pcmFrameCount.toLong()).toInt()
            val keepFrames = pcmFrameCount - dropFrames
            val neededShorts = (keepFrames + newFrames) * srcCh
            if (pcmBuf.size < neededShorts) {
                val grown = ShortArray(maxOf(neededShorts, pcmBuf.size * 2, 8192))
                if (keepFrames > 0) {
                    System.arraycopy(pcmBuf, dropFrames * srcCh, grown, 0, keepFrames * srcCh)
                }
                pcmBuf = grown
            } else if (dropFrames > 0 && keepFrames > 0) {
                System.arraycopy(pcmBuf, dropFrames * srcCh, pcmBuf, 0, keepFrames * srcCh)
            }
            baseSrcFrame += dropFrames
            pcmFrameCount = keepFrames
            val sb = buf.asShortBuffer()
            sb.get(pcmBuf, pcmFrameCount * srcCh, newShorts)
            pcmFrameCount += newFrames
        }

        fun mixInto(
            mixBuffer: FloatArray,
            chunkStartFrame: Long,
            framesInChunk: Int
        ) {
            openIfNeeded()
            if (finished) return

            val trackEnd = startOutFrame + maxOutFrames
            val overlapStart = maxOf(chunkStartFrame, startOutFrame)
            val overlapEnd = minOf(chunkStartFrame + framesInChunk, trackEnd)
            if (overlapStart >= overlapEnd) return

            val step = srcRate.toDouble() / TARGET_SAMPLE_RATE.toDouble()
            for (outFrame in overlapStart until overlapEnd) {
                val absIdx = srcPos.toLong()
                ensureFramesAvailable(absIdx)

                val localIdx = (absIdx - baseSrcFrame).toInt()
                if (localIdx < 0 || localIdx >= pcmFrameCount) {
                    if (outputDone) {
                        release()
                        return
                    }
                    break
                }
                val nextAbsIdx = absIdx + 1L
                val localNextIdx = if ((nextAbsIdx - baseSrcFrame) < pcmFrameCount) {
                    (nextAbsIdx - baseSrcFrame).toInt()
                } else {
                    localIdx
                }
                val frac = (srcPos - absIdx).toFloat()
                srcPos += step

                val outOffset = outFrame - startOutFrame
                var gain = volume
                if (fadeInFrames > 0L && outOffset < fadeInFrames) {
                    gain *= outOffset * fadeInInv
                }
                if (fadeOutFrames > 0L && maxOutFrames - outOffset < fadeOutFrames) {
                    gain *= ((maxOutFrames - outOffset) * fadeOutInv).coerceIn(0f, 1f)
                }

                val invScale = gain * (1f / 32768f)
                val base0 = localIdx * srcCh
                val base1 = localNextIdx * srcCh

                // Per-channel linear interpolation preserves stereo L/R separation and original loudness
                val l0 = pcmBuf[base0].toFloat()
                val l1 = pcmBuf[base1].toFloat()
                val left = (l0 + (l1 - l0) * frac) * invScale
                val right = if (srcCh >= 2) {
                    val r0 = pcmBuf[base0 + 1].toFloat()
                    val r1 = pcmBuf[base1 + 1].toFloat()
                    (r0 + (r1 - r0) * frac) * invScale
                } else {
                    left
                }

                val dstBase = (outFrame - chunkStartFrame).toInt() * TARGET_CHANNELS
                mixBuffer[dstBase] += left
                mixBuffer[dstBase + 1] += right
            }

            if ((overlapEnd - startOutFrame) >= maxOutFrames) {
                release()
            }
        }

        fun release() {
            if (finished) return
            finished = true
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            decoder = null
            runCatching { extractor?.release() }
            extractor = null
            pcmBuf = ShortArray(0)
            pcmFrameCount = 0
        }
    }

    private class StreamingM4aMuxer(outputFile: File) {
        private val muxer = android.media.MediaMuxer(
            outputFile.absolutePath,
            android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
        )
        var pendingFormat: MediaFormat? = null
        var started = false
            private set
        private var trackIndex = -1
        var samplesWritten = 0
            private set
        private var lastPtsUs = -1L

        fun writeSample(data: ByteBuffer, info: MediaCodec.BufferInfo) {
            if (!started) {
                val fmt = pendingFormat ?: return
                trackIndex = muxer.addTrack(fmt)
                muxer.start()
                started = true
            }
            if (info.size <= 0 || trackIndex < 0) return
            if (lastPtsUs >= 0L && info.presentationTimeUs <= lastPtsUs) {
                info.presentationTimeUs = lastPtsUs + 1L
            }
            lastPtsUs = info.presentationTimeUs
            data.position(info.offset)
            data.limit(info.offset + info.size)
            muxer.writeSampleData(trackIndex, data, info)
            samplesWritten++
        }

        fun stopAndRelease() {
            if (started && samplesWritten > 0) {
                runCatching { muxer.stop() }
            }
            runCatching { muxer.release() }
        }
    }
}
