package com.example.features.editor

import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.util.LruCache
import android.view.Surface
import android.view.TextureView
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.example.core.model.ClipSpeedMode
import com.example.core.model.EditorLayer
import com.example.core.service.ClipSpeedCurveService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Lightweight in-memory video thumbnail cache backed by [MediaMetadataRetriever].
 * Ensures Timeline video clips and paused Canvas previews always show a real video frame.
 */
object VideoThumbnailCache {
    private val cache = LruCache<String, Bitmap>(48)

    fun get(key: String): Bitmap? = cache.get(key)

    suspend fun loadFrame(
        context: android.content.Context,
        uriString: String,
        timeUs: Long = 0L
    ): Bitmap? {
        val cacheKey = "$uriString@$timeUs"
        cache.get(cacheKey)?.let { return it }
        return withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                val uri = Uri.parse(uriString)
                retriever.setDataSource(context, uri)
                val frame = retriever.getFrameAtTime(timeUs.coerceAtLeast(0L), MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.frameAtTime
                if (frame != null) {
                    val maxDim = 480
                    val scaled = if (frame.width > maxDim || frame.height > maxDim) {
                        val ratio = frame.width.toFloat() / frame.height.toFloat().coerceAtLeast(1f)
                        val w = if (ratio >= 1f) maxDim else (maxDim * ratio).toInt().coerceAtLeast(1)
                        val h = if (ratio >= 1f) (maxDim / ratio).toInt().coerceAtLeast(1) else maxDim
                        Bitmap.createScaledBitmap(frame, w, h, true).also {
                            if (it !== frame) frame.recycle()
                        }
                    } else {
                        frame
                    }
                    cache.put(cacheKey, scaled)
                    scaled
                } else {
                    null
                }
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }
    }

    suspend fun readDurationUs(context: android.content.Context, uriString: String): Long? {
        return withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, Uri.parse(uriString))
                val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                if (durationMs != null && durationMs > 0L) durationMs * 1000L else null
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }
    }
}

/**
 * Hardware-accelerated video layer rendered onto a [TextureView] so Compose [graphicsLayer]
 * transforms (move, zoom, rotate, flip, opacity, clipping) apply seamlessly without SurfaceView holes.
 * Plays real video frames + embedded audio synchronized with the editor timeline.
 */
@Composable
fun VideoLayerSurface(
    layer: EditorLayer,
    currentTimeUs: Long,
    isPlaying: Boolean,
    colorFilter: ColorFilter?,
    modifier: Modifier = Modifier
) {
    val uriString = layer.mediaUri
    if (uriString.isNullOrBlank()) {
        Box(modifier = modifier.background(Color(layer.accentColorHex)))
        return
    }

    val context = LocalContext.current
    val latestIsPlaying by rememberUpdatedState(isPlaying)
    val latestCurrentTimeUs by rememberUpdatedState(currentTimeUs)
    val latestSpeed by rememberUpdatedState(layer.speedMultiplier.coerceIn(0.1f, 10f))
    val latestSpeedMode by rememberUpdatedState(layer.speedMode)
    val latestSpeedCurve by rememberUpdatedState(layer.speedCurve)
    val latestDurationUs by rememberUpdatedState(layer.durationUs.coerceAtLeast(50_000L))
    val latestVolume by rememberUpdatedState(layer.audio.volume.coerceIn(0f, 1f))
    val latestStartTimeUs by rememberUpdatedState(layer.startTimeUs)

    var textureViewRef by remember { mutableStateOf<TextureView?>(null) }
    var surfaceRef by remember { mutableStateOf<Surface?>(null) }
    var mediaPlayerRef by remember { mutableStateOf<MediaPlayer?>(null) }
    var isPrepared by remember { mutableStateOf(false) }
    var videoWidth by remember { mutableStateOf(0) }
    var videoHeight by remember { mutableStateOf(0) }
    var firstFrameDrawn by remember { mutableStateOf(false) }
    var fallbackPoster by remember(uriString) { mutableStateOf<Bitmap?>(VideoThumbnailCache.get("$uriString@0")) }

    // Load a crisp poster frame immediately while MediaPlayer prepares
    LaunchedEffect(uriString) {
        if (fallbackPoster == null) {
            fallbackPoster = VideoThumbnailCache.loadFrame(context, uriString, 0L)
        }
    }

    fun applyCenterCropMatrix(view: TextureView?, vw: Int, vh: Int) {
        if (view == null || vw <= 0 || vh <= 0) return
        val viewW = view.width.toFloat()
        val viewH = view.height.toFloat()
        if (viewW <= 0f || viewH <= 0f) return
        val viewRatio = viewW / viewH
        val videoRatio = vw.toFloat() / vh.toFloat()
        val scaleX: Float
        val scaleY: Float
        if (videoRatio > viewRatio) {
            scaleX = videoRatio / viewRatio
            scaleY = 1f
        } else {
            scaleX = 1f
            scaleY = viewRatio / videoRatio
        }
        val matrix = Matrix().apply {
            setScale(scaleX, scaleY, viewW / 2f, viewH / 2f)
        }
        view.setTransform(matrix)
    }

    // Create & release MediaPlayer cleanly per layer URI
    DisposableEffect(uriString, surfaceRef) {
        val surface = surfaceRef
        if (surface == null) {
            return@DisposableEffect onDispose { }
        }
        val player = MediaPlayer()
        mediaPlayerRef = player
        isPrepared = false
        firstFrameDrawn = false

        try {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build()
            )
            player.setSurface(surface)
            player.setDataSource(context, Uri.parse(uriString))
            player.setOnVideoSizeChangedListener { _, w, h ->
                videoWidth = w
                videoHeight = h
                applyCenterCropMatrix(textureViewRef, w, h)
            }
            player.setOnInfoListener { _, what, _ ->
                if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                    firstFrameDrawn = true
                }
                false
            }
            player.setOnPreparedListener { mp ->
                isPrepared = true
                val vol = latestVolume
                mp.setVolume(vol, vol)
                val targetMs = (((latestCurrentTimeUs - latestStartTimeUs).coerceAtLeast(0L) * latestSpeed) / 1000L).toInt()
                    .coerceIn(0, mp.duration.coerceAtLeast(0))
                runCatching {
                    mp.seekTo(targetMs.toLong(), MediaPlayer.SEEK_CLOSEST)
                }.onFailure {
                    runCatching { mp.seekTo(targetMs) }
                }
                if (latestIsPlaying) {
                    runCatching {
                        val params = PlaybackParams().apply { speed = latestSpeed }
                        mp.playbackParams = params
                    }
                    runCatching { mp.start() }
                    firstFrameDrawn = true
                }
            }
            player.setOnSeekCompleteListener {
                firstFrameDrawn = true
            }
            player.setOnErrorListener { _, _, _ ->
                isPrepared = false
                true
            }
            player.prepareAsync()
        } catch (_: Throwable) {
            isPrepared = false
        }

        onDispose {
            isPrepared = false
            mediaPlayerRef = null
            runCatching {
                if (player.isPlaying) player.stop()
            }
            runCatching { player.release() }
        }
    }

    // Sync volume & playback speed dynamically
    LaunchedEffect(isPrepared, latestVolume, latestSpeed, isPlaying) {
        val mp = mediaPlayerRef ?: return@LaunchedEffect
        if (!isPrepared) return@LaunchedEffect
        runCatching { mp.setVolume(latestVolume, latestVolume) }
        if (isPlaying) {
            runCatching {
                val params = PlaybackParams().apply { speed = latestSpeed }
                mp.playbackParams = params
            }
        }
    }

    // Sync play/pause & timeline position (supports regular speed AND full speed/time-remap curves)
    LaunchedEffect(isPrepared, isPlaying, currentTimeUs, layer.startTimeUs, layer.durationUs, layer.speedMode, layer.speedCurve) {
        val mp = mediaPlayerRef ?: return@LaunchedEffect
        if (!isPrepared) return@LaunchedEffect
        val maxMs = mp.duration.coerceAtLeast(0).toLong()
        val relUs = (currentTimeUs - layer.startTimeUs).coerceAtLeast(0L)
        val useCurve = latestSpeedMode == ClipSpeedMode.GRAPH
        val normT = (relUs.toDouble() / latestDurationUs.toDouble()).coerceIn(0.0, 1.0)
        val desiredMs = if (useCurve) {
            (ClipSpeedCurveService.evaluateFrameProgress(latestSpeedCurve, normT) * maxMs.toDouble())
                .toLong()
                .coerceIn(0L, maxMs)
        } else {
            ((relUs * latestSpeed) / 1000L)
                .toLong()
                .coerceIn(0L, maxMs)
        }
        val actualMs = runCatching { mp.currentPosition.toLong() }.getOrDefault(0L)

        if (isPlaying) {
            if (useCurve && latestSpeedCurve.isTimeRemap) {
                val slope = ClipSpeedCurveService.evaluateFrameSlope(latestSpeedCurve, normT)
                val targetSpeed = ClipSpeedCurveService.evaluateSpeedAt(latestSpeedCurve, normT).toFloat().coerceIn(0.1f, 10f)
                if (slope <= 0.02 || abs(actualMs - desiredMs) > 120L) {
                    runCatching { mp.seekTo(desiredMs, MediaPlayer.SEEK_CLOSEST_SYNC) }
                } else {
                    runCatching {
                        val params = PlaybackParams().apply { speed = targetSpeed }
                        mp.playbackParams = params
                    }
                }
            } else if (useCurve) {
                val instSpeed = ClipSpeedCurveService.evaluateSpeedAt(latestSpeedCurve, normT).toFloat().coerceIn(0.1f, 10f)
                runCatching {
                    val params = PlaybackParams().apply { speed = instSpeed }
                    mp.playbackParams = params
                }
                if (abs(actualMs - desiredMs) > 220L) {
                    runCatching { mp.seekTo(desiredMs, MediaPlayer.SEEK_CLOSEST_SYNC) }
                }
            } else if (abs(actualMs - desiredMs) > 280L) {
                runCatching { mp.seekTo(desiredMs, MediaPlayer.SEEK_CLOSEST_SYNC) }
            }
            if (!runCatching { mp.isPlaying }.getOrDefault(false)) {
                runCatching { mp.start() }
                firstFrameDrawn = true
            }
        } else {
            if (runCatching { mp.isPlaying }.getOrDefault(false)) {
                runCatching { mp.pause() }
            }
            if (abs(actualMs - desiredMs) > 45L) {
                runCatching { mp.seekTo(desiredMs, MediaPlayer.SEEK_CLOSEST) }
                    .onFailure { runCatching { mp.seekTo(desiredMs.toInt()) } }
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    isOpaque = false
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                            surfaceRef?.release()
                            surfaceRef = Surface(st)
                            applyCenterCropMatrix(this@apply, videoWidth, videoHeight)
                        }

                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
                            applyCenterCropMatrix(this@apply, videoWidth, videoHeight)
                        }

                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                            surfaceRef?.release()
                            surfaceRef = null
                            return true
                        }

                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) {
                            if (!firstFrameDrawn) firstFrameDrawn = true
                        }
                    }
                    textureViewRef = this
                }
            },
            update = { view ->
                textureViewRef = view
                if (videoWidth > 0 && videoHeight > 0) {
                    applyCenterCropMatrix(view, videoWidth, videoHeight)
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Show decoded poster frame smoothly until TextureView draws its first frame
        if (!firstFrameDrawn) {
            fallbackPoster?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = layer.name,
                    contentScale = ContentScale.Crop,
                    colorFilter = colorFilter,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}
