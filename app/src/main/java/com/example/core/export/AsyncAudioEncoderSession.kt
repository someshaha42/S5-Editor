package com.example.core.export

import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Handler
import android.os.HandlerThread
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Asynchronous AAC-LC audio encoder backed by:
 * - Dedicated encoder callback [HandlerThread]
 * - Non-blocking [MediaCodec.Callback]
 * - Bounded input buffer index & output packet queues
 * - Dedicated muxer writer thread guaranteeing single track creation and monotonic PTS
 */
internal class AsyncAudioEncoderSession private constructor(
    val encoder: MediaCodec,
    val candidate: CodecCandidate,
    private val encoderThread: HandlerThread,
    private val muxerThread: Thread,
    private val muxerHolder: AudioM4aMuxerHolder,
    private val encodedQueue: ArrayBlockingQueue<EncodedPacket>,
    private val inputIndexQueue: ArrayBlockingQueue<Int>,
    private val runtimeError: AtomicReference<Throwable?>,
    private val eosQueued: AtomicBoolean,
    private val eosWritten: AtomicBoolean,
    private val cancelled: AtomicBoolean,
    private val released: AtomicBoolean
) {
    val samplesWritten: Int
        get() = muxerHolder.samplesWritten

    fun checkErrorOrThrow() {
        val err = runtimeError.get() ?: return
        throw CodecRuntimeFallbackException(
            role = PipelineRole.AUDIO_ENCODER,
            failedCodecName = candidate.name,
            message = "Async audio encoder error on ${candidate.name}: ${err.message}",
            cause = err
        )
    }

    fun awaitInputBufferIndex(isActiveCheck: () -> Unit, timeoutMs: Long = 5_000L): Int {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!cancelled.get()) {
            isActiveCheck()
            checkErrorOrThrow()
            val idx = inputIndexQueue.poll(5L, TimeUnit.MILLISECONDS)
            if (idx != null) return idx
            if (System.currentTimeMillis() > deadline) {
                throw CodecRuntimeFallbackException(
                    role = PipelineRole.AUDIO_ENCODER,
                    failedCodecName = candidate.name,
                    message = "Timed out waiting for async audio encoder input buffer on ${candidate.name}"
                )
            }
        }
        return -1
    }

    fun queuePcm(index: Int, data: ByteArray, size: Int, ptsUs: Long) {
        checkErrorOrThrow()
        try {
            val inBuf = encoder.getInputBuffer(index) ?: return
            inBuf.clear()
            val safeSize = size.coerceAtMost(inBuf.remaining())
            inBuf.put(data, 0, safeSize)
            encoder.queueInputBuffer(index, 0, safeSize, ptsUs.coerceAtLeast(0L), 0)
        } catch (e: Exception) {
            throw CodecRuntimeFallbackException(
                role = PipelineRole.AUDIO_ENCODER,
                failedCodecName = candidate.name,
                message = "queuePcm failed on ${candidate.name}: ${e.message}",
                cause = e
            )
        }
    }

    fun signalEndOfStream(ptsUs: Long, isActiveCheck: () -> Unit) {
        val eosIdx = awaitInputBufferIndex(isActiveCheck, timeoutMs = 5_000L)
        if (eosIdx >= 0) {
            try {
                encoder.queueInputBuffer(eosIdx, 0, 0, ptsUs.coerceAtLeast(0L), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            } catch (e: Exception) {
                throw CodecRuntimeFallbackException(
                    role = PipelineRole.AUDIO_ENCODER,
                    failedCodecName = candidate.name,
                    message = "Audio EOS queue failed on ${candidate.name}: ${e.message}",
                    cause = e
                )
            }
        }
    }

    fun awaitCompletion(timeoutMs: Long = 15_000L) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!eosWritten.get() && !cancelled.get()) {
            checkErrorOrThrow()
            if (System.currentTimeMillis() > deadline) {
                throw CodecRuntimeFallbackException(
                    role = PipelineRole.AUDIO_ENCODER,
                    failedCodecName = candidate.name,
                    message = "Timed out draining async audio encoder EOS on ${candidate.name}"
                )
            }
            Thread.sleep(4L)
        }
        checkErrorOrThrow()
        muxerThread.join(3_000L)
        checkErrorOrThrow()
        if (muxerHolder.samplesWritten == 0) {
            throw CodecRuntimeFallbackException(
                role = PipelineRole.AUDIO_ENCODER,
                failedCodecName = candidate.name,
                message = "Async audio encoder ${candidate.name} produced no samples."
            )
        }
    }

    fun release() {
        if (!released.compareAndSet(false, true)) return
        cancelled.set(true)
        runCatching { encoder.stop() }
        runCatching { encoder.release() }
        runCatching { encoderThread.quitSafely() }
        runCatching { muxerThread.interrupt() }
        runCatching { muxerThread.join(1_500L) }
        runCatching { encoderThread.join(1_500L) }
        muxerHolder.stopAndRelease()
        encodedQueue.clear()
        inputIndexQueue.clear()
    }

    private class AudioM4aMuxerHolder(private val outputFile: File) {
        private var muxer: MediaMuxer? = null
        var pendingFormat: MediaFormat? = null
        private var trackIndex = -1
        private var lastPtsUs = -1L
        var started = false
            private set
        var samplesWritten = 0
            private set

        fun writeSample(data: ByteBuffer, info: MediaCodec.BufferInfo) {
            if (info.size <= 0) return
            if (!started) {
                val fmt = pendingFormat ?: return
                val created = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                trackIndex = created.addTrack(fmt)
                created.start()
                muxer = created
                started = true
            }
            val active = muxer ?: return
            if (trackIndex < 0) return
            if (lastPtsUs >= 0L && info.presentationTimeUs <= lastPtsUs) {
                info.presentationTimeUs = lastPtsUs + 1L
            }
            lastPtsUs = info.presentationTimeUs
            data.position(info.offset)
            data.limit(info.offset + info.size)
            active.writeSampleData(trackIndex, data, info)
            samplesWritten++
        }

        fun stopAndRelease() {
            val m = muxer
            muxer = null
            val shouldStop = started && samplesWritten > 0
            started = false
            if (m != null) {
                if (shouldStop) runCatching { m.stop() }
                runCatching { m.release() }
            }
        }
    }

    companion object {
        private const val MAX_ENCODED_QUEUE_SIZE = 48
        private const val MAX_INPUT_INDEX_QUEUE = 24

        fun start(
            candidate: CodecCandidate,
            format: MediaFormat,
            outputFile: File,
            ptsState: PipelineCodecState? = null
        ): AsyncAudioEncoderSession {
            val encoderThread = HandlerThread("S5AudioEncoderThread").apply { start() }
            val handler = Handler(encoderThread.looper)
            val encodedQueue = ArrayBlockingQueue<EncodedPacket>(MAX_ENCODED_QUEUE_SIZE)
            val inputIndexQueue = ArrayBlockingQueue<Int>(MAX_INPUT_INDEX_QUEUE)
            val runtimeError = AtomicReference<Throwable?>(null)
            val eosQueued = AtomicBoolean(false)
            val eosWritten = AtomicBoolean(false)
            val cancelled = AtomicBoolean(false)
            val released = AtomicBoolean(false)
            val formatLocked = AtomicBoolean(false)
            val muxerHolder = AudioM4aMuxerHolder(outputFile)

            val codec = try {
                MediaCodec.createByCodecName(candidate.name)
            } catch (e: Exception) {
                encoderThread.quitSafely()
                throw e
            }

            val callback = object : MediaCodec.Callback() {
                override fun onInputBufferAvailable(mc: MediaCodec, index: Int) {
                    if (cancelled.get()) return
                    if (!inputIndexQueue.offer(index) && runtimeError.get() == null) {
                        runtimeError.compareAndSet(null, IllegalStateException("Audio input index queue overflow"))
                    }
                }

                override fun onOutputBufferAvailable(
                    mc: MediaCodec,
                    index: Int,
                    info: MediaCodec.BufferInfo
                ) {
                    try {
                        if (cancelled.get() || runtimeError.get() != null) return
                        val isConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                        val isEos = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        var packet: EncodedPacket? = null

                        if (!isConfig && info.size > 0) {
                            val outBuf = mc.getOutputBuffer(index)
                            if (outBuf != null && info.offset >= 0 && info.offset + info.size <= outBuf.capacity()) {
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                val bytes = ByteArray(info.size)
                                outBuf.get(bytes)
                                packet = EncodedPacket(
                                    data = bytes,
                                    size = info.size,
                                    ptsUs = info.presentationTimeUs.coerceAtLeast(0L),
                                    flags = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME,
                                    isEos = false
                                )
                            }
                        }

                        if (packet != null) {
                            enqueueBounded(encodedQueue, packet, cancelled, runtimeError)
                        }
                        if (isEos && eosQueued.compareAndSet(false, true)) {
                            enqueueBounded(
                                encodedQueue,
                                EncodedPacket(ByteArray(0), 0, info.presentationTimeUs.coerceAtLeast(0L), 0, isEos = true),
                                cancelled,
                                runtimeError
                            )
                        }
                    } catch (e: Exception) {
                        runtimeError.compareAndSet(null, e)
                    } finally {
                        runCatching { mc.releaseOutputBuffer(index, false) }
                    }
                }

                override fun onError(mc: MediaCodec, e: MediaCodec.CodecException) {
                    runtimeError.compareAndSet(null, e)
                }

                override fun onOutputFormatChanged(mc: MediaCodec, outFormat: MediaFormat) {
                    if (!muxerHolder.started && formatLocked.compareAndSet(false, true)) {
                        muxerHolder.pendingFormat = outFormat
                    }
                }
            }

            val muxerThread = Thread({
                val info = MediaCodec.BufferInfo()
                try {
                    while (!cancelled.get() && runtimeError.get() == null) {
                        val packet = encodedQueue.poll(20L, TimeUnit.MILLISECONDS) ?: continue
                        if (packet.isEos) {
                            eosWritten.set(true)
                            break
                        }
                        if (packet.size > 0) {
                            val wrapped = ByteBuffer.wrap(packet.data, 0, packet.size)
                            info.set(0, packet.size, packet.ptsUs, packet.flags)
                            muxerHolder.writeSample(wrapped, info)
                            ptsState?.commitPts(packet.ptsUs)
                        }
                    }
                } catch (_: InterruptedException) {
                    // Normal shutdown during cancellation/release
                } catch (e: Exception) {
                    runtimeError.compareAndSet(null, e)
                }
            }, "S5AudioMuxerThread").apply { isDaemon = true }

            try {
                codec.setCallback(callback, handler)
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                codec.start()
                muxerThread.start()
            } catch (e: Exception) {
                cancelled.set(true)
                runCatching { codec.stop() }
                runCatching { codec.release() }
                runCatching { encoderThread.quitSafely() }
                muxerHolder.stopAndRelease()
                throw e
            }

            return AsyncAudioEncoderSession(
                encoder = codec,
                candidate = candidate,
                encoderThread = encoderThread,
                muxerThread = muxerThread,
                muxerHolder = muxerHolder,
                encodedQueue = encodedQueue,
                inputIndexQueue = inputIndexQueue,
                runtimeError = runtimeError,
                eosQueued = eosQueued,
                eosWritten = eosWritten,
                cancelled = cancelled,
                released = released
            )
        }

        private fun enqueueBounded(
            queue: ArrayBlockingQueue<EncodedPacket>,
            packet: EncodedPacket,
            cancelled: AtomicBoolean,
            runtimeError: AtomicReference<Throwable?>
        ) {
            var attempts = 0
            while (!cancelled.get() && runtimeError.get() == null) {
                if (queue.offer(packet, 10L, TimeUnit.MILLISECONDS)) return
                attempts++
                if (attempts > 500) {
                    runtimeError.compareAndSet(null, IllegalStateException("Encoded audio queue stalled (backpressure timeout)."))
                    return
                }
            }
        }
    }
}
