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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.example.core.model.ClipSpeedCurveData
import com.example.core.model.ClipSpeedMode
import com.example.core.model.EditorLayer
import com.example.core.service.ClipSpeedCurveService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong

// Minimum forward speed where Android MediaPlayer.PlaybackParams advances reliably without stalling
private const val MIN_MEDIA_PLAYER_FORWARD_SPEED = 0.12
private const val FRAME_CACHE_BUCKET_MS = 16L
private const val FRAME_CACHE_MAX_BYTES = 32 * 1024 * 1024
private const val HANDOFF_SEEK_TIMEOUT_NANOS = 220_000_000L

private data class VideoPlaybackSyncInput(
    val isPlaying: Boolean,
    val currentTimeUs: Long,
    val startTimeUs: Long,
    val durationUs: Long,
    val speedMode: ClipSpeedMode,
    val speedCurve: ClipSpeedCurveData,
    val speedMultiplier: Float,
    val volume: Float,
    val isMuted: Boolean,
    val keepPitch: Boolean,
    val pitchSemitones: Float
)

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
 * Plays real video frames + embedded audio synchronized with the editor timeline, supporting
 * Speed curves, Time Remap curves, smooth reverse playback, freeze frame holds, and pitch control.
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
    val latestIsMuted by rememberUpdatedState(layer.audio.isMuted)
    val latestKeepPitch by rememberUpdatedState(layer.audio.keepPitch)
    val latestPitchSemitones by rememberUpdatedState(layer.audio.pitchSemitones)
    val latestStartTimeUs by rememberUpdatedState(layer.startTimeUs)

    var textureViewRef by remember { mutableStateOf<TextureView?>(null) }
    var surfaceRef by remember { mutableStateOf<Surface?>(null) }
    var mediaPlayerRef by remember { mutableStateOf<MediaPlayer?>(null) }
    var isPrepared by remember { mutableStateOf(false) }
    var videoWidth by remember { mutableStateOf(0) }
    var videoHeight by remember { mutableStateOf(0) }
    var firstFrameDrawn by remember { mutableStateOf(false) }
    var sourceDurationMs by remember(uriString) { mutableStateOf(0L) }
    var fallbackPoster by remember(uriString) { mutableStateOf<Bitmap?>(VideoThumbnailCache.get("$uriString@0")) }
    var overrideFrameBitmap by remember(uriString) { mutableStateOf<Bitmap?>(null) }
    var useOverlayFrame by remember(uriString) { mutableStateOf(false) }

    val frameRequestFlow = remember(uriString) { kotlinx.coroutines.flow.MutableStateFlow<Long?>(null) }
    val frameCache = remember(uriString) {
        object : LruCache<Long, Bitmap>(FRAME_CACHE_MAX_BYTES) {
            override fun sizeOf(key: Long, value: Bitmap): Int = value.allocationByteCount.coerceAtLeast(1)
        }
    }

    val seekState = remember(uriString, surfaceRef) {
        object {
            @Volatile var seekInFlight = false
            @Volatile var pendingHandoffSeek = false
            @Volatile var playerStarted = false
            @Volatile var cachedDurationMs = 0L
            var handoffStartedNanos = 0L
            var lastSeekReqMs = -1L
            var lastSeekReqNanos = 0L
            var lastDriftCheckNanos = 0L
            var lastAppliedSpeed = 1.0f
            var lastAppliedPitch = 1.0f
            var hasCustomPlaybackParams = false
            var lastVolume = -1f
            var wasInOverlayMode = false
            var lastMatrixViewW = -1
            var lastMatrixViewH = -1
            var lastMatrixVideoW = -1
            var lastMatrixVideoH = -1
        }
    }

    val needsRetriever = isPlaying.not() && layer.speedMode == ClipSpeedMode.GRAPH && layer.speedCurve.isTimeRemap ||
        (layer.speedMode == ClipSpeedMode.GRAPH && layer.speedCurve.isTimeRemap)

    // Load a crisp poster frame + exact source duration immediately while MediaPlayer prepares
    LaunchedEffect(uriString) {
        if (fallbackPoster == null) {
            fallbackPoster = VideoThumbnailCache.loadFrame(context, uriString, 0L)
        }
        if (sourceDurationMs <= 0L) {
            val durUs = VideoThumbnailCache.readDurationUs(context, uriString)
            if (durUs != null && durUs > 0L) {
                sourceDurationMs = durUs / 1000L
            }
        }
    }

    // Open dedicated single-thread MediaMetadataRetriever ONLY when Time-Remap / Reverse / Freeze is actually active.
    // Normal forward playback uses pure hardware MediaPlayer with zero competing decoder load.
    val ioSingleDispatcher = remember { Dispatchers.IO.limitedParallelism(1) }
    LaunchedEffect(uriString, needsRetriever) {
        if (!needsRetriever) return@LaunchedEffect
        var retriever: MediaMetadataRetriever? = null
        try {
            withContext(ioSingleDispatcher) {
                val r = MediaMetadataRetriever()
                runCatching { r.setDataSource(context, Uri.parse(uriString)) }
                    .onSuccess {
                        retriever = r
                        if (sourceDurationMs <= 0L) {
                            val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                            if (d != null && d > 0L) {
                                withContext(Dispatchers.Main.immediate) {
                                    sourceDurationMs = d
                                }
                            }
                        }
                    }
                    .onFailure { runCatching { r.release() } }
            }

            frameRequestFlow.collect { reqMs ->
                val targetMs = reqMs ?: return@collect
                val bucket = (targetMs / FRAME_CACHE_BUCKET_MS).coerceAtLeast(0L)
                val cached = frameCache.get(bucket)
                if (cached != null && !cached.isRecycled) {
                    if (overrideFrameBitmap !== cached) overrideFrameBitmap = cached
                    return@collect
                }
                val r = retriever ?: return@collect
                val decoded = withContext(ioSingleDispatcher) {
                    try {
                        val raw = r.getFrameAtTime(
                            (targetMs * 1000L).coerceAtLeast(0L),
                            MediaMetadataRetriever.OPTION_CLOSEST
                        ) ?: r.getFrameAtTime(
                            (targetMs * 1000L).coerceAtLeast(0L),
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                        )
                        raw?.let { frame ->
                            val maxDim = 560
                            if (frame.width > maxDim || frame.height > maxDim) {
                                val ratio = frame.width.toFloat() / frame.height.toFloat().coerceAtLeast(1f)
                                val w = if (ratio >= 1f) maxDim else (maxDim * ratio).toInt().coerceAtLeast(1)
                                val h = if (ratio >= 1f) (maxDim / ratio).toInt().coerceAtLeast(1) else maxDim
                                Bitmap.createScaledBitmap(frame, w, h, true).also {
                                    if (it !== frame) frame.recycle()
                                }
                            } else {
                                frame
                            }
                        }
                    } catch (_: Throwable) {
                        null
                    }
                }
                if (decoded != null) {
                    frameCache.put(bucket, decoded)
                    overrideFrameBitmap = decoded
                }
            }
        } finally {
            withContext(ioSingleDispatcher) {
                runCatching { retriever?.release() }
            }
            frameCache.evictAll()
        }
    }

    fun applyCenterCropMatrix(view: TextureView?, vw: Int, vh: Int, force: Boolean = false) {
        if (view == null || vw <= 0 || vh <= 0) return
        val viewW = view.width
        val viewH = view.height
        if (viewW <= 0 || viewH <= 0) return
        if (!force &&
            viewW == seekState.lastMatrixViewW &&
            viewH == seekState.lastMatrixViewH &&
            vw == seekState.lastMatrixVideoW &&
            vh == seekState.lastMatrixVideoH
        ) {
            return
        }
        seekState.lastMatrixViewW = viewW
        seekState.lastMatrixViewH = viewH
        seekState.lastMatrixVideoW = vw
        seekState.lastMatrixVideoH = vh

        val wf = viewW.toFloat()
        val hf = viewH.toFloat()
        val viewRatio = wf / hf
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
            setScale(scaleX, scaleY, wf / 2f, hf / 2f)
        }
        view.setTransform(matrix)
    }

    fun requestClosestSeek(mp: MediaPlayer, targetMs: Long, minDeltaMs: Long) {
        val now = System.nanoTime()
        if (seekState.seekInFlight && (now - seekState.lastSeekReqNanos) < 120_000_000L) return
        if (seekState.lastSeekReqMs >= 0L &&
            abs(targetMs - seekState.lastSeekReqMs) < minDeltaMs &&
            (now - seekState.lastSeekReqNanos) < 140_000_000L
        ) {
            return
        }
        seekState.seekInFlight = true
        seekState.lastSeekReqMs = targetMs
        seekState.lastSeekReqNanos = now
        runCatching {
            mp.seekTo(targetMs, MediaPlayer.SEEK_CLOSEST)
        }.onFailure {
            runCatching { mp.seekTo(targetMs.toInt()) }.onFailure {
                seekState.seekInFlight = false
            }
        }
    }

    fun applyAudioVolume(mp: MediaPlayer, volume: Float) {
        if (abs(volume - seekState.lastVolume) > 0.01f) {
            runCatching { mp.setVolume(volume, volume) }
            seekState.lastVolume = volume
        }
    }

    fun applyPlaybackParamsIfNeeded(mp: MediaPlayer, speed: Float, pitch: Float) {
        val clampedSpeed = speed.coerceIn(0.1f, 10f)
        val clampedPitch = pitch.coerceIn(0.25f, 4f)
        val isDefault = abs(clampedSpeed - 1.0f) <= 0.02f && abs(clampedPitch - 1.0f) <= 0.02f
        // Never touch MediaPlayer.playbackParams at default 1.0x speed / 1.0 pitch — avoids OEM software resampling stutter!
        if (isDefault && !seekState.hasCustomPlaybackParams) {
            return
        }
        if (abs(clampedSpeed - seekState.lastAppliedSpeed) > 0.02f ||
            abs(clampedPitch - seekState.lastAppliedPitch) > 0.02f
        ) {
            runCatching {
                mp.playbackParams = PlaybackParams().apply {
                    this.speed = clampedSpeed
                    this.pitch = clampedPitch
                }
                seekState.lastAppliedSpeed = clampedSpeed
                seekState.lastAppliedPitch = clampedPitch
                seekState.hasCustomPlaybackParams = !isDefault
            }
        }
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
                applyCenterCropMatrix(textureViewRef, w, h, force = true)
            }
            player.setOnInfoListener { _, what, _ ->
                if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                    firstFrameDrawn = true
                }
                false
            }
            player.setOnPreparedListener { mp ->
                isPrepared = true
                seekState.playerStarted = false
                val mpDurMs = mp.duration.coerceAtLeast(0).toLong()
                if (mpDurMs > 0L) {
                    sourceDurationMs = mpDurMs
                    seekState.cachedDurationMs = mpDurMs
                }
                val maxMs = mpDurMs.coerceAtLeast(sourceDurationMs)
                val relUs = (latestCurrentTimeUs - latestStartTimeUs).coerceAtLeast(0L)
                val normT = (relUs.toDouble() / latestDurationUs.toDouble()).coerceIn(0.0, 1.0)
                val targetMs = if (latestSpeedMode == ClipSpeedMode.GRAPH) {
                    (ClipSpeedCurveService.evaluateTimeRemapState(latestSpeedCurve, normT).sourceProgress * maxMs.toDouble())
                        .roundToLong()
                        .coerceIn(0L, maxMs)
                } else {
                    ((relUs * latestSpeed) / 1000L).toLong().coerceIn(0L, maxMs)
                }
                val vol = if (latestIsMuted) 0f else latestVolume
                applyAudioVolume(mp, vol)
                if (targetMs > 40L) {
                    requestClosestSeek(mp, targetMs, minDeltaMs = 0L)
                }
            }
            player.setOnSeekCompleteListener {
                seekState.seekInFlight = false
                seekState.pendingHandoffSeek = false
                firstFrameDrawn = true
            }
            player.setOnErrorListener { _, _, _ ->
                seekState.seekInFlight = false
                seekState.pendingHandoffSeek = false
                seekState.playerStarted = false
                isPrepared = false
                true
            }
            player.prepareAsync()
        } catch (_: Throwable) {
            isPrepared = false
        }

        onDispose {
            isPrepared = false
            seekState.seekInFlight = false
            seekState.pendingHandoffSeek = false
            seekState.playerStarted = false
            mediaPlayerRef = null
            runCatching {
                if (player.isPlaying) player.stop()
            }
            runCatching { player.release() }
        }
    }

    // Sequential non-cancelling playback & time-remap synchronization engine
    LaunchedEffect(uriString, isPrepared, mediaPlayerRef, sourceDurationMs) {
        snapshotFlow {
            VideoPlaybackSyncInput(
                isPlaying = latestIsPlaying,
                currentTimeUs = latestCurrentTimeUs,
                startTimeUs = latestStartTimeUs,
                durationUs = latestDurationUs,
                speedMode = latestSpeedMode,
                speedCurve = latestSpeedCurve,
                speedMultiplier = latestSpeed,
                volume = latestVolume,
                isMuted = latestIsMuted,
                keepPitch = latestKeepPitch,
                pitchSemitones = latestPitchSemitones
            )
        }.collect { input ->
            val mp = mediaPlayerRef
            val maxMs = if (seekState.cachedDurationMs > 0L) seekState.cachedDurationMs else sourceDurationMs.coerceAtLeast(0L)
            if (maxMs <= 0L) return@collect

            val relUs = (input.currentTimeUs - input.startTimeUs).coerceAtLeast(0L)
            val useCurve = input.speedMode == ClipSpeedMode.GRAPH
            val isTimeRemap = useCurve && input.speedCurve.isTimeRemap
            val normT = (relUs.toDouble() / input.durationUs.toDouble()).coerceIn(0.0, 1.0)
            val remapSample = if (isTimeRemap) {
                ClipSpeedCurveService.evaluateTimeRemapState(input.speedCurve, normT)
            } else {
                null
            }
            val desiredMs = when {
                remapSample != null -> (remapSample.sourceProgress * maxMs.toDouble())
                    .roundToLong()
                    .coerceIn(0L, maxMs)
                useCurve -> (ClipSpeedCurveService.evaluateFrameProgress(input.speedCurve, normT) * maxMs.toDouble())
                    .roundToLong()
                    .coerceIn(0L, maxMs)
                else -> ((relUs * input.speedMultiplier) / 1000L)
                    .toLong()
                    .coerceIn(0L, maxMs)
            }
            val effectiveVol = if (input.isMuted) 0f else input.volume.coerceIn(0f, 1f)
            val effectivePitch = if (input.keepPitch) {
                1.0f
            } else {
                2.0f.pow(input.pitchSemitones / 12.0f).coerceIn(0.25f, 4.0f)
            }

            if (!input.isPlaying) {
                seekState.pendingHandoffSeek = false
                if (mp != null && isPrepared) {
                    if (seekState.playerStarted) {
                        runCatching { mp.pause() }
                        seekState.playerStarted = false
                    }
                    applyAudioVolume(mp, 0f)
                }
                if (isTimeRemap) {
                    useOverlayFrame = true
                    seekState.wasInOverlayMode = true
                    frameRequestFlow.value = desiredMs
                } else {
                    useOverlayFrame = false
                    if (mp != null && isPrepared) {
                        val lastReq = seekState.lastSeekReqMs
                        if (lastReq < 0L || abs(desiredMs - lastReq) >= 24L) {
                            requestClosestSeek(mp, desiredMs, minDeltaMs = 24L)
                        }
                    } else {
                        useOverlayFrame = true
                        frameRequestFlow.value = desiredMs
                    }
                }
            } else if (remapSample != null) {
                // Pure mathematical routing from v(t) = dS/dτ; timeline clock always keeps advancing
                val signedVelocity = remapSample.signedVelocity
                if (signedVelocity >= MIN_MEDIA_PLAYER_FORWARD_SPEED && mp != null && isPrepared) {
                    val targetSpeed = signedVelocity.toFloat().coerceIn(0.1f, 10f)
                    val actualMs = runCatching { mp.currentPosition.toLong() }.getOrDefault(0L)
                    val playingNow = runCatching { mp.isPlaying }.getOrDefault(false)
                    val nowNanos = System.nanoTime()
                    val handoffTimedOut = seekState.pendingHandoffSeek &&
                        (nowNanos - seekState.handoffStartedNanos) > HANDOFF_SEEK_TIMEOUT_NANOS
                    if (handoffTimedOut) {
                        seekState.pendingHandoffSeek = false
                    }

                    if (!playingNow || seekState.wasInOverlayMode || seekState.pendingHandoffSeek) {
                        if (abs(actualMs - desiredMs) > 45L && !seekState.pendingHandoffSeek) {
                            // Seek while paused & muted with overlay holding exact T(t) to prevent turnaround jump/flash
                            if (playingNow) runCatching { mp.pause() }
                            applyAudioVolume(mp, 0f)
                            seekState.pendingHandoffSeek = true
                            seekState.handoffStartedNanos = nowNanos
                            useOverlayFrame = true
                            frameRequestFlow.value = desiredMs
                            requestClosestSeek(mp, desiredMs, minDeltaMs = 12L)
                        } else if (seekState.pendingHandoffSeek && abs(actualMs - desiredMs) > 55L) {
                            useOverlayFrame = true
                            frameRequestFlow.value = desiredMs
                        } else {
                            // MediaPlayer is aligned at T(t): hand off cleanly at exact velocity v(t)
                            seekState.pendingHandoffSeek = false
                            applyAudioVolume(mp, effectiveVol)
                            applyPlaybackParamsIfNeeded(mp, targetSpeed, effectivePitch)
                            if (!runCatching { mp.isPlaying }.getOrDefault(false)) {
                                runCatching { mp.start() }
                                seekState.playerStarted = true
                            }
                            firstFrameDrawn = true
                            seekState.wasInOverlayMode = false
                            useOverlayFrame = false
                            overrideFrameBitmap = null
                        }
                    } else {
                        applyAudioVolume(mp, effectiveVol)
                        applyPlaybackParamsIfNeeded(mp, targetSpeed, effectivePitch)
                        if (!seekState.seekInFlight &&
                            abs(actualMs - desiredMs) > 280L &&
                            (nowNanos - seekState.lastSeekReqNanos) > 350_000_000L
                        ) {
                            requestClosestSeek(mp, desiredMs, minDeltaMs = 40L)
                        }
                        useOverlayFrame = false
                    }
                } else {
                    // v(t) < 0 (reverse), v(t) == 0 (flat hold), or ultra-slow ascending below MediaPlayer floor:
                    // drive exact frame T(t) through reused single-thread retriever with zero drift
                    seekState.pendingHandoffSeek = false
                    if (mp != null && isPrepared) {
                        if (seekState.playerStarted) {
                            runCatching { mp.pause() }
                            seekState.playerStarted = false
                        }
                        applyAudioVolume(mp, 0f)
                    }
                    useOverlayFrame = true
                    seekState.wasInOverlayMode = true
                    frameRequestFlow.value = desiredMs
                }
            } else {
                seekState.pendingHandoffSeek = false
                useOverlayFrame = false
                seekState.wasInOverlayMode = false
                if (mp != null && isPrepared) {
                    val targetSpeed = if (useCurve) {
                        ClipSpeedCurveService.evaluateSpeedAt(input.speedCurve, normT).toFloat().coerceIn(0.1f, 10f)
                    } else {
                        input.speedMultiplier.coerceIn(0.1f, 10f)
                    }
                    applyAudioVolume(mp, effectiveVol)
                    applyPlaybackParamsIfNeeded(mp, targetSpeed, effectivePitch)
                    if (!seekState.playerStarted) {
                        val actualMs = runCatching { mp.currentPosition.toLong() }.getOrDefault(0L)
                        if (abs(actualMs - desiredMs) > 80L) {
                            requestClosestSeek(mp, desiredMs, minDeltaMs = 30L)
                        }
                        runCatching { mp.start() }
                        seekState.playerStarted = true
                        seekState.lastDriftCheckNanos = System.nanoTime()
                        firstFrameDrawn = true
                    } else {
                        // Smooth hardware playback: only check drift every 500ms, and ONLY re-seek on huge desync (>750ms)
                        val nowNanos = System.nanoTime()
                        if (nowNanos - seekState.lastDriftCheckNanos > 500_000_000L) {
                            seekState.lastDriftCheckNanos = nowNanos
                            if (!seekState.seekInFlight &&
                                (nowNanos - seekState.lastSeekReqNanos) > 1_200_000_000L
                            ) {
                                val actualMs = runCatching { mp.currentPosition.toLong() }.getOrDefault(desiredMs)
                                if (abs(actualMs - desiredMs) > 750L) {
                                    requestClosestSeek(mp, desiredMs, minDeltaMs = 100L)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    // Opaque TextureView avoids extra full-screen alpha-blend GPU fill-rate overhead
                    isOpaque = true
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                            surfaceRef?.release()
                            surfaceRef = Surface(st)
                            applyCenterCropMatrix(this@apply, videoWidth, videoHeight, force = true)
                        }

                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
                            applyCenterCropMatrix(this@apply, videoWidth, videoHeight, force = true)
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
                    applyCenterCropMatrix(view, videoWidth, videoHeight, force = false)
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Exact frame overlay for Reverse, Freeze Frame, Boomerang, Ping-pong, Rewind, Replay, Stutter, & paused Time-Remap scrub
        val activeOverlayBitmap = if (useOverlayFrame) overrideFrameBitmap else null
        if (activeOverlayBitmap != null && !activeOverlayBitmap.isRecycled) {
            Image(
                bitmap = activeOverlayBitmap.asImageBitmap(),
                contentDescription = layer.name,
                contentScale = ContentScale.Crop,
                colorFilter = colorFilter,
                modifier = Modifier.fillMaxSize()
            )
        } else if (!firstFrameDrawn) {
            // Show decoded poster frame smoothly until TextureView draws its first frame
            fallbackPoster?.let { bmp ->
                if (!bmp.isRecycled) {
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
}
