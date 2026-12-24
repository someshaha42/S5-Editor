package com.example.core.export

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.core.model.CanvasBackgroundMode
import com.example.core.model.CanvasExportBackground
import com.example.core.model.DrawingLayerData
import com.example.core.model.EditorLayer
import com.example.core.model.EditorProject
import com.example.core.model.EffectPlacement
import com.example.core.model.ExportFormatOption
import com.example.core.model.FilterSettings
import com.example.core.model.LayerType
import com.example.core.model.ProjectExportConfig
import com.example.core.model.TextAlignMode
import com.example.core.model.TextCaseMode
import com.example.core.service.ClipSpeedCurveService
import com.example.core.service.KeyframeInterpolationService
import com.example.core.service.SelectionService
import com.example.features.drawing.DrawingCanvasEngine
import com.example.features.editor.LayerEraserMaskRenderer
import com.example.features.editor.LayerMaskRenderer
import com.example.features.panels.findCanvasReferenceLayer
import com.example.features.panels.tools.EmbossLayerSourceLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Live UI state for the full-screen export flow inside [com.example.features.panels.ProjectSettingsExportPanel].
 */
sealed interface ExportState {
    data object Idle : ExportState

    data class Running(
        val format: ExportFormatOption,
        val progress: Float,
        val stageLabel: String,
        val detailLabel: String,
        val currentFrame: Int = 0,
        val totalFrames: Int = 0,
        val startedAtMillis: Long = System.currentTimeMillis()
    ) : ExportState

    data class Success(
        val format: ExportFormatOption,
        val uri: Uri?,
        val displayName: String,
        val galleryFolder: String,
        val specSummary: String,
        val fileSizeLabel: String,
        val durationLabel: String?,
        val mimeType: String,
        val previewBitmap: Bitmap? = null
    ) : ExportState

    data class Error(
        val format: ExportFormatOption,
        val message: String
    ) : ExportState
}

data class ExportProgressUpdate(
    val progress: Float,
    val stageLabel: String,
    val detailLabel: String,
    val currentFrame: Int = 0,
    val totalFrames: Int = 0
)

data class ExportOutputResult(
    val uri: Uri?,
    val displayName: String,
    val galleryFolder: String,
    val specSummary: String,
    val sizeBytes: Long,
    val sizeMb: Float,
    val mimeType: String,
    val durationLabel: String?,
    val previewBitmap: Bitmap?
) {
    val fileSizeLabel: String
        get() = ProjectMediaExporter.formatFileSize(sizeBytes)
}

/**
 * Real on-device exporter producing playable H.264/AVC MP4 video (+ optional AAC-LC audio) saved in Movies/S5Editor via MediaStore.
 */
object ProjectMediaExporter {

    private const val GALLERY_ALBUM = "S5Editor"
    private const val VIDEO_MIME = "video/avc"
    private const val AUDIO_MIME = "audio/mp4a-latm"

    fun resolveExportDimensions(
        aspectRatio: Float,
        config: ProjectExportConfig
    ): Pair<Int, Int> {
        val ratio = aspectRatio.coerceIn(0.3f, 3.0f)
        val longTarget = max(config.widthPx, config.heightPx).coerceIn(320, 3840)
        val shortTarget = min(config.widthPx, config.heightPx).coerceIn(240, 2160)
        val rawW: Float
        val rawH: Float
        if (ratio >= 1f) {
            rawW = longTarget.toFloat()
            rawH = rawW / ratio
        } else {
            // Preserve crisp portrait resolution inside the configured resolution budget
            val maxHeightForPortrait = max(longTarget, (shortTarget / ratio).roundToInt().coerceAtMost(longTarget))
            rawH = maxHeightForPortrait.toFloat()
            rawW = rawH * ratio
        }
        val evenW = (rawW.roundToInt().coerceAtLeast(64) + 1) and 1.inv()
        val evenH = (rawH.roundToInt().coerceAtLeast(64) + 1) and 1.inv()
        return evenW to evenH
    }

    fun formatFileSize(bytes: Long): String {
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024f)
            else -> String.format(Locale.US, "%.2f MB", bytes / (1024f * 1024f))
        }
    }

    fun formatDuration(durationUs: Long): String {
        val totalSec = (durationUs / 1_000_000L).coerceAtLeast(0L)
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        return String.format(Locale.US, "%02d:%02d", mins, secs)
    }

    private fun buildFileName(projectName: String, ext: String): String {
        val clean = projectName
            .replace(Regex("[^A-Za-z0-9_-]"), "_")
            .trim('_')
            .ifBlank { "S5Project" }
            .take(24)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return "${clean}_${stamp}.$ext"
    }

    /**
     * Renders every real timeline frame + mixes optional audio into a playable H.264 MP4 saved in Movies/S5Editor.
     */
    suspend fun exportMp4Video(
        context: Context,
        project: EditorProject,
        previewFrameWidthPx: Int,
        previewFrameHeightPx: Int,
        fallbackPreviewBitmap: Bitmap?,
        onProgress: (ExportProgressUpdate) -> Unit
    ): ExportOutputResult = withContext(Dispatchers.Default) {
        currentCoroutineContext().ensureActive()
        val config = project.exportConfig
        val (outW, outH) = resolveExportDimensions(project.resolvedAspectRatio(), config)
        val fps = config.frameRate.coerceIn(15, 60)
        val bitrateBps = (config.videoBitrateMbps * 1_000_000f).roundToInt().coerceIn(500_000, 40_000_000)
        val targetChannels = if (config.audioChannels.equals("Mono", ignoreCase = true)) 1 else 2
        val targetSampleRateHz = if (config.sampleRateKhz == 44) {
            ProjectExportConfig.DEFAULT_SAMPLE_RATE_HZ
        } else {
            (config.sampleRateKhz * 1000).coerceIn(16_000, 48_000)
        }
        val durationUs = project.endingPointUs.coerceAtLeast(1_000_000L)
        val totalFrames = max(1, ((durationUs.toDouble() / 1_000_000.0) * fps).roundToInt())
        val frameDurationUs = 1_000_000L / fps
        val specSummary = "$outW × $outH · $fps FPS · ${config.videoBitrateLabel} · ${config.audioBitrateLabel} · ${config.sampleRateLabel} · ${config.audioChannels}"

        val tempVideoOnly = File(context.cacheDir, "s5_vid_${System.currentTimeMillis()}.mp4")
        val tempAudioFile = File(context.cacheDir, "s5_aud_${System.currentTimeMillis()}.m4a")
        val tempFinalFile = File(context.cacheDir, buildFileName(project.name, "mp4"))

        val exportFingerprint = ExportCacheStore.computeFingerprint(project)

        var thumbnail: Bitmap? = null
        try {
            // FAST PATH 0: No project changes since last export -> copy cached MP4 directly without re-rendering!
            val cachedEntry = ExportCacheStore.findMatchingCachedFile(context, project.id, exportFingerprint)
            if (cachedEntry != null) {
                val copyResult = runCatching {
                    val fileName = tempFinalFile.name
                    onProgress(
                        ExportProgressUpdate(
                            progress = 0.35f,
                            stageLabel = "Copying previous export...",
                            detailLabel = "No edits detected · $specSummary",
                            currentFrame = 0,
                            totalFrames = totalFrames
                        )
                    )
                    val savedUri = saveFileToMediaStore(
                        context = context,
                        sourceFile = cachedEntry.mp4File,
                        displayName = fileName,
                        mimeType = "video/mp4",
                        relativeFolder = Environment.DIRECTORY_MOVIES + "/$GALLERY_ALBUM",
                        mediaType = MediaStoreType.VIDEO
                    )
                    val sizeBytes = cachedEntry.mp4File.length().coerceAtLeast(1L)
                    val thumb = fallbackPreviewBitmap?.let { createThumbnail(it, 720) }
                        ?: grabQuickVideoThumbnail(cachedEntry.mp4File)
                    onProgress(
                        ExportProgressUpdate(
                            progress = 1f,
                            stageLabel = "Copied to Gallery!",
                            detailLabel = fileName,
                            currentFrame = totalFrames,
                            totalFrames = totalFrames
                        )
                    )
                    ExportOutputResult(
                        uri = savedUri,
                        displayName = fileName,
                        galleryFolder = "Movies/$GALLERY_ALBUM",
                        specSummary = cachedEntry.specSummary.ifBlank { specSummary },
                        sizeBytes = sizeBytes,
                        sizeMb = sizeBytes / (1024f * 1024f),
                        mimeType = "video/mp4",
                        durationLabel = formatDuration(cachedEntry.durationUs),
                        previewBitmap = thumb
                    )
                }.getOrElse { err ->
                    if (err is kotlinx.coroutines.CancellationException) throw err
                    ExportCacheStore.deleteProjectCache(context, project.id)
                    null
                }
                if (copyResult != null) {
                    return@withContext copyResult
                }
            }

            // FAST PATH 1: Direct MP4 stream-copy to local file, then publish safely to MediaStore
            val directRemuxLayer = FastGlVideoExporter.canDirectRemuxVideo(
                context = context,
                project = project,
                outW = outW,
                outH = outH,
                targetFps = fps,
                targetAudioChannels = targetChannels,
                targetAudioSampleRate = targetSampleRateHz
            )
            if (directRemuxLayer != null) {
                val includeAudio = !directRemuxLayer.audio.isMuted && directRemuxLayer.audio.volume > 0.001f
                onProgress(
                    ExportProgressUpdate(
                        progress = 0.08f,
                        stageLabel = "Fast exporting MP4...",
                        detailLabel = specSummary,
                        currentFrame = 0,
                        totalFrames = totalFrames
                    )
                )
                val fileName = tempFinalFile.name
                var actualDurUs = durationUs
                val remuxOk = try {
                    actualDurUs = FastGlVideoExporter.directRemuxVideo(
                        context = context,
                        videoLayer = directRemuxLayer,
                        includeAudio = includeAudio,
                        outputFile = tempFinalFile,
                        outputFd = null,
                        onProgress = { p ->
                            onProgress(
                                ExportProgressUpdate(
                                    progress = 0.08f + p * 0.84f,
                                    stageLabel = "Fast exporting MP4...",
                                    detailLabel = "${(p * 100f).roundToInt()}% · $specSummary",
                                    currentFrame = (p * totalFrames).roundToInt(),
                                    totalFrames = totalFrames
                                )
                            )
                        }
                    )
                    tempFinalFile.exists() && tempFinalFile.length() > 0L
                } catch (remuxErr: Exception) {
                    if (remuxErr is kotlinx.coroutines.CancellationException) throw remuxErr
                    tempFinalFile.delete()
                    false
                }
                if (remuxOk) {
                    val savedUri = saveFileToMediaStore(
                        context = context,
                        sourceFile = tempFinalFile,
                        displayName = fileName,
                        mimeType = "video/mp4",
                        relativeFolder = Environment.DIRECTORY_MOVIES + "/$GALLERY_ALBUM",
                        mediaType = MediaStoreType.VIDEO
                    )
                    ExportCacheStore.saveCachedExport(
                        context = context,
                        projectId = project.id,
                        fingerprint = exportFingerprint,
                        sourceMp4 = tempFinalFile,
                        specSummary = specSummary,
                        durationUs = actualDurUs
                    )
                    val sizeBytes = tempFinalFile.length().coerceAtLeast(1L)
                    thumbnail = fallbackPreviewBitmap?.let { createThumbnail(it, 720) }
                    onProgress(
                        ExportProgressUpdate(
                            progress = 1f,
                            stageLabel = "Saved to Gallery!",
                            detailLabel = fileName,
                            currentFrame = totalFrames,
                            totalFrames = totalFrames
                        )
                    )
                    return@withContext ExportOutputResult(
                        uri = savedUri,
                        displayName = fileName,
                        galleryFolder = "Movies/$GALLERY_ALBUM",
                        specSummary = specSummary,
                        sizeBytes = sizeBytes,
                        sizeMb = sizeBytes / (1024f * 1024f),
                        mimeType = "video/mp4",
                        durationLabel = formatDuration(actualDurUs),
                        previewBitmap = thumbnail
                    )
                }
            }

            onProgress(
                ExportProgressUpdate(
                    progress = 0.03f,
                    stageLabel = "Preparing hardware encoder...",
                    detailLabel = specSummary,
                    currentFrame = 0,
                    totalFrames = totalFrames
                )
            )

            val audioSources = collectAudioLayers(context, project)
            val hasAudio = audioSources.isNotEmpty()
            val videoProgressWeight = if (hasAudio) 0.86f else 0.94f
            val videoTarget = if (hasAudio) tempVideoOnly else tempFinalFile

            val renderer = ProjectFrameRenderer(
                context = context,
                project = project,
                outW = outW,
                outH = outH,
                previewFrameW = previewFrameWidthPx.coerceAtLeast(1),
                previewFrameH = previewFrameHeightPx.coerceAtLeast(1),
                fallbackPreviewBitmap = fallbackPreviewBitmap
            )

            var videoEncodingFinished = false

            // Run audio copy/encode in PARALLEL with GPU video encoding so audio adds ~0ms wall time!
            val audioReady: Boolean = coroutineScope {
                val audioDeferred = if (hasAudio) {
                    async(Dispatchers.IO) {
                        runCatching {
                            val singleAudio = audioSources.singleOrNull()
                            val canCopyAudio = singleAudio != null &&
                                singleAudio.layer.startTimeUs <= 60_000L &&
                                abs(singleAudio.layer.audio.volume - 1f) < 0.02f &&
                                singleAudio.layer.audio.fadeInSec < 0.01f &&
                                singleAudio.layer.audio.fadeOutSec < 0.01f

                            val copied = canCopyAudio && FastGlVideoExporter.tryDirectCopyAudioToM4a(
                                context = context,
                                uri = singleAudio!!.uri,
                                maxDurationUs = durationUs,
                                outputFile = tempAudioFile,
                                requiredChannels = targetChannels,
                                requiredSampleRate = targetSampleRateHz
                            )
                            if (!copied) {
                                encodeAudioMixToM4a(
                                    context = context,
                                    audioLayers = audioSources,
                                    projectDurationUs = durationUs,
                                    config = config,
                                    outputFile = tempAudioFile,
                                    onAudioProgress = { audioFrac ->
                                        if (videoEncodingFinished) {
                                            val mapped = (0.86f + audioFrac.coerceIn(0f, 1f) * 0.05f).coerceIn(0.86f, 0.91f)
                                            onProgress(
                                                ExportProgressUpdate(
                                                    progress = mapped,
                                                    stageLabel = "Finalizing audio...",
                                                    detailLabel = "${(audioFrac.coerceIn(0f, 1f) * 100f).roundToInt()}% · $specSummary",
                                                    currentFrame = totalFrames,
                                                    totalFrames = totalFrames
                                                )
                                            )
                                        }
                                    }
                                )
                            }
                            tempAudioFile.exists() && tempAudioFile.length() > 0L
                        }.getOrElse { err ->
                            if (err is kotlinx.coroutines.CancellationException) throw err
                            false
                        }
                    }
                } else null

                try {
                    // FAST PATH 2: Hardware MediaCodec Decoder -> SurfaceTexture -> EGL/GLES20 -> Hardware H.264 Encoder
                    val glVideoLayer = renderer.findSingleFastGlVideoLayer()
                    var usedFastGl = false
                    if (glVideoLayer != null) {
                        val (bgBitmap, bgColor) = renderer.prepareBackgroundForGl()
                        val overlayBitmap = renderer.prepareStaticOverlayForGl(glVideoLayer.id)
                        try {
                            FastGlVideoExporter.transcodeSingleVideoWithGlSurface(
                                context = context,
                                project = project,
                                videoLayer = glVideoLayer,
                                backgroundBitmap = bgBitmap,
                                backgroundColorArgb = bgColor,
                                overlayBitmap = overlayBitmap,
                                outputFile = videoTarget,
                                outW = outW,
                                outH = outH,
                                fps = fps,
                                bitrateBps = bitrateBps,
                                previewFrameW = previewFrameWidthPx.coerceAtLeast(1),
                                previewFrameH = previewFrameHeightPx.coerceAtLeast(1),
                                progressWeight = videoProgressWeight,
                                specSummary = specSummary,
                                onProgress = onProgress
                            )
                            usedFastGl = videoTarget.exists() && videoTarget.length() > 0L
                        } catch (glErr: Exception) {
                            if (glErr is kotlinx.coroutines.CancellationException) throw glErr
                            videoTarget.delete()
                            usedFastGl = false
                        } finally {
                            if (overlayBitmap != null && !overlayBitmap.isRecycled) overlayBitmap.recycle()
                        }
                    }

                    // FALLBACK PATH: Optimized Surface / YUV420 encoding for multi-video, masked video, or static scenes
                    if (!usedFastGl) {
                        thumbnail = encodeVideoTrack(
                            outputFile = videoTarget,
                            width = outW,
                            height = outH,
                            fps = fps,
                            bitrateBps = bitrateBps,
                            totalFrames = totalFrames,
                            frameDurationUs = frameDurationUs,
                            renderer = renderer,
                            specSummary = specSummary,
                            progressWeight = videoProgressWeight,
                            onProgress = onProgress
                        )
                    }
                } finally {
                    renderer.release()
                }

                videoEncodingFinished = true
                if (audioDeferred != null && !audioDeferred.isCompleted) {
                    onProgress(
                        ExportProgressUpdate(
                            progress = 0.87f,
                            stageLabel = "Finalizing audio...",
                            detailLabel = specSummary,
                            currentFrame = totalFrames,
                            totalFrames = totalFrames
                        )
                    )
                }
                audioDeferred?.await() ?: false
            }

            currentCoroutineContext().ensureActive()
            val fileName = tempFinalFile.name
            val (savedUri, sizeBytes) = if (hasAudio && audioReady) {
                onProgress(
                    ExportProgressUpdate(
                        progress = 0.92f,
                        stageLabel = "Muxing & saving to Gallery...",
                        detailLabel = "Movies/$GALLERY_ALBUM",
                        currentFrame = totalFrames,
                        totalFrames = totalFrames
                    )
                )
                muxVideoAndAudio(tempVideoOnly, tempAudioFile, outputFile = tempFinalFile, outputFd = null)
                val uri = saveFileToMediaStore(
                    context = context,
                    sourceFile = tempFinalFile,
                    displayName = fileName,
                    mimeType = "video/mp4",
                    relativeFolder = Environment.DIRECTORY_MOVIES + "/$GALLERY_ALBUM",
                    mediaType = MediaStoreType.VIDEO
                )
                ExportCacheStore.saveCachedExport(
                    context = context,
                    projectId = project.id,
                    fingerprint = exportFingerprint,
                    sourceMp4 = tempFinalFile,
                    specSummary = specSummary,
                    durationUs = durationUs
                )
                uri to tempFinalFile.length().coerceAtLeast(1L)
            } else {
                val src = if (hasAudio) tempVideoOnly else tempFinalFile
                onProgress(
                    ExportProgressUpdate(
                        progress = 0.95f,
                        stageLabel = "Saving to Gallery...",
                        detailLabel = "Movies/$GALLERY_ALBUM",
                        currentFrame = totalFrames,
                        totalFrames = totalFrames
                    )
                )
                val uri = saveFileToMediaStore(
                    context = context,
                    sourceFile = src,
                    displayName = fileName,
                    mimeType = "video/mp4",
                    relativeFolder = Environment.DIRECTORY_MOVIES + "/$GALLERY_ALBUM",
                    mediaType = MediaStoreType.VIDEO
                )
                ExportCacheStore.saveCachedExport(
                    context = context,
                    projectId = project.id,
                    fingerprint = exportFingerprint,
                    sourceMp4 = src,
                    specSummary = specSummary,
                    durationUs = durationUs
                )
                uri to src.length().coerceAtLeast(1L)
            }

            if (thumbnail == null) {
                thumbnail = fallbackPreviewBitmap?.let { createThumbnail(it, 720) }
            }

            onProgress(
                ExportProgressUpdate(
                    progress = 1f,
                    stageLabel = "Saved to Gallery!",
                    detailLabel = fileName,
                    currentFrame = totalFrames,
                    totalFrames = totalFrames
                )
            )

            ExportOutputResult(
                uri = savedUri,
                displayName = fileName,
                galleryFolder = "Movies/$GALLERY_ALBUM",
                specSummary = specSummary,
                sizeBytes = sizeBytes,
                sizeMb = sizeBytes / (1024f * 1024f),
                mimeType = "video/mp4",
                durationLabel = formatDuration(durationUs),
                previewBitmap = thumbnail
            )
        } finally {
            tempVideoOnly.delete()
            tempAudioFile.delete()
            tempFinalFile.delete()
        }
    }

    // ---- Video Encoding (Surface first, YUV420 byte-buffer fallback for universal compatibility) ----

    private suspend fun encodeVideoTrack(
        outputFile: File,
        width: Int,
        height: Int,
        fps: Int,
        bitrateBps: Int,
        totalFrames: Int,
        frameDurationUs: Long,
        renderer: ProjectFrameRenderer,
        specSummary: String,
        progressWeight: Float,
        onProgress: (ExportProgressUpdate) -> Unit
    ): Bitmap? {
        return try {
            encodeVideoWithSurface(
                outputFile, width, height, fps, bitrateBps, totalFrames,
                frameDurationUs, renderer, specSummary, progressWeight, onProgress
            )
        } catch (surfaceErr: Exception) {
            if (surfaceErr is kotlinx.coroutines.CancellationException) throw surfaceErr
            outputFile.delete()
            encodeVideoWithByteBuffers(
                outputFile, width, height, fps, bitrateBps, totalFrames,
                frameDurationUs, renderer, specSummary, progressWeight, onProgress
            )
        }
    }

    private suspend fun encodeVideoWithSurface(
        outputFile: File,
        width: Int,
        height: Int,
        fps: Int,
        bitrateBps: Int,
        totalFrames: Int,
        frameDurationUs: Long,
        renderer: ProjectFrameRenderer,
        specSummary: String,
        progressWeight: Float,
        onProgress: (ExportProgressUpdate) -> Unit
    ): Bitmap? {
        val (encoder, effectiveFps) = createCompatibleAvcEncoder(
            width = width,
            height = height,
            requestedFps = fps,
            bitrateBps = bitrateBps,
            useSurface = true
        ).let { it.encoder to it.fps }
        val effectiveTotalFrames = if (effectiveFps == fps) {
            totalFrames
        } else {
            max(1, ((totalFrames.toLong() * frameDurationUs) / 1_000_000.0 * effectiveFps).roundToInt())
        }
        val effectiveFrameDurUs = 1_000_000L / effectiveFps
        val inputSurface = encoder.createInputSurface()
        val muxerSession = SingleTrackMuxerSession(outputFile)
        val bufferInfo = MediaCodec.BufferInfo()
        val frameBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val frameCanvas = Canvas(frameBitmap)
        val isStaticScene = renderer.isCompletelyStaticScene()
        var renderedStaticOnce = false
        val startMs = System.currentTimeMillis()
        var lastEmitMs = 0L

        try {
            encoder.start()
            for (i in 0 until effectiveTotalFrames) {
                currentCoroutineContext().ensureActive()
                val timeUs = i * effectiveFrameDurUs
                if (!isStaticScene || !renderedStaticOnce) {
                    renderer.renderFrameAt(frameCanvas, timeUs)
                    renderedStaticOnce = true
                }

                val surfaceCanvas = inputSurface.lockCanvas(null)
                    ?: throw IllegalStateException("Input surface lockCanvas returned null")
                try {
                    surfaceCanvas.drawBitmap(frameBitmap, 0f, 0f, null)
                } finally {
                    inputSurface.unlockCanvasAndPost(surfaceCanvas)
                }

                drainEncoder(encoder, muxerSession, bufferInfo, endOfStream = false)

                val nowMs = System.currentTimeMillis()
                if (nowMs - lastEmitMs >= 60L || i == effectiveTotalFrames - 1) {
                    val elapsedSec = ((nowMs - startMs) / 1000f).coerceAtLeast(0.05f)
                    val throughputFps = ((i + 1) / elapsedSec).roundToInt()
                    val p = ((i + 1).toFloat() / effectiveTotalFrames.toFloat()) * progressWeight
                    onProgress(
                        ExportProgressUpdate(
                            progress = p.coerceIn(0.03f, progressWeight),
                            stageLabel = "Encoding video...",
                            detailLabel = "Frame ${i + 1} / $effectiveTotalFrames · ~${throughputFps} fps · $specSummary",
                            currentFrame = i + 1,
                            totalFrames = effectiveTotalFrames
                        )
                    )
                    lastEmitMs = nowMs
                }
            }

            encoder.signalEndOfInputStream()
            drainEncoder(encoder, muxerSession, bufferInfo, endOfStream = true)
            if (muxerSession.samplesWritten == 0) {
                throw IllegalStateException("Surface video encoder produced no frames.")
            }
        } finally {
            if (!frameBitmap.isRecycled) frameBitmap.recycle()
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            runCatching { inputSurface.release() }
            muxerSession.stopAndRelease()
        }
        return null
    }

    private suspend fun encodeVideoWithByteBuffers(
        outputFile: File,
        width: Int,
        height: Int,
        fps: Int,
        bitrateBps: Int,
        totalFrames: Int,
        frameDurationUs: Long,
        renderer: ProjectFrameRenderer,
        specSummary: String,
        progressWeight: Float,
        onProgress: (ExportProgressUpdate) -> Unit
    ): Bitmap? {
        val chosen = createCompatibleAvcEncoder(
            width = width,
            height = height,
            requestedFps = fps,
            bitrateBps = bitrateBps,
            useSurface = false
        )
        val encoder = chosen.encoder
        val colorFormat = chosen.colorFormat
        val effectiveFps = chosen.fps
        val isFlexible = colorFormat == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
        val isSemiPlanar = colorFormat == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar
        val effectiveTotalFrames = if (effectiveFps == fps) {
            totalFrames
        } else {
            max(1, ((totalFrames.toLong() * frameDurationUs) / 1_000_000.0 * effectiveFps).roundToInt())
        }
        val effectiveFrameDurUs = 1_000_000L / effectiveFps

        val muxerSession = SingleTrackMuxerSession(outputFile)
        val bufferInfo = MediaCodec.BufferInfo()
        val frameBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val frameCanvas = Canvas(frameBitmap)
        val argb = IntArray(width * height)
        val yuvBytes = if (isFlexible) ByteArray(0) else ByteArray(width * height * 3 / 2)
        val isStaticScene = renderer.isCompletelyStaticScene()
        var renderedStaticOnce = false
        val startMs = System.currentTimeMillis()
        var lastEmitMs = 0L

        try {
            encoder.start()
            for (i in 0 until effectiveTotalFrames) {
                currentCoroutineContext().ensureActive()
                val timeUs = i * effectiveFrameDurUs
                if (!isStaticScene || !renderedStaticOnce) {
                    renderer.renderFrameAt(frameCanvas, timeUs)
                    frameBitmap.getPixels(argb, 0, width, 0, 0, width, height)
                    if (!isFlexible) {
                        encodeArgbToYuv420(argb, yuvBytes, width, height, isSemiPlanar)
                    }
                    renderedStaticOnce = true
                }

                var inIndex = encoder.dequeueInputBuffer(20_000L)
                var waitAttempts = 0
                while (inIndex < 0 && waitAttempts < 15) {
                    drainEncoder(encoder, muxerSession, bufferInfo, endOfStream = false)
                    inIndex = encoder.dequeueInputBuffer(15_000L)
                    waitAttempts++
                }
                if (inIndex >= 0) {
                    if (isFlexible) {
                        val img = runCatching { encoder.getInputImage(inIndex) }.getOrNull()
                        if (img != null) {
                            fillImageFromArgb(argb, width, height, img)
                            encoder.queueInputBuffer(inIndex, 0, width * height * 3 / 2, timeUs, 0)
                        } else {
                            val inBuf = encoder.getInputBuffer(inIndex)
                            val fallbackYuv = ByteArray(width * height * 3 / 2)
                            encodeArgbToYuv420(argb, fallbackYuv, width, height, semiPlanar = true)
                            if (inBuf != null) {
                                inBuf.clear()
                                val count = min(fallbackYuv.size, inBuf.capacity())
                                inBuf.put(fallbackYuv, 0, count)
                                encoder.queueInputBuffer(inIndex, 0, count, timeUs, 0)
                            }
                        }
                    } else {
                        val inBuf = encoder.getInputBuffer(inIndex)
                        if (inBuf != null) {
                            inBuf.clear()
                            val count = min(yuvBytes.size, inBuf.capacity())
                            inBuf.put(yuvBytes, 0, count)
                            encoder.queueInputBuffer(inIndex, 0, count, timeUs, 0)
                        }
                    }
                }

                drainEncoder(encoder, muxerSession, bufferInfo, endOfStream = false)

                val nowMs = System.currentTimeMillis()
                if (nowMs - lastEmitMs >= 60L || i == effectiveTotalFrames - 1) {
                    val elapsedSec = ((nowMs - startMs) / 1000f).coerceAtLeast(0.05f)
                    val throughputFps = ((i + 1) / elapsedSec).roundToInt()
                    val p = ((i + 1).toFloat() / effectiveTotalFrames.toFloat()) * progressWeight
                    onProgress(
                        ExportProgressUpdate(
                            progress = p.coerceIn(0.03f, progressWeight),
                            stageLabel = "Encoding video...",
                            detailLabel = "Frame ${i + 1} / $effectiveTotalFrames · ~${throughputFps} fps · $specSummary",
                            currentFrame = i + 1,
                            totalFrames = effectiveTotalFrames
                        )
                    )
                    lastEmitMs = nowMs
                }
            }

            var eosSent = false
            var attempts = 0
            while (!eosSent && attempts < 25) {
                val inIndex = encoder.dequeueInputBuffer(15_000L)
                if (inIndex >= 0) {
                    encoder.queueInputBuffer(
                        inIndex, 0, 0,
                        effectiveTotalFrames * effectiveFrameDurUs,
                        MediaCodec.BUFFER_FLAG_END_OF_STREAM
                    )
                    eosSent = true
                } else {
                    drainEncoder(encoder, muxerSession, bufferInfo, endOfStream = false)
                    attempts++
                }
            }
            drainEncoder(encoder, muxerSession, bufferInfo, endOfStream = true)
            if (muxerSession.samplesWritten == 0) {
                throw IllegalStateException("Video encoder produced no frames.")
            }
        } finally {
            if (!frameBitmap.isRecycled) frameBitmap.recycle()
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            muxerSession.stopAndRelease()
        }
        return null
    }

    private fun drainEncoder(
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

    private data class ConfiguredEncoder(
        val encoder: MediaCodec,
        val colorFormat: Int,
        val fps: Int
    )

    private fun createCompatibleAvcEncoder(
        width: Int,
        height: Int,
        requestedFps: Int,
        bitrateBps: Int,
        useSurface: Boolean
    ): ConfiguredEncoder {
        val codecInfos = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            .filter { it.isEncoder && it.supportedTypes.any { t -> t.equals(VIDEO_MIME, ignoreCase = true) } }
            .sortedBy { if (it.name.contains("google", ignoreCase = true) || it.name.startsWith("c2.android.")) 1 else 0 }

        val fpsCandidates = if (requestedFps > 30) listOf(requestedFps, 30) else listOf(requestedFps)
        var lastError: Exception? = null

        for (info in codecInfos) {
            val caps = runCatching { info.getCapabilitiesForType(VIDEO_MIME) }.getOrNull() ?: continue
            val formatsToTry = if (useSurface) {
                if (caps.colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)) {
                    listOf(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                } else {
                    emptyList()
                }
            } else {
                buildList {
                    if (caps.colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)) {
                        add(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                    }
                    if (caps.colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar)) {
                        add(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar)
                    }
                    if (caps.colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar)) {
                        add(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar)
                    }
                }
            }
            for (colorFmt in formatsToTry) {
                for (fps in fpsCandidates) {
                    val format = MediaFormat.createVideoFormat(VIDEO_MIME, width, height).apply {
                        setInteger(MediaFormat.KEY_COLOR_FORMAT, colorFmt)
                        setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
                        setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
                    }
                    val encoder = try {
                        MediaCodec.createByCodecName(info.name)
                    } catch (e: Exception) {
                        lastError = e
                        continue
                    }
                    try {
                        encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                        return ConfiguredEncoder(encoder, colorFmt, fps)
                    } catch (e: Exception) {
                        lastError = e
                        runCatching { encoder.release() }
                    }
                }
            }
        }
        throw lastError ?: IllegalStateException("No compatible H.264 encoder found on this device for ${width}×${height}.")
    }

    private fun fillImageFromArgb(
        argb: IntArray,
        width: Int,
        height: Int,
        image: android.media.Image
    ) {
        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]
        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer
        val yRowStride = yPlane.rowStride
        val yPixelStride = yPlane.pixelStride
        val uRowStride = uPlane.rowStride
        val uPixelStride = uPlane.pixelStride
        val vRowStride = vPlane.rowStride
        val vPixelStride = vPlane.pixelStride

        for (j in 0 until height) {
            val rowOff = j * width
            val yRowBase = j * yRowStride
            val uvRow = j ushr 1
            val uRowBase = uvRow * uRowStride
            val vRowBase = uvRow * vRowStride
            for (i in 0 until width) {
                val c = argb[rowOff + i]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val y = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255)
                val yPos = yRowBase + i * yPixelStride
                if (yPos < yBuf.limit()) yBuf.put(yPos, y.toByte())
                if ((j and 1) == 0 && (i and 1) == 0) {
                    val uvCol = i ushr 1
                    val u = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    val v = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    val uPos = uRowBase + uvCol * uPixelStride
                    val vPos = vRowBase + uvCol * vPixelStride
                    if (uPos < uBuf.limit()) uBuf.put(uPos, u.toByte())
                    if (vPos < vBuf.limit()) vBuf.put(vPos, v.toByte())
                }
            }
        }
    }

    private fun encodeArgbToYuv420(
        argb: IntArray,
        yuv: ByteArray,
        width: Int,
        height: Int,
        semiPlanar: Boolean
    ) {
        val frameSize = width * height
        var yIndex = 0
        var uIndex = frameSize
        var vIndex = frameSize + frameSize / 4
        var uvIndex = frameSize
        var index = 0
        for (j in 0 until height) {
            for (i in 0 until width) {
                val c = argb[index++]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val y = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                yuv[yIndex++] = y.coerceIn(0, 255).toByte()
                if (j % 2 == 0 && i % 2 == 0) {
                    val u = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                    val v = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                    if (semiPlanar) {
                        yuv[uvIndex++] = u.coerceIn(0, 255).toByte()
                        yuv[uvIndex++] = v.coerceIn(0, 255).toByte()
                    } else {
                        yuv[uIndex++] = u.coerceIn(0, 255).toByte()
                        yuv[vIndex++] = v.coerceIn(0, 255).toByte()
                    }
                }
            }
        }
    }

    // ---- Audio Extraction, Mixing & Real AAC-LC Encoding ----

    private data class DecodedAudioLayer(
        val layer: EditorLayer,
        val uri: Uri
    )

    private fun collectAudioLayers(context: Context, project: EditorProject): List<DecodedAudioLayer> {
        return project.layers.mapNotNull { layer ->
            if (layer.isHidden || layer.audio.isMuted || layer.audio.volume <= 0.001f) return@mapNotNull null
            if (layer.type != LayerType.AUDIO && layer.type != LayerType.VIDEO) return@mapNotNull null
            val uriStr = layer.mediaUri ?: return@mapNotNull null
            val uri = Uri.parse(uriStr)
            if (hasAudioTrack(context, uri)) DecodedAudioLayer(layer, uri) else null
        }
    }

    private fun hasAudioTrack(context: Context, uri: Uri): Boolean {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            (0 until extractor.trackCount).any { idx ->
                extractor.getTrackFormat(idx).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            }
        } catch (_: Exception) {
            false
        } finally {
            runCatching { extractor.release() }
        }
    }

    private suspend fun encodeAudioMixToM4a(
        context: Context,
        audioLayers: List<DecodedAudioLayer>,
        projectDurationUs: Long,
        config: ProjectExportConfig,
        outputFile: File,
        onAudioProgress: (Float) -> Unit
    ) {
        val targetSampleRate = if (config.sampleRateKhz == 44) {
            ProjectExportConfig.DEFAULT_SAMPLE_RATE_HZ
        } else {
            (config.sampleRateKhz * 1000).coerceIn(16_000, 48_000)
        }
        val targetChannels = if (config.audioChannels.equals("Mono", ignoreCase = true)) 1 else 2
        val targetBitrate = (config.audioBitrateKbps * 1000).coerceIn(64_000, 320_000)
        val totalFrames = ((projectDurationUs.toDouble() / 1_000_000.0) * targetSampleRate).toInt().coerceAtLeast(1)
        // Float accumulator buffer capped to avoid OOM on very long timelines (up to ~12 min @ 48kHz stereo)
        val mixBuffer = FloatArray(totalFrames * targetChannels)

        audioLayers.forEachIndexed { idx, entry ->
            currentCoroutineContext().ensureActive()
            val layer = entry.layer
            val pcm = decodeLayerPcm(context, entry.uri, layer.durationUs)
            if (pcm.samples.isNotEmpty()) {
                val srcRate = pcm.sampleRate
                val srcCh = pcm.channels
                val srcFrames = pcm.samples.size / srcCh
                val startOutFrame = ((layer.startTimeUs.toDouble() / 1_000_000.0) * targetSampleRate).toInt().coerceAtLeast(0)
                val maxOutFrames = ((layer.durationUs.toDouble() / 1_000_000.0) * targetSampleRate).toInt().coerceAtLeast(0)
                val fadeInFrames = (layer.audio.fadeInSec * targetSampleRate).toInt().coerceAtLeast(0)
                val fadeOutFrames = (layer.audio.fadeOutSec * targetSampleRate).toInt().coerceAtLeast(0)
                val baseVol = layer.audio.volume.coerceIn(0f, 2f)

                val stepFp = ((srcRate.toLong() shl 16) / targetSampleRate.toLong()).coerceAtLeast(1L)
                var srcPosFp = 0L
                var outOffset = 0
                val fadeInInv = if (fadeInFrames > 0) 1f / fadeInFrames.toFloat() else 0f
                val fadeOutInv = if (fadeOutFrames > 0) 1f / fadeOutFrames.toFloat() else 0f
                while (outOffset < maxOutFrames && startOutFrame + outOffset < totalFrames) {
                    val srcIdx = (srcPosFp ushr 16).toInt()
                    if (srcIdx >= srcFrames) break
                    srcPosFp += stepFp

                    var gain = baseVol
                    if (fadeInFrames > 0 && outOffset < fadeInFrames) {
                        gain *= outOffset * fadeInInv
                    }
                    if (fadeOutFrames > 0 && maxOutFrames - outOffset < fadeOutFrames) {
                        gain *= ((maxOutFrames - outOffset) * fadeOutInv).coerceIn(0f, 1f)
                    }

                    val dstBase = (startOutFrame + outOffset) * targetChannels
                    val srcBase = srcIdx * srcCh
                    val invScale = gain * (1f / 32768f)
                    if (targetChannels == 1) {
                        var mono = 0
                        for (c in 0 until srcCh) {
                            mono += pcm.samples[srcBase + c]
                        }
                        mixBuffer[dstBase] += (mono / srcCh.toFloat()) * invScale
                    } else {
                        val left = pcm.samples[srcBase] * invScale
                        val right = if (srcCh >= 2) pcm.samples[srcBase + 1] * invScale else left
                        mixBuffer[dstBase] += left
                        mixBuffer[dstBase + 1] += right
                    }
                    outOffset++
                }
            }
            onAudioProgress(((idx + 1).toFloat() / audioLayers.size.toFloat()) * 0.45f)
        }

        // Convert mixed floats -> 16-bit PCM bytes & encode to AAC-LC via MediaCodec + MediaMuxer
        val format = MediaFormat.createAudioFormat(AUDIO_MIME, targetSampleRate, targetChannels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, targetBitrate)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
        }
        val encoder = MediaCodec.createEncoderByType(AUDIO_MIME)
        encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val muxerSession = SingleTrackMuxerSession(outputFile)
        val bufferInfo = MediaCodec.BufferInfo()
        val chunkFrames = 1024
        val pcmBytes = ByteArray(chunkFrames * targetChannels * 2)
        val pcmShortBuf = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)

        try {
            encoder.start()
            var frameCursor = 0
            var lastAudioEmitMs = 0L
            var consecutiveNoInputStalls = 0
            while (frameCursor < totalFrames) {
                currentCoroutineContext().ensureActive()

                var inIndex = encoder.dequeueInputBuffer(2_000L)
                var waitAttempts = 0
                while (inIndex < 0 && waitAttempts < 10) {
                    drainEncoder(encoder, muxerSession, bufferInfo, endOfStream = false)
                    inIndex = encoder.dequeueInputBuffer(10_000L)
                    waitAttempts++
                }
                if (inIndex >= 0) {
                    consecutiveNoInputStalls = 0
                    val inBuf = encoder.getInputBuffer(inIndex)
                    if (inBuf != null) {
                        inBuf.clear()
                        val maxFramesInBuf = (inBuf.remaining() / (targetChannels * 2)).coerceAtLeast(1)
                        val framesToWrite = min(chunkFrames, min(totalFrames - frameCursor, maxFramesInBuf))
                        pcmShortBuf.clear()
                        for (f in 0 until framesToWrite * targetChannels) {
                            val sample = (mixBuffer[frameCursor * targetChannels + f].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                            pcmShortBuf.putShort(sample)
                        }
                        val bytesToWrite = framesToWrite * targetChannels * 2
                        val ptsUs = (frameCursor.toLong() * 1_000_000L) / targetSampleRate.toLong()
                        inBuf.put(pcmBytes, 0, bytesToWrite)
                        encoder.queueInputBuffer(inIndex, 0, bytesToWrite, ptsUs, 0)
                        frameCursor += framesToWrite
                    } else {
                        frameCursor += min(chunkFrames, totalFrames - frameCursor)
                    }
                } else {
                    consecutiveNoInputStalls++
                    if (consecutiveNoInputStalls > 80) {
                        throw IllegalStateException("Audio encoder input stalled.")
                    }
                }

                drainEncoder(encoder, muxerSession, bufferInfo, endOfStream = false)

                val nowMs = System.currentTimeMillis()
                if (nowMs - lastAudioEmitMs >= 60L || frameCursor >= totalFrames) {
                    onAudioProgress(0.45f + (frameCursor.toFloat() / totalFrames.toFloat()) * 0.55f)
                    lastAudioEmitMs = nowMs
                }
            }

            var eosSent = false
            var attempts = 0
            while (!eosSent && attempts < 20) {
                val inIndex = encoder.dequeueInputBuffer(15_000L)
                if (inIndex >= 0) {
                    val ptsUs = (totalFrames.toLong() * 1_000_000L) / targetSampleRate.toLong()
                    encoder.queueInputBuffer(inIndex, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    eosSent = true
                } else {
                    drainEncoder(encoder, muxerSession, bufferInfo, endOfStream = false)
                    attempts++
                }
            }
            drainEncoder(encoder, muxerSession, bufferInfo, endOfStream = true)
            if (muxerSession.samplesWritten == 0) {
                throw IllegalStateException("Audio encoder produced no samples.")
            }
        } finally {
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            muxerSession.stopAndRelease()
        }
    }

    private data class DecodedPcm(
        val samples: ShortArray,
        val sampleRate: Int,
        val channels: Int
    )

    private suspend fun decodeLayerPcm(
        context: Context,
        uri: Uri,
        maxDurationUs: Long
    ): DecodedPcm {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        return try {
            extractor.setDataSource(context, uri, null)
            val audioTrackIdx = (0 until extractor.trackCount).firstOrNull { idx ->
                extractor.getTrackFormat(idx).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return DecodedPcm(ShortArray(0), 48_000, 2)

            val trackFormat = extractor.getTrackFormat(audioTrackIdx)
            val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: return DecodedPcm(ShortArray(0), 48_000, 2)
            var sampleRate = trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8_000)
            var channels = trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            extractor.selectTrack(audioTrackIdx)

            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(trackFormat, null, null, 0)
            decoder.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var maxSamples = (((maxDurationUs.toDouble() / 1_000_000.0) + 0.5) * sampleRate * channels).toInt().coerceAtLeast(1)
            val chunks = ArrayList<ShortArray>()
            var totalSamples = 0
            var inputDone = false
            var outputDone = false
            var emptyOutputLoops = 0

            while (!outputDone && totalSamples < maxSamples) {
                currentCoroutineContext().ensureActive()
                while (!inputDone) {
                    val inIndex = decoder.dequeueInputBuffer(0L)
                    if (inIndex < 0) break
                    val inBuf = decoder.getInputBuffer(inIndex) ?: break
                    val sampleSize = extractor.readSampleData(inBuf, 0)
                    val pts = extractor.sampleTime
                    if (sampleSize < 0 || pts < 0L || pts > maxDurationUs + 250_000L) {
                        // Always signal EOS when truncating audio past layer duration so decoder flushes and terminates cleanly.
                        decoder.queueInputBuffer(inIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        decoder.queueInputBuffer(inIndex, 0, sampleSize, pts, 0)
                        if (!extractor.advance()) {
                            // Next iteration will read sampleSize < 0 and queue EOS.
                        }
                    }
                }
                val outIndex = decoder.dequeueOutputBuffer(bufferInfo, 2_000L)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val fmt = decoder.outputFormat
                        if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8_000)
                        }
                        if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                        maxSamples = (((maxDurationUs.toDouble() / 1_000_000.0) + 0.5) * sampleRate * channels).toInt().coerceAtLeast(1)
                    }
                    outIndex >= 0 -> {
                        emptyOutputLoops = 0
                        val outBuf = decoder.getOutputBuffer(outIndex)
                        val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                        if (outBuf != null && bufferInfo.size > 0 && !isConfig) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val shortCount = bufferInfo.size / 2
                            val arr = ShortArray(shortCount)
                            outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(arr)
                            chunks.add(arr)
                            totalSamples += shortCount
                        }
                        decoder.releaseOutputBuffer(outIndex, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                    else -> {
                        emptyOutputLoops++
                        if ((inputDone && emptyOutputLoops > 250) || emptyOutputLoops > 1500) {
                            outputDone = true
                        }
                    }
                }
            }

            val merged = ShortArray(min(totalSamples, maxSamples))
            var offset = 0
            for (c in chunks) {
                val copyLen = min(c.size, merged.size - offset)
                if (copyLen <= 0) break
                System.arraycopy(c, 0, merged, offset, copyLen)
                offset += copyLen
            }
            DecodedPcm(merged, sampleRate, channels)
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (_: Exception) {
            DecodedPcm(ShortArray(0), 48_000, 2)
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { extractor.release() }
        }
    }

    private suspend fun muxVideoAndAudio(
        videoFile: File,
        audioFile: File,
        outputFile: File? = null,
        outputFd: java.io.FileDescriptor? = null
    ) {
        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var started = false
        var allTracksWroteSamples = false
        try {
            videoExtractor.setDataSource(videoFile.absolutePath)
            audioExtractor.setDataSource(audioFile.absolutePath)

            val vSrcTrack = (0 until videoExtractor.trackCount).firstOrNull {
                videoExtractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: error("Video track missing during mux.")
            if (!fileTrackHasAtLeastOneSample(videoFile, vSrcTrack)) {
                error("Video file contains no samples during mux.")
            }
            val aSrcTrack = (0 until audioExtractor.trackCount).firstOrNull {
                audioExtractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            }?.takeIf { fileTrackHasAtLeastOneSample(audioFile, it) }

            muxer = if (outputFd != null) {
                MediaMuxer(outputFd, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            } else {
                MediaMuxer(outputFile!!.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            }

            videoExtractor.selectTrack(vSrcTrack)
            val vDstTrack = muxer.addTrack(videoExtractor.getTrackFormat(vSrcTrack))
            val aDstTrack = if (aSrcTrack != null) {
                audioExtractor.selectTrack(aSrcTrack)
                muxer.addTrack(audioExtractor.getTrackFormat(aSrcTrack))
            } else {
                -1
            }

            muxer.start()
            started = true

            val buffer = ByteBuffer.allocateDirect(1024 * 1024)
            val info = MediaCodec.BufferInfo()
            var videoSamples = 0
            var audioSamples = 0
            var seenVideoKeyframe = false
            var lastVideoPtsUs = -1L
            var lastAudioPtsUs = -1L
            var videoDone = false
            var audioDone = aDstTrack < 0

            while (!videoDone || !audioDone) {
                currentCoroutineContext().ensureActive()
                val vPts = if (!videoDone) videoExtractor.sampleTime else Long.MAX_VALUE
                val aPts = if (!audioDone) audioExtractor.sampleTime else Long.MAX_VALUE
                val pickVideo = if (videoDone) false else if (audioDone) true else vPts <= aPts

                if (pickVideo) {
                    buffer.clear()
                    val sampleSize = videoExtractor.readSampleData(buffer, 0)
                    if (sampleSize < 0) {
                        videoDone = true
                    } else if (sampleSize > 0) {
                        val safeFlags = if ((videoExtractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                            MediaCodec.BUFFER_FLAG_KEY_FRAME
                        } else {
                            0
                        }
                        if (!seenVideoKeyframe && safeFlags == 0) {
                            if (!videoExtractor.advance()) videoDone = true
                            continue
                        }
                        seenVideoKeyframe = true
                        var ptsUs = videoExtractor.sampleTime.coerceAtLeast(0L)
                        if (lastVideoPtsUs >= 0L && ptsUs <= lastVideoPtsUs) {
                            ptsUs = lastVideoPtsUs + 1L
                        }
                        lastVideoPtsUs = ptsUs
                        info.set(0, sampleSize, ptsUs, safeFlags)
                        muxer.writeSampleData(vDstTrack, buffer, info)
                        videoSamples++
                        if (!videoExtractor.advance()) videoDone = true
                    } else {
                        if (!videoExtractor.advance()) videoDone = true
                    }
                } else {
                    buffer.clear()
                    val sampleSize = audioExtractor.readSampleData(buffer, 0)
                    if (sampleSize < 0) {
                        audioDone = true
                    } else if (sampleSize > 0) {
                        val safeFlags = if ((audioExtractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                            MediaCodec.BUFFER_FLAG_KEY_FRAME
                        } else {
                            0
                        }
                        var ptsUs = audioExtractor.sampleTime.coerceAtLeast(0L)
                        if (lastAudioPtsUs >= 0L && ptsUs <= lastAudioPtsUs) {
                            ptsUs = lastAudioPtsUs + 1L
                        }
                        lastAudioPtsUs = ptsUs
                        info.set(0, sampleSize, ptsUs, safeFlags)
                        muxer.writeSampleData(aDstTrack, buffer, info)
                        audioSamples++
                        if (!audioExtractor.advance()) audioDone = true
                    } else {
                        if (!audioExtractor.advance()) audioDone = true
                    }
                }
            }
            allTracksWroteSamples = videoSamples > 0 && (aDstTrack < 0 || audioSamples > 0)
        } finally {
            runCatching { videoExtractor.release() }
            runCatching { audioExtractor.release() }
            if (started && allTracksWroteSamples) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
        }
    }

    private fun fileTrackHasAtLeastOneSample(file: File, trackIndex: Int): Boolean {
        val probe = MediaExtractor()
        return try {
            probe.setDataSource(file.absolutePath)
            probe.selectTrack(trackIndex)
            probe.sampleTrackIndex == trackIndex &&
                (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || probe.sampleSize > 0L)
        } catch (_: Exception) {
            false
        } finally {
            runCatching { probe.release() }
        }
    }

    // ---- MediaStore Gallery Persistence (Android 8–16, zero broad permissions!) ----

    private enum class MediaStoreType { IMAGE, VIDEO, AUDIO }

    /**
     * Writes media directly into MediaStore via ParcelFileDescriptor on Android 10+
     * (zero temp-file write + zero final copy pass). Falls back to [fallbackFile] on Android 8–9.
     */
    private suspend fun writeDirectlyToMediaStore(
        context: Context,
        displayName: String,
        mimeType: String,
        relativeFolder: String,
        mediaType: MediaStoreType,
        fallbackFile: File,
        writer: suspend (fd: java.io.FileDescriptor?, file: File?) -> Unit
    ): Pair<Uri, Long> {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val collection = when (mediaType) {
                MediaStoreType.IMAGE -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                MediaStoreType.VIDEO -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                MediaStoreType.AUDIO -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativeFolder)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(collection, values)
                ?: error("Could not create MediaStore entry in $relativeFolder.")
            return try {
                var writtenSize = 0L
                resolver.openFileDescriptor(uri, "rw")?.use { pfd ->
                    writer(pfd.fileDescriptor, null)
                    writtenSize = pfd.statSize.coerceAtLeast(1L)
                } ?: error("Could not open MediaStore descriptor for $displayName.")
                val publish = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                resolver.update(uri, publish, null, null)
                uri to writtenSize
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
        } else {
            writer(null, fallbackFile)
            val uri = saveFileToMediaStore(
                context = context,
                sourceFile = fallbackFile,
                displayName = displayName,
                mimeType = mimeType,
                relativeFolder = relativeFolder,
                mediaType = mediaType
            )
            return uri to fallbackFile.length().coerceAtLeast(1L)
        }
    }

    private fun saveFileToMediaStore(
        context: Context,
        sourceFile: File,
        displayName: String,
        mimeType: String,
        relativeFolder: String,
        mediaType: MediaStoreType
    ): Uri {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val collection = when (mediaType) {
                MediaStoreType.IMAGE -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                MediaStoreType.VIDEO -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                MediaStoreType.AUDIO -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativeFolder)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(collection, values)
                ?: error("Could not create MediaStore entry in $relativeFolder.")
            return try {
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(sourceFile).use { input ->
                        input.copyTo(out, bufferSize = 256 * 1024)
                    }
                    out.flush()
                } ?: error("Could not open output stream for $displayName.")

                val publish = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                resolver.update(uri, publish, null, null)
                uri
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
        } else {
            @Suppress("DEPRECATION")
            val baseDir = when (mediaType) {
                MediaStoreType.IMAGE -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                MediaStoreType.VIDEO -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
                MediaStoreType.AUDIO -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
            }
            val targetDir = File(baseDir, GALLERY_ALBUM).apply { mkdirs() }
            val targetFile = File(targetDir, displayName)
            sourceFile.copyTo(targetFile, overwrite = true)
            MediaScannerConnection.scanFile(
                context,
                arrayOf(targetFile.absolutePath),
                arrayOf(mimeType),
                null
            )
            return Uri.fromFile(targetFile)
        }
    }

    private fun grabQuickVideoThumbnail(videoFile: File): Bitmap? {
        val mmr = MediaMetadataRetriever()
        return runCatching {
            mmr.setDataSource(videoFile.absolutePath)
            val frame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                mmr.getScaledFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 720, 720)
            } else {
                mmr.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
            frame?.let {
                val thumb = createThumbnail(it, 720)
                if (thumb !== it && !it.isRecycled) it.recycle()
                thumb
            }
        }.getOrNull().also { runCatching { mmr.release() } }
    }

    private fun createThumbnail(src: Bitmap, maxDim: Int): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val longest = max(w, h)
        if (longest <= maxDim) return src.copy(Bitmap.Config.ARGB_8888, false)
        val scale = maxDim.toFloat() / longest.toFloat()
        return Bitmap.createScaledBitmap(
            src,
            (w * scale).roundToInt().coerceAtLeast(1),
            (h * scale).roundToInt().coerceAtLeast(1),
            true
        )
    }

    // ---- Share & Open in Gallery Intents ----

    fun shareExportedMedia(context: Context, uri: Uri, mimeType: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Share exported file").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(chooser) }
    }

    fun openExportedMedia(context: Context, uri: Uri, mimeType: String) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}

/**
 * Software frame renderer used by MP4 video export so every timeline frame renders real
 * backgrounds, images, video frames, text, drawings, keyframes, masks, shadows, and filters.
 */
private class ProjectFrameRenderer(
    private val context: Context,
    private val project: EditorProject,
    private val outW: Int,
    private val outH: Int,
    private val previewFrameW: Int,
    private val previewFrameH: Int,
    private val fallbackPreviewBitmap: Bitmap?
) {
    private val bitmapCache = HashMap<String, Bitmap>()
    private val videoRetrievers = HashMap<String, MediaMetadataRetriever>()
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val layerPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val densityScale = (outW.toFloat() / previewFrameW.toFloat()).coerceIn(0.25f, 8f)
    private val appDensity = context.resources.displayMetrics.density.coerceAtLeast(1f)
    private val cachedBgRefBitmap: Bitmap?
    private var cachedBlurBitmap: Bitmap? = null
    private val projectAspectRatio = project.resolvedAspectRatio()

    init {
        val refLayer = findCanvasReferenceLayer(project.layers)
        cachedBgRefBitmap = refLayer?.let { loadStaticLayerBitmap(it) }
        val bg = project.canvasBackground
        if (bg.mode == CanvasBackgroundMode.BLUR && cachedBgRefBitmap != null) {
            cachedBlurBitmap = createBlurredBackground(cachedBgRefBitmap, outW, outH, bg.blurIntensity)
        }
    }

    fun isCompletelyStaticScene(): Boolean {
        val visibleVisuals = project.layers.filter { !it.isHidden && it.type != LayerType.AUDIO }
        if (visibleVisuals.any { it.type == LayerType.VIDEO }) return false
        if (visibleVisuals.any { project.keyframeTracks[it.id]?.keyframes?.isNotEmpty() == true }) return false
        return true
    }

    fun findSingleFastGlVideoLayer(): EditorLayer? {
        val visibleVisuals = project.layers.filter { !it.isHidden && it.type != LayerType.AUDIO }
        val videoLayers = visibleVisuals.filter { it.type == LayerType.VIDEO && !it.mediaUri.isNullOrBlank() }
        if (videoLayers.size != 1) return null
        val videoLayer = videoLayers.first()
        if (videoLayer.mask.hasActiveMasks()) return null
        if (videoLayer.eraserMask.strokes.isNotEmpty()) return null
        if (videoLayer.shadowEffects.shadow.enabled) return null
        if (videoLayer.unifiedEffect?.isActive == true) return null
        if (videoLayer.depthEffect?.isActive == true) return null
        if (videoLayer.embossEffect?.isActive == true) return null

        // Overlays must be static (no animated keyframes and present for full timeline) so they bake once into a GL texture
        val overlays = visibleVisuals.filter { it.id != videoLayer.id }
        val overlaysAreStatic = overlays.all { ov ->
            val track = project.keyframeTracks[ov.id]
            val noAnim = track == null || track.keyframes.isEmpty()
            val fullSpan = ov.startTimeUs <= 100_000L && ov.endTimeUs >= project.endingPointUs - 100_000L
            noAnim && fullSpan
        }
        return if (overlaysAreStatic) videoLayer else null
    }

    fun prepareBackgroundForGl(): Pair<Bitmap?, Int> {
        val bg = project.canvasBackground
        return when (bg.resolveForExport("MP4")) {
            CanvasExportBackground.SOLID_COLOR -> null to bg.colorArgb.toInt()
            CanvasExportBackground.SOLID_BLACK, CanvasExportBackground.TRANSPARENT -> null to Color.BLACK
            CanvasExportBackground.BLUR -> cachedBlurBitmap to bg.colorArgb.toInt()
            CanvasExportBackground.IMAGE -> {
                val bmp = bg.imageUri?.let { loadBitmapFromUri(it) }
                bmp to Color.BLACK
            }
        }
    }

    fun prepareStaticOverlayForGl(excludeLayerId: String): Bitmap? {
        val overlays = project.layers
            .filter { !it.isHidden && it.type != LayerType.AUDIO && it.id != excludeLayerId }
            .sortedBy { it.trackIndex }
        if (overlays.isEmpty()) return null

        val overlayBmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(overlayBmp)
        val scaleXFromPreview = outW.toFloat() / previewFrameW.toFloat()
        val scaleYFromPreview = outH.toFloat() / previewFrameH.toFloat()
        for (layer in overlays) {
            drawSingleLayer(canvas, layer, layer.startTimeUs, scaleXFromPreview, scaleYFromPreview)
        }
        return overlayBmp
    }

    fun renderFrameAt(canvas: Canvas, timeUs: Long) {
        // 1. Background
        val bg = project.canvasBackground
        when (bg.resolveForExport("MP4")) {
            CanvasExportBackground.SOLID_COLOR -> {
                canvas.drawColor(bg.colorArgb.toInt())
            }
            CanvasExportBackground.SOLID_BLACK, CanvasExportBackground.TRANSPARENT -> {
                canvas.drawColor(Color.BLACK)
            }
            CanvasExportBackground.BLUR -> {
                val blurred = cachedBlurBitmap
                if (blurred != null && !blurred.isRecycled) {
                    canvas.drawBitmap(blurred, null, Rect(0, 0, outW, outH), bgPaint)
                } else {
                    canvas.drawColor(bg.colorArgb.toInt())
                }
            }
            CanvasExportBackground.IMAGE -> {
                val uri = bg.imageUri
                val bmp = uri?.let { loadBitmapFromUri(it) }
                if (bmp != null) {
                    drawBitmapCenterCrop(canvas, bmp, outW.toFloat(), outH.toFloat(), bgPaint)
                } else {
                    canvas.drawColor(Color.BLACK)
                }
            }
        }

        // 2. Visible layers in ascending track order
        val visibleLayers = project.layers
            .filter { !it.isHidden && it.type != LayerType.AUDIO && timeUs in it.startTimeUs..it.endTimeUs }
            .sortedBy { it.trackIndex }

        if (visibleLayers.isEmpty() && fallbackPreviewBitmap != null && !fallbackPreviewBitmap.isRecycled) {
            val safeFallback = ensureSoftwareBitmap(fallbackPreviewBitmap)
            canvas.drawBitmap(safeFallback, null, Rect(0, 0, outW, outH), bgPaint)
            if (safeFallback !== fallbackPreviewBitmap && !safeFallback.isRecycled) safeFallback.recycle()
            return
        }

        val scaleXFromPreview = outW.toFloat() / previewFrameW.toFloat()
        val scaleYFromPreview = outH.toFloat() / previewFrameH.toFloat()

        for (layer in visibleLayers) {
            drawSingleLayer(canvas, layer, timeUs, scaleXFromPreview, scaleYFromPreview)
        }
    }

    private fun drawSingleLayer(
        canvas: Canvas,
        layer: EditorLayer,
        timeUs: Long,
        scaleXFromPreview: Float,
        scaleYFromPreview: Float
    ) {
        val layerDurUs = layer.durationUs.coerceAtLeast(50_000L)
        val remappedUs = ClipSpeedCurveService.remapLayerTimestampUs(
            startTimeUs = layer.startTimeUs,
            timelineTimeUs = timeUs,
            speedMode = layer.speedMode,
            speedCurve = layer.speedCurve,
            effectiveOutputDurationUs = layerDurUs,
            trackSpanDurationUs = layerDurUs
        )
        val transform = SelectionService.sanitizeTransform(
            KeyframeInterpolationService.evaluateTrackAt(
                track = project.keyframeTracks[layer.id],
                timestampUs = remappedUs,
                fallbackTransform = layer.baseTransform
            )
        )
        val zScale = (1f + transform.positionZ / 1000f).coerceIn(0.15f, 4.0f)

        canvas.save()
        val cx = outW * 0.5f
        val cy = outH * 0.5f
        canvas.translate(
            cx + transform.positionX * scaleXFromPreview,
            cy + transform.positionY * scaleYFromPreview
        )
        canvas.rotate(transform.rotationDeg)
        canvas.scale(
            transform.scaleX * zScale * (if (transform.flipX) -1f else 1f),
            transform.scaleY * zScale * (if (transform.flipY) -1f else 1f)
        )
        canvas.translate(-cx, -cy)

        val alpha = (transform.opacity.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        val colorFilter = buildAndroidColorFilter(layer.filter)
        layerPaint.alpha = alpha
        layerPaint.colorFilter = colorFilter

        // Outside/center shadow
        val sh = layer.shadowEffects.shadow
        if (sh.enabled && sh.alpha > 0.005f && sh.placement != EffectPlacement.INSIDE) {
            val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                val base = sh.colorArgb.toInt()
                val a = (sh.alpha.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
                color = Color.argb(a, Color.red(base), Color.green(base), Color.blue(base))
                style = Paint.Style.FILL
                val blurPx = sh.size * 0.55f * appDensity * densityScale
                if (blurPx > 0.5f) {
                    maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
                }
            }
            val dx = sh.offsetX * 0.45f * appDensity * densityScale
            val dy = sh.offsetY * 0.45f * appDensity * densityScale
            canvas.drawRect(dx, dy, outW + dx, outH + dy, sp)
        }

        val drawLayerContent: () -> Unit = {
            drawLayerBody(canvas, layer, remappedUs, layerPaint)
        }

        val hasShapeMask = layer.mask.hasActiveMasks()
        val hasBrushErase = LayerEraserMaskRenderer.hasBrushStrokes(layer.eraserMask, null)
        if (hasShapeMask) {
            LayerMaskRenderer.drawMaskedContent(
                canvas = canvas,
                width = outW.toFloat(),
                height = outH.toFloat(),
                mask = layer.mask,
                density = appDensity * densityScale,
                drawLayerContent = {
                    if (hasBrushErase) {
                        LayerEraserMaskRenderer.drawErasedContent(
                            canvas = canvas,
                            width = outW.toFloat(),
                            height = outH.toFloat(),
                            eraserMask = layer.eraserMask,
                            activeStroke = null,
                            density = appDensity * densityScale,
                            drawLayerContent = drawLayerContent
                        )
                    } else {
                        drawLayerContent()
                    }
                }
            )
        } else if (hasBrushErase) {
            LayerEraserMaskRenderer.drawErasedContent(
                canvas = canvas,
                width = outW.toFloat(),
                height = outH.toFloat(),
                eraserMask = layer.eraserMask,
                activeStroke = null,
                density = appDensity * densityScale,
                drawLayerContent = drawLayerContent
            )
        } else {
            drawLayerContent()
        }

        canvas.restore()
    }

    private fun drawLayerBody(canvas: Canvas, layer: EditorLayer, remappedUs: Long, paint: Paint) {
        // Check for cached effect bitmap (Emboss / Depth / Unified)
        val savedUnified = layer.unifiedEffect?.takeIf { it.isActive && it.type != null }
        val savedDepth = layer.depthEffect?.takeIf { it.isActive && it.type != null }
        val savedEmboss = layer.embossEffect?.takeIf { it.isActive && it.style != null }
        if (savedUnified != null || savedDepth != null || savedEmboss != null) {
            val keys = when {
                savedUnified != null ->
                    EmbossLayerSourceLoader.buildUnifiedEffectRenderKey(layer, savedUnified, "FINAL", projectAspectRatio) to
                        EmbossLayerSourceLoader.buildUnifiedEffectRenderKey(layer, savedUnified, "PREVIEW", projectAspectRatio)
                savedDepth != null ->
                    EmbossLayerSourceLoader.buildDepthRenderKey(layer, savedDepth, "FINAL", projectAspectRatio) to
                        EmbossLayerSourceLoader.buildDepthRenderKey(layer, savedDepth, "PREVIEW", projectAspectRatio)
                else ->
                    EmbossLayerSourceLoader.buildRenderKey(layer, savedEmboss!!, "FINAL", projectAspectRatio) to
                        EmbossLayerSourceLoader.buildRenderKey(layer, savedEmboss, "PREVIEW", projectAspectRatio)
            }
            val cached = EmbossLayerSourceLoader.getBestCachedRender(keys.first, keys.second)?.first?.bitmap
            if (cached != null && !cached.isRecycled) {
                val safeCached = ensureSoftwareBitmap(cached)
                if (layer.type == LayerType.TEXT || layer.type == LayerType.DRAWING) {
                    drawBitmapFit(canvas, safeCached, outW.toFloat(), outH.toFloat(), paint)
                } else {
                    drawBitmapCenterCrop(canvas, safeCached, outW.toFloat(), outH.toFloat(), paint)
                }
                if (safeCached !== cached && !safeCached.isRecycled) safeCached.recycle()
                return
            }
        }

        when (layer.type) {
            LayerType.TEXT -> drawTextLayer(canvas, layer, paint)
            LayerType.DRAWING -> {
                DrawingCanvasEngine.drawDrawingLayer(
                    canvas = canvas,
                    width = outW.toFloat(),
                    height = outH.toFloat(),
                    data = layer.drawingData ?: DrawingLayerData(),
                    density = appDensity * densityScale,
                    backdropBitmap = null
                )
            }
            LayerType.VIDEO -> {
                val bmp = layer.mediaUri?.let { decodeVideoFrame(it, (remappedUs - layer.startTimeUs).coerceAtLeast(0L)) }
                if (bmp != null && !bmp.isRecycled) {
                    drawBitmapCenterCrop(canvas, bmp, outW.toFloat(), outH.toFloat(), paint)
                } else {
                    val fill = Paint().apply { color = layer.accentColorHex.toInt(); alpha = paint.alpha }
                    canvas.drawRect(0f, 0f, outW.toFloat(), outH.toFloat(), fill)
                }
            }
            else -> {
                val bmp = loadStaticLayerBitmap(layer)
                if (bmp != null) {
                    drawBitmapCenterCrop(canvas, bmp, outW.toFloat(), outH.toFloat(), paint)
                } else {
                    val fill = Paint().apply { color = layer.accentColorHex.toInt(); alpha = paint.alpha }
                    canvas.drawRect(0f, 0f, outW.toFloat(), outH.toFloat(), fill)
                }
            }
        }
    }

    private fun drawTextLayer(canvas: Canvas, layer: EditorLayer, basePaint: Paint) {
        val style = layer.textStyle ?: return
        val displayText = when (style.caseMode) {
            TextCaseMode.UPPER -> style.text.uppercase()
            TextCaseMode.LOWER -> style.text.lowercase()
            TextCaseMode.TITLE -> style.text.replaceFirstChar { it.uppercase() }
        }
        val fontRes = when (style.fontName) {
            "Bebas Neue" -> R.font.bebas_neue
            "Permanent Marker" -> R.font.permanent_marker
            "JetBrains Mono" -> R.font.jetbrains_mono
            else -> R.font.inter
        }
        val baseTypeface = runCatching { ResourcesCompat.getFont(context, fontRes) }.getOrNull() ?: Typeface.DEFAULT
        val tfStyle = when {
            style.isBold && style.isItalic -> Typeface.BOLD_ITALIC
            style.isBold -> Typeface.BOLD
            style.isItalic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = style.colorArgb.toInt()
            alpha = (Color.alpha(style.colorArgb.toInt()) * (basePaint.alpha / 255f)).roundToInt().coerceIn(0, 255)
            textSize = (style.fontSizeSp * appDensity * densityScale).coerceAtLeast(12f)
            typeface = Typeface.create(baseTypeface, tfStyle)
            isUnderlineText = style.isUnderline
            letterSpacing = if (style.fontSizeSp > 0f) (style.letterSpacing / style.fontSizeSp) else 0f
            if (style.hasShadow) {
                setShadowLayer(6f * densityScale, 2f * densityScale, 3f * densityScale, Color.argb(190, 0, 0, 0))
            }
        }
        val maxTextW = (outW - (24f * densityScale).roundToInt()).coerceAtLeast(100)
        val align = when (style.alignMode) {
            TextAlignMode.START -> Layout.Alignment.ALIGN_NORMAL
            TextAlignMode.CENTER -> Layout.Alignment.ALIGN_CENTER
            TextAlignMode.END -> Layout.Alignment.ALIGN_OPPOSITE
        }
        val layout = StaticLayout.Builder.obtain(displayText, 0, displayText.length, textPaint, maxTextW)
            .setAlignment(align)
            .setLineSpacing((style.lineSpacing + 4f) * densityScale, 1f)
            .setIncludePad(false)
            .build()
        canvas.save()
        canvas.translate((outW - layout.width) * 0.5f, (outH - layout.height) * 0.5f)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun loadStaticLayerBitmap(layer: EditorLayer): Bitmap? {
        layer.mediaUri?.let { uriStr ->
            loadBitmapFromUri(uriStr)?.let { return it }
        }
        if (layer.useDemoArt) {
            val key = "__demo_scene__"
            bitmapCache[key]?.takeIf { !it.isRecycled }?.let { return it }
            val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
            val decoded = BitmapFactory.decodeResource(context.resources, R.drawable.img_demo_scene, opts)
            if (decoded != null) bitmapCache[key] = decoded
            return decoded
        }
        return null
    }

    private fun loadBitmapFromUri(uriStr: String): Bitmap? {
        bitmapCache[uriStr]?.takeIf { !it.isRecycled }?.let { return it }
        return runCatching {
            val uri = Uri.parse(uriStr)
            // Decode at full original resolution (no downscaling or compression).
            val fullOpts = BitmapFactory.Options().apply {
                inSampleSize = 1
                inScaled = false
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bmp = try {
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, fullOpts)
                }
            } catch (_: OutOfMemoryError) {
                val safeOpts = BitmapFactory.Options().apply {
                    inSampleSize = 2
                    inScaled = false
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, safeOpts)
                }
            }
            if (bmp != null) bitmapCache[uriStr] = bmp
            bmp
        }.getOrNull()
    }

    private val lastFrameTimeByUri = HashMap<String, Long>()
    private val lastFrameBmpByUri = HashMap<String, Bitmap>()

    private fun decodeVideoFrame(uriStr: String, localTimeUs: Long): Bitmap? {
        val bucketUs = (localTimeUs / 33_333L) * 33_333L
        val cachedBmp = lastFrameBmpByUri[uriStr]
        if (cachedBmp != null && !cachedBmp.isRecycled && lastFrameTimeByUri[uriStr] == bucketUs) {
            return cachedBmp
        }
        val decoded = runCatching {
            val retriever = videoRetrievers.getOrPut(uriStr) {
                MediaMetadataRetriever().apply {
                    setDataSource(context, Uri.parse(uriStr))
                }
            }
            // Always decode the original unscaled video frame so zoomed-in regions keep source detail.
            retriever.getFrameAtTime(bucketUs, MediaMetadataRetriever.OPTION_CLOSEST)
        }.getOrNull()
        if (decoded != null) {
            lastFrameBmpByUri.put(uriStr, decoded)?.takeIf { it !== decoded && !it.isRecycled }?.recycle()
            lastFrameTimeByUri[uriStr] = bucketUs
            return decoded
        }
        return null
    }

    private fun ensureSoftwareBitmap(src: Bitmap): Bitmap {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && src.config == Bitmap.Config.HARDWARE) {
            src.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            src
        }
    }

    private fun drawBitmapCenterCrop(canvas: Canvas, bmp: Bitmap, dstW: Float, dstH: Float, paint: Paint) {
        val safeBmp = ensureSoftwareBitmap(bmp)
        val scale = max(dstW / safeBmp.width.toFloat(), dstH / safeBmp.height.toFloat())
        val drawW = safeBmp.width * scale
        val drawH = safeBmp.height * scale
        val left = (dstW - drawW) * 0.5f
        val top = (dstH - drawH) * 0.5f
        canvas.drawBitmap(safeBmp, null, RectF(left, top, left + drawW, top + drawH), paint)
        if (safeBmp !== bmp && !safeBmp.isRecycled) safeBmp.recycle()
    }

    private fun drawBitmapFit(canvas: Canvas, bmp: Bitmap, dstW: Float, dstH: Float, paint: Paint) {
        val safeBmp = ensureSoftwareBitmap(bmp)
        val scale = min(dstW / safeBmp.width.toFloat(), dstH / safeBmp.height.toFloat())
        val drawW = safeBmp.width * scale
        val drawH = safeBmp.height * scale
        val left = (dstW - drawW) * 0.5f
        val top = (dstH - drawH) * 0.5f
        canvas.drawBitmap(safeBmp, null, RectF(left, top, left + drawW, top + drawH), paint)
        if (safeBmp !== bmp && !safeBmp.isRecycled) safeBmp.recycle()
    }

    private fun buildAndroidColorFilter(filter: FilterSettings): ColorMatrixColorFilter? {
        val isIdentity = filter.brightness == 0f && filter.contrast == 1f &&
            filter.saturation == 1f && filter.warmth == 0f && filter.coolness == 0f &&
            !filter.blackAndWhite
        if (isIdentity) return null
        val cm = ColorMatrix()
        if (filter.blackAndWhite) {
            cm.setSaturation(0f)
        } else {
            cm.setSaturation(filter.saturation.coerceIn(0f, 2f))
        }
        val c = filter.contrast.coerceIn(0.5f, 2f)
        val b = filter.brightness * 120f
        val warm = filter.warmth * 30f - filter.coolness * 25f
        val cool = filter.coolness * 30f - filter.warmth * 15f
        val translate = (1f - c) * 128f + b
        cm.postConcat(
            ColorMatrix(
                floatArrayOf(
                    c, 0f, 0f, 0f, translate + warm,
                    0f, c, 0f, 0f, translate,
                    0f, 0f, c, 0f, translate + cool,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
        return ColorMatrixColorFilter(cm)
    }

    private fun createBlurredBackground(src: Bitmap, w: Int, h: Int, intensity: Float): Bitmap {
        val factor = (0.04f + (1f - intensity.coerceIn(0f, 1f)) * 0.20f).coerceIn(0.03f, 0.24f)
        val smallW = (w * factor).roundToInt().coerceAtLeast(16)
        val smallH = (h * factor).roundToInt().coerceAtLeast(16)
        val small = Bitmap.createScaledBitmap(src, smallW, smallH, true)
        val up = Bitmap.createScaledBitmap(small, w, h, true)
        if (!small.isRecycled) small.recycle()
        return up
    }

    fun release() {
        videoRetrievers.values.forEach { runCatching { it.release() } }
        videoRetrievers.clear()
        lastFrameBmpByUri.values.forEach { if (!it.isRecycled) it.recycle() }
        lastFrameBmpByUri.clear()
        lastFrameTimeByUri.clear()
        cachedBlurBitmap?.takeIf { !it.isRecycled }?.recycle()
        cachedBlurBitmap = null
        bitmapCache.values.forEach { if (!it.isRecycled) it.recycle() }
        bitmapCache.clear()
    }
}
