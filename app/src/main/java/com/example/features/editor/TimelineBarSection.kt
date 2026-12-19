package com.example.features.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.model.EditorLayer
import com.example.core.model.EditorProject
import com.example.core.model.LayerType
import com.example.core.model.formatShortTimeUs
import com.example.core.model.formatTimeUs
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette
import com.example.ui.theme.S5Red
import com.example.ui.theme.S5Teal
import kotlin.math.abs
import kotlin.math.sin

/**
 * Multi-layer fixed-scale scrollable Timeline matching IMG_20261219_160726.jpg:
 * - Track height stays strictly fixed when Splitter moves (dragging up reveals more tracks).
 * - Red time ruler with current playhead red pill ("00:00.000"), intermediate time, ending pill.
 * - Left Thumbnail Card (black square with white pencil icon) = Starting Point 00:00.000 anchor.
 * - Vertical red playhead line spanning through all tracks.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TimelineBarSection(
    project: EditorProject,
    selectedLayerId: String?,
    currentTimeUs: Long,
    pxPerSec: Float,
    showAudioQuickPopup: Boolean,
    onScrubTo: (Long) -> Unit,
    onSelectLayer: (String) -> Unit,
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
    val totalTrackWidthDp: Dp = (durationSec * pxPerSec + 180f).dp
    val originOffsetDp = 128.dp // Space for Thumbnail anchor card
    val playheadOffsetDp = originOffsetDp + ((currentTimeUs / 1_000_000f) * pxPerSec).dp

    // Top layer in Timeline = Front in Canvas
    val orderedLayers = remember(project.layers) {
        project.layers.sortedByDescending { it.trackIndex }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.backgroundBrush)
    ) {
        // Time Ruler Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(Modifier.width(72.dp))
            // Current playhead red glossy pill
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.redGlossyBrush)
                    .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 3.dp)
                    .pointerInput(endingUs, pxPerSec) {
                        detectHorizontalDragGestures { change, dragAmount ->
                            change.consume()
                            val deltaUs = ((dragAmount / density.density) / pxPerSec * 1_000_000f).toLong()
                            onScrubTo((currentTimeUs + deltaUs).coerceIn(0L, endingUs))
                        }
                    }
            ) {
                Text(
                    text = formatTimeUs(currentTimeUs),
                    color = Color.White,
                    fontFamily = JetBrainsMonoFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
            }
            Text(
                text = formatShortTimeUs(endingUs / 2),
                color = palette.textMuted,
                fontFamily = JetBrainsMonoFont,
                fontSize = 11.sp
            )
            // Ending Point Pill
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        Brush.verticalGradient(listOf(Color.White, Color(0xFFD2D4DB)))
                    )
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            ) {
                Text(
                    text = formatTimeUs(endingUs),
                    color = Color(0xFF1A1A1E),
                    fontFamily = JetBrainsMonoFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
            }
        }

        // Scrollable tracks viewport with fixed track heights
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .horizontalScroll(hScroll)
                .pointerInput(endingUs, pxPerSec) {
                    detectHorizontalDragGestures { change, dragAmount ->
                        change.consume()
                        val deltaUs = ((-dragAmount / density.density) / pxPerSec * 1_000_000f).toLong()
                        onScrubTo((currentTimeUs + deltaUs).coerceIn(0L, endingUs))
                    }
                }
        ) {
            Box(
                modifier = Modifier
                    .width(totalTrackWidthDp.coerceAtLeast(420.dp))
                    .fillMaxHeight()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(vScroll)
                        .padding(top = 8.dp, bottom = 16.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    // Left Anchor: Thumbnail Card (Starting Point = 00:00.000)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(originOffsetDp)
                            .padding(start = 18.dp, end = 12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(66.dp)
                                .shadow(6.dp, RoundedCornerShape(12.dp))
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    Brush.verticalGradient(listOf(Color(0xFF28282E), Color(0xFF111114)))
                                )
                                .border(1.5.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(12.dp))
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
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.thumbnail_label),
                            color = palette.textSecondary,
                            fontFamily = InterFont,
                            fontSize = 11.sp
                        )
                    }

                    // Stacked tracks at fixed 56.dp height each
                    Box(modifier = Modifier.weight(1f)) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (orderedLayers.isEmpty()) {
                                // Clean placeholder base track block matching IMG_20261219_160726.jpg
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
                                                .shadow(4.dp, RoundedCornerShape(10.dp))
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
                                                    color = if (isSelected) Color.White else Color.White.copy(alpha = 0.28f),
                                                    shape = RoundedCornerShape(10.dp)
                                                )
                                                .combinedClickable(
                                                    onClick = { onSelectLayer(layer.id) },
                                                    onLongClick = {
                                                        onSelectLayer(layer.id)
                                                        showContext = true
                                                    }
                                                )
                                                .pointerInput(layer.id, pxPerSec) {
                                                    detectHorizontalDragGestures { change, dragAmount ->
                                                        change.consume()
                                                        val deltaUs = ((dragAmount / density.density) / pxPerSec * 1_000_000f).toLong()
                                                        onMoveLayerStart(layer.id, deltaUs)
                                                    }
                                                }
                                        ) {
                                            // Audio waveform visualization matching Screenshot_20261219_184516.jpg
                                            if (layer.type == LayerType.AUDIO) {
                                                Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 10.dp)) {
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
                                            }

                                            // Clip Label pill
                                            Row(
                                                modifier = Modifier
                                                    .align(Alignment.TopStart)
                                                    .padding(6.dp)
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(Color.Black.copy(alpha = 0.42f))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Icon(
                                                    imageVector = when (layer.type) {
                                                        LayerType.AUDIO -> Icons.Rounded.MusicNote
                                                        LayerType.TEXT -> Icons.Rounded.TextFields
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
                }

                // Vertical RED Playhead Line spanning through all layers
                Box(
                    modifier = Modifier
                        .offset(x = playheadOffsetDp)
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(S5Red)
                )
            }
        }

        // Quick Audio/Video Popup Bar matching Screenshot_20261219_184516.jpg & 184527.jpg
        if (showAudioQuickPopup) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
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
