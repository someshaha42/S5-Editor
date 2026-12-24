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
 * Memory-efficient, chunked streaming audio mixer and async AAC-LC encoder using the
 * Independent Hardware-First Hybrid Audio Architecture:
 *
 * - Locked output specs: Stereo (2ch L/R), 44,100 Hz (44 kHz), 96 kbps, original loudness (1.0x).
 * - Audio Decoder pipeline (per track): Hardware-first -> automatic Software fallback
 *   at both initialization and mid-stream runtime failure (OPUS/Vorbis/MP3/AAC supported).
 * - Audio Encoder pipeline (independent): Async MediaCodec Callback on dedicated HandlerThread
 *   with Hardware-first -> automatic Software fallback at both init and runtime failure.
 * - Preserves exact sample continuity and monotonic timestamps across decoder/encoder fallbacks.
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
    ): PipelineStatus {
        val targetBitrate = ProjectExportConfig.DEFAULT_AUDIO_BITRATE_KBPS * 1000 // Locked: 96 kbps
        val totalFrames = ((projectDurationUs.toDouble() / 1_000_000.0) * TARGET_SAMPLE_RATE)
            .toLong()
            .coerceAtLeast(1L)

        val encoderState = PipelineCodecState(PipelineRole.AUDIO_ENCODER)
        val encoderCandidates = HybridCodecSelector.discoverCandidates(AUDIO_MIME, PipelineRole.AUDIO_ENCODER)
        if (encoderCandidates.isEmpty()) {
            throw IllegalStateException("No compatible AAC-LC audio encoder available on this device.")
        }

        val format = MediaFormat.createAudioFormat(AUDIO_MIME, TARGET_SAMPLE_RATE, TARGET_CHANNELS).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, targetBitrate)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
        }

        var lastError: Exception? = null
        while (true) {
            currentCoroutineContext().ensureActive()
            val candidate = encoderState.selectNextCandidate(encoderCandidates) ?: break
            outputFile.delete()
            encoderState.resetPtsForFreshRestart()

            val session = try {
                AsyncAudioEncoderSession.start(
                    candidate = candidate,
                    format = HybridCodecSelector.cloneFormat(format),
                    outputFile = outputFile,
                    ptsState = encoderState
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                lastError = e
                encoderState.markCandidateFailed(candidate.name, e.message ?: "init failed", isRuntimeFailure = false)
                continue
            }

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

            val mixBuffer = FloatArray(CHUNK_FRAMES * TARGET_CHANNELS)
            val pcmBytes = ByteArray(ENCODER_FRAME_BATCH * TARGET_CHANNELS * 2)
            val pcmShortBuf = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)

            try {
                var chunkStartFrame = 0L
                var lastEmitMs = 0L

                val activeContext = currentCoroutineContext()
                val activeCheck: () -> Unit = { activeContext.ensureActive() }
                while (chunkStartFrame < totalFrames) {
                    activeContext.ensureActive()
                    session.checkErrorOrThrow()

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

                    // Stream mixed PCM frames directly into async AAC encoder callback queue
                    var chunkCursor = 0
                    while (chunkCursor < framesInChunk) {
                        activeContext.ensureActive()
                        val inIndex = session.awaitInputBufferIndex(
                            isActiveCheck = activeCheck,
                            timeoutMs = 5_000L
                        )
                        if (inIndex < 0) break
                        val framesToWrite = min(ENCODER_FRAME_BATCH, framesInChunk - chunkCursor)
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
                        session.queuePcm(inIndex, pcmBytes, bytesToWrite, ptsUs)
                        chunkCursor += framesToWrite
                    }

                    chunkStartFrame += framesInChunk
                    val nowMs = System.currentTimeMillis()
                    if (nowMs - lastEmitMs >= 80L || chunkStartFrame >= totalFrames) {
                        onAudioProgress((chunkStartFrame.toFloat() / totalFrames.toFloat()).coerceIn(0f, 1f))
                        lastEmitMs = nowMs
                    }
                }

                val eosPtsUs = (totalFrames * 1_000_000L) / TARGET_SAMPLE_RATE.toLong()
                session.signalEndOfStream(eosPtsUs, activeCheck)
                session.awaitCompletion(timeoutMs = 20_000L)
                return encoderState.snapshot()
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Exception) {
                lastError = err
                encoderState.markCandidateFailed(
                    codecName = candidate.name,
                    reason = err.message ?: "runtime audio encoder failure",
                    isRuntimeFailure = true
                )
                outputFile.delete()
                // Loop automatically continues with the next untried Software Audio Encoder candidate.
            } finally {
                tracks.forEach { it.release() }
                session.release()
            }
        }

        throw lastError ?: IllegalStateException("All hardware and software audio encoders failed for $AUDIO_MIME.")
    }

    /**
     * Lazy streaming PCM reader for a single audio/video layer with independent
     * Hardware-first -> Software-fallback decoding (including mid-stream runtime recovery
     * that preserves exact sample continuity with zero duplicate/dropped samples).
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
        private var trackFormat: MediaFormat? = null
        private var mime: String? = null
        private var decoder: MediaCodec? = null
        private var activeDecoderName: String? = null
        private val decoderState = PipelineCodecState(PipelineRole.AUDIO_DECODER)
        private var decoderCandidates: List<CodecCandidate> = emptyList()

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
        private var srcPos = 0.0 // absolute source frame index already committed up to floor(srcPos)
        private var discardUntilSrcFrame = -1L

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
                val fmt = ext.getTrackFormat(trackIdx)
                val trackMime = fmt.getString(MediaFormat.KEY_MIME) ?: run {
                    runCatching { ext.release() }
                    finished = true
                    return
                }
                srcRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8_000)
                srcCh = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                ext.selectTrack(trackIdx)

                extractor = ext
                trackFormat = fmt
                mime = trackMime
                decoderCandidates = HybridCodecSelector.discoverCandidates(trackMime, PipelineRole.AUDIO_DECODER)

                val selected = HybridCodecSelector.createAndConfigureDecoder(
                    mime = trackMime,
                    format = fmt,
                    surface = null,
                    state = decoderState,
                    allCandidates = decoderCandidates
                )
                selected.codec.start()
                decoder = selected.codec
                activeDecoderName = selected.candidate.name
            } catch (ce: CancellationException) {
                runCatching { ext.release() }
                throw ce
            } catch (_: Exception) {
                runCatching { ext.release() }
                release()
            }
        }

        private fun fallbackDecoderAtCurrentPosition(reason: String): Boolean {
            val ext = extractor ?: return false
            val fmt = trackFormat ?: return false
            val trackMime = mime ?: return false

            activeDecoderName?.let { failedName ->
                decoderState.markCandidateFailed(failedName, reason, isRuntimeFailure = true)
            }
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            decoder = null
            activeDecoderName = null

            val committedFrame = srcPos.toLong().coerceAtLeast(0L)
            val seekPtsUs = ((committedFrame * 1_000_000L) / srcRate.toLong()).coerceAtLeast(0L)

            return try {
                val selected = HybridCodecSelector.createAndConfigureDecoder(
                    mime = trackMime,
                    format = fmt,
                    surface = null,
                    state = decoderState,
                    allCandidates = decoderCandidates
                )
                ext.seekTo(seekPtsUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                selected.codec.start()
                decoder = selected.codec
                activeDecoderName = selected.candidate.name
                inputDone = false
                outputDone = false
                pcmFrameCount = 0
                baseSrcFrame = committedFrame
                discardUntilSrcFrame = committedFrame
                true
            } catch (_: Exception) {
                release()
                false
            }
        }

        private fun ensureFramesAvailable(neededUpToSrcFrame: Long) {
            val ext = extractor ?: return
            var stallLoops = 0
            while (!outputDone && !finished && (baseSrcFrame + pcmFrameCount) <= neededUpToSrcFrame + 1L) {
                val dec = decoder ?: return
                try {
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
                            handleDecodedAudioBuffer(dec, outIdx)
                        }
                        else -> {
                            stallLoops++
                            if (stallLoops > 200) {
                                if (!fallbackDecoderAtCurrentPosition("audio decoder stalled")) {
                                    outputDone = true
                                }
                                break
                            }
                            if (inputDone) {
                                val retryIdx = dec.dequeueOutputBuffer(bufInfo, 10_000L)
                                if (retryIdx >= 0) {
                                    stallLoops = 0
                                    handleDecodedAudioBuffer(dec, retryIdx)
                                } else {
                                    outputDone = true
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    if (!fallbackDecoderAtCurrentPosition(e.message ?: "runtime audio decode error")) {
                        outputDone = true
                        break
                    }
                }
            }
        }

        private fun handleDecodedAudioBuffer(dec: MediaCodec, outIdx: Int) {
            val outBuf = dec.getOutputBuffer(outIdx)
            val isConfig = (bufInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
            if (outBuf != null && bufInfo.size > 0 && !isConfig) {
                outBuf.position(bufInfo.offset)
                outBuf.limit(bufInfo.offset + bufInfo.size)
                val newShorts = bufInfo.size / 2
                val newFrames = newShorts / srcCh
                if (newFrames > 0) {
                    val ordered = outBuf.order(ByteOrder.LITTLE_ENDIAN)
                    if (discardUntilSrcFrame >= 0L) {
                        // Drop decoded samples that were already mixed before runtime fallback.
                        val ptsFrame = ((bufInfo.presentationTimeUs.coerceAtLeast(0L) * srcRate) / 1_000_000L)
                        val endFrame = ptsFrame + newFrames
                        if (endFrame <= discardUntilSrcFrame) {
                            dec.releaseOutputBuffer(outIdx, false)
                            if ((bufInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                            return
                        }
                        val skipFrames = (discardUntilSrcFrame - ptsFrame).coerceIn(0L, newFrames.toLong()).toInt()
                        val remainingFrames = newFrames - skipFrames
                        if (skipFrames > 0) {
                            ordered.position(ordered.position() + skipFrames * srcCh * 2)
                        }
                        baseSrcFrame = discardUntilSrcFrame
                        pcmFrameCount = 0
                        discardUntilSrcFrame = -1L
                        compactAndAppend(ordered, remainingFrames * srcCh, remainingFrames)
                    } else {
                        compactAndAppend(ordered, newFrames * srcCh, newFrames)
                    }
                }
            }
            dec.releaseOutputBuffer(outIdx, false)
            if ((bufInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                outputDone = true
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
            activeDecoderName = null
            runCatching { extractor?.release() }
            extractor = null
            pcmBuf = ShortArray(0)
            pcmFrameCount = 0
        }
    }
}
