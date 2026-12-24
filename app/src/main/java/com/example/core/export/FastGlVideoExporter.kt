package com.example.core.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLUtils
import android.opengl.Matrix
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import com.example.core.model.EditorLayer
import com.example.core.model.EditorProject
import com.example.core.model.FilterSettings
import com.example.core.model.LayerType
import com.example.core.service.ClipSpeedCurveService
import com.example.core.service.KeyframeInterpolationService
import com.example.core.service.SelectionService
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Standard Android fast export helpers:
 * 1. Direct MP4 stream-copy (MediaExtractor -> MediaMuxer) when no visual edits are needed.
 * 2. Zero-copy GPU Surface-to-Surface transcode (MediaCodec Decoder -> SurfaceTexture -> EGL/GLES20 -> MediaCodec Encoder)
 *    with per-frame keyframe transform, color filter shader, background, speed curve, and cached static overlays.
 */
object FastGlVideoExporter {

    private const val VIDEO_MIME = "video/avc"
    private const val AUDIO_MIME = "audio/mp4a-latm"

    /**
     * Checks if a single unedited video clip can be stream-copied directly without re-encoding
     * (typically < 0.3s for a 12-second clip with zero quality loss).
     */
    fun canDirectRemuxVideo(
        context: Context,
        project: EditorProject,
        outW: Int,
        outH: Int,
        targetFps: Int = 25,
        targetAudioChannels: Int = 2,
        targetAudioSampleRate: Int = 44_100
    ): EditorLayer? {
        val visibleVisuals = project.layers.filter { !it.isHidden && it.type != LayerType.AUDIO }
        if (visibleVisuals.size != 1) return null
        val videoLayer = visibleVisuals.first()
        if (videoLayer.type != LayerType.VIDEO) return null
        val uriStr = videoLayer.mediaUri ?: return null
        if (videoLayer.startTimeUs > 60_000L) return null
        if (abs(videoLayer.endTimeUs - project.endingPointUs) > 200_000L) return null
        if (videoLayer.mask.hasActiveMasks()) return null
        if (videoLayer.eraserMask.strokes.isNotEmpty()) return null
        if (videoLayer.shadowEffects.shadow.enabled) return null
        if (videoLayer.unifiedEffect?.isActive == true) return null
        if (videoLayer.depthEffect?.isActive == true) return null
        if (videoLayer.embossEffect?.isActive == true) return null
        val hasSpeedEdit = videoLayer.speedCurve.isTimeRemap ||
            abs(videoLayer.speedCurve.durationFactor - 1f) > 0.01f ||
            videoLayer.speedCurve.points.any { abs(it.speed - 1f) > 0.01f }
        if (hasSpeedEdit) return null
        if (!isIdentityFilter(videoLayer.filter)) return null

        val track = project.keyframeTracks[videoLayer.id]
        if (track != null && track.keyframes.isNotEmpty()) return null
        val t = videoLayer.baseTransform
        if (abs(t.positionX) > 1f || abs(t.positionY) > 1f || abs(t.positionZ) > 1f ||
            abs(t.scaleX - 1f) > 0.01f || abs(t.scaleY - 1f) > 0.01f ||
            abs(t.rotationDeg) > 0.5f || t.flipX || t.flipY || t.opacity < 0.995f
        ) return null

        // Verify no separate audio layers exist that require mixing
        val audioLayers = project.layers.filter {
            !it.isHidden && !it.audio.isMuted && it.audio.volume > 0.001f &&
                (it.type == LayerType.AUDIO || it.type == LayerType.VIDEO)
        }
        if (audioLayers.any { it.id != videoLayer.id }) return null
        if (audioLayers.size == 1) {
            val a = audioLayers.first().audio
            if (abs(a.volume - 1f) > 0.02f || a.fadeInSec > 0.01f || a.fadeOutSec > 0.01f) return null
        }

        // Verify source container/codec/aspect matches closely
        val info = probeVideoSource(context, Uri.parse(uriStr)) ?: return null
        val supportedMime = info.mime == VIDEO_MIME || info.mime == "video/hevc"
        if (!supportedMime) return null
        val srcAspect = info.displayWidth.toFloat() / info.displayHeight.toFloat().coerceAtLeast(1f)
        val dstAspect = outW.toFloat() / outH.toFloat().coerceAtLeast(1f)
        if (abs(srcAspect - dstAspect) > 0.06f) return null
        val maxSideMatch = abs(max(info.displayWidth, info.displayHeight) - max(outW, outH)) <= 64
        if (!maxSideMatch) return null
        val fpsOk = info.frameRate <= 0 || abs(info.frameRate - targetFps) <= 1
        if (!fpsOk) return null
        val audioOk = audioLayers.isEmpty() || info.audioMime == null || (
            info.audioMime == AUDIO_MIME &&
                (targetAudioChannels <= 0 || info.audioChannels == targetAudioChannels) &&
                (targetAudioSampleRate <= 0 || info.audioSampleRate == targetAudioSampleRate)
            )
        if (!audioOk) return null

        val colorOk = (info.colorStandard == -1 || info.colorStandard == LockedVideoFormatConfig.COLOR_STANDARD) &&
            (info.colorRange == -1 || info.colorRange == LockedVideoFormatConfig.COLOR_RANGE) &&
            (info.colorTransfer == -1 || info.colorTransfer == LockedVideoFormatConfig.COLOR_TRANSFER)
        if (!colorOk) return null

        return videoLayer
    }

    /**
     * Direct MP4 stream-copy of video (and optional AAC audio) using MediaExtractor -> MediaMuxer.
     * When [outputFd] is supplied (Android 8+), writes directly into MediaStore with zero temp-file copy.
     */
    suspend fun directRemuxVideo(
        context: Context,
        videoLayer: EditorLayer,
        includeAudio: Boolean,
        outputFile: File? = null,
        outputFd: java.io.FileDescriptor? = null,
        onProgress: (Float) -> Unit
    ): Long {
        val uri = Uri.parse(videoLayer.mediaUri!!)
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var started = false
        var allTracksWroteSamples = false
        var durationUs = videoLayer.durationUs.coerceAtLeast(1_000_000L)
        try {
            extractor.setDataSource(context, uri, null)
            var vSrc = -1
            var aSrc = -1
            var rotationHint: Int? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (vSrc < 0 && mime.startsWith("video/")) {
                    vSrc = i
                    if (fmt.containsKey(MediaFormat.KEY_DURATION)) {
                        durationUs = fmt.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(durationUs)
                    }
                    if (fmt.containsKey(MediaFormat.KEY_ROTATION)) {
                        rotationHint = fmt.getInteger(MediaFormat.KEY_ROTATION)
                    }
                } else if (includeAudio && aSrc < 0 && mime == AUDIO_MIME) {
                    aSrc = i
                }
            }
            if (vSrc < 0) error("Video track missing.")
            if (!trackHasAtLeastOneSample(context, uri, vSrc)) {
                error("Video track contains no samples.")
            }
            val activeASrc = if (aSrc >= 0 && trackHasAtLeastOneSample(context, uri, aSrc)) aSrc else -1

            muxer = if (outputFd != null) {
                MediaMuxer(outputFd, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            } else {
                MediaMuxer(outputFile!!.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            }
            if (rotationHint != null) {
                muxer.setOrientationHint(rotationHint)
            }

            extractor.selectTrack(vSrc)
            val vDst = muxer.addTrack(extractor.getTrackFormat(vSrc))
            val aDst = if (activeASrc >= 0) {
                extractor.selectTrack(activeASrc)
                muxer.addTrack(extractor.getTrackFormat(activeASrc))
            } else -1

            muxer.start()
            started = true

            val buffer = ByteBuffer.allocateDirect(1024 * 1024)
            val info = MediaCodec.BufferInfo()
            var lastEmit = 0L
            var videoSamples = 0
            var audioSamples = 0
            var seenVideoKeyframe = false
            var lastVideoPtsUs = -1L
            var lastAudioPtsUs = -1L
            while (true) {
                currentCoroutineContext().ensureActive()
                buffer.clear()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                val srcTrack = extractor.sampleTrackIndex
                val dstTrack = when (srcTrack) {
                    vSrc -> vDst
                    activeASrc -> aDst
                    else -> -1
                }
                if (dstTrack >= 0 && size > 0) {
                    // Map MediaExtractor flags safely so SAMPLE_FLAG_PARTIAL_FRAME (4) never collides with BUFFER_FLAG_END_OF_STREAM (4)
                    val safeFlags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                        MediaCodec.BUFFER_FLAG_KEY_FRAME
                    } else {
                        0
                    }
                    if (dstTrack == vDst) {
                        if (!seenVideoKeyframe) {
                            if (safeFlags == 0) {
                                extractor.advance()
                                continue
                            }
                            seenVideoKeyframe = true
                        }
                        var ptsUs = extractor.sampleTime.coerceAtLeast(0L)
                        if (lastVideoPtsUs >= 0L && ptsUs <= lastVideoPtsUs) ptsUs = lastVideoPtsUs + 1L
                        lastVideoPtsUs = ptsUs
                        info.offset = 0
                        info.size = size
                        info.presentationTimeUs = ptsUs
                        info.flags = safeFlags
                        muxer.writeSampleData(vDst, buffer, info)
                        videoSamples++
                        val now = System.currentTimeMillis()
                        if (now - lastEmit >= 60L) {
                            onProgress((ptsUs.toFloat() / durationUs.toFloat()).coerceIn(0.05f, 0.98f))
                            lastEmit = now
                        }
                    } else {
                        var ptsUs = extractor.sampleTime.coerceAtLeast(0L)
                        if (lastAudioPtsUs >= 0L && ptsUs <= lastAudioPtsUs) ptsUs = lastAudioPtsUs + 1L
                        lastAudioPtsUs = ptsUs
                        info.offset = 0
                        info.size = size
                        info.presentationTimeUs = ptsUs
                        info.flags = safeFlags
                        muxer.writeSampleData(aDst, buffer, info)
                        audioSamples++
                    }
                }
                extractor.advance()
            }
            allTracksWroteSamples = videoSamples > 0 && (aDst < 0 || audioSamples > 0)
            if (videoSamples == 0) error("No video samples written.")
            onProgress(1f)
            return durationUs
        } finally {
            runCatching { extractor.release() }
            if (started && allTracksWroteSamples) {
                runCatching { muxer?.stop() }
            }
            runCatching { muxer?.release() }
        }
    }

    /**
     * Direct AAC stream-copy for MP4 audio track or Audio-Only (.m4a) export (~0.02s).
     */
    fun tryDirectCopyAudioToM4a(
        context: Context,
        uri: Uri,
        maxDurationUs: Long,
        outputFile: File? = null,
        outputFd: java.io.FileDescriptor? = null,
        requiredChannels: Int = -1,
        requiredSampleRate: Int = -1
    ): Boolean {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var started = false
        var samplesWritten = 0
        return try {
            extractor.setDataSource(context, uri, null)
            val aSrc = (0 until extractor.trackCount).firstOrNull { i ->
                extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) == AUDIO_MIME
            } ?: return false
            val fmt = extractor.getTrackFormat(aSrc)
            if (requiredChannels > 0) {
                val ch = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else -1
                if (ch != requiredChannels) return false
            }
            if (requiredSampleRate > 0) {
                val sr = if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else -1
                if (sr != requiredSampleRate) return false
            }
            extractor.selectTrack(aSrc)

            val buffer = ByteBuffer.allocateDirect(512 * 1024)
            buffer.clear()
            val firstSize = extractor.readSampleData(buffer, 0)
            val firstPts = extractor.sampleTime
            // Do not create/start MediaMuxer if there are no valid audio samples in range
            if (firstSize <= 0 || firstPts < 0L || firstPts > maxDurationUs + 100_000L) {
                return false
            }

            muxer = if (outputFd != null) {
                MediaMuxer(outputFd, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            } else {
                MediaMuxer(outputFile!!.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            }
            val aDst = muxer.addTrack(fmt)
            muxer.start()
            started = true

            val info = MediaCodec.BufferInfo()
            val basePtsUs = firstPts.coerceAtLeast(0L)
            var lastPtsUs = -1L
            var pendingSize = firstSize
            var pendingPts = firstPts
            var pendingFlags = extractor.sampleFlags
            while (pendingSize > 0) {
                if (pendingPts > maxDurationUs + 100_000L) break
                var safePts = (pendingPts - basePtsUs).coerceAtLeast(0L)
                if (lastPtsUs >= 0L && safePts <= lastPtsUs) safePts = lastPtsUs + 1L
                lastPtsUs = safePts
                val safeFlags = if ((pendingFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                    MediaCodec.BUFFER_FLAG_KEY_FRAME
                } else {
                    0
                }
                info.offset = 0
                info.size = pendingSize
                info.presentationTimeUs = safePts
                info.flags = safeFlags
                muxer.writeSampleData(aDst, buffer, info)
                samplesWritten++
                if (!extractor.advance()) break
                buffer.clear()
                pendingSize = extractor.readSampleData(buffer, 0)
                pendingPts = extractor.sampleTime
                pendingFlags = extractor.sampleFlags
            }
            samplesWritten > 0
        } catch (_: Exception) {
            outputFile?.delete()
            false
        } finally {
            runCatching { extractor.release() }
            if (started && samplesWritten > 0) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
        }
    }

    /**
     * Fast zero-copy GPU transcode:
     * MediaExtractor -> Hardware Video Decoder -> SurfaceTexture -> EGL/GLES20 -> Hardware H.264 Encoder InputSurface.
     */
    suspend fun transcodeSingleVideoWithGlSurface(
        context: Context,
        project: EditorProject,
        videoLayer: EditorLayer,
        backgroundBitmap: Bitmap?,
        backgroundColorArgb: Int,
        overlayBitmap: Bitmap?,
        outputFile: File,
        outW: Int,
        outH: Int,
        fps: Int,
        bitrateBps: Int,
        previewFrameW: Int,
        previewFrameH: Int,
        progressWeight: Float,
        specSummary: String,
        videoEncoderState: PipelineCodecState = PipelineCodecState(PipelineRole.VIDEO_ENCODER),
        onProgress: (ExportProgressUpdate) -> Unit
    ) {
        val uri = Uri.parse(videoLayer.mediaUri!!)
        val durationUs = project.endingPointUs.coerceAtLeast(1_000_000L)
        val sourceInfo = probeVideoSource(context, uri)
            ?: error("Unable to read source video metadata.")

        val encoderCandidates = HybridCodecSelector.discoverCandidates(VIDEO_MIME, PipelineRole.VIDEO_ENCODER)
        if (encoderCandidates.isEmpty()) {
            throw SurfaceInputUnsupportedException("No H.264 video encoder found on this device.")
        }

        // Run EGL + SurfaceTexture rendering on ONE dedicated GL thread (never hops workers).
        // The encoder callback runs independently on AsyncVideoEncoderSession's HandlerThread.
        val glExecutor = Executors.newSingleThreadExecutor { r ->
            Thread(r, "S5FastGlExportThread").apply { isDaemon = true }
        }
        val glDispatcher = glExecutor.asCoroutineDispatcher()
        try {
            withContext(glDispatcher) {
                var lastEncoderError: Exception? = null
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val encCandidate = videoEncoderState.selectNextCandidate(
                        allCandidates = encoderCandidates,
                        requireSurfaceInput = true
                    ) ?: throw (lastEncoderError ?: SurfaceInputUnsupportedException(
                        "No remaining Surface-capable H.264 encoder available."
                    ))

                    outputFile.delete()
                    videoEncoderState.resetPtsForFreshRestart()

                    val effectiveFps = fps.coerceIn(15, 60)
                    val totalFrames = max(1, ((durationUs.toDouble() / 1_000_000.0) * effectiveFps).roundToInt())
                    val frameDurationUs = 1_000_000L / effectiveFps

                    val encoderSession = try {
                        AsyncVideoEncoderSession.start(
                            candidate = encCandidate,
                            width = outW,
                            height = outH,
                            fps = effectiveFps,
                            bitrateBps = bitrateBps,
                            useSurface = true,
                            outputFile = outputFile,
                            ptsState = videoEncoderState
                        )
                    } catch (ce: kotlinx.coroutines.CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        lastEncoderError = e
                        videoEncoderState.markCandidateFailed(
                            codecName = encCandidate.name,
                            reason = e.message ?: "GL surface encoder init failed",
                            isRuntimeFailure = false
                        )
                        continue
                    }

                    val extractor = MediaExtractor()
                    var decoder: MediaCodec? = null
                    var activeDecoderName: String? = null
                    val decoderState = PipelineCodecState(PipelineRole.VIDEO_DECODER)
                    var decoderCandidates: List<CodecCandidate> = emptyList()
                    var inputFormat: MediaFormat? = null
                    var inputMime: String? = null
                    var decoderSurface: Surface? = null
                    var surfaceTexture: SurfaceTexture? = null
                    var eglHelper: EglSurfaceRenderer? = null
                    var handlerThread: HandlerThread? = null

                    try {
                        val encSurface = encoderSession.inputSurface
                            ?: throw SurfaceInputUnsupportedException("Encoder ${encCandidate.name} returned null Surface.")

                        extractor.setDataSource(context, uri, null)
                        val videoTrackIdx = (0 until extractor.trackCount).firstOrNull {
                            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
                        } ?: error("Video track missing.")
                        extractor.selectTrack(videoTrackIdx)
                        val trackFmt = extractor.getTrackFormat(videoTrackIdx)
                        val trackMime = trackFmt.getString(MediaFormat.KEY_MIME) ?: error("Video MIME missing.")
                        inputFormat = trackFmt
                        inputMime = trackMime
                        decoderCandidates = HybridCodecSelector.discoverCandidates(trackMime, PipelineRole.VIDEO_DECODER)

                        eglHelper = EglSurfaceRenderer(encSurface, outW, outH)
                        eglHelper.initGl(backgroundBitmap, overlayBitmap, videoLayer.filter)

                        handlerThread = HandlerThread("S5FastGlDecoder").apply { start() }
                        val handler = Handler(handlerThread.looper)

                        val frameSync = Object()
                        var frameAvailable = false
                        surfaceTexture = SurfaceTexture(eglHelper.oesTextureId).apply {
                            setDefaultBufferSize(sourceInfo.rawWidth, sourceInfo.rawHeight)
                            setOnFrameAvailableListener({
                                synchronized(frameSync) {
                                    frameAvailable = true
                                    frameSync.notifyAll()
                                }
                            }, handler)
                        }
                        decoderSurface = Surface(surfaceTexture)

                        val selectedDecoder = HybridCodecSelector.createAndConfigureDecoder(
                            mime = trackMime,
                            format = trackFmt,
                            surface = decoderSurface,
                            state = decoderState,
                            allCandidates = decoderCandidates
                        )
                        selectedDecoder.codec.start()
                        decoder = selectedDecoder.codec
                        activeDecoderName = selectedDecoder.candidate.name

                        val decBufInfo = MediaCodec.BufferInfo()
                        var decoderInputDone = false
                        var decoderOutputDone = false
                        var currentDecodedPtsUs = -1L
                        var hasDecodedFrame = false

                        val scaleXFromPreview = outW.toFloat() / previewFrameW.coerceAtLeast(1).toFloat()
                        val scaleYFromPreview = outH.toFloat() / previewFrameH.coerceAtLeast(1).toFloat()
                        val layerDurUs = videoLayer.durationUs.coerceAtLeast(50_000L)
                        val keyframeTrack = project.keyframeTracks[videoLayer.id]
                        val srcAspect = sourceInfo.displayWidth.toFloat() / sourceInfo.displayHeight.toFloat().coerceAtLeast(1f)
                        val dstAspect = outW.toFloat() / outH.toFloat().coerceAtLeast(1f)
                        val startWallMs = System.currentTimeMillis()
                        var lastEmitMs = 0L

                        fun fallbackGlDecoderAt(resumePtsUs: Long, reason: String): Boolean {
                            val fmt = inputFormat ?: return false
                            val mime = inputMime ?: return false
                            val surf = decoderSurface ?: return false
                            activeDecoderName?.let { failedName ->
                                decoderState.markCandidateFailed(failedName, reason, isRuntimeFailure = true)
                            }
                            runCatching { decoder?.stop() }
                            runCatching { decoder?.release() }
                            decoder = null
                            activeDecoderName = null
                            return try {
                                val next = HybridCodecSelector.createAndConfigureDecoder(
                                    mime = mime,
                                    format = fmt,
                                    surface = surf,
                                    state = decoderState,
                                    allCandidates = decoderCandidates
                                )
                                extractor.seekTo(resumePtsUs.coerceAtLeast(0L), MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                                next.codec.start()
                                decoder = next.codec
                                activeDecoderName = next.candidate.name
                                decoderInputDone = false
                                decoderOutputDone = false
                                synchronized(frameSync) { frameAvailable = false }
                                true
                            } catch (_: Exception) {
                                false
                            }
                        }

                        fun awaitFrameAndUpdateTexture(): Boolean {
                            synchronized(frameSync) {
                                val deadline = System.currentTimeMillis() + 1_500L
                                while (!frameAvailable) {
                                    val remaining = deadline - System.currentTimeMillis()
                                    if (remaining <= 0L) return false
                                    runCatching { frameSync.wait(remaining) }
                                }
                                frameAvailable = false
                            }
                            surfaceTexture.updateTexImage()
                            return true
                        }

                        fun feedDecoderInputs(activeDec: MediaCodec) {
                            while (!decoderInputDone) {
                                val inIdx = activeDec.dequeueInputBuffer(0L)
                                if (inIdx < 0) break
                                val inBuf = activeDec.getInputBuffer(inIdx)
                                val sampleSize = if (inBuf != null) extractor.readSampleData(inBuf, 0) else -1
                                if (sampleSize < 0) {
                                    activeDec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    decoderInputDone = true
                                } else {
                                    activeDec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                    extractor.advance()
                                }
                            }
                        }

                        fun decodeNextFrame(minTargetPtsUs: Long): Boolean {
                            var eosWaitLoops = 0
                            var nonOutputLoops = 0
                            while (!decoderOutputDone) {
                                val activeDec = decoder ?: return false
                                try {
                                    feedDecoderInputs(activeDec)
                                    val outIdx = activeDec.dequeueOutputBuffer(decBufInfo, 1_000L)
                                    when {
                                        outIdx >= 0 -> {
                                            eosWaitLoops = 0
                                            nonOutputLoops = 0
                                            val eos = (decBufInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                                            val ptsUs = decBufInfo.presentationTimeUs.coerceAtLeast(0L)
                                            // Prevent duplicate/regressed frames after runtime decoder fallback seek.
                                            if (hasDecodedFrame && ptsUs <= currentDecodedPtsUs && !eos) {
                                                activeDec.releaseOutputBuffer(outIdx, false)
                                                continue
                                            }
                                            val shouldRender = decBufInfo.size > 0 && (ptsUs + 12_000L >= minTargetPtsUs || eos)
                                            currentDecodedPtsUs = ptsUs
                                            activeDec.releaseOutputBuffer(outIdx, shouldRender)
                                            if (eos) decoderOutputDone = true
                                            if (shouldRender && awaitFrameAndUpdateTexture()) {
                                                hasDecodedFrame = true
                                                decoderState.commitPts(ptsUs)
                                                return true
                                            }
                                        }
                                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                                            nonOutputLoops++
                                            if (decoderInputDone) {
                                                eosWaitLoops++
                                                if (eosWaitLoops > 100) {
                                                    decoderOutputDone = true
                                                    break
                                                }
                                            } else if (nonOutputLoops > 1500) {
                                                if (!fallbackGlDecoderAt(decoderState.lastCommittedPtsOrZero(), "decoder stalled")) {
                                                    break
                                                }
                                                nonOutputLoops = 0
                                            }
                                        }
                                        else -> {
                                            nonOutputLoops++
                                            if (nonOutputLoops > 1500) {
                                                decoderOutputDone = true
                                                break
                                            }
                                        }
                                    }
                                } catch (decErr: Exception) {
                                    // Independent Video Decoder fallback — encoder & audio remain untouched!
                                    if (!fallbackGlDecoderAt(decoderState.lastCommittedPtsOrZero(), decErr.message ?: "runtime decode error")) {
                                        decoderOutputDone = true
                                        return false
                                    }
                                }
                            }
                            return false
                        }

                        // Pull the very first decoded frame immediately
                        decodeNextFrame(0L)

                        val activeContext = currentCoroutineContext()
                        val activeCheck: () -> Unit = { activeContext.ensureActive() }
                        for (i in 0 until totalFrames) {
                            activeContext.ensureActive()
                            encoderSession.awaitBackpressure(activeCheck)

                            val outTimeUs = i * frameDurationUs
                            val inLayer = outTimeUs in videoLayer.startTimeUs..videoLayer.endTimeUs

                            if (inLayer) {
                                val remappedUs = ClipSpeedCurveService.remapLayerTimestampUs(
                                    startTimeUs = videoLayer.startTimeUs,
                                    timelineTimeUs = outTimeUs,
                                    speedMode = videoLayer.speedMode,
                                    speedCurve = videoLayer.speedCurve,
                                    effectiveOutputDurationUs = layerDurUs,
                                    trackSpanDurationUs = layerDurUs
                                )
                                val targetSourcePtsUs = (remappedUs - videoLayer.startTimeUs).coerceAtLeast(0L)

                                while (!decoderOutputDone && (!hasDecodedFrame || currentDecodedPtsUs + 12_000L < targetSourcePtsUs)) {
                                    if (!decodeNextFrame(targetSourcePtsUs)) break
                                }

                                val transform = SelectionService.sanitizeTransform(
                                    KeyframeInterpolationService.evaluateTrackAt(
                                        track = keyframeTrack,
                                        timestampUs = remappedUs,
                                        fallbackTransform = videoLayer.baseTransform
                                    )
                                )
                                eglHelper.drawFrame(
                                    surfaceTexture = surfaceTexture,
                                    drawVideo = hasDecodedFrame,
                                    backgroundColorArgb = backgroundColorArgb,
                                    srcAspect = srcAspect,
                                    dstAspect = dstAspect,
                                    transform = transform,
                                    scaleXFromPreview = scaleXFromPreview,
                                    scaleYFromPreview = scaleYFromPreview,
                                    outW = outW,
                                    outH = outH
                                )
                            } else {
                                eglHelper.drawFrame(
                                    surfaceTexture = surfaceTexture,
                                    drawVideo = false,
                                    backgroundColorArgb = backgroundColorArgb,
                                    srcAspect = srcAspect,
                                    dstAspect = dstAspect,
                                    transform = videoLayer.baseTransform,
                                    scaleXFromPreview = scaleXFromPreview,
                                    scaleYFromPreview = scaleYFromPreview,
                                    outW = outW,
                                    outH = outH
                                )
                            }

                            eglHelper.setPresentationTime(outTimeUs * 1000L)
                            eglHelper.swapBuffers()

                            val nowMs = System.currentTimeMillis()
                            if (nowMs - lastEmitMs >= 60L || i == totalFrames - 1) {
                                val elapsedSec = ((nowMs - startWallMs) / 1000f).coerceAtLeast(0.05f)
                                val speedFps = ((i + 1) / elapsedSec).roundToInt()
                                val p = ((i + 1).toFloat() / totalFrames.toFloat()) * progressWeight
                                val modeTag = if (encCandidate.tier == CodecTier.HARDWARE) "HW" else "SW"
                                onProgress(
                                    ExportProgressUpdate(
                                        progress = p.coerceIn(0.04f, progressWeight),
                                        stageLabel = "Exporting (Direct Surface · $modeTag)...",
                                        detailLabel = "Frame ${i + 1} / $totalFrames · ~${speedFps} fps · $specSummary",
                                        currentFrame = i + 1,
                                        totalFrames = totalFrames
                                    )
                                )
                                lastEmitMs = nowMs
                            }
                        }

                        encoderSession.signalEndOfStream((totalFrames * frameDurationUs), activeCheck)
                        encoderSession.awaitCompletion(timeoutMs = 20_000L)
                        return@withContext
                    } catch (ce: kotlinx.coroutines.CancellationException) {
                        encoderSession.cancel()
                        throw ce
                    } catch (encErr: CodecRuntimeFallbackException) {
                        lastEncoderError = encErr
                        videoEncoderState.markCandidateFailed(
                            codecName = encCandidate.name,
                            reason = encErr.message ?: "runtime encoder error",
                            isRuntimeFailure = true
                        )
                        outputFile.delete()
                        // Retry loop switches automatically to next untried Surface-capable encoder (SW).
                    } catch (otherErr: Exception) {
                        lastEncoderError = otherErr
                        videoEncoderState.markCandidateFailed(
                            codecName = encCandidate.name,
                            reason = otherErr.message ?: "GL pipeline error",
                            isRuntimeFailure = true
                        )
                        outputFile.delete()
                    } finally {
                        runCatching { surfaceTexture?.setOnFrameAvailableListener(null) }
                        runCatching { decoder?.stop() }
                        runCatching { decoder?.release() }
                        runCatching { decoderSurface?.release() }
                        runCatching { surfaceTexture?.release() }
                        runCatching { handlerThread?.quitSafely() }
                        runCatching { eglHelper?.release() }
                        encoderSession.release()
                        runCatching { extractor.release() }
                    }
                }
            }
        } finally {
            glDispatcher.close()
            glExecutor.shutdown()
        }
    }

    private fun createSafeSurfaceAvcEncoder(
        width: Int,
        height: Int,
        requestedFps: Int,
        bitrateBps: Int
    ): Pair<MediaCodec, Int> {
        val fpsCandidates = if (requestedFps > 30) listOf(requestedFps, 30) else listOf(requestedFps)
        var lastError: Exception? = null
        for (fps in fpsCandidates) {
            val encoder = try {
                MediaCodec.createEncoderByType(VIDEO_MIME)
            } catch (e: Exception) {
                lastError = e
                continue
            }
            val encoderCaps = runCatching {
                encoder.codecInfo.getCapabilitiesForType(VIDEO_MIME).encoderCapabilities
            }.getOrNull()
            try {
                LockedVideoFormatConfig.configureEncoder(
                    encoder = encoder,
                    width = width,
                    height = height,
                    colorFormat = MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface,
                    bitrateBps = bitrateBps,
                    fps = fps,
                    encoderCaps = encoderCaps
                )
                return encoder to fps
            } catch (e: Exception) {
                lastError = e
                runCatching { encoder.release() }
            }
        }
        throw lastError ?: IllegalStateException("No compatible H.264 Surface encoder found.")
    }

    private fun configureCodecSafe(
        codec: MediaCodec,
        format: MediaFormat,
        surface: Surface?,
        flags: Int
    ) {
        try {
            codec.configure(format, surface, null, flags)
        } catch (_: Exception) {
            codec.reset()
            format.removeKey(MediaFormat.KEY_OPERATING_RATE)
            format.removeKey(MediaFormat.KEY_PRIORITY)
            codec.configure(format, surface, null, flags)
        }
    }

    private fun drainEncoderFast(
        encoder: MediaCodec,
        muxerSession: SingleTrackMuxerSession,
        bufferInfo: MediaCodec.BufferInfo,
        endOfStream: Boolean
    ) {
        var emptyLoops = 0
        var totalIterations = 0
        val timeoutUs = if (endOfStream) 10_000L else 0L
        while (totalIterations < 3000) {
            totalIterations++
            val outIndex = encoder.dequeueOutputBuffer(bufferInfo, timeoutUs)
            when {
                outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                    emptyLoops++
                    if (emptyLoops > 150) break
                }
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    emptyLoops++
                    if (!muxerSession.started && muxerSession.pendingFormat == null) {
                        muxerSession.pendingFormat = encoder.outputFormat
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
                            muxerSession.writeSample(encodedData, bufferInfo)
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

    private fun trackHasAtLeastOneSample(context: Context, uri: Uri, trackIndex: Int): Boolean {
        val probe = MediaExtractor()
        return try {
            probe.setDataSource(context, uri, null)
            probe.selectTrack(trackIndex)
            probe.sampleTrackIndex == trackIndex &&
                (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || probe.sampleSize > 0L)
        } catch (_: Exception) {
            false
        } finally {
            runCatching { probe.release() }
        }
    }

    private fun isIdentityFilter(filter: FilterSettings): Boolean {
        return abs(filter.brightness) < 0.005f &&
            abs(filter.contrast - 1f) < 0.005f &&
            abs(filter.saturation - 1f) < 0.005f &&
            abs(filter.warmth) < 0.005f &&
            abs(filter.coolness) < 0.005f &&
            !filter.blackAndWhite
    }

    private data class VideoSourceInfo(
        val mime: String,
        val audioMime: String?,
        val audioChannels: Int,
        val audioSampleRate: Int,
        val frameRate: Int,
        val rawWidth: Int,
        val rawHeight: Int,
        val displayWidth: Int,
        val displayHeight: Int,
        val colorStandard: Int,
        val colorRange: Int,
        val colorTransfer: Int
    )

    private fun probeVideoSource(context: Context, uri: Uri): VideoSourceInfo? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            var vMime: String? = null
            var aMime: String? = null
            var aChannels = -1
            var aSampleRate = -1
            var vFrameRate = -1
            var colorStandard = -1
            var colorRange = -1
            var colorTransfer = -1
            var w = 0
            var h = 0
            var rotation = 0
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val m = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (vMime == null && m.startsWith("video/")) {
                    vMime = m
                    if (fmt.containsKey(MediaFormat.KEY_WIDTH)) w = fmt.getInteger(MediaFormat.KEY_WIDTH)
                    if (fmt.containsKey(MediaFormat.KEY_HEIGHT)) h = fmt.getInteger(MediaFormat.KEY_HEIGHT)
                    if (fmt.containsKey(MediaFormat.KEY_ROTATION)) rotation = fmt.getInteger(MediaFormat.KEY_ROTATION)
                    if (fmt.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                        vFrameRate = fmt.getInteger(MediaFormat.KEY_FRAME_RATE)
                    }
                    if (fmt.containsKey(MediaFormat.KEY_COLOR_STANDARD)) {
                        colorStandard = fmt.getInteger(MediaFormat.KEY_COLOR_STANDARD)
                    }
                    if (fmt.containsKey(MediaFormat.KEY_COLOR_RANGE)) {
                        colorRange = fmt.getInteger(MediaFormat.KEY_COLOR_RANGE)
                    }
                    if (fmt.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) {
                        colorTransfer = fmt.getInteger(MediaFormat.KEY_COLOR_TRANSFER)
                    }
                } else if (aMime == null && m.startsWith("audio/")) {
                    aMime = m
                    if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) aChannels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) aSampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                }
            }
            if (vMime == null) return null
            if (w <= 0 || h <= 0) {
                val mmr = MediaMetadataRetriever()
                try {
                    mmr.setDataSource(context, uri)
                    w = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                    h = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                    rotation = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: rotation
                } finally {
                    runCatching { mmr.release() }
                }
            }
            if (w <= 0 || h <= 0) return null
            val rotated = rotation == 90 || rotation == 270
            VideoSourceInfo(
                mime = vMime,
                audioMime = aMime,
                audioChannels = aChannels,
                audioSampleRate = aSampleRate,
                frameRate = vFrameRate,
                rawWidth = w,
                rawHeight = h,
                displayWidth = if (rotated) h else w,
                displayHeight = if (rotated) w else h,
                colorStandard = colorStandard,
                colorRange = colorRange,
                colorTransfer = colorTransfer
            )
        } catch (_: Exception) {
            null
        } finally {
            runCatching { extractor.release() }
        }
    }

    /**
     * Minimal, zero-overhead OpenGL ES 2.0 renderer bound directly to MediaCodec's input Surface.
     */
    private class EglSurfaceRenderer(
        private val encoderSurface: Surface,
        private val width: Int,
        private val height: Int
    ) {
        private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

        var oesTextureId: Int = 0
            private set
        private var bgTextureId: Int = 0
        private var overlayTextureId: Int = 0

        private var oesProgram: Int = 0
        private var tex2dProgram: Int = 0

        // Uniform/attribute locations for OES video shader
        private var oesPosLoc = 0
        private var oesTexLoc = 0
        private var oesMvpLoc = 0
        private var oesStMatLoc = 0
        private var oesAlphaLoc = 0
        private var oesFilterLoc = 0 // x=brightness, y=contrast, z=saturation, w=bw
        private var oesTintLoc = 0   // x=warmth, y=coolness

        // Uniform/attribute locations for 2D texture shader (bg/overlay)
        private var texPosLoc = 0
        private var texCoordLoc = 0
        private var texMvpLoc = 0

        private val quadVertices: FloatBuffer
        private val texCoordsOes: FloatBuffer
        private val texCoords2dFlipped: FloatBuffer

        private val mvpMatrix = FloatArray(16)
        private val stMatrix = FloatArray(16)
        private val identityMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }
        private var filterVec = floatArrayOf(0f, 1f, 1f, 0f)
        private var tintVec = floatArrayOf(0f, 0f)

        init {
            val verts = floatArrayOf(
                -1f, -1f,
                1f, -1f,
                -1f, 1f,
                1f, 1f
            )
            val uvOes = floatArrayOf(
                0f, 0f,
                1f, 0f,
                0f, 1f,
                1f, 1f
            )
            val uvFlipped = floatArrayOf(
                0f, 1f,
                1f, 1f,
                0f, 0f,
                1f, 0f
            )
            quadVertices = ByteBuffer.allocateDirect(verts.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
                put(verts); position(0)
            }
            texCoordsOes = ByteBuffer.allocateDirect(uvOes.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
                put(uvOes); position(0)
            }
            texCoords2dFlipped = ByteBuffer.allocateDirect(uvFlipped.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
                put(uvFlipped); position(0)
            }

            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (eglDisplay == EGL14.EGL_NO_DISPLAY) error("EGL display unavailable")
            val version = IntArray(2)
            if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) error("EGL init failed")

            val attribs = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL_RECORDABLE_ANDROID, 1,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            if (!EGL14.eglChooseConfig(eglDisplay, attribs, 0, configs, 0, 1, numConfigs, 0) || configs[0] == null) {
                error("No recordable EGL config")
            }
            val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            eglContext = EGL14.eglCreateContext(eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            if (eglContext == EGL14.EGL_NO_CONTEXT) error("EGL context creation failed")

            val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0], encoderSurface, surfaceAttribs, 0)
            if (eglSurface == EGL14.EGL_NO_SURFACE) error("EGL window surface creation failed")
            if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) error("eglMakeCurrent failed")
        }

        fun initGl(backgroundBitmap: Bitmap?, overlayBitmap: Bitmap?, filter: FilterSettings) {
            oesProgram = buildProgram(OES_VERTEX_SHADER, OES_FRAGMENT_SHADER)
            oesPosLoc = GLES20.glGetAttribLocation(oesProgram, "aPosition")
            oesTexLoc = GLES20.glGetAttribLocation(oesProgram, "aTexCoord")
            oesMvpLoc = GLES20.glGetUniformLocation(oesProgram, "uMvpMatrix")
            oesStMatLoc = GLES20.glGetUniformLocation(oesProgram, "uStMatrix")
            oesAlphaLoc = GLES20.glGetUniformLocation(oesProgram, "uAlpha")
            oesFilterLoc = GLES20.glGetUniformLocation(oesProgram, "uFilter")
            oesTintLoc = GLES20.glGetUniformLocation(oesProgram, "uTint")

            tex2dProgram = buildProgram(TEX2D_VERTEX_SHADER, TEX2D_FRAGMENT_SHADER)
            texPosLoc = GLES20.glGetAttribLocation(tex2dProgram, "aPosition")
            texCoordLoc = GLES20.glGetAttribLocation(tex2dProgram, "aTexCoord")
            texMvpLoc = GLES20.glGetUniformLocation(tex2dProgram, "uMvpMatrix")

            val texIds = IntArray(1)
            GLES20.glGenTextures(1, texIds, 0)
            oesTextureId = texIds[0]
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

            if (backgroundBitmap != null && !backgroundBitmap.isRecycled) {
                bgTextureId = uploadBitmapTexture(backgroundBitmap)
            }
            if (overlayBitmap != null && !overlayBitmap.isRecycled) {
                overlayTextureId = uploadBitmapTexture(overlayBitmap)
            }

            filterVec = floatArrayOf(
                filter.brightness,
                filter.contrast.coerceIn(0.5f, 2f),
                filter.saturation.coerceIn(0f, 2f),
                if (filter.blackAndWhite) 1f else 0f
            )
            tintVec = floatArrayOf(filter.warmth, filter.coolness)

            GLES20.glViewport(0, 0, width, height)
            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        }

        fun drawFrame(
            surfaceTexture: SurfaceTexture,
            drawVideo: Boolean,
            backgroundColorArgb: Int,
            srcAspect: Float,
            dstAspect: Float,
            transform: com.example.core.model.TransformState,
            scaleXFromPreview: Float,
            scaleYFromPreview: Float,
            outW: Int,
            outH: Int
        ) {
            val r = ((backgroundColorArgb shr 16) and 0xFF) / 255f
            val g = ((backgroundColorArgb shr 8) and 0xFF) / 255f
            val b = (backgroundColorArgb and 0xFF) / 255f
            GLES20.glClearColor(r, g, b, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

            if (bgTextureId != 0) {
                draw2dTexture(bgTextureId)
            }

            if (drawVideo) {
                surfaceTexture.getTransformMatrix(stMatrix)
                Matrix.setIdentityM(mvpMatrix, 0)

                val tx = (transform.positionX * scaleXFromPreview * 2f) / outW.toFloat()
                val ty = -(transform.positionY * scaleYFromPreview * 2f) / outH.toFloat()
                Matrix.translateM(mvpMatrix, 0, tx, ty, 0f)
                Matrix.rotateM(mvpMatrix, 0, -transform.rotationDeg, 0f, 0f, 1f)

                val zScale = (1f + transform.positionZ / 1000f).coerceIn(0.15f, 4.0f)
                var coverX = 1f
                var coverY = 1f
                if (srcAspect > dstAspect) {
                    coverX = srcAspect / dstAspect
                } else if (srcAspect < dstAspect) {
                    coverY = dstAspect / srcAspect
                }
                val sx = coverX * transform.scaleX * zScale * (if (transform.flipX) -1f else 1f)
                val sy = coverY * transform.scaleY * zScale * (if (transform.flipY) -1f else 1f)
                Matrix.scaleM(mvpMatrix, 0, sx, sy, 1f)

                GLES20.glUseProgram(oesProgram)
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
                GLES20.glUniformMatrix4fv(oesMvpLoc, 1, false, mvpMatrix, 0)
                GLES20.glUniformMatrix4fv(oesStMatLoc, 1, false, stMatrix, 0)
                GLES20.glUniform1f(oesAlphaLoc, transform.opacity.coerceIn(0f, 1f))
                GLES20.glUniform4f(oesFilterLoc, filterVec[0], filterVec[1], filterVec[2], filterVec[3])
                GLES20.glUniform2f(oesTintLoc, tintVec[0], tintVec[1])

                quadVertices.position(0)
                GLES20.glEnableVertexAttribArray(oesPosLoc)
                GLES20.glVertexAttribPointer(oesPosLoc, 2, GLES20.GL_FLOAT, false, 0, quadVertices)

                texCoordsOes.position(0)
                GLES20.glEnableVertexAttribArray(oesTexLoc)
                GLES20.glVertexAttribPointer(oesTexLoc, 2, GLES20.GL_FLOAT, false, 0, texCoordsOes)

                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            }

            if (overlayTextureId != 0) {
                draw2dTexture(overlayTextureId)
            }
        }

        private fun draw2dTexture(texId: Int) {
            GLES20.glUseProgram(tex2dProgram)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
            GLES20.glUniformMatrix4fv(texMvpLoc, 1, false, identityMatrix, 0)

            quadVertices.position(0)
            GLES20.glEnableVertexAttribArray(texPosLoc)
            GLES20.glVertexAttribPointer(texPosLoc, 2, GLES20.GL_FLOAT, false, 0, quadVertices)

            texCoords2dFlipped.position(0)
            GLES20.glEnableVertexAttribArray(texCoordLoc)
            GLES20.glVertexAttribPointer(texCoordLoc, 2, GLES20.GL_FLOAT, false, 0, texCoords2dFlipped)

            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        }

        private fun uploadBitmapTexture(bitmap: Bitmap): Int {
            val safeBmp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && bitmap.config == Bitmap.Config.HARDWARE) {
                bitmap.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                bitmap
            }
            val ids = IntArray(1)
            GLES20.glGenTextures(1, ids, 0)
            val id = ids[0]
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, safeBmp, 0)
            if (safeBmp !== bitmap && !safeBmp.isRecycled) safeBmp.recycle()
            return id
        }

        fun setPresentationTime(nsecs: Long) {
            EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, nsecs)
        }

        fun swapBuffers() {
            EGL14.eglSwapBuffers(eglDisplay, eglSurface)
        }

        fun release() {
            runCatching {
                val ids = listOf(oesTextureId, bgTextureId, overlayTextureId).filter { it != 0 }.toIntArray()
                if (ids.isNotEmpty()) GLES20.glDeleteTextures(ids.size, ids, 0)
                if (oesProgram != 0) GLES20.glDeleteProgram(oesProgram)
                if (tex2dProgram != 0) GLES20.glDeleteProgram(tex2dProgram)
            }
            runCatching {
                if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                    EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                    if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
                    if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
                    EGL14.eglTerminate(eglDisplay)
                }
            }
            eglDisplay = EGL14.EGL_NO_DISPLAY
            eglContext = EGL14.EGL_NO_CONTEXT
            eglSurface = EGL14.EGL_NO_SURFACE
        }

        private fun buildProgram(vsSrc: String, fsSrc: String): Int {
            val vs = compileShader(GLES20.GL_VERTEX_SHADER, vsSrc)
            val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fsSrc)
            val program = GLES20.glCreateProgram()
            GLES20.glAttachShader(program, vs)
            GLES20.glAttachShader(program, fs)
            GLES20.glLinkProgram(program)
            val linkStatus = IntArray(1)
            GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linkStatus, 0)
            if (linkStatus[0] == 0) {
                val msg = GLES20.glGetProgramInfoLog(program)
                GLES20.glDeleteProgram(program)
                error("GL link failed: $msg")
            }
            GLES20.glDeleteShader(vs)
            GLES20.glDeleteShader(fs)
            return program
        }

        private fun compileShader(type: Int, src: String): Int {
            val shader = GLES20.glCreateShader(type)
            GLES20.glShaderSource(shader, src)
            GLES20.glCompileShader(shader)
            val status = IntArray(1)
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
            if (status[0] == 0) {
                val msg = GLES20.glGetShaderInfoLog(shader)
                GLES20.glDeleteShader(shader)
                error("GL shader compile failed: $msg")
            }
            return shader
        }

        companion object {
            private const val EGL_RECORDABLE_ANDROID = 0x3142

            private const val OES_VERTEX_SHADER = """
                uniform mat4 uMvpMatrix;
                uniform mat4 uStMatrix;
                attribute vec4 aPosition;
                attribute vec4 aTexCoord;
                varying vec2 vTexCoord;
                void main() {
                    gl_Position = uMvpMatrix * aPosition;
                    vTexCoord = (uStMatrix * aTexCoord).xy;
                }
            """

            private const val OES_FRAGMENT_SHADER = """
                #extension GL_OES_EGL_image_external : require
                precision mediump float;
                varying vec2 vTexCoord;
                uniform samplerExternalOES sTexture;
                uniform float uAlpha;
                uniform vec4 uFilter;
                uniform vec2 uTint;
                void main() {
                    vec4 c = texture2D(sTexture, vTexCoord);
                    vec3 rgb = c.rgb;
                    float brightness = uFilter.x * 0.47;
                    float contrast = uFilter.y;
                    float saturation = uFilter.z;
                    float bw = uFilter.w;
                    float warm = uTint.x * 0.12 - uTint.y * 0.10;
                    float cool = uTint.y * 0.12 - uTint.x * 0.06;
                    rgb = (rgb - 0.5) * contrast + 0.5 + brightness;
                    rgb.r += warm;
                    rgb.b += cool;
                    float luma = dot(rgb, vec3(0.299, 0.587, 0.114));
                    float sat = bw > 0.5 ? 0.0 : saturation;
                    rgb = mix(vec3(luma), rgb, sat);
                    gl_FragColor = vec4(clamp(rgb, 0.0, 1.0), c.a * uAlpha);
                }
            """

            private const val TEX2D_VERTEX_SHADER = """
                uniform mat4 uMvpMatrix;
                attribute vec4 aPosition;
                attribute vec4 aTexCoord;
                varying vec2 vTexCoord;
                void main() {
                    gl_Position = uMvpMatrix * aPosition;
                    vTexCoord = aTexCoord.xy;
                }
            """

            private const val TEX2D_FRAGMENT_SHADER = """
                precision mediump float;
                varying vec2 vTexCoord;
                uniform sampler2D sTexture;
                void main() {
                    gl_FragColor = texture2D(sTexture, vTexCoord);
                }
            """
        }
    }
}

/**
 * Single-track [MediaMuxer] session that defers muxer creation, `addTrack`, and `start()` until
 * the very first non-config sample is ready to be written. Guarantees `MPEG4Writer::Track::stop()`
 * is never invoked on an unstarted/empty track when encoding fails early or is cancelled.
 */
internal class SingleTrackMuxerSession(private val outputFile: File) {
    private var muxer: MediaMuxer? = null
    private var trackIndex: Int = -1
    private var lastPtsUs: Long = -1L
    private val writeInfo = MediaCodec.BufferInfo()

    var pendingFormat: MediaFormat? = null
    var started: Boolean = false
        private set
    var samplesWritten: Int = 0
        private set

    fun writeSample(encodedData: ByteBuffer, bufferInfo: MediaCodec.BufferInfo) {
        if (bufferInfo.size <= 0) return
        if (bufferInfo.offset < 0 || bufferInfo.offset + bufferInfo.size > encodedData.capacity()) return

        // Never pass BUFFER_FLAG_END_OF_STREAM / BUFFER_FLAG_CODEC_CONFIG into MediaMuxer.writeSampleData
        val safeFlags = bufferInfo.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME
        if (!started) {
            val fmt = pendingFormat ?: return
            val isVideo = fmt.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            if (isVideo && safeFlags == 0) {
                // Wait for the first keyframe before starting MPEG4Writer video track
                return
            }
            val created = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            trackIndex = created.addTrack(fmt)
            created.start()
            muxer = created
            started = true
        }
        val activeMuxer = muxer ?: return
        if (trackIndex < 0) return

        var ptsUs = bufferInfo.presentationTimeUs.coerceAtLeast(0L)
        if (lastPtsUs >= 0L && ptsUs <= lastPtsUs) {
            ptsUs = lastPtsUs + 1L
        }
        writeInfo.set(bufferInfo.offset, bufferInfo.size, ptsUs, safeFlags)
        encodedData.position(bufferInfo.offset)
        encodedData.limit(bufferInfo.offset + bufferInfo.size)
        activeMuxer.writeSampleData(trackIndex, encodedData, writeInfo)
        lastPtsUs = ptsUs
        samplesWritten++
    }

    fun stopAndRelease() {
        val m = muxer
        muxer = null
        val shouldStop = started && samplesWritten > 0
        started = false
        if (m != null) {
            if (shouldStop) {
                runCatching { m.stop() }
            }
            runCatching { m.release() }
        }
    }
}

