package com.example.features.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.core.model.EditorLayer
import com.example.core.model.EditorProject
import com.example.core.model.LayerType
import com.example.core.model.formatShortTimeUs
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette
import com.example.ui.theme.S5AudioGreenBottom
import com.example.ui.theme.S5AudioGreenMid
import com.example.ui.theme.S5AudioGreenTop
import com.example.ui.theme.S5AudioWaveGreen
import com.example.ui.theme.S5Red
import com.example.ui.theme.S5RedBright
import com.example.ui.theme.S5RedDeep
import com.example.ui.theme.S5TextYellowBottom
import com.example.ui.theme.S5TextYellowMid
import com.example.ui.theme.S5TextYellowTop
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Multi-Layer Timeline with Fixed Center Playhead matching the user's redesigned visual layout:
 * - Red Vertical Playhead stays strictly FIXED at the horizontal center of the Timeline Workspace,
 *   emerging from directly beneath the glossy red MM:SS pill.
 * - Top-right ending-time white badge is removed; MM:SS ruler ticks scroll inline beside the red pill.
 * - Each layer track displays a tactile frosted 3D square icon badge on the left (no dark corner pill):
 *     * VIDEO: repeating filmstrip frames with crisp white vertical dividers + frosted Videocam badge
 *     * PHOTO/PNG: single continuous panoramic image + frosted outlined Image badge
 *     * TEXT: vibrant glossy golden yellow gradient + frosted T badge + bold white text content
 *     * AUDIO: vibrant glossy emerald green gradient + lime waveform + frosted MusicNote badge + dark filename
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TimelineBarSection(
    project: EditorProject,
    selectedLayerId: String?,
    currentTimeUs: Long,
    pxPerSec: Float,
    isPlaying: Boolean,
    showAudioQuickPopup: Boolean,
    onScrubTo: (Long) -> Unit,
    onZoomTimeline: (Float) -> Unit,
    onToggleSelectLayer: (String) -> Unit,
    onDeselectAll: () -> Unit,
    onMoveLayerStart: (String, Long) -> Unit,
    onTrimLayerEdge: (String, Boolean, Long) -> Unit,
    onThumbnailClick: () -> Unit,
    onDuplicateLayer: () -> Unit,
    onDeleteLayer: () -> Unit,
    onToggleLock: (String) -> Unit,
    onToggleHide: (String) -> Unit,
    onBringToFront: (String) -> Unit,
    onSendToBack: (String) -> Unit,
    onOpenEraser: () -> Unit,
    onOpenVolume: () -> Unit,
    onExtractAudio: () -> Unit,
    onOpenEq: () -> Unit,
    onOpenAudioFx: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
    val density = LocalDensity.current
    val hScroll = rememberScrollState()
    val vScroll = rememberScrollState()

    val endingUs = project.endingPointUs.coerceAtLeast(5_000_000L)
    val durationSec = endingUs / 1_000_000f
    val pxPerSecPx = with(density) { pxPerSec.dp.toPx() }.coerceAtLeast(1f)

    val latestEndingUs by rememberUpdatedState(endingUs)
    val latestPxPerSecPx by rememberUpdatedState(pxPerSecPx)
    val latestIsPlaying by rememberUpdatedState(isPlaying)
    val latestOnScrubTo by rememberUpdatedState(onScrubTo)
    val latestCurrentTimeUs by rememberUpdatedState(currentTimeUs)
    var isProgrammaticScroll by remember { mutableStateOf(false) }

    // Scroll -> Playhead time (only when user naturally scrolls/flings the timeline)
    LaunchedEffect(hScroll) {
        snapshotFlow { hScroll.value }
            .distinctUntilChanged()
            .collect { scrollPx ->
                if (!isProgrammaticScroll && !latestIsPlaying && hScroll.isScrollInProgress) {
                    val timeUs = ((scrollPx / latestPxPerSecPx) * 1_000_000f)
                        .toLong()
                        .coerceIn(0L, latestEndingUs)
                    latestOnScrubTo(timeUs)
                }
            }
    }

    // Playback / Zoom / Project switch / External time jump -> Scroll position
    LaunchedEffect(project.id, currentTimeUs, pxPerSecPx, hScroll.maxValue, isPlaying) {
        if (!hScroll.isScrollInProgress) {
            val targetPx = ((latestCurrentTimeUs / 1_000_000f) * pxPerSecPx)
                .roundToInt()
                .coerceIn(0, hScroll.maxValue.coerceAtLeast(0))
            if (abs(hScroll.value - targetPx) > 1) {
                isProgrammaticScroll = true
                hScroll.scrollTo(targetPx)
                isProgrammaticScroll = false
            }
        }
    }

    // Top layer in Timeline = Front in Canvas
    val orderedLayers = remember(project.layers) {
        project.layers.sortedByDescending { it.trackIndex }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.backgroundBrush)
            // Two-finger pinch to zoom timeline content around fixed center playhead
            .pointerInput(Unit) {
                awaitEachGesture {
                    var lastDist: Float? = null
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        if (pressed.size == 2) {
                            val d = hypot(
                                pressed[0].position.x - pressed[1].position.x,
                                pressed[0].position.y - pressed[1].position.y
                            ).coerceAtLeast(1f)
                            val prev = lastDist
                            if (prev != null) {
                                val factor = (d / prev).coerceIn(0.85f, 1.18f)
                                if (abs(factor - 1f) > 0.01f) {
                                    onZoomTimeline(factor)
                                    pressed.forEach { it.consume() }
                                }
                            }
                            lastDist = d
                        } else {
                            lastDist = null
                        }
                    }
                }
            }
    ) {
        val viewportWidth = maxWidth
        val halfViewport: Dp = viewportWidth / 2
        val totalSeconds = kotlin.math.ceil(durationSec.toDouble()).toInt().coerceAtLeast(6)
        val timelineContentWidth: Dp = ((totalSeconds + 0.6f) * pxPerSec).dp.coerceAtLeast(halfViewport)
        val thumbnailSize = 68.dp
        val thumbnailGap = 14.dp
        val rulerHeight = 28.dp
        val trackHeight = 50.dp
        val trackSpacing = 8.dp

        // Scrollable Timeline Content moving smoothly UNDER the fixed center playhead
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { onDeselectAll() })
                }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .horizontalScroll(hScroll)
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.Top
            ) {
                // Start padding ensures 00:00 aligns dead-center under the fixed red playhead.
                // Thumbnail Anchor Card sits neatly just to the left of 00:00.
                Box(
                    modifier = Modifier
                        .width(halfViewport)
                        .fillMaxHeight()
                        .padding(top = rulerHeight + 36.dp, end = thumbnailGap),
                    contentAlignment = Alignment.TopEnd
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size(thumbnailSize)
                                .shadow(
                                    elevation = 10.dp,
                                    shape = RoundedCornerShape(14.dp),
                                    ambientColor = Color.Black,
                                    spotColor = Color.Black
                                )
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color(0xFF1B1B1F), Color(0xFF0E0E11))
                                    )
                                )
                                .border(
                                    width = 1.2.dp,
                                    brush = Brush.verticalGradient(
                                        listOf(
                                            Color.White.copy(alpha = 0.22f),
                                            Color.White.copy(alpha = 0.08f)
                                        )
                                    ),
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable(onClick = onThumbnailClick)
                                .testTag("timeline_thumbnail_anchor"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = stringResource(R.string.thumbnail_label),
                                tint = Color.White,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.thumbnail_label),
                            color = palette.textSecondary,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp
                        )
                    }
                }

                // Main Time Ruler Row + Vertically Scrollable Layer Tracks (origin x = 0 is 00:00)
                Column(
                    modifier = Modifier
                        .width(timelineContentWidth)
                        .fillMaxHeight()
                ) {
                    // Inline MM:SS Ruler Row (same band as the fixed glossy red pill!)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(rulerHeight),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        val labelStepSec = when {
                            pxPerSec < 28f -> 3
                            pxPerSec < 44f -> 2
                            else -> 1
                        }
                        for (s in 0..totalSeconds step labelStepSec) {
                            val labelX = (s * pxPerSec).dp
                            Text(
                                text = formatShortTimeUs(s * 1_000_000L),
                                color = palette.textSecondary.copy(alpha = 0.88f),
                                fontFamily = JetBrainsMonoFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier
                                    .offset(x = labelX)
                                    .padding(top = 4.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(4.dp))

                    // Stacked fixed-height tracks (scroll vertically independently of the pinned ruler)
                    Column(
                        verticalArrangement = Arrangement.spacedBy(trackSpacing),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(vScroll)
                            .padding(bottom = 16.dp)
                    ) {
                        if (orderedLayers.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .width(220.dp)
                                    .height(trackHeight)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.clipBlockBrush)
                                    .border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(10.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Add media clip",
                                    color = Color(0xFF232429),
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp
                                )
                            }
                        } else {
                            orderedLayers.forEach { layer ->
                                val keyframes = project.keyframeTracks[layer.id]?.keyframes.orEmpty()
                                val isSelected = layer.id == selectedLayerId
                                var showContext by remember { mutableStateOf(false) }
                                val startDp = ((layer.startTimeUs / 1_000_000f) * pxPerSec).dp
                                val widthDp = ((layer.durationUs / 1_000_000f) * pxPerSec).dp.coerceAtLeast(56.dp)
                                val isAudio = layer.type == LayerType.AUDIO
                                val isText = layer.type == LayerType.TEXT
                                val isVideo = layer.type == LayerType.VIDEO
                                val isImage = layer.type == LayerType.PHOTO || layer.type == LayerType.PNG

                                val barBackground = when {
                                    isAudio -> Brush.verticalGradient(
                                        listOf(S5AudioGreenTop, S5AudioGreenMid, S5AudioGreenBottom)
                                    )
                                    isText -> Brush.verticalGradient(
                                        listOf(S5TextYellowTop, S5TextYellowMid, S5TextYellowBottom)
                                    )
                                    else -> palette.clipBlockBrush
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(trackHeight)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .offset(x = startDp)
                                            .width(widthDp)
                                            .height(trackHeight)
                                            .shadow(if (isSelected) 7.dp else 4.dp, RoundedCornerShape(10.dp))
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(barBackground)
                                            .border(
                                                width = if (isSelected) 2.2.dp else 1.dp,
                                                color = if (isSelected) S5Red else Color.White.copy(alpha = 0.25f),
                                                shape = RoundedCornerShape(10.dp)
                                            )
                                            .combinedClickable(
                                                onClick = { onToggleSelectLayer(layer.id) },
                                                onLongClick = {
                                                    if (!isSelected) onToggleSelectLayer(layer.id)
                                                    showContext = true
                                                }
                                            )
                                            .pointerInput(layer.id, pxPerSec, layer.isLocked, layer.isBaseLayer) {
                                                if (!layer.isLocked && !layer.isBaseLayer) {
                                                    detectHorizontalDragGestures { change, dragAmount ->
                                                        change.consume()
                                                        val deltaUs = ((dragAmount / density.density) / pxPerSec * 1_000_000f).toLong()
                                                        onMoveLayerStart(layer.id, deltaUs)
                                                    }
                                                }
                                            }
                                            .testTag("timeline_layer_${layer.id}")
                                    ) {
                                        // Track Background Content
                                        when {
                                            isAudio -> {
                                                // Translucent bright lime waveform rendered behind dark filename
                                                Canvas(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .padding(start = 46.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
                                                ) {
                                                    val barCount = (size.width / 3.5.dp.toPx()).toInt().coerceAtLeast(8)
                                                    val step = size.width / barCount
                                                    val mid = size.height / 2f
                                                    for (i in 0 until barCount) {
                                                        val envelope = 0.25f + 0.72f * abs(
                                                            sin(i * 0.34f + layer.id.hashCode() * 0.01f)
                                                        ) * (0.65f + 0.35f * abs(sin(i * 0.87f)))
                                                        val half = mid * envelope
                                                        val x = i * step + step * 0.5f
                                                        drawLine(
                                                            color = S5AudioWaveGreen.copy(alpha = 0.44f),
                                                            start = Offset(x, mid - half),
                                                            end = Offset(x, mid + half),
                                                            strokeWidth = 2.dp.toPx(),
                                                            cap = StrokeCap.Round
                                                        )
                                                    }
                                                }
                                            }
                                            isVideo -> {
                                                TimelineVideoFilmstrip(
                                                    layer = layer,
                                                    widthDp = widthDp,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                            isImage -> {
                                                TimelinePanoramicImageStrip(
                                                    layer = layer,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                        }

                                        // Subtle glossy top sheen on colored Text / Audio bars
                                        if (isText || isAudio) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(trackHeight * 0.45f)
                                                    .align(Alignment.TopCenter)
                                                    .background(
                                                        Brush.verticalGradient(
                                                            listOf(
                                                                Color.White.copy(alpha = 0.22f),
                                                                Color.Transparent
                                                            )
                                                        )
                                                    )
                                            )
                                        }

                                        // Main foreground row: Frosted 3D square icon badge + inline text (only on Text/Audio)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(
                                                    start = if (isSelected) 16.dp else 6.dp,
                                                    end = if (isSelected) 18.dp else 10.dp
                                                ),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            TimelineLayerIconBadge(type = layer.type)

                                            if (isText) {
                                                val displayText = layer.textStyle?.text
                                                    ?.takeIf { it.isNotBlank() }
                                                    ?: layer.name
                                                Text(
                                                    text = displayText,
                                                    color = Color.White,
                                                    fontFamily = InterFont,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 15.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    style = TextStyle(
                                                        shadow = Shadow(
                                                            color = Color.Black.copy(alpha = 0.30f),
                                                            offset = Offset(0f, 1.5f),
                                                            blurRadius = 3f
                                                        )
                                                    ),
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                            } else if (isAudio) {
                                                Text(
                                                    text = layer.name,
                                                    color = Color(0xFF101510),
                                                    fontFamily = InterFont,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 13.5.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                            }
                                        }

                                        // Subtle Lock / Hidden indicator at trailing edge when active
                                        if (layer.isLocked || layer.isHidden) {
                                            Row(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(
                                                        top = 4.dp,
                                                        end = if (isSelected) 18.dp else 6.dp
                                                    )
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(Color.Black.copy(alpha = 0.50f))
                                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                if (layer.isLocked) {
                                                    Icon(
                                                        Icons.Rounded.Lock,
                                                        contentDescription = null,
                                                        tint = Color.White,
                                                        modifier = Modifier.size(10.dp)
                                                    )
                                                }
                                                if (layer.isHidden) {
                                                    Icon(
                                                        Icons.Rounded.VisibilityOff,
                                                        contentDescription = null,
                                                        tint = Color.White,
                                                        modifier = Modifier.size(10.dp)
                                                    )
                                                }
                                            }
                                        }

                                        // Keyframe diamond markers along the bottom of the clip
                                        keyframes.forEach { kf ->
                                            val relUs = (kf.timestampUs - layer.startTimeUs).coerceIn(0L, layer.durationUs)
                                            val kfOffsetDp = ((relUs / 1_000_000f) * pxPerSec).dp
                                            Box(
                                                modifier = Modifier
                                                    .offset(x = kfOffsetDp - 5.dp, y = trackHeight - 14.dp)
                                                    .size(10.dp)
                                                    .rotate(45f)
                                                    .background(if (kf.isAutomatic) Color(0xFFFFD54F) else S5Red)
                                                    .border(1.dp, Color.White)
                                            )
                                        }

                                        // Left & right trim handles when selected
                                        if (isSelected) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.CenterStart)
                                                    .width(12.dp)
                                                    .fillMaxHeight()
                                                    .background(Color.White)
                                                    .pointerInput(layer.id, pxPerSec) {
                                                        detectHorizontalDragGestures { change, dragAmount ->
                                                            change.consume()
                                                            val deltaUs = ((dragAmount / density.density) / pxPerSec * 1_000_000f).toLong()
                                                            onTrimLayerEdge(layer.id, true, deltaUs)
                                                        }
                                                    }
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.CenterEnd)
                                                    .width(12.dp)
                                                    .fillMaxHeight()
                                                    .background(Color.White)
                                                    .pointerInput(layer.id, pxPerSec) {
                                                        detectHorizontalDragGestures { change, dragAmount ->
                                                            change.consume()
                                                            val deltaUs = ((dragAmount / density.density) / pxPerSec * 1_000_000f).toLong()
                                                            onTrimLayerEdge(layer.id, false, deltaUs)
                                                        }
                                                    }
                                            )
                                        }

                                        // Long-press Layer Context Menu
                                        DropdownMenu(
                                            expanded = showContext,
                                            onDismissRequest = { showContext = false },
                                            modifier = Modifier.background(palette.cardElevated)
                                        ) {
                                            DropdownMenuItem(text = { Text("Duplicate", color = palette.textPrimary) }, onClick = { showContext = false; onDuplicateLayer() })
                                            DropdownMenuItem(text = { Text(if (layer.isLocked) "Unlock" else "Lock", color = palette.textPrimary) }, onClick = { showContext = false; onToggleLock(layer.id) })
                                            DropdownMenuItem(text = { Text(if (layer.isHidden) "Show" else "Hide", color = palette.textPrimary) }, onClick = { showContext = false; onToggleHide(layer.id) })
                                            DropdownMenuItem(text = { Text("Bring to Front", color = palette.textPrimary) }, onClick = { showContext = false; onBringToFront(layer.id) })
                                            DropdownMenuItem(text = { Text("Send to Back", color = palette.textPrimary) }, onClick = { showContext = false; onSendToBack(layer.id) })
                                            if (layer.type != LayerType.AUDIO) {
                                                DropdownMenuItem(text = { Text("Eraser / Mask", color = palette.textPrimary) }, onClick = { showContext = false; onOpenEraser() })
                                            }
                                            DropdownMenuItem(text = { Text("Audio FX", color = palette.textPrimary) }, onClick = { showContext = false; onOpenAudioFx() })
                                            DropdownMenuItem(text = { Text("Equalizer (EQ)", color = palette.textPrimary) }, onClick = { showContext = false; onOpenEq() })
                                            DropdownMenuItem(text = { Text("Delete", color = S5Red) }, onClick = { showContext = false; onDeleteLayer() })
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // End padding ensures Ending Point scrolls cleanly under the fixed center playhead
                Spacer(modifier = Modifier.width(halfViewport))
            }
        }

        // FIXED CENTER PLAYHEAD (Red Vertical Line)
        // Lives OUTSIDE the scroll container — NEVER moves with scroll, zoom, layer drag, or selection!
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 18.dp)
                .width(2.5.dp)
                .fillMaxHeight()
                .background(S5Red)
                .testTag("fixed_center_playhead")
        )

        // Centered Glossy 3D Red MM:SS Pill directly above the playhead line
        // Top-right white ending-time pill is intentionally removed to match the redesigned timeline.
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 4.dp)
                .shadow(
                    elevation = 8.dp,
                    shape = RoundedCornerShape(13.dp),
                    ambientColor = Color.Black,
                    spotColor = S5Red
                )
                .clip(RoundedCornerShape(13.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(S5RedBright, S5Red, S5RedDeep)
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.55f), Color.Transparent)
                    ),
                    shape = RoundedCornerShape(13.dp)
                )
                .padding(horizontal = 12.dp, vertical = 3.dp)
                .testTag("timeline_time_pill")
        ) {
            Text(
                text = formatShortTimeUs(currentTimeUs),
                color = Color.White,
                fontFamily = JetBrainsMonoFont,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                letterSpacing = 0.5.sp
            )
        }

        // Quick Audio/Video Popup Bar
        if (showAudioQuickPopup) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .shadow(10.dp, RoundedCornerShape(16.dp))
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.cardElevated)
                    .border(1.dp, palette.borderSubtle, RoundedCornerShape(16.dp))
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                QuickAudioAction(Icons.Rounded.VolumeUp, "Volume", onOpenVolume)
                QuickAudioAction(Icons.Rounded.MusicNote, "Extract", onExtractAudio)
                QuickAudioAction(Icons.Rounded.Equalizer, "EQ", onOpenEq)
                QuickAudioAction(Icons.Rounded.GraphicEq, "Fx", onOpenAudioFx)
            }
        }
    }
}

/**
 * Tactile 3D frosted/translucent square icon tile placed on the left edge of each timeline layer.
 */
@Composable
private fun TimelineLayerIconBadge(
    type: LayerType,
    modifier: Modifier = Modifier
) {
    val badgeBrush = when (type) {
        LayerType.TEXT -> Brush.verticalGradient(
            listOf(Color(0xFFFFF5B8).copy(alpha = 0.78f), Color(0xFFE7BA20).copy(alpha = 0.62f))
        )
        LayerType.AUDIO -> Brush.verticalGradient(
            listOf(Color(0xFFC2ECC8).copy(alpha = 0.72f), Color(0xFF72C581).copy(alpha = 0.54f))
        )
        else -> Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.42f), Color(0xFFD2D5DC).copy(alpha = 0.28f))
        )
    }

    val borderBrush = Brush.verticalGradient(
        listOf(
            Color.White.copy(alpha = 0.72f),
            Color.White.copy(alpha = 0.18f),
            Color.Black.copy(alpha = 0.22f)
        )
    )

    Box(
        modifier = modifier
            .size(36.dp)
            .shadow(3.dp, RoundedCornerShape(9.dp), ambientColor = Color.Black, spotColor = Color.Black)
            .clip(RoundedCornerShape(9.dp))
            .background(badgeBrush)
            .border(1.dp, borderBrush, RoundedCornerShape(9.dp)),
        contentAlignment = Alignment.Center
    ) {
        when (type) {
            LayerType.VIDEO -> Icon(
                imageVector = Icons.Rounded.Videocam,
                contentDescription = "Video layer",
                tint = Color(0xFF141518),
                modifier = Modifier.size(21.dp)
            )
            LayerType.PHOTO, LayerType.PNG -> Icon(
                imageVector = Icons.Outlined.Image,
                contentDescription = "Image layer",
                tint = Color(0xFF141518),
                modifier = Modifier.size(21.dp)
            )
            LayerType.TEXT -> Text(
                text = "T",
                color = Color(0xFF1A1812),
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                fontSize = 21.sp
            )
            LayerType.AUDIO -> Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = "Audio layer",
                tint = Color(0xFF131914),
                modifier = Modifier.size(21.dp)
            )
            else -> Icon(
                imageVector = Icons.Rounded.Videocam,
                contentDescription = "Layer",
                tint = Color(0xFF141518),
                modifier = Modifier.size(21.dp)
            )
        }
    }
}

@Composable
private fun QuickAudioAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    val palette = LocalS5Palette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Icon(icon, contentDescription = label, tint = palette.textPrimary, modifier = Modifier.size(22.dp))
        Text(label, color = palette.textPrimary, fontSize = 11.sp)
    }
}

/**
 * VIDEO Layer Strip: repeating frame thumbnails separated by crisp thin white vertical lines.
 */
@Composable
private fun TimelineVideoFilmstrip(
    layer: EditorLayer,
    widthDp: Dp,
    modifier: Modifier = Modifier
) {
    val uriStr = layer.mediaUri
    val tileCount = (widthDp.value / 48f).toInt().coerceIn(1, 16)

    Box(modifier = modifier) {
        Row(modifier = Modifier.fillMaxSize()) {
            for (i in 0 until tileCount) {
                if (!uriStr.isNullOrBlank()) {
                    val sampleTimeUs = if (tileCount > 1) {
                        (layer.durationUs * i) / tileCount
                    } else {
                        0L
                    }
                    VideoFrameTile(
                        uriString = uriStr,
                        timeUs = sampleTimeUs,
                        contentDescription = if (i == 0) layer.name else null,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                } else if (layer.useDemoArt) {
                    Image(
                        painter = painterResource(R.drawable.img_demo_scene),
                        contentDescription = if (i == 0) layer.name else null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(Color(layer.accentColorHex))
                    )
                }

                // Crisp white vertical frame separator between filmstrip tiles
                if (i < tileCount - 1) {
                    Box(
                        modifier = Modifier
                            .width(1.5.dp)
                            .fillMaxHeight()
                            .background(Color.White.copy(alpha = 0.88f))
                    )
                }
            }
        }
    }
}

/**
 * PHOTO / IMAGE / PNG Layer Strip: single continuous wide panoramic image without tiling dividers.
 */
@Composable
private fun TimelinePanoramicImageStrip(
    layer: EditorLayer,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val uriStr = layer.mediaUri

    Box(modifier = modifier) {
        when {
            !uriStr.isNullOrBlank() -> {
                val request = remember(uriStr) {
                    ImageRequest.Builder(context)
                        .data(uriStr)
                        .crossfade(true)
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = layer.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            layer.useDemoArt -> {
                Image(
                    painter = painterResource(R.drawable.img_demo_scene),
                    contentDescription = layer.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            else -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(layer.accentColorHex))
                )
            }
        }
    }
}

@Composable
private fun VideoFrameTile(
    uriString: String,
    timeUs: Long,
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var frame by remember(uriString, timeUs) {
        mutableStateOf<Bitmap?>(VideoThumbnailCache.get("$uriString@$timeUs"))
    }
    LaunchedEffect(uriString, timeUs) {
        if (frame == null) {
            frame = VideoThumbnailCache.loadFrame(context, uriString, timeUs)
        }
    }
    val bmp = frame
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        AsyncImage(
            model = remember(uriString) {
                ImageRequest.Builder(context)
                    .data(uriString)
                    .crossfade(true)
                    .build()
            },
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    }
}

