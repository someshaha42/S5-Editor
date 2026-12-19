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
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.TextFields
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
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
import com.example.core.model.formatTimeUs
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette
import com.example.ui.theme.S5Red
import com.example.ui.theme.S5Teal
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Natural Multi-Layer Timeline with Fixed Center Playhead:
 * - Red Vertical Playhead stays strictly FIXED at the horizontal center of the Timeline Workspace,
 *   starting right below the Play Button and extending to the bottom of the Timeline (above Bottom Toolbar).
 * - Timeline content scrolls smoothly UNDER the fixed playhead via native horizontalScroll.
 * - Dragging a layer consumes its own drag gesture and moves ONLY that layer (never scrolls timeline).
 * - Tapping a layer selects it; tapping the already-selected layer deselects it without moving timeline/playhead.
 * - Pinch-to-zoom scales timeline content while keeping the current playhead time anchored at center.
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

    val endingUs = project.endingPointUs.coerceAtLeast(4_500_000L)
    val durationSec = endingUs / 1_000_000f
    val pxPerSecPx = with(density) { pxPerSec.dp.toPx() }.coerceAtLeast(1f)

    // Keep latest callbacks/values inside snapshotFlow without restarting scroll state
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

    // Playback / Zoom / Project switch / External time jump -> Scroll position (never runs on layer selection/deselection!)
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
            // Optional two-finger pinch to zoom timeline content around fixed center playhead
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
        val timelineContentWidth: Dp = (durationSec * pxPerSec).dp.coerceAtLeast(120.dp)
        val totalSeconds = kotlin.math.ceil(durationSec.toDouble()).toInt().coerceAtLeast(5)
        val thumbnailSize = 64.dp
        val thumbnailGap = 12.dp

        Column(modifier = Modifier.fillMaxSize()) {
            // Reserved space for the Time Readout Bar (drawn above the center playhead line below)
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(30.dp)
            )

            // Scrollable Timeline Content moving smoothly UNDER the fixed center playhead
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { onDeselectAll() })
                    }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .horizontalScroll(hScroll)
                        .verticalScroll(vScroll)
                        .padding(top = 4.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    // Start padding ensures 00:00.000 aligns dead-center under the fixed red playhead!
                    // Thumbnail Anchor Card sits neatly just to the left of 00:00.000.
                    Box(
                        modifier = Modifier
                            .width(halfViewport)
                            .padding(top = 24.dp, end = thumbnailGap),
                        contentAlignment = Alignment.TopEnd
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier
                                    .size(thumbnailSize)
                                    .shadow(6.dp, RoundedCornerShape(12.dp))
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        Brush.verticalGradient(listOf(Color(0xFF28282E), Color(0xFF111114)))
                                    )
                                    .border(1.5.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(12.dp))
                                    .clickable(onClick = onThumbnailClick)
                                    .testTag("timeline_thumbnail_anchor"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = stringResource(R.string.thumbnail_label),
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.thumbnail_label),
                                color = palette.textSecondary,
                                fontFamily = InterFont,
                                fontSize = 11.sp
                            )
                        }
                    }

                    // Main Time Ruler + Stacked Fixed-Height Layer Tracks (origin x = 0 is 00:00.000!)
                    Column(
                        modifier = Modifier.width(timelineContentWidth)
                    ) {
                        // Tick ruler matching seconds accurately
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(20.dp)
                        ) {
                            val secPx = with(density) { pxPerSec.dp.toPx() }
                            for (s in 0..totalSeconds) {
                                val x = s * secPx
                                if (x <= size.width + 2f) {
                                    drawLine(
                                        color = palette.textMuted.copy(alpha = 0.75f),
                                        start = Offset(x, 4.dp.toPx()),
                                        end = Offset(x, 16.dp.toPx()),
                                        strokeWidth = 1.5.dp.toPx(),
                                        cap = StrokeCap.Round
                                    )
                                }
                                val halfX = x + secPx * 0.5f
                                if (halfX <= size.width) {
                                    drawLine(
                                        color = palette.textMuted.copy(alpha = 0.35f),
                                        start = Offset(halfX, 8.dp.toPx()),
                                        end = Offset(halfX, 16.dp.toPx()),
                                        strokeWidth = 1.dp.toPx(),
                                        cap = StrokeCap.Round
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(4.dp))

                        // Stacked fixed-height tracks (never squish when splitter drags)
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (orderedLayers.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .width(220.dp)
                                        .height(54.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(palette.clipBlockBrush)
                                        .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(10.dp)),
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
                                    val widthDp = ((layer.durationUs / 1_000_000f) * pxPerSec).dp.coerceAtLeast(52.dp)

                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(54.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .offset(x = startDp)
                                                .width(widthDp)
                                                .height(54.dp)
                                                .shadow(if (isSelected) 6.dp else 3.dp, RoundedCornerShape(10.dp))
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(
                                                    when {
                                                        layer.type == LayerType.AUDIO -> Brush.verticalGradient(
                                                            listOf(Color(0xFF349D8A), S5Teal)
                                                        )
                                                        layer.type == LayerType.TEXT -> Brush.verticalGradient(
                                                            listOf(Color(0xFF8B5CF6), Color(0xFF6D28D9))
                                                        )
                                                        else -> palette.clipBlockBrush
                                                    }
                                                )
                                                .border(
                                                    width = if (isSelected) 2.5.dp else 1.dp,
                                                    color = if (isSelected) S5Red else Color.White.copy(alpha = 0.28f),
                                                    shape = RoundedCornerShape(10.dp)
                                                )
                                                // Tap selects; tapping already selected layer deselects!
                                                .combinedClickable(
                                                    onClick = { onToggleSelectLayer(layer.id) },
                                                    onLongClick = {
                                                        if (!isSelected) onToggleSelectLayer(layer.id)
                                                        showContext = true
                                                    }
                                                )
                                                // Separate layer drag gesture — consumes event so timeline never scrolls!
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
                                            if (layer.type == LayerType.AUDIO) {
                                                Canvas(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .padding(horizontal = 6.dp, vertical = 10.dp)
                                                ) {
                                                    val barCount = (size.width / 5.dp.toPx()).toInt().coerceAtLeast(6)
                                                    val step = size.width / barCount
                                                    val mid = size.height / 2f
                                                    for (i in 0 until barCount) {
                                                        val amp = (0.2f + 0.75f * abs(sin(i * 0.45f + layer.id.hashCode() * 0.01f)))
                                                        val half = mid * amp
                                                        val x = i * step + step * 0.5f
                                                        drawLine(
                                                            color = Color.White.copy(alpha = 0.65f),
                                                            start = Offset(x, mid - half),
                                                            end = Offset(x, mid + half),
                                                            strokeWidth = 2.dp.toPx(),
                                                            cap = StrokeCap.Round
                                                        )
                                                    }
                                                }
                                            } else if (layer.type == LayerType.PHOTO || layer.type == LayerType.VIDEO || layer.type == LayerType.PNG) {
                                                TimelineMediaThumbnailStrip(
                                                    layer = layer,
                                                    widthDp = widthDp,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }

                                            // Clip Label pill
                                            Row(
                                                modifier = Modifier
                                                    .align(Alignment.TopStart)
                                                    .padding(6.dp)
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(Color.Black.copy(alpha = 0.52f))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Icon(
                                                    imageVector = when (layer.type) {
                                                        LayerType.AUDIO -> Icons.Rounded.MusicNote
                                                        LayerType.TEXT -> Icons.Rounded.TextFields
                                                        LayerType.PHOTO, LayerType.PNG -> Icons.Rounded.Image
                                                        else -> Icons.Rounded.Videocam
                                                    },
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(12.dp)
                                                )
                                                Text(
                                                    text = layer.name,
                                                    color = Color.White,
                                                    fontSize = 10.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (layer.isLocked) {
                                                    Icon(Icons.Rounded.Lock, null, tint = Color.White, modifier = Modifier.size(10.dp))
                                                }
                                                if (layer.isHidden) {
                                                    Icon(Icons.Rounded.VisibilityOff, null, tint = Color.White, modifier = Modifier.size(10.dp))
                                                }
                                            }

                                            // Keyframe diamond markers along the clip
                                            keyframes.forEach { kf ->
                                                val relUs = (kf.timestampUs - layer.startTimeUs).coerceIn(0L, layer.durationUs)
                                                val kfOffsetDp = ((relUs / 1_000_000f) * pxPerSec).dp
                                                Box(
                                                    modifier = Modifier
                                                        .offset(x = kfOffsetDp - 5.dp, y = 34.dp)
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
                                                        .width(14.dp)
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
                                                        .width(14.dp)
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

                    // End padding ensures Ending Point scrolls cleanly under the fixed center playhead!
                    Spacer(modifier = Modifier.width(halfViewport))
                }
            }
        }

        // FIXED CENTER PLAYHEAD (Red Vertical Line)
        // Lives OUTSIDE the scroll container — NEVER moves with scroll, zoom, layer drag, or selection!
        // Starts directly under the Play Button (top of Timeline Bar) and ends at bottom of Timeline Bar
        // (never enters Preview Canvas and never overlaps Bottom Toolbar).
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .width(2.5.dp)
                .fillMaxHeight()
                .background(S5Red)
                .testTag("fixed_center_playhead")
        )

        // Fixed Time Readout Bar drawn ABOVE the playhead line so timestamp text stays crisp and legible
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(30.dp)
                .padding(horizontal = 10.dp)
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.redGlossyBrush)
                    .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 2.dp)
            ) {
                Text(
                    text = formatTimeUs(currentTimeUs),
                    color = Color.White,
                    fontFamily = JetBrainsMonoFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Brush.verticalGradient(listOf(Color.White, Color(0xFFD2D4DB))))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = formatTimeUs(endingUs),
                    color = Color(0xFF1A1A1E),
                    fontFamily = JetBrainsMonoFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp
                )
            }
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

@Composable
private fun TimelineMediaThumbnailStrip(
    layer: EditorLayer,
    widthDp: Dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val uriStr = layer.mediaUri
    val tileCount = (widthDp.value / 54f).toInt().coerceIn(1, 14)

    Box(modifier = modifier) {
        when {
            layer.type == LayerType.VIDEO && !uriStr.isNullOrBlank() -> {
                Row(modifier = Modifier.fillMaxSize()) {
                    for (i in 0 until tileCount) {
                        val sampleTimeUs = if (tileCount > 1) {
                            (layer.durationUs * i) / tileCount
                        } else {
                            0L
                        }
                        VideoFrameTile(
                            uriString = uriStr,
                            timeUs = sampleTimeUs,
                            contentDescription = layer.name,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                }
            }
            !uriStr.isNullOrBlank() -> {
                val request = remember(uriStr) {
                    ImageRequest.Builder(context)
                        .data(uriStr)
                        .crossfade(true)
                        .build()
                }
                Row(modifier = Modifier.fillMaxSize()) {
                    for (i in 0 until tileCount) {
                        AsyncImage(
                            model = request,
                            contentDescription = if (i == 0) layer.name else null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                }
            }
            layer.useDemoArt -> {
                Row(modifier = Modifier.fillMaxSize()) {
                    for (i in 0 until tileCount) {
                        Image(
                            painter = painterResource(R.drawable.img_demo_scene),
                            contentDescription = if (i == 0) layer.name else null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                }
            }
            else -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(layer.accentColorHex))
                )
            }
        }
        // Subtle scrim so white label pill & keyframe diamonds remain crisp over bright clips
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.22f))
        )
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

