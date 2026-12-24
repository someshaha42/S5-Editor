package com.example.core.export

import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import java.io.File
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Asynchronous H.264 video encoder backed by:
 * - Dedicated encoder callback [HandlerThread]
 * - Non-blocking [MediaCodec.Callback]
 * - Bounded output packet queue ([MAX_ENCODED_QUEUE_SIZE]) with backpressure control
 * - Bounded input buffer index queue (for Software ByteBuffer YUV420 mode)
 * - Dedicated muxer writer thread writing strictly ordered samples into [SingleTrackMuxerSession]
 *
 * Direct Surface is used only when the selected codec explicitly supports `COLOR_FormatSurface`.
 * Never blocks the MediaCodec callback thread on rendering or disk muxing.
 */
internal class AsyncVideoEncoderSession private constructor(
    val encoder: MediaCodec,
    val candidate: CodecCandidate,
    val colorFormat: Int,
    val useSurface: Boolean,
    val inputSurface: Surface?,
    private val encoderThread: HandlerThread,
    private val muxerThread: Thread,
    private val muxerSession: SingleTrackMuxerSession,
    private val encodedQueue: ArrayBlockingQueue<EncodedPacket>,
    private val inputIndexQueue: ArrayBlockingQueue<Int>,
    private val runtimeError: AtomicReference<Throwable?>,
    private val eosQueued: AtomicBoolean,
    private val eosWritten: AtomicBoolean,
    private val cancelled: AtomicBoolean,
    private val released: AtomicBoolean,
    private val formatLocked: AtomicBoolean
) {
    val samplesWritten: Int
        get() = muxerSession.samplesWritten

    fun checkErrorOrThrow(role: PipelineRole = PipelineRole.VIDEO_ENCODER) {
        val err = runtimeError.get() ?: return
        throw CodecRuntimeFallbackException(
            role = role,
            failedCodecName = candidate.name,
            message = "Async video encoder error on ${candidate.name}: ${err.message}",
            cause = err
        )
    }

    /**
     * Bounded backpressure pause for Surface producers so fast rendering cannot build
     * unbounded output queues ahead of the muxer writer thread.
     */
    fun awaitBackpressure(isActiveCheck: () -> Unit) {
        while (encodedQueue.size >= BACKPRESSURE_HIGH_WATER && !cancelled.get()) {
            isActiveCheck()
            checkErrorOrThrow()
            Thread.sleep(2L)
        }
        checkErrorOrThrow()
    }

    /**
     * Obtains the next available async input buffer index for ByteBuffer YUV420 mode.
     * Guarantees each buffer index is consumed at most once.
     */
    fun awaitInputBufferIndex(isActiveCheck: () -> Unit, timeoutMs: Long = 5_000L): Int {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!cancelled.get()) {
            isActiveCheck()
            checkErrorOrThrow()
            val idx = inputIndexQueue.poll(5L, TimeUnit.MILLISECONDS)
            if (idx != null) return idx
            if (System.currentTimeMillis() > deadline) {
                throw CodecRuntimeFallbackException(
                    role = PipelineRole.VIDEO_ENCODER,
                    failedCodecName = candidate.name,
                    message = "Timed out waiting for async video encoder input buffer on ${candidate.name}"
                )
            }
        }
        return -1
    }

    fun signalEndOfStream(lastPtsUs: Long, isActiveCheck: () -> Unit) {
        checkErrorOrThrow()
        if (useSurface) {
            try {
                encoder.signalEndOfInputStream()
            } catch (e: Exception) {
                throw CodecRuntimeFallbackException(
                    role = PipelineRole.VIDEO_ENCODER,
                    failedCodecName = candidate.name,
                    message = "signalEndOfInputStream failed on ${candidate.name}: ${e.message}",
                    cause = e
                )
            }
        } else {
            val eosIndex = awaitInputBufferIndex(isActiveCheck, timeoutMs = 5_000L)
            if (eosIndex >= 0) {
                try {
                    encoder.queueInputBuffer(eosIndex, 0, 0, lastPtsUs.coerceAtLeast(0L), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                } catch (e: Exception) {
                    throw CodecRuntimeFallbackException(
                        role = PipelineRole.VIDEO_ENCODER,
                        failedCodecName = candidate.name,
                        message = "Failed to queue EOS buffer on ${candidate.name}: ${e.message}",
                        cause = e
                    )
                }
            }
        }
    }

    fun awaitCompletion(timeoutMs: Long = 15_000L) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!eosWritten.get() && !cancelled.get()) {
            checkErrorOrThrow()
            if (System.currentTimeMillis() > deadline) {
                throw CodecRuntimeFallbackException(
                    role = PipelineRole.VIDEO_ENCODER,
                    failedCodecName = candidate.name,
                    message = "Timed out draining async video encoder EOS on ${candidate.name}"
                )
            }
            Thread.sleep(4L)
        }
        checkErrorOrThrow()
        muxerThread.join(3_000L)
        checkErrorOrThrow()
        if (muxerSession.samplesWritten == 0) {
            throw CodecRuntimeFallbackException(
                role = PipelineRole.VIDEO_ENCODER,
                failedCodecName = candidate.name,
                message = "Async video encoder ${candidate.name} produced no frames."
            )
        }
    }

    fun cancel() {
        cancelled.set(true)
        encodedQueue.clear()
        inputIndexQueue.clear()
    }

    fun release() {
        if (!released.compareAndSet(false, true)) return
        cancelled.set(true)
        runCatching { encoder.stop() }
        runCatching { encoder.release() }
        runCatching { inputSurface?.release() }
        runCatching { encoderThread.quitSafely() }
        runCatching { muxerThread.interrupt() }
        runCatching { muxerThread.join(1_500L) }
        runCatching { encoderThread.join(1_500L) }
        muxerSession.stopAndRelease()
        encodedQueue.clear()
        inputIndexQueue.clear()
    }

    companion object {
        private const val MAX_ENCODED_QUEUE_SIZE = 32
        private const val BACKPRESSURE_HIGH_WATER = 24
        private const val MAX_INPUT_INDEX_QUEUE = 24

        /**
         * Creates, configures (with async callbacks on a dedicated HandlerThread), and starts
         * a video encoder for the given [candidate] while preserving all locked video parameters
         * (25 FPS, 5 Mbps, VBR, GOP 5s, 8-bit YUV420, BT.709 SDR, Limited 16-235).
         */
        fun start(
            candidate: CodecCandidate,
            width: Int,
            height: Int,
            fps: Int,
            bitrateBps: Int,
            useSurface: Boolean,
            outputFile: File,
            ptsState: PipelineCodecState? = null
        ): AsyncVideoEncoderSession {
            if (useSurface && !candidate.supportsSurfaceInput) {
                throw SurfaceInputUnsupportedException(
                    "Codec ${candidate.name} does not support COLOR_FormatSurface input."
                )
            }

            val caps = runCatching {
                HybridCodecSelector.getCodecInfoByName(candidate.name)
                    ?.getCapabilitiesForType(LockedVideoFormatConfig.VIDEO_MIME)
            }.getOrNull()

            val colorFormat = if (useSurface) {
                android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface
            } else {
                HybridCodecSelector.selectYuv420ColorFormat(caps)
                    ?: throw IllegalStateException("No 8-bit YUV420 color format on ${candidate.name}")
            }

            val encoderThread = HandlerThread("S5VideoEncoderThread").apply { start() }
            val handler = Handler(encoderThread.looper)
            val encodedQueue = ArrayBlockingQueue<EncodedPacket>(MAX_ENCODED_QUEUE_SIZE)
            val inputIndexQueue = ArrayBlockingQueue<Int>(MAX_INPUT_INDEX_QUEUE)
            val runtimeError = AtomicReference<Throwable?>(null)
            val eosQueued = AtomicBoolean(false)
            val eosWritten = AtomicBoolean(false)
            val cancelled = AtomicBoolean(false)
            val released = AtomicBoolean(false)
            val formatLocked = AtomicBoolean(false)
            val muxerSession = SingleTrackMuxerSession(outputFile)

            val codec = try {
                MediaCodec.createByCodecName(candidate.name)
            } catch (e: Exception) {
                encoderThread.quitSafely()
                throw e
            }

            val callback = object : MediaCodec.Callback() {
                override fun onInputBufferAvailable(mc: MediaCodec, index: Int) {
                    if (cancelled.get() || useSurface) return
                    if (!inputIndexQueue.offer(index)) {
                        // Bounded guard: drop signal safely only during shutdown/error
                        if (runtimeError.get() == null && !cancelled.get()) {
                            runtimeError.compareAndSet(null, IllegalStateException("Video input index queue overflow"))
                        }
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
                        var copiedPacket: EncodedPacket? = null

                        if (!isConfig && info.size > 0) {
                            val outBuf = mc.getOutputBuffer(index)
                            if (outBuf != null && info.offset >= 0 && info.offset + info.size <= outBuf.capacity()) {
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                val bytes = ByteArray(info.size)
                                outBuf.get(bytes)
                                val safeFlags = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME
                                copiedPacket = EncodedPacket(
                                    data = bytes,
                                    size = info.size,
                                    ptsUs = info.presentationTimeUs.coerceAtLeast(0L),
                                    flags = safeFlags,
                                    isEos = false
                                )
                            }
                        }

                        if (copiedPacket != null) {
                            enqueueBounded(encodedQueue, copiedPacket, cancelled, runtimeError)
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

                override fun onOutputFormatChanged(mc: MediaCodec, format: MediaFormat) {
                    // Create track format once; never overwrite after muxer starts.
                    if (!muxerSession.started && formatLocked.compareAndSet(false, true)) {
                        muxerSession.pendingFormat = format
                    }
                }
            }

            val muxerThread = Thread({
                val bufInfo = MediaCodec.BufferInfo()
                try {
                    while (!cancelled.get() && runtimeError.get() == null) {
                        val packet = encodedQueue.poll(20L, TimeUnit.MILLISECONDS) ?: continue
                        if (packet.isEos) {
                            eosWritten.set(true)
                            break
                        }
                        if (packet.size > 0) {
                            val wrapped = java.nio.ByteBuffer.wrap(packet.data, 0, packet.size)
                            bufInfo.set(0, packet.size, packet.ptsUs, packet.flags)
                            muxerSession.writeSample(wrapped, bufInfo)
                            ptsState?.commitPts(packet.ptsUs)
                        }
                    }
                } catch (_: InterruptedException) {
                    // Normal shutdown during cancellation/release
                } catch (e: Exception) {
                    runtimeError.compareAndSet(null, e)
                } finally {
                    if (runtimeError.get() != null) {
                        eosWritten.set(false)
                    }
                }
            }, "S5VideoMuxerThread").apply { isDaemon = true }

            var inputSurface: Surface? = null
            try {
                codec.setCallback(callback, handler)
                LockedVideoFormatConfig.configureEncoder(
                    encoder = codec,
                    width = width,
                    height = height,
                    colorFormat = colorFormat,
                    bitrateBps = bitrateBps,
                    fps = fps,
                    encoderCaps = caps?.encoderCapabilities
                )
                if (useSurface) {
                    inputSurface = codec.createInputSurface()
                }
                codec.start()
                muxerThread.start()
            } catch (e: Exception) {
                cancelled.set(true)
                runCatching { codec.stop() }
                runCatching { codec.release() }
                runCatching { inputSurface?.release() }
                runCatching { encoderThread.quitSafely() }
                muxerSession.stopAndRelease()
                throw e
            }

            return AsyncVideoEncoderSession(
                encoder = codec,
                candidate = candidate,
                colorFormat = colorFormat,
                useSurface = useSurface,
                inputSurface = inputSurface,
                encoderThread = encoderThread,
                muxerThread = muxerThread,
                muxerSession = muxerSession,
                encodedQueue = encodedQueue,
                inputIndexQueue = inputIndexQueue,
                runtimeError = runtimeError,
                eosQueued = eosQueued,
                eosWritten = eosWritten,
                cancelled = cancelled,
                released = released,
                formatLocked = formatLocked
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
                    runtimeError.compareAndSet(null, IllegalStateException("Encoded video queue stalled (backpressure timeout)."))
                    return
                }
            }
        }
    }
}
