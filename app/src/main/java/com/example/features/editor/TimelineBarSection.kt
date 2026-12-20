package com.example.features.editor

import android.graphics.Bitmap
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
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
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.core.model.EditorLayer
import com.example.core.model.EditorProject
import com.example.core.model.LayerType
import com.example.core.model.formatShortTimeUs
import com.example.core.service.TimelineTrackingService
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette
import com.example.ui.theme.S5AudioGreenBottom
import com.example.ui.theme.S5AudioGreenMid
import com.example.ui.theme.S5AudioGreenTop
import com.example.ui.theme.S5AudioWaveGreen
import com.example.ui.theme.S5KeyframeRed
import com.example.ui.theme.S5Red
import com.example.ui.theme.S5SelectionYellow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

private const val MIN_LAYER_DURATION_US = 250_000L
private const val LONG_PRESS_GRAB_MS = 240L
private const val KEYFRAME_DRAG_HOLD_MS = 180L

/**
 * Multi-Layer Timeline with Fixed Center Playhead and direct manipulation controls:
 * - NO popup menu bar on single tap, double tap, or long press.
 * - Single tap on a layer toggles selection (shows selection border + trim handles).
 * - Quick horizontal swipe anywhere (including over layers) scrubs/scrolls the timeline smoothly.
 * - Dragging left/right trim handles of a selected layer trims duration with magnetic snap and live readout.
 * - Long-pressing (~240ms) any unlocked layer grabs it for free 2D drag: horizontal move in time with
 *   magnetic snap guide line + vertical drag to reorder track lanes smoothly.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TimelineBarSection(
    project: EditorProject,
    selectedLayerId: String?,
    currentTimeUs: Long,
    pxPerSec: Float,
    isPlaying: Boolean,
    onScrubTo: (Long) -> Unit,
    onZoomTimeline: (Float) -> Unit,
    onToggleSelectLayer: (String) -> Unit,
    onSelectLayer: (String) -> Unit,
    onDeselectAll: () -> Unit,
    onBeginLayerDrag: () -> Unit,
    onSetLayerStart: (String, Long) -> Unit,
    onSetLayerRange: (String, Long, Long) -> Unit,
    onDropLayerOnTrackOrGap: (String, Int, Boolean, Long, Long?) -> Unit,
    onEndLayerDrag: () -> Unit,
    onPausePlayback: () -> Unit,
    onThumbnailClick: () -> Unit,
    onToggleRowHidden: (Int) -> Unit = {},
    onToggleRowLocked: (Int) -> Unit = {},
    onToggleRowMuted: (Int) -> Unit = {},
    onBeginKeyframeDrag: () -> Unit = {},
    onMoveKeyframe: (String, String, Long) -> Unit = { _, _, _ -> },
    onEndKeyframeDrag: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val hScroll = rememberScrollState()
    val vScroll = rememberScrollState()

    val endingUs = project.endingPointUs.coerceAtLeast(1_000_000L)
    val durationSec = endingUs / 1_000_000f
    val pxPerSecPx = with(density) { pxPerSec.dp.toPx() }.coerceAtLeast(1f)

    val latestEndingUs by rememberUpdatedState(endingUs)
    val latestPxPerSecPx by rememberUpdatedState(pxPerSecPx)
    val latestPxPerSec by rememberUpdatedState(pxPerSec)
    val latestIsPlaying by rememberUpdatedState(isPlaying)
    val latestOnScrubTo by rememberUpdatedState(onScrubTo)
    val latestCurrentTimeUs by rememberUpdatedState(currentTimeUs)
    val latestProject by rememberUpdatedState(project)
    val latestOnToggleSelectLayer by rememberUpdatedState(onToggleSelectLayer)
    val latestOnSelectLayer by rememberUpdatedState(onSelectLayer)
    val latestOnBeginLayerDrag by rememberUpdatedState(onBeginLayerDrag)
    val latestOnSetLayerRange by rememberUpdatedState(onSetLayerRange)
    val latestOnDropLayerOnTrackOrGap by rememberUpdatedState(onDropLayerOnTrackOrGap)
    val latestOnEndLayerDrag by rememberUpdatedState(onEndLayerDrag)
    val latestOnPausePlayback by rememberUpdatedState(onPausePlayback)
    val latestOnBeginKeyframeDrag by rememberUpdatedState(onBeginKeyframeDrag)
    val latestOnMoveKeyframe by rememberUpdatedState(onMoveKeyframe)
    val latestOnEndKeyframeDrag by rememberUpdatedState(onEndKeyframeDrag)
    var isProgrammaticScroll by remember { mutableStateOf(false) }

    // Active gesture state for gap insertion line & wall-to-wall docking
    var draggingLayerId by remember { mutableStateOf<String?>(null) }
    var dragCurrentStartUs by remember { mutableStateOf<Long?>(null) }
    var dragVisualOffsetY by remember { mutableFloatStateOf(0f) }
    var dragInsertGapIndex by remember { mutableStateOf<Int?>(null) }
    var dragVerticalMarkerRowIdx by remember { mutableStateOf<Int?>(null) }
    var dragVerticalMarkerTimeUs by remember { mutableStateOf<Long?>(null) }
    var activeTrimLayerId by remember { mutableStateOf<String?>(null) }
    var activeTrimStartUs by remember { mutableStateOf(0L) }
    var activeTrimDurationUs by remember { mutableStateOf(0L) }
    var draggingKfLayerId by remember { mutableStateOf<String?>(null) }
    var draggingKfId by remember { mutableStateOf<String?>(null) }
    var draggingKfTimeUs by remember { mutableStateOf<Long?>(null) }
    var snapGuideTimeUs by remember { mutableStateOf<Long?>(null) }
    var isPinchZooming by remember { mutableStateOf(false) }
    var blockScrubUntilRelease by remember { mutableStateOf(false) }

    // Scroll -> Playhead time (only when user intentionally scrolls after playback is already paused)
    LaunchedEffect(hScroll) {
        snapshotFlow { hScroll.value }
            .distinctUntilChanged()
            .collect { scrollPx ->
                if (!isProgrammaticScroll && !latestIsPlaying && !blockScrubUntilRelease && !isPinchZooming && draggingKfId == null && hScroll.isScrollInProgress) {
                    val timeUs = ((scrollPx / latestPxPerSecPx) * 1_000_000f)
                        .toLong()
                        .coerceIn(0L, latestEndingUs)
                    latestOnScrubTo(timeUs)
                }
            }
    }

    // Playback / Zoom / Project switch / External time jump -> Scroll position
    // Uses snapshotFlow (instead of restarting LaunchedEffect every frame) so scrollTo never cancels mid-flight
    // and isProgrammaticScroll is always reset in finally.
    LaunchedEffect(hScroll, project.id) {
        snapshotFlow {
            Triple(latestCurrentTimeUs, latestPxPerSecPx, hScroll.maxValue)
        }
            .distinctUntilChanged()
            .collect { (timeUs, secPx, maxScroll) ->
                if (!hScroll.isScrollInProgress) {
                    val targetPx = ((timeUs / 1_000_000f) * secPx)
                        .roundToInt()
                        .coerceIn(0, maxScroll.coerceAtLeast(0))
                    if (abs(hScroll.value - targetPx) > 1) {
                        isProgrammaticScroll = true
                        try {
                            hScroll.scrollTo(targetPx)
                        } finally {
                            isProgrammaticScroll = false
                        }
                    }
                }
            }
    }

    // Top row in Timeline = Front in Canvas; multiple non-overlapping clips can share a row
    val trackRows = remember(project.layers) {
        groupLayersIntoRows(project.layers)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.backgroundBrush)
            // Strictly HORIZONTAL two-finger pinch to zoom timeline around fixed center playhead
            // Vertical finger movement/spreading has zero effect on zoom or vertical scroll.
            .pointerInput(Unit) {
                val minHorizontalSpanPx = with(density) { 20.dp.toPx() }
                awaitEachGesture {
                    var lastSpanX: Float? = null
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (pressed.any { it.isConsumed } || draggingKfId != null) continue
                            if (latestIsPlaying) {
                                latestOnPausePlayback()
                                blockScrubUntilRelease = true
                            }
                            if (pressed.size >= 2) {
                                isPinchZooming = true
                                val dx = abs(pressed[0].position.x - pressed[1].position.x)
                                if (dx >= minHorizontalSpanPx) {
                                    val prev = lastSpanX
                                    if (prev == null) {
                                        lastSpanX = dx
                                    } else {
                                        val factor = (dx / prev).coerceIn(0.75f, 1.32f)
                                        if (abs(factor - 1f) > 0.005f) {
                                            onZoomTimeline(factor)
                                            lastSpanX = dx
                                        }
                                    }
                                } else {
                                    lastSpanX = null
                                }
                                pressed.forEach { it.consume() }
                            } else {
                                isPinchZooming = false
                                lastSpanX = null
                            }
                        }
                    } finally {
                        isPinchZooming = false
                        blockScrubUntilRelease = false
                    }
                }
            }
    ) {
        val viewportWidth = maxWidth
        val halfViewport: Dp = viewportWidth / 2
        val totalSeconds = kotlin.math.floor(durationSec.toDouble()).toInt().coerceAtLeast(1)
        // Exact scrollable span matches endingPointUs so the longest layer's right edge stops flush
        // against the single white center playhead line (never overscrolls into empty space).
        val timelineContentWidth: Dp = (durationSec * pxPerSec).dp
        val rulerHeight = 26.dp
        val trackHeight = 40.dp
        val trackSpacing = 0.dp
        val tracksTopInset = rulerHeight + 4.dp
        val tracksInnerTopPad = 0.dp
        val tracksInnerBottomPad = 96.dp
        val rowStepDp = trackHeight + trackSpacing

        // Scrollable Timeline Content moving smoothly UNDER the fixed center playhead
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { onDeselectAll() })
                }
        ) {

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .horizontalScroll(
                        state = hScroll,
                        enabled = draggingLayerId == null && activeTrimLayerId == null && !isPinchZooming,
                        overscrollEffect = null
                    )
                    .padding(top = 4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxHeight(),
                    verticalAlignment = Alignment.Top
                ) {
                    // Seamless left scroll spacer so 00:00 starts centered under the playhead.
                    // NO separate thumbnail panel, NO middle column, NO vertical divider wall!
                    Column(
                        modifier = Modifier
                            .width(halfViewport)
                            .fillMaxHeight()
                            .background(palette.bgTop)
                    ) {
                        Spacer(Modifier.height(rulerHeight + 4.dp))
                        val rowBandColor = palette.rowSurface
                        val rowDividerColor = palette.divider
                        val leftScrollOffsetDp = with(density) { vScroll.value.toDp() }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .clipToBounds()
                        ) {
                            trackRows.indices.forEach { rIdx ->
                                Box(
                                    modifier = Modifier
                                        .offset(y = (rowStepDp * rIdx) - leftScrollOffsetDp)
                                        .fillMaxWidth()
                                        .height(trackHeight)
                                        .background(rowBandColor)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .fillMaxWidth()
                                            .height(1.dp)
                                            .background(rowDividerColor)
                                    )
                                }
                            }
                        }
                    }

                // Main Time Ruler Row + Vertically Scrollable Layer Tracks (origin x = 0 is 00:00).
                // Includes trailing halfViewport so recessed track grooves continue seamlessly past the right edge.
                Box(
                    modifier = Modifier
                        .width(timelineContentWidth + halfViewport)
                        .fillMaxHeight()
                ) {
                Column(
                    modifier = Modifier.fillMaxSize()
                ) {
                    // Inline MM:SS Ruler Row (same band as the fixed glossy red pill!)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(rulerHeight),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        val labelStepSec = when {
                            pxPerSec < 3f -> 30
                            pxPerSec < 4.5f -> 20
                            pxPerSec < 7.5f -> 10
                            pxPerSec < 12f -> 6
                            pxPerSec < 18f -> 4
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

                    val rowStepPx = with(density) { rowStepDp.toPx() }
                    val trackHeightPx = with(density) { trackHeight.toPx() }
                    val trackSpacingPx = with(density) { trackSpacing.toPx() }
                    val verticalUnlockPx = with(density) { 22.dp.toPx() }
                    val snapThresholdPx = with(density) { 10.dp.toPx() }
                    val wallDockThresholdPx = with(density) { 22.dp.toPx() }
                    val edgeMarginPx = with(density) { 4.dp.toPx() }
                    val totalTracksHeight = if (trackRows.isEmpty()) {
                        trackHeight
                    } else {
                        trackHeight * trackRows.size + trackSpacing * (trackRows.size - 1)
                    }

                    // Stacked compact fixed-height multi-clip track lanes (overscroll-free, plain space below occupied rows)
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        val needsVerticalScroll = (totalTracksHeight + tracksInnerTopPad + tracksInnerBottomPad) > maxHeight
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(
                                    state = vScroll,
                                    enabled = needsVerticalScroll && draggingLayerId == null && activeTrimLayerId == null && !isPinchZooming,
                                    overscrollEffect = null
                                )
                                .padding(top = tracksInnerTopPad, bottom = tracksInnerBottomPad)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(totalTracksHeight)
                            ) {
                            if (trackRows.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .width(220.dp)
                                        .height(trackHeight)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(palette.clipBlockBrush)
                                        .border(1.dp, palette.borderSubtle, RoundedCornerShape(8.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Add media clip",
                                        color = palette.textSecondary,
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 11.5.sp
                                    )
                                }
                            } else {
                                // Flat dark charcoal track bands matching reference design system
                                val grooveColor = palette.rowSurface
                                val dividerColor = palette.divider
                                trackRows.indices.forEach { rIdx ->
                                    Box(
                                        modifier = Modifier
                                            .offset(y = rowStepDp * rIdx)
                                            .fillMaxWidth()
                                            .height(trackHeight)
                                            .background(grooveColor)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .fillMaxWidth()
                                                .height(1.dp)
                                                .background(dividerColor)
                                        )
                                    }
                                }

                                // Clean horizontal insertion line shown ONLY inside a gap between rows (or above top / below bottom)
                                val gapIdx = dragInsertGapIndex
                                if (draggingLayerId != null && gapIdx != null) {
                                    val lineCenterY = when {
                                        gapIdx <= 0 -> -(trackSpacing / 2)
                                        gapIdx >= trackRows.size -> totalTracksHeight + (trackSpacing / 2)
                                        else -> (rowStepDp * gapIdx) - (trackSpacing / 2)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .offset(y = lineCenterY - 1.5.dp)
                                            .fillMaxWidth()
                                            .height(3.dp)
                                            .zIndex(12f)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(S5SelectionYellow)
                                    )
                                }

                                // Crisp vertical white dock / insert line shown on a target row when hovering
                                // near a clip edge OR inside the gap between two clips on that row.
                                val vMarkerRow = dragVerticalMarkerRowIdx
                                val vMarkerUs = dragVerticalMarkerTimeUs
                                if (draggingLayerId != null && dragInsertGapIndex == null && vMarkerRow != null && vMarkerUs != null) {
                                    val markerX = ((vMarkerUs.coerceAtLeast(0L) / 1_000_000f) * pxPerSec).dp
                                    Box(
                                        modifier = Modifier
                                            .offset(
                                                x = markerX - 1.5.dp,
                                                y = (rowStepDp * vMarkerRow) - 4.dp
                                            )
                                            .width(3.dp)
                                            .height(trackHeight + 8.dp)
                                            .zIndex(12f)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(palette.playhead)
                                    )
                                }

                                trackRows.forEachIndexed { rowIndex, rowClips ->
                                    rowClips.forEach { layer ->
                                    key(layer.id) {
                                    val keyframes = project.keyframeTracks[layer.id]?.keyframes.orEmpty()
                                    val isSelected = layer.id == selectedLayerId
                                    val isDraggingThis = draggingLayerId == layer.id
                                    val isTrimmingThis = activeTrimLayerId == layer.id

                                    val animatedRowY by animateDpAsState(
                                        targetValue = rowStepDp * rowIndex,
                                        animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f),
                                        label = "timeline_row_y"
                                    )
                                    // Dim hidden or muted clips cleanly with zero extra shadows
                                    val targetClipAlpha = when {
                                        layer.isHidden -> 0.30f
                                        layer.type == LayerType.AUDIO && layer.audio.isMuted -> 0.42f
                                        isDraggingThis -> 0.85f
                                        else -> 1f
                                    }
                                    val animatedAlpha by animateFloatAsState(
                                        targetValue = targetClipAlpha,
                                        animationSpec = tween(durationMillis = 120),
                                        label = "timeline_layer_alpha"
                                    )
                                    val animatedScale = if (isDraggingThis) 1.02f else 1f

                                    val effectiveStartUs = when {
                                        isDraggingThis -> dragCurrentStartUs ?: layer.startTimeUs
                                        isTrimmingThis -> activeTrimStartUs
                                        else -> layer.startTimeUs
                                    }
                                    val effectiveDurationUs = if (isTrimmingThis) activeTrimDurationUs else layer.durationUs
                                    val startDp = ((effectiveStartUs / 1_000_000f) * pxPerSec).dp
                                    val widthDp = ((effectiveDurationUs / 1_000_000f) * pxPerSec).dp.coerceAtLeast(12.dp)
                                    val isClippedAtWall = effectiveStartUs < 0L
                                    val visibleStartUs = effectiveStartUs.coerceAtLeast(0L)
                                    val visibleEndUs = (effectiveStartUs + effectiveDurationUs).coerceAtLeast(visibleStartUs)
                                    val visibleStartDp = ((visibleStartUs / 1_000_000f) * pxPerSec).dp
                                    val visibleWidthDp = (((visibleEndUs - visibleStartUs) / 1_000_000f) * pxPerSec).dp.coerceAtLeast(12.dp)
                                    val visibleShape = if (isClippedAtWall) {
                                        RoundedCornerShape(topStart = 0.dp, bottomStart = 0.dp, topEnd = 8.dp, bottomEnd = 8.dp)
                                    } else {
                                        RoundedCornerShape(8.dp)
                                    }
                                    val isAudio = layer.type == LayerType.AUDIO
                                    val isText = layer.type == LayerType.TEXT
                                    val isVideo = layer.type == LayerType.VIDEO
                                    val isImage = layer.type == LayerType.PHOTO || layer.type == LayerType.PNG

                                    val latestLayer by rememberUpdatedState(layer)
                                    var layerCoords by remember(layer.id) { mutableStateOf<LayoutCoordinates?>(null) }

                                    val showInnerTrimHandles = isSelected && !layer.isLocked && !isDraggingThis
                                    val showLeftTrimHandle = showInnerTrimHandles && !isClippedAtWall && visibleWidthDp >= 24.dp
                                    val showRightTrimHandle = showInnerTrimHandles && visibleWidthDp >= 24.dp
                                    val handleInset = 1.8.dp
                                    val handleVisualW = when {
                                        visibleWidthDp >= 72.dp -> 16.dp
                                        visibleWidthDp >= 44.dp -> 13.dp
                                        else -> (visibleWidthDp * 0.28f).coerceIn(8.dp, 11.dp)
                                    }
                                    val handleTouchW = when {
                                        visibleWidthDp >= 88.dp -> 24.dp
                                        visibleWidthDp >= 56.dp -> 18.dp
                                        else -> handleVisualW
                                    }

                                    val barBackgroundColor = when {
                                        isAudio -> palette.audioClip
                                        isText -> palette.textClip
                                        else -> palette.cardElevated
                                    }

                                    Box(
                                        modifier = Modifier
                                            .offset(y = animatedRowY)
                                            .fillMaxWidth()
                                            .height(trackHeight)
                                            .zIndex(
                                                when {
                                                    isDraggingThis -> 10f
                                                    isTrimmingThis -> 9f
                                                    isSelected -> 4f
                                                    else -> 0f
                                                }
                                            )
                                    ) {
                                        // Interactive right-side visible portion (strictly x >= 0, untouchable left of 00:00 wall)
                                        Box(
                                            modifier = Modifier
                                                .offset(x = visibleStartDp)
                                                .width(visibleWidthDp)
                                                .height(trackHeight)
                                                .graphicsLayer {
                                                    if (isDraggingThis) {
                                                        translationY = dragVisualOffsetY
                                                    }
                                                    scaleX = animatedScale
                                                    scaleY = animatedScale
                                                    alpha = animatedAlpha
                                                }
                                                .onGloballyPositioned { layerCoords = it }
                                                .clip(visibleShape)
                                                .drawWithContent {
                                                    drawContent()
                                                    // Flat crisp yellow selection border strictly INSIDE clip bounds (exact video style)
                                                    if (isSelected || isDraggingThis) {
                                                        val strokeW = 2.4.dp.toPx()
                                                        val halfS = strokeW / 2f
                                                        val r = 6.dp.toPx().coerceAtMost(minOf(size.width, size.height / 2f))
                                                        if (isClippedAtWall) {
                                                            val borderPath = Path().apply {
                                                                moveTo(0f, halfS)
                                                                lineTo(size.width - r, halfS)
                                                                quadraticTo(size.width - halfS, halfS, size.width - halfS, r)
                                                                lineTo(size.width - halfS, size.height - r)
                                                                quadraticTo(size.width - halfS, size.height - halfS, size.width - r, size.height - halfS)
                                                                lineTo(0f, size.height - halfS)
                                                            }
                                                            drawPath(
                                                                path = borderPath,
                                                                color = S5SelectionYellow,
                                                                style = Stroke(width = strokeW)
                                                            )
                                                        } else {
                                                            val innerR = (r - halfS).coerceAtLeast(1f)
                                                            drawRoundRect(
                                                                color = S5SelectionYellow,
                                                                topLeft = Offset(halfS, halfS),
                                                                size = Size(
                                                                    width = (size.width - strokeW).coerceAtLeast(0f),
                                                                    height = (size.height - strokeW).coerceAtLeast(0f)
                                                                ),
                                                                cornerRadius = CornerRadius(innerR, innerR),
                                                                style = Stroke(width = strokeW)
                                                            )
                                                        }
                                                    }
                                                }
                                                // Unified Gesture Controller:
                                                //   - Short tap -> toggle select/deselect (NO popup menu!)
                                                //   - Quick swipe -> falls through to horizontalScroll to scrub timeline
                                                //   - Long-press (~240ms) -> horizontal drag locks flat (no wobble) with
                                                //     wall-to-wall same-row docking; dragging past vertical dead-zone
                                                //     into a row gap displays a clean horizontal insertion line!
                                                .pointerInput(layer.id) {
                                                    awaitEachGesture {
                                                        val down = awaitFirstDown(requireUnconsumed = false)
                                                        if (down.isConsumed || draggingKfId != null) return@awaitEachGesture

                                                        val slop = viewConfiguration.touchSlop
                                                        val downLocalPos = down.position
                                                        var movedPastSlop = false
                                                        var releasedEarly = false

                                                        val finishedEarly = withTimeoutOrNull(LONG_PRESS_GRAB_MS) {
                                                            while (true) {
                                                                val event = awaitPointerEvent(PointerEventPass.Main)
                                                                val change = event.changes.firstOrNull { it.id == down.id }
                                                                    ?: return@withTimeoutOrNull true
                                                                if (change.isConsumed) {
                                                                    movedPastSlop = true
                                                                    return@withTimeoutOrNull true
                                                                }
                                                                if (!change.pressed) {
                                                                    change.consume()
                                                                    releasedEarly = true
                                                                    return@withTimeoutOrNull true
                                                                }
                                                                if ((change.position - downLocalPos).getDistance() > slop) {
                                                                    movedPastSlop = true
                                                                    return@withTimeoutOrNull true
                                                                }
                                                            }
                                                            @Suppress("UNREACHABLE_CODE")
                                                            true
                                                        }

                                                        if (releasedEarly) {
                                                            latestOnToggleSelectLayer(latestLayer.id)
                                                            return@awaitEachGesture
                                                        }
                                                        if (finishedEarly != null || movedPastSlop) {
                                                            return@awaitEachGesture
                                                        }

                                                        val grabbedLayer = latestLayer
                                                        if (grabbedLayer.isLocked) return@awaitEachGesture

                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        latestOnSelectLayer(grabbedLayer.id)
                                                        latestOnBeginLayerDrag()

                                                        val rowsAtStart = groupLayersIntoRows(latestProject.layers)
                                                        val startRowIdx = rowsAtStart.indexOfFirst { row ->
                                                            row.any { it.id == grabbedLayer.id }
                                                        }.coerceAtLeast(0)
                                                        val isOriginSolo = (rowsAtStart.getOrNull(startRowIdx)?.size ?: 1) == 1

                                                        val initialStartUs = grabbedLayer.startTimeUs
                                                        val durationUs = grabbedLayer.durationUs
                                                        val minVisibleUs = 250_000L.coerceAtMost(durationUs)
                                                        val minAllowedStartUs = -(durationUs - minVisibleUs).coerceAtLeast(0L)
                                                        val startRoot = layerCoords?.localToRoot(downLocalPos) ?: downLocalPos
                                                        val initSecPx = latestPxPerSecPx.coerceAtLeast(1f)
                                                        val initialFingerTimeUs = initialStartUs.coerceAtLeast(0L) +
                                                            ((downLocalPos.x / initSecPx) * 1_000_000f).toLong()

                                                        var pendingDropStartUs = initialStartUs
                                                        var pendingRipplePushUs: Long? = null
                                                        var hoveredTargetIdx = startRowIdx
                                                        var hoveredInsertAsNewRow = false
                                                        var verticalUnlocked = false
                                                        var lastReportedGap: Int? = null
                                                        var lastReportedMarkerUs: Long? = null
                                                        var lastDragRawStartUs = initialStartUs

                                                        draggingLayerId = grabbedLayer.id
                                                        dragCurrentStartUs = initialStartUs
                                                        dragVisualOffsetY = 0f
                                                        dragInsertGapIndex = null
                                                        dragVerticalMarkerRowIdx = null
                                                        dragVerticalMarkerTimeUs = null
                                                        snapGuideTimeUs = null

                                                        try {
                                                            while (true) {
                                                                val event = awaitPointerEvent(PointerEventPass.Main)
                                                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                                change.consume()
                                                                if (!change.pressed) break

                                                                val curRoot = layerCoords?.localToRoot(change.position) ?: change.position
                                                                val rawDxPx = curRoot.x - startRoot.x
                                                                val rawDyPx = curRoot.y - startRoot.y
                                                                val secPx = latestPxPerSecPx.coerceAtLeast(1f)
                                                                val dxUs = ((rawDxPx / secPx) * 1_000_000f).toLong()
                                                                // 1:1 smooth floating drag under finger — NO premature magnetic jumping!
                                                                val rawStartUs = (initialStartUs + dxUs)
                                                                    .coerceAtLeast(minAllowedStartUs)
                                                                val pointerTimeUs = (initialFingerTimeUs + dxUs).coerceAtLeast(0L)
                                                                lastDragRawStartUs = rawStartUs

                                                                val rowsNow = groupLayersIntoRows(latestProject.layers)
                                                                val rowCount = rowsNow.size.coerceAtLeast(1)

                                                                // Vertical dead-zone keeps horizontal drags strictly flat with zero wobble
                                                                if (!verticalUnlocked && abs(rawDyPx) >= verticalUnlockPx) {
                                                                    verticalUnlocked = true
                                                                }

                                                                val visualOffsetY: Float
                                                                val newGapIdx: Int?
                                                                if (!verticalUnlocked) {
                                                                    hoveredTargetIdx = startRowIdx.coerceIn(0, rowCount - 1)
                                                                    hoveredInsertAsNewRow = false
                                                                    newGapIdx = null
                                                                    visualOffsetY = 0f
                                                                } else {
                                                                    val minDragY = -(startRowIdx * rowStepPx) - trackHeightPx * 0.75f
                                                                    val maxDragY = ((rowCount - 1 - startRowIdx).coerceAtLeast(0)) * rowStepPx + trackHeightPx * 0.95f
                                                                    visualOffsetY = rawDyPx.coerceIn(minDragY, maxDragY)

                                                                    val centerY = startRowIdx * rowStepPx + trackHeightPx / 2f + visualOffsetY
                                                                    val matchedGap = (centerY / rowStepPx).roundToInt().coerceIn(0, rowCount)

                                                                    // Dropping a row directly above or below itself is a no-op
                                                                    if (matchedGap == startRowIdx || matchedGap == startRowIdx + 1) {
                                                                        hoveredTargetIdx = startRowIdx.coerceIn(0, rowCount - 1)
                                                                        hoveredInsertAsNewRow = false
                                                                        newGapIdx = null
                                                                    } else {
                                                                        hoveredTargetIdx = matchedGap
                                                                        hoveredInsertAsNewRow = true
                                                                        newGapIdx = matchedGap
                                                                    }
                                                                }

                                                                if (newGapIdx != lastReportedGap) {
                                                                    lastReportedGap = newGapIdx
                                                                    if (newGapIdx != null) {
                                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                    }
                                                                }
                                                                dragInsertGapIndex = newGapIdx

                                                                // Determine drop preview WITHOUT pulling the dragged clip off the finger:
                                                                //   1) Inside a gap between two clips on the row -> vertical white bar in
                                                                //      the gap; on release, left clip stays fixed & right clips ripple right.
                                                                //   2) Near a clip's left/right edge on the row -> vertical white bar on
                                                                //      that seam; on release, dock flush against that edge.
                                                                //   3) Otherwise -> no vertical line, free drop under the finger.
                                                                val rowOthers = if (!hoveredInsertAsNewRow) {
                                                                    rowsNow.getOrNull(hoveredTargetIdx)
                                                                        ?.filter { it.id != grabbedLayer.id }
                                                                        ?.sortedBy { it.startTimeUs }
                                                                        .orEmpty()
                                                                } else {
                                                                    emptyList()
                                                                }

                                                                val dockThresholdUs = ((wallDockThresholdPx / secPx) * 1_000_000f)
                                                                    .toLong()
                                                                    .coerceAtLeast(80_000L)
                                                                val seamPadUs = ((with(density) { 12.dp.toPx() } / secPx) * 1_000_000f)
                                                                    .toLong()
                                                                    .coerceAtLeast(60_000L)

                                                                var nextMarkerRow: Int? = null
                                                                var nextMarkerUs: Long? = null
                                                                var nextDropStartUs = rawStartUs
                                                                var nextRipplePushUs: Long? = null

                                                                if (!hoveredInsertAsNewRow && rowOthers.isNotEmpty()) {
                                                                    // Priority 1: gap insertion between two consecutive clips on this row
                                                                    for (i in 0 until rowOthers.lastIndex) {
                                                                        val leftClip = rowOthers[i]
                                                                        val rightClip = rowOthers[i + 1]
                                                                        val leftEdgePad = minOf(seamPadUs, leftClip.durationUs / 3L)
                                                                        val rightEdgePad = minOf(seamPadUs, rightClip.durationUs / 3L)
                                                                        val zoneStart = leftClip.endTimeUs - leftEdgePad
                                                                        val zoneEnd = rightClip.startTimeUs + rightEdgePad
                                                                        if (pointerTimeUs in zoneStart..zoneEnd) {
                                                                            nextMarkerRow = hoveredTargetIdx
                                                                            nextMarkerUs = (leftClip.endTimeUs + rightClip.startTimeUs) / 2L
                                                                            nextDropStartUs = leftClip.endTimeUs
                                                                            nextRipplePushUs = leftClip.endTimeUs
                                                                            break
                                                                        }
                                                                    }

                                                                    // Priority 2: side edge-docking against a neighbor clip (indicator only!)
                                                                    if (nextMarkerUs == null) {
                                                                        var bestEdgeDist = dockThresholdUs
                                                                        rowOthers.forEach { other ->
                                                                            val dLeftToRight = abs(rawStartUs - other.endTimeUs)
                                                                            if (dLeftToRight <= bestEdgeDist) {
                                                                                bestEdgeDist = dLeftToRight
                                                                                nextMarkerRow = hoveredTargetIdx
                                                                                nextMarkerUs = other.endTimeUs
                                                                                nextDropStartUs = other.endTimeUs
                                                                                nextRipplePushUs = null
                                                                            }
                                                                            val dRightToLeft = abs((rawStartUs + durationUs) - other.startTimeUs)
                                                                            if (dRightToLeft <= bestEdgeDist) {
                                                                                bestEdgeDist = dRightToLeft
                                                                                nextMarkerRow = hoveredTargetIdx
                                                                                nextMarkerUs = other.startTimeUs
                                                                                nextDropStartUs = (other.startTimeUs - durationUs)
                                                                                    .coerceAtLeast(minAllowedStartUs)
                                                                                nextRipplePushUs = null
                                                                            }
                                                                        }
                                                                    }
                                                                }

                                                                if (nextMarkerUs != lastReportedMarkerUs) {
                                                                    lastReportedMarkerUs = nextMarkerUs
                                                                    if (nextMarkerUs != null) {
                                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                    }
                                                                }

                                                                dragVerticalMarkerRowIdx = nextMarkerRow
                                                                dragVerticalMarkerTimeUs = nextMarkerUs
                                                                pendingDropStartUs = nextDropStartUs.coerceAtLeast(minAllowedStartUs)
                                                                pendingRipplePushUs = nextRipplePushUs

                                                                // Always keep floating clip 1:1 under finger while dragging
                                                                dragCurrentStartUs = rawStartUs
                                                                dragVisualOffsetY = visualOffsetY
                                                            }
                                                        } finally {
                                                            // Guarantee zero accidental overlap if released directly over a clip with no marker
                                                            var finalStartUs = pendingDropStartUs
                                                            if (!hoveredInsertAsNewRow && pendingRipplePushUs == null) {
                                                                val rowsAtDrop = groupLayersIntoRows(latestProject.layers)
                                                                val dropOthers = rowsAtDrop.getOrNull(hoveredTargetIdx)
                                                                    ?.filter { it.id != grabbedLayer.id }
                                                                    ?.sortedBy { it.startTimeUs }
                                                                    .orEmpty()
                                                                if (dropOthers.isNotEmpty() && overlapsAny(finalStartUs, durationUs, dropOthers)) {
                                                                    finalStartUs = resolveNonOverlappingStart(
                                                                        desiredStartUs = lastDragRawStartUs,
                                                                        durationUs = durationUs,
                                                                        others = dropOthers,
                                                                        minAllowedStartUs = minAllowedStartUs
                                                                    ).first
                                                                }
                                                            }
                                                            latestOnDropLayerOnTrackOrGap(
                                                                grabbedLayer.id,
                                                                hoveredTargetIdx,
                                                                hoveredInsertAsNewRow,
                                                                finalStartUs.coerceAtLeast(minAllowedStartUs),
                                                                pendingRipplePushUs
                                                            )
                                                            draggingLayerId = null
                                                            dragCurrentStartUs = null
                                                            dragVisualOffsetY = 0f
                                                            dragInsertGapIndex = null
                                                            dragVerticalMarkerRowIdx = null
                                                            dragVerticalMarkerTimeUs = null
                                                            snapGuideTimeUs = null
                                                            latestOnEndLayerDrag()
                                                        }
                                                    }
                                                }
                                                .testTag("timeline_layer_${layer.id}")
                                        ) {
                                            // Full media bar shifted left when pushed behind the 00:00 wall — clipped cleanly at x = 0!
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .wrapContentWidth(align = Alignment.Start, unbounded = true)
                                                    .offset(x = if (isClippedAtWall) startDp else 0.dp)
                                                    .width(widthDp)
                                                    .fillMaxHeight()
                                                    .background(barBackgroundColor)
                                            ) {
                                            // Flat native content matching reference video (ZERO icon badges inside clips!)
                                            when {
                                                isAudio -> {
                                                    // Direct magenta audio waveform spanning full clip width
                                                    Canvas(
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .padding(vertical = 3.dp)
                                                    ) {
                                                        val barCount = (size.width / 3.2.dp.toPx()).toInt().coerceAtLeast(8)
                                                        val step = size.width / barCount
                                                        val mid = size.height / 2f
                                                        for (i in 0 until barCount) {
                                                            val envelope = 0.22f + 0.74f * abs(
                                                                sin(i * 0.34f + layer.id.hashCode() * 0.01f)
                                                            ) * (0.65f + 0.35f * abs(sin(i * 0.87f)))
                                                            val half = mid * envelope
                                                            val x = i * step + step * 0.5f
                                                            drawLine(
                                                                color = palette.audioWave,
                                                                start = Offset(x, mid - half),
                                                                end = Offset(x, mid + half),
                                                                strokeWidth = 2.dp.toPx(),
                                                                cap = StrokeCap.Round
                                                            )
                                                        }
                                                    }
                                                    if (widthDp >= 52.dp) {
                                                        val contentStartPad = if (showLeftTrimHandle) handleInset + handleVisualW + 6.dp else 8.dp
                                                        val contentEndPad = if (showRightTrimHandle) handleInset + handleVisualW + 6.dp else 8.dp
                                                        Text(
                                                            text = layer.name,
                                                            color = palette.textPrimary,
                                                            fontFamily = InterFont,
                                                            fontWeight = FontWeight.SemiBold,
                                                            fontSize = 11.5.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier
                                                                .align(Alignment.CenterStart)
                                                                .padding(start = contentStartPad, end = contentEndPad)
                                                        )
                                                    }
                                                }
                                                isVideo -> {
                                                    // Direct full-bleed video thumbnail filmstrip (NO video icon)
                                                    TimelineVideoFilmstrip(
                                                        layer = layer,
                                                        widthDp = widthDp,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                }
                                                isImage -> {
                                                    // Direct full-bleed image strip (NO photo icon)
                                                    TimelinePanoramicImageStrip(
                                                        layer = layer,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                }
                                                isText -> {
                                                    // Direct text preview inside flat violet bar (NO text icon)
                                                    val displayText = layer.textStyle?.text
                                                        ?.takeIf { it.isNotBlank() }
                                                        ?: layer.name
                                                    val contentStartPad = if (showLeftTrimHandle) handleInset + handleVisualW + 6.dp else 8.dp
                                                    val contentEndPad = if (showRightTrimHandle) handleInset + handleVisualW + 6.dp else 8.dp
                                                    Text(
                                                        text = displayText,
                                                        color = palette.textPrimary,
                                                        fontFamily = InterFont,
                                                        fontWeight = FontWeight.SemiBold,
                                                        fontSize = 12.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier
                                                            .align(Alignment.CenterStart)
                                                            .padding(start = contentStartPad, end = contentEndPad)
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
                                                            end = if (showRightTrimHandle) handleInset + handleVisualW + 4.dp else 6.dp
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

                                            // Keyframe markers are rendered in the unclipped clip container below
                                            // so markers at clip edges stay crisp and vertically centered.

                                            // Live clip duration badge when selected or trimming (kept clear of inner trim handle)
                                            if (!isClippedAtWall && ((isSelected && widthDp >= 110.dp) || (isTrimmingThis && widthDp >= 64.dp))) {
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.CenterEnd)
                                                        .padding(end = if (showRightTrimHandle) handleInset + handleVisualW + 4.dp else 6.dp)
                                                        .clip(RoundedCornerShape(5.dp))
                                                        .background(Color.Black.copy(alpha = 0.62f))
                                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                                ) {
                                                    Text(
                                                        text = formatShortClipDuration(effectiveDurationUs),
                                                        color = Color.White,
                                                        fontFamily = JetBrainsMonoFont,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 10.sp,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                            }
                                            // Keep live clip duration badge anchored inside the visible portion (x >= 0)
                                            if (isClippedAtWall && ((isSelected && visibleWidthDp >= 72.dp) || (isTrimmingThis && visibleWidthDp >= 56.dp))) {
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.CenterEnd)
                                                        .padding(end = if (showRightTrimHandle) handleInset + handleVisualW + 4.dp else 6.dp)
                                                        .clip(RoundedCornerShape(5.dp))
                                                        .background(Color.Black.copy(alpha = 0.62f))
                                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                                ) {
                                                    Text(
                                                        text = formatShortClipDuration(effectiveDurationUs),
                                                        color = Color.White,
                                                        fontFamily = JetBrainsMonoFont,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 10.sp,
                                                        maxLines = 1
                                                    )
                                                }
                                            }

                                            // INNER WHITE ROUNDED TRIM HANDLES (< / >)
                                            // Positioned STRICTLY INSIDE the clip cutout so neighboring clips are
                                            // never covered, pushed, or blocked from touch/selection.
                                            //   - Grabbing on Initial pass prevents clip drag, timeline scroll, or deselection.
                                            //   - Per-handle LayoutCoordinates keeps root-space tracking exact.
                                            if (showInnerTrimHandles) {
                                                var leftHandleCoords by remember(layer.id) { mutableStateOf<LayoutCoordinates?>(null) }
                                                var rightHandleCoords by remember(layer.id) { mutableStateOf<LayoutCoordinates?>(null) }
                                                val chevronSize = if (handleVisualW >= 14.dp) 14.dp else 11.dp

                                                // Left Inner Trim Handle (<) — hidden when left end sits behind the 00:00 wall
                                                if (showLeftTrimHandle) {
                                                    Box(
                                                        modifier = Modifier
                                                            .align(Alignment.CenterStart)
                                                            .width(handleTouchW)
                                                            .fillMaxHeight()
                                                            .zIndex(8f)
                                                            .onGloballyPositioned { leftHandleCoords = it }
                                                            .pointerInput(layer.id) {
                                                                awaitEachGesture {
                                                                    val down = awaitFirstDown(
                                                                        requireUnconsumed = false,
                                                                        pass = PointerEventPass.Initial
                                                                    )
                                                                    if (down.isConsumed || draggingKfId != null) return@awaitEachGesture
                                                                    val curLayer = latestLayer
                                                                    if (curLayer.isLocked) return@awaitEachGesture
                                                                    down.consume()

                                                                    val fixedEndUs = curLayer.endTimeUs
                                                                    val initStartUs = curLayer.startTimeUs
                                                                    val startRootX = leftHandleCoords?.localToRoot(down.position)?.x ?: down.position.x
                                                                    activeTrimLayerId = curLayer.id
                                                                    activeTrimStartUs = initStartUs
                                                                    activeTrimDurationUs = curLayer.durationUs
                                                                    snapGuideTimeUs = initStartUs
                                                                    latestOnBeginLayerDrag()

                                                                    var nextStart = initStartUs
                                                                    var lastSnapUs: Long? = null
                                                                    try {
                                                                        while (true) {
                                                                            val event = awaitPointerEvent(PointerEventPass.Initial)
                                                                            if (event.changes.count { it.pressed } >= 2) break
                                                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                                            change.consume()
                                                                            if (!change.pressed) break

                                                                            val curRootX = leftHandleCoords?.localToRoot(change.position)?.x ?: change.position.x
                                                                            val dxPx = curRootX - startRootX
                                                                            val secPx = latestPxPerSecPx.coerceAtLeast(1f)
                                                                            val rawStart = (initStartUs + (dxPx / secPx) * 1_000_000f)
                                                                                .toLong()
                                                                                .coerceIn(0L, fixedEndUs - MIN_LAYER_DURATION_US)

                                                                            val thresholdUs = ((snapThresholdPx / secPx) * 1_000_000f).toLong().coerceAtLeast(40_000L)
                                                                            val candidates = buildList {
                                                                                add(0L)
                                                                                add(latestCurrentTimeUs)
                                                                                latestProject.layers.forEach { other ->
                                                                                    if (other.id != curLayer.id) {
                                                                                        add(other.startTimeUs)
                                                                                        add(other.endTimeUs)
                                                                                    }
                                                                                }
                                                                            }
                                                                            val snapped = findNearestSnap(rawStart, candidates, thresholdUs)
                                                                            nextStart = if (snapped != null && snapped in 0L..(fixedEndUs - MIN_LAYER_DURATION_US)) {
                                                                                if (snapped != lastSnapUs) {
                                                                                    lastSnapUs = snapped
                                                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                                }
                                                                                snapped
                                                                            } else {
                                                                                lastSnapUs = null
                                                                                rawStart
                                                                            }
                                                                            snapGuideTimeUs = nextStart
                                                                            activeTrimStartUs = nextStart
                                                                            activeTrimDurationUs = fixedEndUs - nextStart
                                                                        }
                                                                    } finally {
                                                                        latestOnSetLayerRange(curLayer.id, nextStart, fixedEndUs - nextStart)
                                                                        activeTrimLayerId = null
                                                                        snapGuideTimeUs = null
                                                                        latestOnEndLayerDrag()
                                                                    }
                                                                }
                                                            }
                                                            .testTag("trim_left_${layer.id}"),
                                                        contentAlignment = Alignment.CenterStart
                                                    ) {
                                                        Box(
                                                            modifier = Modifier
                                                                .padding(start = handleInset, top = handleInset, bottom = handleInset)
                                                                .width(handleVisualW)
                                                                .fillMaxHeight()
                                                                .clip(RoundedCornerShape(topStart = 5.dp, bottomStart = 5.dp))
                                                                .background(S5SelectionYellow),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                                                contentDescription = "Trim start",
                                                                tint = palette.onPrimaryAction,
                                                                modifier = Modifier.size(chevronSize)
                                                            )
                                                        }
                                                    }
                                                }

                                                // Right Inner Trim Handle (>) — locks LEFT edge (fixedStartUs), trims only RIGHT edge
                                                if (showRightTrimHandle) {
                                                    Box(
                                                        modifier = Modifier
                                                            .align(Alignment.CenterEnd)
                                                            .width(handleTouchW)
                                                            .fillMaxHeight()
                                                            .zIndex(8f)
                                                            .onGloballyPositioned { rightHandleCoords = it }
                                                            .pointerInput(layer.id) {
                                                                awaitEachGesture {
                                                                    val down = awaitFirstDown(
                                                                        requireUnconsumed = false,
                                                                        pass = PointerEventPass.Initial
                                                                    )
                                                                    if (down.isConsumed || draggingKfId != null) return@awaitEachGesture
                                                                    val curLayer = latestLayer
                                                                    if (curLayer.isLocked) return@awaitEachGesture
                                                                    down.consume()

                                                                    val fixedStartUs = curLayer.startTimeUs
                                                                    val initEndUs = curLayer.endTimeUs
                                                                    val startRootX = rightHandleCoords?.localToRoot(down.position)?.x ?: down.position.x
                                                                    activeTrimLayerId = curLayer.id
                                                                    activeTrimStartUs = fixedStartUs
                                                                    activeTrimDurationUs = curLayer.durationUs
                                                                    snapGuideTimeUs = initEndUs
                                                                    latestOnBeginLayerDrag()

                                                                    var nextDur = curLayer.durationUs
                                                                    var lastSnapUs: Long? = null
                                                                    try {
                                                                        while (true) {
                                                                            val event = awaitPointerEvent(PointerEventPass.Initial)
                                                                            if (event.changes.count { it.pressed } >= 2) break
                                                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                                            change.consume()
                                                                            if (!change.pressed) break

                                                                            val curRootX = rightHandleCoords?.localToRoot(change.position)?.x ?: change.position.x
                                                                            val dxPx = curRootX - startRootX
                                                                            val secPx = latestPxPerSecPx.coerceAtLeast(1f)
                                                                            val minAllowedEndUs = maxOf(fixedStartUs + MIN_LAYER_DURATION_US, MIN_LAYER_DURATION_US)
                                                                            val rawEnd = (initEndUs + (dxPx / secPx) * 1_000_000f)
                                                                                .toLong()
                                                                                .coerceAtLeast(minAllowedEndUs)

                                                                            val thresholdUs = ((snapThresholdPx / secPx) * 1_000_000f).toLong().coerceAtLeast(40_000L)
                                                                            val candidates = buildList {
                                                                                add(latestCurrentTimeUs)
                                                                                latestProject.layers.forEach { other ->
                                                                                    if (other.id != curLayer.id) {
                                                                                        add(other.startTimeUs)
                                                                                        add(other.endTimeUs)
                                                                                    }
                                                                                }
                                                                            }
                                                                            val snapped = findNearestSnap(rawEnd, candidates, thresholdUs)
                                                                            val finalEnd = if (snapped != null && snapped >= minAllowedEndUs) {
                                                                                if (snapped != lastSnapUs) {
                                                                                    lastSnapUs = snapped
                                                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                                }
                                                                                snapped
                                                                            } else {
                                                                                lastSnapUs = null
                                                                                rawEnd
                                                                            }
                                                                            snapGuideTimeUs = finalEnd
                                                                            nextDur = finalEnd - fixedStartUs
                                                                            activeTrimStartUs = fixedStartUs
                                                                            activeTrimDurationUs = nextDur
                                                                        }
                                                                    } finally {
                                                                        latestOnSetLayerRange(curLayer.id, fixedStartUs, nextDur)
                                                                        activeTrimLayerId = null
                                                                        snapGuideTimeUs = null
                                                                        latestOnEndLayerDrag()
                                                                    }
                                                                }
                                                            }
                                                            .testTag("trim_right_${layer.id}"),
                                                        contentAlignment = Alignment.CenterEnd
                                                    ) {
                                                        Box(
                                                            modifier = Modifier
                                                                .padding(end = handleInset, top = handleInset, bottom = handleInset)
                                                                .width(handleVisualW)
                                                                .fillMaxHeight()
                                                                .clip(RoundedCornerShape(topEnd = 5.dp, bottomEnd = 5.dp))
                                                                .background(S5SelectionYellow),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                                                contentDescription = "Trim end",
                                                                tint = palette.onPrimaryAction,
                                                                modifier = Modifier.size(chevronSize)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        // KEYFRAME VERTICAL DIAMOND MARKERS — slightly wider diamond (same height)
                                        // vertically centered on the Clip's horizontal center line:
                                        //   - Inactive: 23x28dp pure White diamond with crisp dark outline.
                                        //   - Active (touching playhead line anywhere horizontally): 35x42dp vivid Red diamond with crisp white outline.
                                        // Tap-and-hold enables smooth horizontal X-only repositioning without moving the clip.
                                        val kfTouchToleranceUs = TimelineTrackingService.playheadTouchToleranceUs(pxPerSec)
                                        val markerHitWidth = 40.dp
                                        keyframes.forEach { kf ->
                                            key(kf.id) {
                                                val isDraggingThisKf = draggingKfId == kf.id && draggingKfLayerId == layer.id
                                                val displayTimestampUs = if (isDraggingThisKf && draggingKfTimeUs != null) {
                                                    draggingKfTimeUs!!
                                                } else {
                                                    kf.timestampUs
                                                }
                                                val relUs = (displayTimestampUs - effectiveStartUs).coerceIn(0L, effectiveDurationUs)
                                                val kfOffsetDp = ((relUs / 1_000_000f) * pxPerSec).dp
                                                val isActiveAtPlayhead = abs(displayTimestampUs - currentTimeUs) <= kfTouchToleranceUs
                                                val targetW = if (isActiveAtPlayhead) {
                                                    TimelineTrackingService.KEYFRAME_ACTIVE_WIDTH_DP.dp
                                                } else {
                                                    TimelineTrackingService.KEYFRAME_INACTIVE_WIDTH_DP.dp
                                                }
                                                val targetH = if (isActiveAtPlayhead) {
                                                    TimelineTrackingService.KEYFRAME_ACTIVE_HEIGHT_DP.dp
                                                } else {
                                                    TimelineTrackingService.KEYFRAME_INACTIVE_HEIGHT_DP.dp
                                                }
                                                val animW by animateDpAsState(targetValue = targetW, animationSpec = tween(100), label = "kfW")
                                                val animH by animateDpAsState(targetValue = targetH, animationSpec = tween(100), label = "kfH")
                                                val latestKf by rememberUpdatedState(kf)
                                                var markerCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.CenterStart)
                                                        .offset(x = kfOffsetDp - (markerHitWidth / 2f))
                                                        .width(markerHitWidth)
                                                        .height(trackHeight)
                                                        .zIndex(if (isDraggingThisKf) 16f else if (isActiveAtPlayhead) 14f else 10f)
                                                        .onGloballyPositioned { markerCoords = it }
                                                        .pointerInput(layer.id, kf.id) {
                                                            awaitEachGesture {
                                                                val down = awaitFirstDown(
                                                                    requireUnconsumed = false,
                                                                    pass = PointerEventPass.Initial
                                                                )
                                                                val curLayer = latestLayer
                                                                if (down.isConsumed || curLayer.isLocked || activeTrimLayerId != null || draggingLayerId != null) {
                                                                    return@awaitEachGesture
                                                                }
                                                                val slop = viewConfiguration.touchSlop
                                                                val downPos = down.position
                                                                var cancelledEarly = false

                                                                val finishedEarly = withTimeoutOrNull(KEYFRAME_DRAG_HOLD_MS) {
                                                                    while (true) {
                                                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                                                        val change = event.changes.firstOrNull { it.id == down.id }
                                                                            ?: return@withTimeoutOrNull true
                                                                        if (change.isConsumed || !change.pressed) {
                                                                            cancelledEarly = true
                                                                            return@withTimeoutOrNull true
                                                                        }
                                                                        if ((change.position - downPos).getDistance() > slop) {
                                                                            cancelledEarly = true
                                                                            return@withTimeoutOrNull true
                                                                        }
                                                                    }
                                                                    @Suppress("UNREACHABLE_CODE")
                                                                    true
                                                                }

                                                                if (finishedEarly != null || cancelledEarly) {
                                                                    return@awaitEachGesture
                                                                }

                                                                // Enter Horizontal Keyframe Drag Mode (X-axis only, locked to clip center line).
                                                                down.consume()
                                                                val grabbedKf = latestKf
                                                                val initTimeUs = grabbedKf.timestampUs
                                                                val startRootX = markerCoords?.localToRoot(downPos)?.x ?: downPos.x
                                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                draggingKfLayerId = curLayer.id
                                                                draggingKfId = grabbedKf.id
                                                                draggingKfTimeUs = initTimeUs
                                                                latestOnBeginKeyframeDrag()

                                                                try {
                                                                    while (true) {
                                                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                                        // Consume all events so timeline scrolling / clip drag / taps cannot fire.
                                                                        event.changes.forEach { it.consume() }
                                                                        if (!change.pressed) break

                                                                        val curRootX = markerCoords?.localToRoot(change.position)?.x ?: change.position.x
                                                                        val deltaPx = curRootX - startRootX
                                                                        val deltaUs = ((deltaPx / latestPxPerSecPx) * 1_000_000f).toLong()
                                                                        val clampedTimeUs = (initTimeUs + deltaUs).coerceIn(
                                                                            curLayer.startTimeUs,
                                                                            curLayer.endTimeUs
                                                                        )
                                                                        draggingKfTimeUs = clampedTimeUs
                                                                        latestOnMoveKeyframe(curLayer.id, grabbedKf.id, clampedTimeUs)
                                                                    }
                                                                } finally {
                                                                    draggingKfLayerId = null
                                                                    draggingKfId = null
                                                                    draggingKfTimeUs = null
                                                                    latestOnEndKeyframeDrag()
                                                                }
                                                            }
                                                        }
                                                        .testTag("keyframe_marker_${layer.id}_${kf.id}"),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    val markerScale = if (isDraggingThisKf) 1.12f else 1f
                                                    Canvas(
                                                        modifier = Modifier
                                                            .size(width = animW, height = animH)
                                                            .graphicsLayer {
                                                                scaleX = markerScale
                                                                scaleY = markerScale
                                                            }
                                                    ) {
                                                        val cx = size.width / 2f
                                                        val cy = size.height / 2f
                                                        val rx = size.width * 0.46f
                                                        val ry = size.height * 0.48f
                                                        val diamond = Path().apply {
                                                            moveTo(cx, cy - ry)
                                                            lineTo(cx + rx, cy)
                                                            lineTo(cx, cy + ry)
                                                            lineTo(cx - rx, cy)
                                                            close()
                                                        }
                                                        drawPath(
                                                            path = diamond,
                                                            color = if (isActiveAtPlayhead) S5KeyframeRed else Color.White
                                                        )
                                                        drawPath(
                                                            path = diamond,
                                                            color = if (isActiveAtPlayhead) Color.White else Color(0xFF0A0C10),
                                                            style = Stroke(
                                                                width = (if (isActiveAtPlayhead) 1.7.dp else 1.5.dp).toPx(),
                                                                join = if (isActiveAtPlayhead) StrokeJoin.Miter else StrokeJoin.Round
                                                            )
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                    }
                                    }
                                }
                                }
                            }
                            }
                        }

                        // Dashed vertical white magnetic snap guide line while dragging or trimming
                        snapGuideTimeUs?.let { guideUs ->
                            val guideX = ((guideUs / 1_000_000f) * latestPxPerSec).dp
                            Canvas(
                                modifier = Modifier
                                    .offset(x = guideX)
                                    .width(2.dp)
                                    .fillMaxHeight()
                            ) {
                                drawLine(
                                    color = Color.White.copy(alpha = 0.92f),
                                    start = Offset(size.width / 2f, 0f),
                                    end = Offset(size.width / 2f, size.height),
                                    strokeWidth = 1.5.dp.toPx(),
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                                )
                            }
                        }
                    }
                }
                }
                }

                // NON-INTERACTIVE HOLLOW WHITE OUTLINE OVERLAY (x < 0 behind the 00:00 wall)
                // Visible ONLY when the hidden layer is selected or being float-dragged.
                // Completely blank inside (no thumbnail, no icon, no text, no time) and zero touch handling!
                val scrollOffsetDp = with(density) { vScroll.value.toDp() }
                Box(
                    modifier = Modifier
                        .width(halfViewport)
                        .fillMaxHeight()
                        .padding(top = tracksTopInset)
                        .clipToBounds()
                ) {
                    trackRows.forEachIndexed { rowIndex, rowClips ->
                        rowClips.forEach { layer ->
                            val isSelected = layer.id == selectedLayerId
                            val isDraggingThis = draggingLayerId == layer.id
                            if (isSelected || isDraggingThis) {
                                val effectiveStartUs = when {
                                    isDraggingThis -> dragCurrentStartUs ?: layer.startTimeUs
                                    activeTrimLayerId == layer.id -> activeTrimStartUs
                                    else -> layer.startTimeUs
                                }
                                if (effectiveStartUs < 0L) {
                                    val hiddenWidthDp = (((-effectiveStartUs) / 1_000_000f) * pxPerSec).dp
                                        .coerceAtLeast(4.dp)
                                    val dragYDp = if (isDraggingThis) with(density) { dragVisualOffsetY.toDp() } else 0.dp
                                    val outlineY = tracksInnerTopPad + (rowStepDp * rowIndex) - scrollOffsetDp + dragYDp
                                    Canvas(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .offset(y = outlineY)
                                            .width(hiddenWidthDp)
                                            .height(trackHeight)
                                    ) {
                                        val strokeW = 2.2.dp.toPx()
                                        val halfS = strokeW / 2f
                                        val r = 8.dp.toPx().coerceAtMost(minOf(size.width, size.height / 2f))
                                        val openRightPath = Path().apply {
                                            moveTo(size.width, halfS)
                                            lineTo(r, halfS)
                                            quadraticTo(halfS, halfS, halfS, r)
                                            lineTo(halfS, size.height - r)
                                            quadraticTo(halfS, size.height - halfS, r, size.height - halfS)
                                            lineTo(size.width, size.height - halfS)
                                        }
                                        drawPath(
                                            path = openRightPath,
                                            color = Color.White,
                                            style = Stroke(width = strokeW)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // LEFT ROW CONTROLS (seamless part of the SAME continuous full-width horizontal row!)
        // Zero vertical divider, zero separate card box, zero middle column — matches reference screenshot.
        // - AUDIO row: ONLY Volume/Mute speaker icon
        // - VIDEO row: BOTH Hide/Eye AND Volume/Mute speaker icons
        // - PHOTO / PNG / TEXT / VECTOR row: Hide/Eye icon
        val railScrollOffsetDp = with(density) { vScroll.value.toDp() }
        val railWidth = 68.dp
        val railRowColor = palette.rowSurface
        val railDividerColor = palette.divider
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .width(railWidth)
                .fillMaxHeight()
                .padding(top = rulerHeight + 8.dp)
                .zIndex(20f)
                .clipToBounds()
        ) {
            trackRows.forEachIndexed { rowIndex, rowClips ->
                val trackIdx = rowClips.firstOrNull()?.trackIndex ?: return@forEachIndexed
                val isAudioOnlyRow = rowClips.all { it.type == LayerType.AUDIO }
                val hasVideoRow = rowClips.any { it.type == LayerType.VIDEO }
                val isRowHidden = rowClips.all { it.isHidden }
                val isRowMuted = rowClips.all { it.audio.isMuted }
                val rowY = tracksInnerTopPad + (rowStepDp * rowIndex) - railScrollOffsetDp
                Box(
                    modifier = Modifier
                        .offset(y = rowY)
                        .fillMaxWidth()
                        .height(trackHeight)
                        .background(railRowColor)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Start
                    ) {
                        if (!isAudioOnlyRow) {
                            Box(
                                modifier = Modifier
                                    .size(width = 30.dp, height = trackHeight)
                                    .clickable {
                                        latestOnPausePlayback()
                                        onToggleRowHidden(trackIdx)
                                    }
                                    .testTag("track_rail_eye_$trackIdx"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isRowHidden) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (isRowHidden) "Show track row" else "Hide track row",
                                    tint = if (isRowHidden) palette.textMuted else palette.textPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        if (isAudioOnlyRow || hasVideoRow) {
                            Box(
                                modifier = Modifier
                                    .size(width = 30.dp, height = trackHeight)
                                    .clickable {
                                        latestOnPausePlayback()
                                        onToggleRowMuted(trackIdx)
                                    }
                                    .testTag("track_rail_mute_$trackIdx"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isRowMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                    contentDescription = if (isRowMuted) "Unmute track row" else "Mute track row",
                                    tint = if (isRowMuted) palette.textMuted else palette.textPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(railDividerColor)
                    )
                }
            }
        }

        // FIXED CENTER PLAYHEAD (Crisp White Vertical Line spanning straight down behind floating toolbar)
        // Lives OUTSIDE the scroll container — NEVER moves with scroll, zoom, layer drag, or selection!
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .width(2.5.dp)
                .fillMaxHeight()
                .zIndex(22f)
                .background(palette.playhead)
                .testTag("fixed_center_playhead")
        )

        // ACTIVE RED KEYFRAME PLAYHEAD OVERLAY (non-interactive)
        // Renders active wider red diamonds cleanly ON TOP of the white playhead line so the
        // marker is never split in half or clipped when the playhead touches its left/right corner.
        val overlayTouchToleranceUs = TimelineTrackingService.playheadTouchToleranceUs(pxPerSec)
        val overlayScrollOffsetDp = with(density) { vScroll.value.toDp() }
        val activeDiamondW = TimelineTrackingService.KEYFRAME_ACTIVE_WIDTH_DP.dp
        val activeDiamondH = TimelineTrackingService.KEYFRAME_ACTIVE_HEIGHT_DP.dp
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .width(76.dp)
                .fillMaxHeight()
                .padding(top = rulerHeight + 6.dp)
                .zIndex(23f)
                .clipToBounds()
        ) {
            trackRows.forEachIndexed { rowIndex, rowClips ->
                val rowY = tracksInnerTopPad + (rowStepDp * rowIndex) - overlayScrollOffsetDp + 2.dp
                rowClips.forEach { layer ->
                    val kfs = project.keyframeTracks[layer.id]?.keyframes.orEmpty()
                    kfs.forEach { activeKf ->
                        val isDraggingActive = draggingKfId == activeKf.id && draggingKfLayerId == layer.id
                        val activeTimestampUs = if (isDraggingActive && draggingKfTimeUs != null) draggingKfTimeUs!! else activeKf.timestampUs
                        if (abs(activeTimestampUs - currentTimeUs) <= overlayTouchToleranceUs) {
                            val activeOffsetXDp = (((activeTimestampUs - currentTimeUs) / 1_000_000f) * pxPerSec).dp
                            val activeScale = if (isDraggingActive) 1.12f else 1f
                            Canvas(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .offset(x = activeOffsetXDp, y = rowY + (trackHeight - activeDiamondH) / 2f)
                                    .size(width = activeDiamondW, height = activeDiamondH)
                                    .graphicsLayer {
                                        scaleX = activeScale
                                        scaleY = activeScale
                                    }
                            ) {
                                val cx = size.width / 2f
                                val cy = size.height / 2f
                                val rx = size.width * TimelineTrackingService.KEYFRAME_DIAMOND_RX_FACTOR
                                val ry = size.height * 0.48f
                                val diamond = Path().apply {
                                    moveTo(cx, cy - ry)
                                    lineTo(cx + rx, cy)
                                    lineTo(cx, cy + ry)
                                    lineTo(cx - rx, cy)
                                    close()
                                }
                                drawPath(path = diamond, color = S5KeyframeRed)
                                drawPath(
                                    path = diamond,
                                    color = Color.White,
                                    style = Stroke(width = 1.7.dp.toPx(), join = StrokeJoin.Miter)
                                )
                            }
                        }
                    }
                }
            }
        }

    }
}

private fun groupLayersIntoRows(layers: List<EditorLayer>): List<List<EditorLayer>> {
    // Core rule: One media item = One independent full-width horizontal layer row.
    return layers
        .sortedWith(compareByDescending<EditorLayer> { it.trackIndex }.thenBy { it.startTimeUs })
        .map { listOf(it) }
}

private fun overlapsAny(startUs: Long, durationUs: Long, others: List<EditorLayer>): Boolean {
    val endUs = startUs + durationUs
    return others.any { o -> startUs < o.endTimeUs && endUs > o.startTimeUs }
}

/**
 * Resolves a non-overlapping start time on a shared track row.
 * Returns (resolvedStartUs, seamGuideTimeUs) where seamGuideTimeUs is non-null
 * whenever the clip was snapped flush wall-to-wall against an existing clip.
 */
private fun resolveNonOverlappingStart(
    desiredStartUs: Long,
    durationUs: Long,
    others: List<EditorLayer>,
    minAllowedStartUs: Long = 0L
): Pair<Long, Long?> {
    val clampedDesired = desiredStartUs.coerceAtLeast(minAllowedStartUs)
    if (!overlapsAny(clampedDesired, durationUs, others)) {
        return clampedDesired to null
    }

    var bestStart = (others.lastOrNull()?.endTimeUs ?: clampedDesired).coerceAtLeast(minAllowedStartUs)
    var bestSeam: Long? = others.lastOrNull()?.endTimeUs
    var bestDist = Long.MAX_VALUE

    fun consider(candidateStart: Long, seamUs: Long?) {
        if (candidateStart < minAllowedStartUs) return
        if (!overlapsAny(candidateStart, durationUs, others)) {
            val d = abs(candidateStart - clampedDesired)
            if (d < bestDist) {
                bestDist = d
                bestStart = candidateStart
                bestSeam = seamUs
            }
        }
    }

    consider(0L, 0L)
    others.forEach { other ->
        consider(other.endTimeUs, other.endTimeUs)
        consider(other.startTimeUs - durationUs, other.startTimeUs)
    }

    return bestStart to bestSeam
}

private fun findNearestSnap(targetUs: Long, candidates: List<Long>, thresholdUs: Long): Long? {
    var best: Long? = null
    var bestDist = thresholdUs
    for (candidate in candidates) {
        val dist = abs(targetUs - candidate)
        if (dist <= bestDist) {
            bestDist = dist
            best = candidate
        }
    }
    return best
}

private fun formatShortClipDuration(durationUs: Long): String {
    val totalTenths = (durationUs / 100_000L).coerceAtLeast(0L)
    val mins = totalTenths / 600L
    val secs = (totalTenths % 600L) / 10L
    val tenths = totalTenths % 10L
    return if (mins > 0L) "%d:%02d.%d".format(mins, secs, tenths) else ":%d.%d".format(secs, tenths)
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
            .size(26.dp)
            .shadow(2.dp, RoundedCornerShape(7.dp), ambientColor = Color.Black, spotColor = Color.Black)
            .clip(RoundedCornerShape(7.dp))
            .background(badgeBrush)
            .border(1.dp, borderBrush, RoundedCornerShape(7.dp)),
        contentAlignment = Alignment.Center
    ) {
        when (type) {
            LayerType.VIDEO -> Icon(
                imageVector = Icons.Rounded.Videocam,
                contentDescription = "Video layer",
                tint = Color(0xFF141518),
                modifier = Modifier.size(16.dp)
            )
            LayerType.PHOTO, LayerType.PNG -> Icon(
                imageVector = Icons.Outlined.Image,
                contentDescription = "Image layer",
                tint = Color(0xFF141518),
                modifier = Modifier.size(16.dp)
            )
            LayerType.TEXT -> Text(
                text = "T",
                color = Color(0xFF1A1812),
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
            LayerType.AUDIO -> Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = "Audio layer",
                tint = Color(0xFF131914),
                modifier = Modifier.size(16.dp)
            )
            else -> Icon(
                imageVector = Icons.Rounded.Videocam,
                contentDescription = "Layer",
                tint = Color(0xFF141518),
                modifier = Modifier.size(16.dp)
            )
        }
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
    // Lock tile count & sample timestamps to clip duration (not dynamic widthDp)
    // so tiles never pop in/out, reload, or jitter while zooming/stretching horizontally.
    val tileCount = remember(layer.id, layer.durationUs) {
        (layer.durationUs / 1_000_000f).roundToInt().coerceIn(2, 8)
    }
    val showDividers = (widthDp / tileCount) >= 20.dp

    Box(modifier = modifier) {
        Row(modifier = Modifier.fillMaxSize()) {
            for (i in 0 until tileCount) {
                key(layer.id, uriStr, i) {
                    if (!uriStr.isNullOrBlank()) {
                        val sampleTimeUs = remember(layer.durationUs, i, tileCount) {
                            (layer.durationUs * i) / tileCount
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
                            contentScale = ContentScale.FillBounds,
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
                }

                // Crisp white vertical frame separator between filmstrip tiles
                if (showDividers && i < tileCount - 1) {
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
 * Uses fixed Coil decode size, no crossfade, and FillBounds so vertical framing never jumps
 * or flickers while stretching horizontally.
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
                        .size(640, 160)
                        .crossfade(false)
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = layer.name,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize()
                )
            }
            layer.useDemoArt -> {
                Image(
                    painter = painterResource(R.drawable.img_demo_scene),
                    contentDescription = layer.name,
                    contentScale = ContentScale.FillBounds,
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
            contentScale = ContentScale.FillBounds,
            modifier = modifier
        )
    } else {
        AsyncImage(
            model = remember(uriString) {
                ImageRequest.Builder(context)
                    .data(uriString)
                    .size(320, 180)
                    .crossfade(false)
                    .build()
            },
            contentDescription = contentDescription,
            contentScale = ContentScale.FillBounds,
            modifier = modifier
        )
    }
}

