package com.example.features.panels.tools

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.ClipSpeedCurveData
import com.example.core.model.ClipSpeedMode
import com.example.core.model.ClipSpeedPreset
import com.example.core.service.ClipSpeedCurveService
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import java.util.Locale
import kotlin.math.abs

private val REGULAR_SPEED_STOPS = floatArrayOf(0.1f, 0.5f, 1.0f, 1.5f, 2.0f, 3.0f, 4.0f, 5.0f, 10.0f)
private val REGULAR_SPEED_LABELS = listOf("0.1x", "0.5x", "1.0x", "1.5x", "2.0x", "3.0x", "4.0x", "5.0x", "10.0x")

private val PITCH_STOPS = floatArrayOf(-12f, -9f, -6f, -3f, 0f, 3f, 6f, 9f, 12f)
private val PITCH_LABELS = listOf("-12", "-9", "-6", "-3", "0", "+3", "+6", "+9", "+12")

/**
 * Redesigned Speed Option Panel matching the reference video aesthetic:
 *  - Dark matte surface, crisp white active pill tabs, bright pink/magenta accents
 *  - Three bottom tabs: [Regular] [Curve] [Pinch]
 *  - Regular: Live duration badge + play toggle + horizontal scrolling tick ruler (0.1x..10.0x)
 *  - Curve: Live duration badge + play toggle + Undo/Redo + log-scale graph & vertical preset strip + O+/O-
 *  - Pinch: Auto Pinch (Keep Pitch) toggle — hides controller when ON; shows matching ruler slider when OFF
 */
@Composable
fun SpeedPanelBody(
    speed: Float,
    keepPitch: Boolean,
    pitch: Float,
    speedMode: ClipSpeedMode,
    speedCurve: ClipSpeedCurveData,
    activeSpeedPreset: ClipSpeedPreset = ClipSpeedPreset.NONE,
    savedSpeedCurves: Map<ClipSpeedPreset, ClipSpeedCurveData> = emptyMap(),
    originalDurationSec: Double,
    isPlaying: Boolean = false,
    onTogglePlayback: () -> Unit = {},
    onUpdate: (Float, Boolean, Float) -> Unit,
    onSelectMode: (ClipSpeedMode) -> Unit,
    onUpdateSpeedCurve: (ClipSpeedCurveData) -> Unit,
    onSelectSpeedPreset: (ClipSpeedPreset) -> Unit = {},
    onResetActiveSpeedPreset: () -> Unit = {},
    onRestoreSpeedCurveSnapshot: (ClipSpeedPreset, ClipSpeedCurveData) -> Unit = { _, c -> onUpdateSpeedCurve(c) }
) {
    val safeSpeed = speed.coerceIn(0.1f, 10.0f)
    val safePitch = pitch.coerceIn(-12f, 12f)
    val safeCurve = remember(speedCurve) { ClipSpeedCurveService.normalize(speedCurve) }
    val safeActivePreset = activeSpeedPreset.takeIf { it != ClipSpeedPreset.CUSTOM } ?: ClipSpeedPreset.NONE

    var playheadX by remember { mutableFloatStateOf(0.5f) }
    val curveUndoStack = remember { mutableStateListOf<Pair<ClipSpeedPreset, ClipSpeedCurveData>>() }
    val curveRedoStack = remember { mutableStateListOf<Pair<ClipSpeedPreset, ClipSpeedCurveData>>() }

    val recordUndoSnapshot: (ClipSpeedCurveData) -> Unit = { prev ->
        val entry = safeActivePreset to ClipSpeedCurveService.normalize(prev)
        if (curveUndoStack.lastOrNull() != entry) {
            curveUndoStack.add(entry)
            if (curveUndoStack.size > 40) curveUndoStack.removeAt(0)
            curveRedoStack.clear()
        }
    }

    val pointAtPlayhead = remember(safeCurve, playheadX) {
        ClipSpeedCurveService.findIntermediatePointNear(safeCurve, playheadX, toleranceX = 0.045f)
    }
    val isRemoveMode = pointAtPlayhead != null

    val effectiveDurationSec = remember(speedMode, safeSpeed, safeCurve, originalDurationSec) {
        when (speedMode) {
            ClipSpeedMode.GRAPH -> ClipSpeedCurveService.computeEffectiveDurationSec(originalDurationSec, safeCurve)
            ClipSpeedMode.SPEED, ClipSpeedMode.PINCH -> (originalDurationSec / safeSpeed.toDouble()).coerceAtLeast(0.05)
        }
    }

    val hasDurationChanged = abs(effectiveDurationSec - originalDurationSec) > 0.02

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SpeedPanelBg)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Top status bar: OrigDur -> NewDur | Play/Pause | Undo/Redo (on Curve tab)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Duration readout
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (speedMode != ClipSpeedMode.PINCH) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.testTag("speed_duration_readout")
                    ) {
                        Text(
                            text = ClipSpeedCurveService.formatDuration(originalDurationSec),
                            color = Color(0xFFE5E7EB),
                            fontFamily = JetBrainsMonoFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 11.5.sp,
                            maxLines = 1
                        )
                        Text(
                            text = "→",
                            color = if (hasDurationChanged) SpeedPanelAccentPink else SpeedPanelTextMuted,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        Text(
                            text = ClipSpeedCurveService.formatDuration(effectiveDurationSec),
                            color = if (hasDurationChanged) SpeedPanelAccentPink else Color(0xFFE5E7EB),
                            fontFamily = JetBrainsMonoFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp,
                            maxLines = 1
                        )
                    }
                } else {
                    Text(
                        text = if (keepPitch) "Auto Pinch" else "Manual Pitch",
                        color = SpeedPanelTextMuted,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp
                    )
                }
            }

            // Center: Play / Pause toggle button
            IconButton(
                onClick = onTogglePlayback,
                modifier = Modifier.testTag("speed_play_toggle")
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Pause preview" else "Play preview",
                    tint = Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }

            // Right: Undo / Redo for Curve tab (keeps center Play perfectly centered)
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterEnd
            ) {
                if (speedMode == ClipSpeedMode.GRAPH) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                if (curveUndoStack.isNotEmpty()) {
                                    val (prevPreset, previous) = curveUndoStack.removeAt(curveUndoStack.lastIndex)
                                    curveRedoStack.add(safeActivePreset to safeCurve)
                                    onRestoreSpeedCurveSnapshot(prevPreset, previous)
                                }
                            },
                            enabled = curveUndoStack.isNotEmpty(),
                            modifier = Modifier
                                .alpha(if (curveUndoStack.isNotEmpty()) 1f else 0.35f)
                                .testTag("speed_graph_undo")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Undo,
                                contentDescription = "Undo curve change",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                if (curveRedoStack.isNotEmpty()) {
                                    val (nextPreset, next) = curveRedoStack.removeAt(curveRedoStack.lastIndex)
                                    curveUndoStack.add(safeActivePreset to safeCurve)
                                    onRestoreSpeedCurveSnapshot(nextPreset, next)
                                }
                            },
                            enabled = curveRedoStack.isNotEmpty(),
                            modifier = Modifier
                                .alpha(if (curveRedoStack.isNotEmpty()) 1f else 0.35f)
                                .testTag("speed_graph_redo")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Redo,
                                contentDescription = "Redo curve change",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        // Main content area for the selected tab
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            when (speedMode) {
                ClipSpeedMode.SPEED -> {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        HorizontalRulerControl(
                            value = safeSpeed,
                            stops = REGULAR_SPEED_STOPS,
                            labels = REGULAR_SPEED_LABELS,
                            minorTicksPerInterval = 4,
                            defaultValue = 1.0f,
                            readoutText = String.format(Locale.US, "%.2fx", safeSpeed),
                            onValueChange = { nextSpeed ->
                                onUpdate(nextSpeed, keepPitch, safePitch)
                            },
                            testTag = "speed_regular_ruler",
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(106.dp)
                        )
                    }
                }

                ClipSpeedMode.GRAPH -> {
                    ClipSpeedGraphView(
                        curve = safeCurve,
                        activePreset = safeActivePreset,
                        savedCurves = savedSpeedCurves,
                        playheadX = playheadX,
                        onPlayheadXChange = { playheadX = it },
                        onUpdateCurve = onUpdateSpeedCurve,
                        onSelectPreset = onSelectSpeedPreset,
                        onRecordUndoSnapshot = recordUndoSnapshot,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                ClipSpeedMode.PINCH -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
                    ) {
                        // Auto Pinch / Keep Pitch On-Off toggle card
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(SpeedPanelSurface)
                                .border(
                                    width = 1.dp,
                                    color = if (keepPitch) SpeedPanelAccentPink.copy(alpha = 0.7f) else SpeedPanelBorder,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (keepPitch) SpeedPanelAccentPink.copy(alpha = 0.16f)
                                            else SpeedPanelPillInactive
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.GraphicEq,
                                        contentDescription = "Auto Pinch",
                                        tint = if (keepPitch) SpeedPanelAccentPink else SpeedPanelTextMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = "Auto Pinch",
                                        color = Color.White,
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        text = if (keepPitch) "On" else "Off — adjust manually",
                                        color = if (keepPitch) SpeedPanelAccentPink else SpeedPanelTextMuted,
                                        fontFamily = InterFont,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                            Switch(
                                checked = keepPitch,
                                onCheckedChange = { enabled ->
                                    onUpdate(safeSpeed, enabled, safePitch)
                                },
                                modifier = Modifier.testTag("speed_pinch_switch"),
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = SpeedPanelAccentPink,
                                    uncheckedThumbColor = Color(0xFFD1D5DB),
                                    uncheckedTrackColor = Color(0xFF333642),
                                    uncheckedBorderColor = Color.Transparent
                                )
                            )
                        }

                        // Hide manual controller completely when Auto Pinch is ON;
                        // show the exact same ruler-style tick slider when OFF.
                        AnimatedVisibility(
                            visible = !keepPitch,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically()
                        ) {
                            HorizontalRulerControl(
                                value = safePitch,
                                stops = PITCH_STOPS,
                                labels = PITCH_LABELS,
                                minorTicksPerInterval = 5,
                                defaultValue = 0f,
                                readoutText = formatPitchReadout(safePitch),
                                onValueChange = { nextPitch ->
                                    onUpdate(safeSpeed, false, nextPitch)
                                },
                                testTag = "speed_pinch_ruler",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(104.dp)
                            )
                        }
                    }
                }
            }
        }

        // Bottom Bar: [Reset]   [Regular] [Curve] [Pinch]   [O+ / O-]
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Left: Reset icon button
            IconButton(
                onClick = {
                    when (speedMode) {
                        ClipSpeedMode.SPEED -> onUpdate(1.0f, keepPitch, safePitch)
                        ClipSpeedMode.GRAPH -> {
                            val resetCurve = ClipSpeedCurveService.presetCurve(safeActivePreset)
                            if (safeCurve.points != resetCurve.points ||
                                safeCurve.isTimeRemap != resetCurve.isTimeRemap ||
                                savedSpeedCurves.containsKey(safeActivePreset)
                            ) {
                                recordUndoSnapshot(safeCurve)
                                onResetActiveSpeedPreset()
                            }
                        }
                        ClipSpeedMode.PINCH -> onUpdate(safeSpeed, true, 0f)
                    }
                },
                modifier = Modifier.testTag("speed_panel_reset")
            ) {
                Icon(
                    imageVector = Icons.Rounded.RestartAlt,
                    contentDescription = "Reset",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }

            // Center: 3 bottom pill tabs [Regular] [Curve] [Pinch]
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SpeedBottomTabPill(
                    label = "Regular",
                    selected = speedMode == ClipSpeedMode.SPEED,
                    onClick = { onSelectMode(ClipSpeedMode.SPEED) },
                    testTag = "speed_tab_regular"
                )
                SpeedBottomTabPill(
                    label = "Curve",
                    selected = speedMode == ClipSpeedMode.GRAPH,
                    onClick = { onSelectMode(ClipSpeedMode.GRAPH) },
                    testTag = "speed_tab_curve"
                )
                SpeedBottomTabPill(
                    label = "Pinch",
                    selected = speedMode == ClipSpeedMode.PINCH,
                    onClick = { onSelectMode(ClipSpeedMode.PINCH) },
                    testTag = "speed_tab_pinch"
                )
            }

            // Right: O+ / O- point toggle on Curve tab, balanced spacer otherwise
            if (speedMode == ClipSpeedMode.GRAPH) {
                IconButton(
                    onClick = {
                        val target = ClipSpeedCurveService.findIntermediatePointNear(
                            safeCurve, playheadX, toleranceX = 0.045f
                        )
                        recordUndoSnapshot(safeCurve)
                        if (target != null) {
                            onUpdateSpeedCurve(ClipSpeedCurveService.deletePoint(safeCurve, target.id))
                        } else {
                            val curSpeed = ClipSpeedCurveService
                                .evaluateSpeedAt(safeCurve, playheadX.toDouble())
                                .toFloat()
                            val (nextCurve, _) = ClipSpeedCurveService.addOrUpdatePoint(
                                safeCurve, playheadX, curSpeed
                            )
                            onUpdateSpeedCurve(nextCurve)
                        }
                    },
                    modifier = Modifier
                        .testTag("speed_graph_add_remove_point")
                        .semantics {
                            contentDescription = if (isRemoveMode) {
                                "Remove speed point"
                            } else {
                                "Add speed point"
                            }
                        }
                ) {
                    Canvas(modifier = Modifier.size(24.dp)) {
                        val cx = size.width * 0.44f
                        val cy = size.height * 0.56f
                        val r = size.width * 0.31f
                        drawCircle(
                            color = Color.White,
                            radius = r,
                            center = Offset(cx, cy),
                            style = Stroke(width = 1.7.dp.toPx())
                        )
                        val sx = cx + r * 0.78f
                        val sy = cy - r * 0.78f
                        val half = 3.8.dp.toPx()
                        drawLine(
                            color = Color.White,
                            start = Offset(sx - half, sy),
                            end = Offset(sx + half, sy),
                            strokeWidth = 1.7.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                        if (!isRemoveMode) {
                            drawLine(
                                color = Color.White,
                                start = Offset(sx, sy - half),
                                end = Offset(sx, sy + half),
                                strokeWidth = 1.7.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }
                    }
                }
            } else {
                Spacer(modifier = Modifier.width(48.dp))
            }
        }
    }
}

@Composable
private fun SpeedBottomTabPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) Color.White else SpeedPanelPillInactive)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 7.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) SpeedPanelBg else Color(0xFFD5D9E2),
            fontFamily = InterFont,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            fontSize = 12.5.sp,
            maxLines = 1
        )
    }
}

/**
 * Shared scrolling horizontal tick-mark ruler with fixed pink center needle
 * and floating white readout pill above it. Used identically by both the
 * `Regular` tab (speed 0.1x..10.0x) and the `Pinch` tab (pitch -12..+12 st).
 */
@Composable
private fun HorizontalRulerControl(
    value: Float,
    stops: FloatArray,
    labels: List<String>,
    minorTicksPerInterval: Int,
    defaultValue: Float,
    readoutText: String,
    onValueChange: (Float) -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val latestValue by rememberUpdatedState(value)
    val latestOnChange by rememberUpdatedState(onValueChange)
    val normalizedPos = remember(value, stops) { valueToRulerPosition(value, stops) }
    val latestNormalizedPos by rememberUpdatedState(normalizedPos)

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // White pill readout above the center needle (double-tap resets to default)
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White)
                .pointerInput(defaultValue) {
                    detectTapGestures(onDoubleTap = { latestOnChange(defaultValue) })
                }
                .padding(horizontal = 14.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = readoutText,
                color = SpeedPanelBg,
                fontFamily = JetBrainsMonoFont,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                maxLines = 1
            )
        }

        // Scrollable tick ruler with fixed pink center needle
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(SpeedPanelSurface)
                .border(1.dp, SpeedPanelBorder, RoundedCornerShape(10.dp))
                .testTag(testTag)
                .pointerInput(stops) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val intervalPx = 64.dp.toPx()
                        var startX = down.position.x
                        var startPos = latestNormalizedPos
                        down.consume()
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: break
                            if (!change.pressed) break
                            val dx = change.position.x - startX
                            // Dragging left increases value; dragging right decreases value
                            val nextPos = (startPos - dx / intervalPx).coerceIn(0f, stops.lastIndex.toFloat())
                            val nextVal = rulerPositionToValue(nextPos, stops)
                            if (abs(nextVal - latestValue) > 1e-4f) {
                                latestOnChange(nextVal)
                            }
                            change.consume()
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val centerX = size.width * 0.5f
                val intervalPx = 64.dp.toPx()
                val baseBottom = size.height * 0.62f
                val majorTop = baseBottom - 18.dp.toPx()
                val minorTop = baseBottom - 9.dp.toPx()

                val labelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.argb(180, 180, 186, 198)
                    textSize = 10.sp.toPx()
                    textAlign = android.graphics.Paint.Align.CENTER
                }
                val activeLabelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.WHITE
                    textSize = 10.5.sp.toPx()
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                    textAlign = android.graphics.Paint.Align.CENTER
                }

                // Draw minor and major ticks scrolled relative to current normalized value
                val maxIdx = stops.lastIndex
                for (i in 0..maxIdx) {
                    val mx = centerX + (i - normalizedPos) * intervalPx
                    if (mx in -40.dp.toPx()..(size.width + 40.dp.toPx())) {
                        val isNearCenter = abs(mx - centerX) < 12.dp.toPx()
                        drawLine(
                            color = if (isNearCenter) Color.White else Color(0xFF9CA3AF),
                            start = Offset(mx, majorTop),
                            end = Offset(mx, baseBottom),
                            strokeWidth = if (isNearCenter) 2.dp.toPx() else 1.5.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                        val label = labels.getOrNull(i) ?: ""
                        drawContext.canvas.nativeCanvas.drawText(
                            label,
                            mx,
                            size.height - 9.dp.toPx(),
                            if (isNearCenter) activeLabelPaint else labelPaint
                        )
                    }

                    if (i < maxIdx) {
                        for (m in 1 until minorTicksPerInterval) {
                            val frac = m.toFloat() / minorTicksPerInterval.toFloat()
                            val tx = centerX + ((i + frac) - normalizedPos) * intervalPx
                            if (tx in -4.dp.toPx()..(size.width + 4.dp.toPx())) {
                                drawLine(
                                    color = Color(0xFF4B505E),
                                    start = Offset(tx, minorTop),
                                    end = Offset(tx, baseBottom),
                                    strokeWidth = 1.dp.toPx(),
                                    cap = StrokeCap.Round
                                )
                            }
                        }
                    }
                }

                // Subtle bottom baseline under ticks
                drawLine(
                    color = SpeedPanelGrid.copy(alpha = 0.6f),
                    start = Offset(0f, baseBottom + 1.dp.toPx()),
                    end = Offset(size.width, baseBottom + 1.dp.toPx()),
                    strokeWidth = 1.dp.toPx()
                )

                // Fixed bright pink/red center needle
                drawLine(
                    color = SpeedPanelAccentPink,
                    start = Offset(centerX, 6.dp.toPx()),
                    end = Offset(centerX, baseBottom + 4.dp.toPx()),
                    strokeWidth = 2.6.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = SpeedPanelAccentPink,
                    radius = 3.2.dp.toPx(),
                    center = Offset(centerX, 6.dp.toPx())
                )
            }
        }
    }
}

private fun formatPitchReadout(pitch: Float): String {
    val rounded = kotlin.math.round(pitch * 10f) / 10f
    return when {
        abs(rounded) < 0.05f -> "0.0 st"
        rounded > 0f -> String.format(Locale.US, "+%.1f st", rounded)
        else -> String.format(Locale.US, "%.1f st", rounded)
    }
}

internal fun valueToRulerPosition(value: Float, stops: FloatArray): Float {
    val v = value.coerceIn(stops.first(), stops.last())
    val maxIdx = stops.lastIndex
    for (i in 0 until maxIdx) {
        val a = stops[i]
        val b = stops[i + 1]
        if (v <= b) {
            val local = ((v - a) / (b - a)).coerceIn(0f, 1f)
            return i + local
        }
    }
    return maxIdx.toFloat()
}

internal fun rulerPositionToValue(position: Float, stops: FloatArray): Float {
    val maxIdx = stops.lastIndex
    val clamped = position.coerceIn(0f, maxIdx.toFloat())
    val idx = clamped.toInt().coerceIn(0, maxIdx - 1)
    val local = (clamped - idx).coerceIn(0f, 1f)
    return stops[idx] + (stops[idx + 1] - stops[idx]) * local
}

internal fun speedToTickFraction(speed: Float): Float {
    return valueToRulerPosition(speed, REGULAR_SPEED_STOPS) / REGULAR_SPEED_STOPS.lastIndex.toFloat()
}

internal fun tickFractionToSpeed(fraction: Float): Float {
    return rulerPositionToValue(fraction * REGULAR_SPEED_STOPS.lastIndex.toFloat(), REGULAR_SPEED_STOPS)
}
