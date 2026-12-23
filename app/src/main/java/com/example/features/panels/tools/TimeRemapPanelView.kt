package com.example.features.panels.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.ClipSpeedCurveData
import com.example.core.model.ClipSpeedPreset
import com.example.core.model.TimeRemapControl
import com.example.core.service.ClipSpeedCurveService
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Dedicated `Time` tab UI matching the reference video layout inside S5's dark matte Speed Panel:
 *  - Horizontal scrollable strip of the exact 15 Time-Remap presets with miniature curves & `×factor` badges
 *  - Vertically scrollable adjustment area directly beneath showing ONLY the chosen preset's
 *    parametric controllers (`Duration`, `Repeats`, `Smoothness`, `Turn point`)
 *  - Scrolling down inside the adjustment area also exposes the interactive Time-Remap curve graph
 *    with draggable diamond control nodes, Bezier tangent handles, and reverse hatched fill.
 */
@Composable
fun TimeRemapPanelView(
    curve: ClipSpeedCurveData,
    activePreset: ClipSpeedPreset,
    savedCurves: Map<ClipSpeedPreset, ClipSpeedCurveData>,
    originalDurationSec: Double,
    playheadX: Float,
    onPlayheadXChange: (Float) -> Unit,
    onUpdateCurve: (ClipSpeedCurveData) -> Unit,
    onSelectPreset: (ClipSpeedPreset) -> Unit,
    onBeginCurveEdit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val safeCurve = remember(curve) { ClipSpeedCurveService.normalize(curve) }
    val safePreset = remember(activePreset) {
        if (activePreset in ClipSpeedCurveService.timeRemapPresets) activePreset else ClipSpeedPreset.DIRECT
    }
    val controls = remember(safePreset) {
        ClipSpeedCurveService.controlsForTimePreset(safePreset)
    }

    val safeBaseDurSec = originalDurationSec.coerceAtLeast(0.20)
    val effectiveDurationSec = remember(safeCurve, safeBaseDurSec) {
        ClipSpeedCurveService.computeEffectiveDurationSec(safeBaseDurSec, safeCurve)
    }
    val maxDurationSec = remember(safeBaseDurSec, safePreset, safeCurve.repeats) {
        val factorCap = if (safePreset == ClipSpeedPreset.PING_PONG) {
            (safeCurve.repeats * 4.5).coerceAtLeast(10.0)
        } else {
            6.0
        }
        (safeBaseDurSec * factorCap).coerceIn(4.0, 60.0)
    }
    val minDurationSec = 0.20

    val allTimePresets = ClipSpeedCurveService.timeRemapPresets

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("time_remap_panel_view"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1) Horizontal scrollable strip of the EXACT 15 Time-Remap presets
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .testTag("time_remap_preset_strip"),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            allTimePresets.forEach { preset ->
                val isSelected = safePreset == preset
                val previewCurve = remember(preset, savedCurves, isSelected, safeCurve) {
                    when {
                        isSelected -> safeCurve
                        savedCurves[preset]?.isTimeRemap == true -> ClipSpeedCurveService.normalize(savedCurves.getValue(preset))
                        else -> ClipSpeedCurveService.presetCurve(preset)
                    }
                }
                val badgeFactor = remember(preset, previewCurve.repeats) {
                    ClipSpeedCurveService.badgeFactorFor(preset, previewCurve.repeats)
                }
                TimeRemapPresetCard(
                    preset = preset,
                    previewCurve = previewCurve,
                    badgeFactor = badgeFactor,
                    selected = isSelected,
                    onClick = {
                        if (safePreset != preset) {
                            onSelectPreset(preset)
                        }
                    }
                )
            }
        }

        // 2) Vertically scrollable adjustment controllers + interactive control-point graph below
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 4.dp)
                .testTag("time_remap_controls_scroll"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            controls.forEach { control ->
                when (control) {
                    TimeRemapControl.DURATION -> {
                        val defaultDurFactor = ClipSpeedCurveService.defaultDurationFactorFor(
                            preset = safePreset,
                            repeats = safeCurve.repeats,
                            turnPoint = safeCurve.turnPoint
                        )
                        val defaultDurSec = (safeBaseDurSec * defaultDurFactor.toDouble())
                            .coerceIn(minDurationSec, maxDurationSec)
                            .toFloat()
                        TimeRemapTickRow(
                            label = "Duration",
                            value = effectiveDurationSec.toFloat().coerceIn(minDurationSec.toFloat(), maxDurationSec.toFloat()),
                            minValue = minDurationSec.toFloat(),
                            maxValue = maxDurationSec.toFloat(),
                            defaultValue = defaultDurSec,
                            readoutText = formatShortDurationSec(effectiveDurationSec),
                            testTag = "time_ctrl_duration",
                            onDragStart = onBeginCurveEdit,
                            onValueChange = { nextDurSec ->
                                val nextFactor = (nextDurSec / safeBaseDurSec.toFloat()).coerceIn(0.10f, 20.0f)
                                val travelRatio = (
                                    ClipSpeedCurveService.computeTravelLength(safeCurve) /
                                        safeCurve.baseTravel.toDouble().coerceAtLeast(0.05)
                                    ).coerceIn(0.25, 4.0)
                                val adjustedFactor = (nextFactor / travelRatio.toFloat()).coerceIn(0.10f, 20.0f)
                                onUpdateCurve(safeCurve.copy(durationFactor = adjustedFactor))
                            }
                        )
                    }

                    TimeRemapControl.REPEATS -> {
                        TimeRemapRepeatsRow(
                            repeats = safeCurve.repeats,
                            onDecrement = {
                                if (safeCurve.repeats > 1) {
                                    onBeginCurveEdit()
                                    val nextRep = (safeCurve.repeats - 1).coerceIn(1, 10)
                                    onUpdateCurve(
                                        ClipSpeedCurveService.buildTimeRemapCurve(
                                            preset = safePreset,
                                            smoothness = safeCurve.smoothness,
                                            turnPoint = safeCurve.turnPoint,
                                            repeats = nextRep
                                        )
                                    )
                                }
                            },
                            onIncrement = {
                                if (safeCurve.repeats < 10) {
                                    onBeginCurveEdit()
                                    val nextRep = (safeCurve.repeats + 1).coerceIn(1, 10)
                                    onUpdateCurve(
                                        ClipSpeedCurveService.buildTimeRemapCurve(
                                            preset = safePreset,
                                            smoothness = safeCurve.smoothness,
                                            turnPoint = safeCurve.turnPoint,
                                            repeats = nextRep
                                        )
                                    )
                                }
                            }
                        )
                    }

                    TimeRemapControl.SMOOTHNESS -> {
                        val defaultSm = ClipSpeedCurveService.defaultSmoothnessFor(safePreset)
                        TimeRemapTickRow(
                            label = "Smoothness",
                            value = safeCurve.smoothness.coerceIn(0f, 1f),
                            minValue = 0f,
                            maxValue = 1f,
                            defaultValue = defaultSm,
                            readoutText = "${(safeCurve.smoothness.coerceIn(0f, 1f) * 100f).roundToInt()}%",
                            testTag = "time_ctrl_smoothness",
                            onDragStart = onBeginCurveEdit,
                            onValueChange = { nextSm ->
                                onUpdateCurve(
                                    ClipSpeedCurveService.buildTimeRemapCurve(
                                        preset = safePreset,
                                        smoothness = nextSm,
                                        turnPoint = safeCurve.turnPoint,
                                        repeats = safeCurve.repeats,
                                        durationFactor = safeCurve.durationFactor
                                    )
                                )
                            }
                        )
                    }

                    TimeRemapControl.TURN_POINT -> {
                        val defaultTp = ClipSpeedCurveService.defaultTurnPointFor(safePreset)
                        TimeRemapTickRow(
                            label = "Turn point",
                            value = safeCurve.turnPoint.coerceIn(0.05f, 1f),
                            minValue = 0.05f,
                            maxValue = 1f,
                            defaultValue = defaultTp,
                            readoutText = "${(safeCurve.turnPoint.coerceIn(0f, 1f) * 100f).roundToInt()}%",
                            testTag = "time_ctrl_turn_point",
                            onDragStart = onBeginCurveEdit,
                            onValueChange = { nextTp ->
                                val nextDurFactor = if (
                                    safePreset == ClipSpeedPreset.SMOOTH_REVERSE ||
                                    safePreset == ClipSpeedPreset.BOOMERANG ||
                                    safePreset == ClipSpeedPreset.PING_PONG
                                ) {
                                    ClipSpeedCurveService.defaultDurationFactorFor(
                                        preset = safePreset,
                                        repeats = safeCurve.repeats,
                                        turnPoint = nextTp
                                    )
                                } else {
                                    safeCurve.durationFactor
                                }
                                onUpdateCurve(
                                    ClipSpeedCurveService.buildTimeRemapCurve(
                                        preset = safePreset,
                                        smoothness = safeCurve.smoothness,
                                        turnPoint = nextTp,
                                        repeats = safeCurve.repeats,
                                        durationFactor = nextDurFactor
                                    )
                                )
                            }
                        )
                    }
                }
            }

            // Interactive Time-Remap Curve & Control Points editor revealed smoothly by scrolling down
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Graph & Control Points",
                        color = SpeedPanelTextMuted,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp
                    )
                    Text(
                        text = "Drag ◆ or handles",
                        color = SpeedPanelTextMuted.copy(alpha = 0.72f),
                        fontFamily = InterFont,
                        fontSize = 10.sp
                    )
                }

                InteractiveTimeRemapCurveBox(
                    curve = safeCurve,
                    playheadX = playheadX,
                    onPlayheadXChange = onPlayheadXChange,
                    onUpdateCurve = { edited ->
                        onUpdateCurve(edited.copy(sourceTimePreset = safePreset))
                    },
                    onBeginCurveEdit = onBeginCurveEdit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(132.dp)
                )
            }
        }
    }
}

@Composable
private fun TimeRemapPresetCard(
    preset: ClipSpeedPreset,
    previewCurve: ClipSpeedCurveData,
    badgeFactor: Float,
    selected: Boolean,
    onClick: () -> Unit
) {
    val badgeText = remember(badgeFactor) {
        String.format(Locale.US, "×%.1f", badgeFactor)
    }

    Column(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .width(64.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag("time_preset_${preset.name.lowercase(Locale.US)}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (selected) Color(0xFF231820) else SpeedPanelSurface)
                .border(
                    width = if (selected) 1.8.dp else 1.dp,
                    color = if (selected) SpeedPanelAccentPink else SpeedPanelBorder,
                    shape = RoundedCornerShape(10.dp)
                )
                .padding(horizontal = 5.dp, vertical = 5.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val padX = 2.dp.toPx()
                val padTop = 3.dp.toPx()
                val padBottom = 10.dp.toPx()
                val w = (size.width - padX * 2f).coerceAtLeast(1f)
                val h = (size.height - padTop - padBottom).coerceAtLeast(1f)
                val bottomY = padTop + h

                // Subtle diagonal baseline reference
                drawLine(
                    color = SpeedPanelGrid.copy(alpha = 0.45f),
                    start = Offset(padX, bottomY),
                    end = Offset(padX + w, padTop),
                    strokeWidth = 0.8.dp.toPx()
                )

                val curvePath = Path()
                val revFill = Path()
                val steps = 40
                var prevX = padX
                var prevY = bottomY
                for (i in 0..steps) {
                    val t = i.toDouble() / steps.toDouble()
                    val fp = ClipSpeedCurveService.evaluateFrameProgress(previewCurve, t).toFloat()
                    val cx = padX + t.toFloat() * w
                    val cy = padTop + (1f - fp) * h
                    if (i == 0) {
                        curvePath.moveTo(cx, cy)
                    } else {
                        curvePath.lineTo(cx, cy)
                        if (ClipSpeedCurveService.evaluateFrameSlope(previewCurve, t) < -0.03) {
                            revFill.moveTo(prevX, bottomY)
                            revFill.lineTo(prevX, prevY)
                            revFill.lineTo(cx, cy)
                            revFill.lineTo(cx, bottomY)
                            revFill.close()
                        }
                    }
                    prevX = cx
                    prevY = cy
                }
                if (!revFill.isEmpty) {
                    drawPath(
                        path = revFill,
                        color = SpeedPanelAccentPink.copy(alpha = if (selected) 0.28f else 0.14f)
                    )
                }
                drawPath(
                    path = curvePath,
                    color = if (selected) Color.White else SpeedPanelAccentPink,
                    style = Stroke(width = 1.7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }

            // Duration factor badge (`×1.0`, `×2.0`, `×6.0`) inside bottom edge
            Text(
                text = badgeText,
                color = if (selected) Color.White else SpeedPanelTextMuted,
                fontFamily = JetBrainsMonoFont,
                fontWeight = FontWeight.Medium,
                fontSize = 8.5.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
            )
        }

        Text(
            text = preset.label,
            color = if (selected) Color.White else SpeedPanelTextMuted,
            fontFamily = InterFont,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            fontSize = 9.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun TimeRemapTickRow(
    label: String,
    value: Float,
    minValue: Float,
    maxValue: Float,
    defaultValue: Float,
    readoutText: String,
    testTag: String,
    onDragStart: () -> Unit,
    onValueChange: (Float) -> Unit
) {
    val safeSpan = (maxValue - minValue).coerceAtLeast(1e-4f)
    val frac = ((value - minValue) / safeSpan).coerceIn(0f, 1f)
    val latestFrac by rememberUpdatedState(frac)
    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestOnStart by rememberUpdatedState(onDragStart)
    val latestValue by rememberUpdatedState(value)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            color = Color(0xFFE5E7EB),
            fontFamily = InterFont,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            maxLines = 1,
            modifier = Modifier.width(74.dp)
        )

        // Vertical-tick scrubber bar with active pink needle
        Box(
            modifier = Modifier
                .weight(1f)
                .height(34.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(SpeedPanelSurface)
                .border(1.dp, SpeedPanelBorder, RoundedCornerShape(8.dp))
                .testTag(testTag)
                .pointerInput(minValue, maxValue) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val pad = 10.dp.toPx()
                        val usable = (w - pad * 2f).coerceAtLeast(1f)
                        var pushed = false

                        fun applyAt(px: Float) {
                            val nextFrac = ((px - pad) / usable).coerceIn(0f, 1f)
                            val nextVal = minValue + nextFrac * safeSpan
                            if (!pushed && abs(nextVal - latestValue) > 1e-4f) {
                                latestOnStart()
                                pushed = true
                            }
                            latestOnChange(nextVal)
                        }

                        applyAt(down.position.x)
                        down.consume()
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: break
                            if (!change.pressed) break
                            applyAt(change.position.x)
                            change.consume()
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val pad = 10.dp.toPx()
                val usable = (size.width - pad * 2f).coerceAtLeast(1f)
                val needleX = pad + latestFrac * usable
                val tickCount = 24
                val topY = 9.dp.toPx()
                val bottomY = size.height - 9.dp.toPx()

                for (i in 0..tickCount) {
                    val tx = pad + (i.toFloat() / tickCount.toFloat()) * usable
                    val isMajor = i % 6 == 0
                    val near = abs(tx - needleX) < 12.dp.toPx()
                    val tTop = if (isMajor) topY - 2.dp.toPx() else topY + 2.dp.toPx()
                    val tBot = if (isMajor) bottomY + 2.dp.toPx() else bottomY - 2.dp.toPx()
                    drawLine(
                        color = when {
                            near -> Color.White.copy(alpha = 0.85f)
                            isMajor -> Color(0xFF9CA3AF).copy(alpha = 0.85f)
                            else -> Color(0xFF525866)
                        },
                        start = Offset(tx, tTop),
                        end = Offset(tx, tBot),
                        strokeWidth = if (isMajor) 1.5.dp.toPx() else 1.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                // Active vertical needle matching Speed panel pink accent
                drawLine(
                    color = SpeedPanelAccentPink,
                    start = Offset(needleX, 3.dp.toPx()),
                    end = Offset(needleX, size.height - 3.dp.toPx()),
                    strokeWidth = 2.6.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }

        // Value readout badge (double-tap resets this controller to its preset default)
        Box(
            modifier = Modifier
                .width(54.dp)
                .height(30.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(SpeedPanelSurface)
                .border(1.dp, SpeedPanelBorder, RoundedCornerShape(8.dp))
                .pointerInput(defaultValue) {
                    detectTapGestures(onDoubleTap = {
                        latestOnStart()
                        latestOnChange(defaultValue)
                    })
                },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = readoutText,
                color = Color.White,
                fontFamily = JetBrainsMonoFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.5.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun TimeRemapRepeatsRow(
    repeats: Int,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "Repeats",
            color = Color(0xFFE5E7EB),
            fontFamily = InterFont,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.testTag("time_ctrl_repeats")
        ) {
            // Decrement button with full 48.dp accessible target
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(SpeedPanelSurface)
                    .border(1.dp, SpeedPanelBorder, RoundedCornerShape(8.dp))
                    .alpha(if (repeats > 1) 1f else 0.35f)
                    .clickable(enabled = repeats > 1, onClick = onDecrement)
                    .testTag("time_repeats_minus"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Remove,
                    contentDescription = "Decrease repeats",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }

            Box(
                modifier = Modifier
                    .width(44.dp)
                    .height(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(SpeedPanelSurface)
                    .border(1.dp, SpeedPanelAccentPink.copy(alpha = 0.65f), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = repeats.toString(),
                    color = Color.White,
                    fontFamily = JetBrainsMonoFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }

            // Increment button with full 48.dp accessible target
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(SpeedPanelSurface)
                    .border(1.dp, SpeedPanelBorder, RoundedCornerShape(8.dp))
                    .alpha(if (repeats < 10) 1f else 0.35f)
                    .clickable(enabled = repeats < 10, onClick = onIncrement)
                    .testTag("time_repeats_plus"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Increase repeats",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

private enum class RemapDragTarget { PLAYHEAD, POINT, TANGENT_IN, TANGENT_OUT }

@Composable
private fun InteractiveTimeRemapCurveBox(
    curve: ClipSpeedCurveData,
    playheadX: Float,
    onPlayheadXChange: (Float) -> Unit,
    onUpdateCurve: (ClipSpeedCurveData) -> Unit,
    onBeginCurveEdit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val safeCurve = remember(curve) { ClipSpeedCurveService.normalize(curve) }
    val latestCurve by rememberUpdatedState(safeCurve)
    val latestOnUpdate by rememberUpdatedState(onUpdateCurve)
    val latestOnPlayhead by rememberUpdatedState(onPlayheadXChange)
    val latestOnBeginEdit by rememberUpdatedState(onBeginCurveEdit)

    var selectedPointId by remember(safeCurve.sourceTimePreset) {
        mutableStateOf(safeCurve.points.getOrNull(safeCurve.points.size / 2)?.id)
    }
    var activeDragTarget by remember { mutableStateOf<RemapDragTarget?>(null) }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(SpeedPanelSurface)
            .border(1.dp, SpeedPanelBorder, RoundedCornerShape(10.dp))
            .testTag("time_remap_graph_canvas")
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val padLeft = 36.dp.toPx()
                        val padRight = 14.dp.toPx()
                        val padTop = 20.dp.toPx()
                        val padBottom = 16.dp.toPx()
                        val w = (size.width - padLeft - padRight).coerceAtLeast(1f)
                        val h = (size.height - padTop - padBottom).coerceAtLeast(1f)

                        val cur = latestCurve
                        val hitRadius = 24.dp.toPx()
                        var grabbedId: String? = null
                        var dragTarget = RemapDragTarget.PLAYHEAD

                        val selId = selectedPointId
                        if (selId != null) {
                            val selIdx = cur.points.indexOfFirst { it.id == selId }
                            if (selIdx != -1) {
                                val pt = cur.points[selIdx]
                                val px = padLeft + pt.x * w
                                val pyNorm = ClipSpeedCurveService.pointYNorm(pt, isTimeRemap = true).toFloat()
                                val py = padTop + (1f - pyNorm) * h
                                var bestHandle = hitRadius
                                if (selIdx > 0) {
                                    val hx = px + pt.inTangentDx * w
                                    val hy = py - pt.inTangentDy * h
                                    val d = hypot(down.position.x - hx, down.position.y - hy)
                                    if (d < bestHandle) {
                                        bestHandle = d
                                        grabbedId = pt.id
                                        dragTarget = RemapDragTarget.TANGENT_IN
                                    }
                                }
                                if (selIdx < cur.points.lastIndex) {
                                    val hx = px + pt.outTangentDx * w
                                    val hy = py - pt.outTangentDy * h
                                    val d = hypot(down.position.x - hx, down.position.y - hy)
                                    if (d < bestHandle) {
                                        bestHandle = d
                                        grabbedId = pt.id
                                        dragTarget = RemapDragTarget.TANGENT_OUT
                                    }
                                }
                            }
                        }

                        if (grabbedId == null) {
                            var bestDist = hitRadius
                            for (pt in cur.points) {
                                val px = padLeft + pt.x * w
                                val yn = ClipSpeedCurveService.pointYNorm(pt, isTimeRemap = true).toFloat()
                                val py = padTop + (1f - yn) * h
                                val d = hypot(down.position.x - px, down.position.y - py)
                                if (d < bestDist) {
                                    bestDist = d
                                    grabbedId = pt.id
                                    dragTarget = RemapDragTarget.POINT
                                }
                            }
                        }

                        var recordedSnapshot = false
                        if (grabbedId != null) {
                            selectedPointId = grabbedId
                            activeDragTarget = dragTarget
                            if (dragTarget == RemapDragTarget.POINT) {
                                cur.points.firstOrNull { it.id == grabbedId }?.let {
                                    latestOnPlayhead(it.x)
                                }
                            }
                        } else {
                            activeDragTarget = RemapDragTarget.PLAYHEAD
                            latestOnPlayhead(((down.position.x - padLeft) / w).coerceIn(0f, 1f))
                        }
                        down.consume()

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: break
                            if (!change.pressed) {
                                activeDragTarget = null
                                break
                            }
                            val pos = change.position
                            val nx = ((pos.x - padLeft) / w).coerceIn(0f, 1f)
                            val ny = ((pos.y - padTop) / h).coerceIn(0f, 1f)
                            val tid = grabbedId
                            when (dragTarget) {
                                RemapDragTarget.TANGENT_IN,
                                RemapDragTarget.TANGENT_OUT -> if (tid != null) {
                                    val cNow = latestCurve
                                    val pt = cNow.points.firstOrNull { it.id == tid }
                                    if (pt != null) {
                                        if (!recordedSnapshot) {
                                            latestOnBeginEdit()
                                            recordedSnapshot = true
                                        }
                                        val px = padLeft + pt.x * w
                                        val pyNorm = ClipSpeedCurveService.pointYNorm(pt, isTimeRemap = true).toFloat()
                                        val py = padTop + (1f - pyNorm) * h
                                        val next = ClipSpeedCurveService.updateTangent(
                                            curve = cNow,
                                            pointId = tid,
                                            isInHandle = dragTarget == RemapDragTarget.TANGENT_IN,
                                            newDx = (pos.x - px) / w,
                                            newDy = (py - pos.y) / h
                                        )
                                        latestOnUpdate(next)
                                    }
                                }
                                RemapDragTarget.POINT -> if (tid != null) {
                                    val cNow = latestCurve
                                    if (!recordedSnapshot) {
                                        latestOnBeginEdit()
                                        recordedSnapshot = true
                                    }
                                    val next = ClipSpeedCurveService.moveRemapPoint(
                                        cNow, tid, nx, (1f - ny).coerceIn(0f, 1f)
                                    )
                                    next.points.firstOrNull { it.id == tid }?.let {
                                        latestOnPlayhead(it.x)
                                    }
                                    latestOnUpdate(next)
                                }
                                RemapDragTarget.PLAYHEAD -> latestOnPlayhead(nx)
                            }
                            change.consume()
                        }
                    }
                }
        ) {
            val padLeft = 36.dp.toPx()
            val padRight = 14.dp.toPx()
            val padTop = 20.dp.toPx()
            val padBottom = 16.dp.toPx()
            val w = (size.width - padLeft - padRight).coerceAtLeast(1f)
            val h = (size.height - padTop - padBottom).coerceAtLeast(1f)
            val bottomY = padTop + h

            val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx()), 0f)
            val handleDash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()), 0f)
            val labelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.argb(170, 166, 173, 186)
                textSize = 9.sp.toPx()
                textAlign = android.graphics.Paint.Align.RIGHT
            }

            listOf(1.0 to "100%", 0.5 to "50%", 0.0 to "0%").forEach { (v, txt) ->
                val gy = padTop + (1f - v.toFloat()) * h
                drawLine(
                    color = SpeedPanelGrid.copy(alpha = if (v == 0.5) 0.7f else 0.45f),
                    start = Offset(padLeft, gy),
                    end = Offset(padLeft + w, gy),
                    strokeWidth = 0.8.dp.toPx(),
                    pathEffect = dash
                )
                drawContext.canvas.nativeCanvas.drawText(txt, padLeft - 5.dp.toPx(), gy + 3.dp.toPx(), labelPaint)
            }

            // Diagonal 1x linear guide
            drawLine(
                color = SpeedPanelGrid.copy(alpha = 0.42f),
                start = Offset(padLeft, bottomY),
                end = Offset(padLeft + w, padTop),
                strokeWidth = 0.8.dp.toPx(),
                pathEffect = dash
            )

            val steps = 112
            val xs = FloatArray(steps + 1)
            val ys = FloatArray(steps + 1)
            val isRev = BooleanArray(steps + 1)
            val curvePath = Path()
            val fillPath = Path()
            val revFillPath = Path()

            for (i in 0..steps) {
                val t = i.toDouble() / steps.toDouble()
                val fp = ClipSpeedCurveService.evaluateFrameProgress(safeCurve, t).toFloat()
                val cx = padLeft + t.toFloat() * w
                val cy = padTop + (1f - fp) * h
                xs[i] = cx
                ys[i] = cy
                isRev[i] = ClipSpeedCurveService.evaluateFrameSlope(safeCurve, t) < -0.025
                if (i == 0) {
                    curvePath.moveTo(cx, cy)
                    fillPath.moveTo(cx, bottomY)
                    fillPath.lineTo(cx, cy)
                } else {
                    curvePath.lineTo(cx, cy)
                    fillPath.lineTo(cx, cy)
                }
            }
            fillPath.lineTo(xs[steps], bottomY)
            fillPath.close()

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(SpeedPanelAccentPink.copy(alpha = 0.20f), SpeedPanelAccentPink.copy(alpha = 0.02f)),
                    startY = padTop,
                    endY = bottomY
                )
            )

            // Diagonal hatch under reverse (negative slope) segments
            var segStart = -1
            for (i in 0..steps) {
                if (isRev[i] && segStart == -1) segStart = i
                if (segStart != -1 && (!isRev[i] || i == steps)) {
                    val endIdx = if (isRev[i]) i else (i - 1).coerceAtLeast(segStart)
                    if (endIdx > segStart) {
                        revFillPath.moveTo(xs[segStart], bottomY)
                        for (k in segStart..endIdx) revFillPath.lineTo(xs[k], ys[k])
                        revFillPath.lineTo(xs[endIdx], bottomY)
                        revFillPath.close()
                    }
                    segStart = -1
                }
            }
            if (!revFillPath.isEmpty) {
                clipPath(revFillPath) {
                    val spacing = 6.dp.toPx()
                    val span = h + w
                    var ox = -h
                    while (ox < span) {
                        drawLine(
                            color = SpeedPanelAccentPink.copy(alpha = 0.42f),
                            start = Offset(padLeft + ox, bottomY),
                            end = Offset(padLeft + ox + h, padTop),
                            strokeWidth = 1.dp.toPx()
                        )
                        ox += spacing
                    }
                }
            }

            // Vertical playhead line
            val phX = padLeft + playheadX.coerceIn(0f, 1f) * w
            drawLine(
                color = Color.White.copy(alpha = 0.8f),
                start = Offset(phX, 0f),
                end = Offset(phX, size.height),
                strokeWidth = 1.2.dp.toPx()
            )

            // Main Time-Remap curve stroke
            drawPath(
                path = curvePath,
                color = Color.White,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // Bezier tangent handles on selected node
            val selIdx = safeCurve.points.indexOfFirst { it.id == selectedPointId }
            if (selIdx != -1) {
                val pt = safeCurve.points[selIdx]
                val px = padLeft + pt.x * w
                val py = padTop + (1f - ClipSpeedCurveService.pointYNorm(pt, isTimeRemap = true).toFloat()) * h
                if (selIdx > 0) {
                    val hx = px + pt.inTangentDx * w
                    val hy = py - pt.inTangentDy * h
                    drawLine(
                        color = Color.White.copy(alpha = 0.75f),
                        start = Offset(px, py),
                        end = Offset(hx, hy),
                        strokeWidth = 1.2.dp.toPx(),
                        pathEffect = handleDash
                    )
                    val active = activeDragTarget == RemapDragTarget.TANGENT_IN
                    drawCircle(SpeedPanelAccentPink, if (active) 5.8.dp.toPx() else 4.6.dp.toPx(), Offset(hx, hy))
                    drawCircle(Color.White, if (active) 5.8.dp.toPx() else 4.6.dp.toPx(), Offset(hx, hy), style = Stroke(1.4.dp.toPx()))
                }
                if (selIdx < safeCurve.points.lastIndex) {
                    val hx = px + pt.outTangentDx * w
                    val hy = py - pt.outTangentDy * h
                    drawLine(
                        color = Color.White.copy(alpha = 0.75f),
                        start = Offset(px, py),
                        end = Offset(hx, hy),
                        strokeWidth = 1.2.dp.toPx(),
                        pathEffect = handleDash
                    )
                    val active = activeDragTarget == RemapDragTarget.TANGENT_OUT
                    drawCircle(SpeedPanelAccentPink, if (active) 5.8.dp.toPx() else 4.6.dp.toPx(), Offset(hx, hy))
                    drawCircle(Color.White, if (active) 5.8.dp.toPx() else 4.6.dp.toPx(), Offset(hx, hy), style = Stroke(1.4.dp.toPx()))
                }
            }

            // Diamond control nodes
            var tooltipPos: Offset? = null
            var tooltipTxt: String? = null
            safeCurve.points.forEach { pt ->
                val px = padLeft + pt.x * w
                val py = padTop + (1f - ClipSpeedCurveService.pointYNorm(pt, isTimeRemap = true).toFloat()) * h
                val isSel = pt.id == selectedPointId
                val isDrag = isSel && activeDragTarget != null && activeDragTarget != RemapDragTarget.PLAYHEAD
                drawRemapDiamond(
                    center = Offset(px, py),
                    halfSize = if (isSel) 6.5.dp.toPx() else 5.dp.toPx(),
                    fill = if (isSel) SpeedPanelAccentPink else Color.White,
                    stroke = if (isSel) Color.White else SpeedPanelBg,
                    strokeWidth = if (isSel) 1.8.dp.toPx() else 1.1.dp.toPx()
                )
                if (isDrag) {
                    tooltipPos = Offset(px, py)
                    tooltipTxt = "${((pt.frameProgress ?: pt.x) * 100f).roundToInt()}%"
                }
            }

            if (tooltipPos != null && tooltipTxt != null) {
                val tp = tooltipPos!!
                val bw = 44.dp.toPx()
                val bh = 18.dp.toPx()
                val bx = (tp.x - bw * 0.5f).coerceIn(4.dp.toPx(), size.width - bw - 4.dp.toPx())
                val by = (tp.y - 12.dp.toPx() - bh).coerceAtLeast(2.dp.toPx())
                drawRoundRect(SpeedPanelAccentPink, Offset(bx, by), Size(bw, bh), CornerRadius(bh * 0.5f, bh * 0.5f))
                val tpPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.WHITE
                    textSize = 9.5.sp.toPx()
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                    textAlign = android.graphics.Paint.Align.CENTER
                }
                drawContext.canvas.nativeCanvas.drawText(tooltipTxt!!, bx + bw * 0.5f, by + bh * 0.68f, tpPaint)
            }
        }
    }
}

private fun DrawScope.drawRemapDiamond(
    center: Offset,
    halfSize: Float,
    fill: Color,
    stroke: Color,
    strokeWidth: Float
) {
    val path = Path().apply {
        moveTo(center.x, center.y - halfSize)
        lineTo(center.x + halfSize, center.y)
        lineTo(center.x, center.y + halfSize)
        lineTo(center.x - halfSize, center.y)
        close()
    }
    drawPath(path, fill)
    drawPath(path, stroke, style = Stroke(strokeWidth, join = StrokeJoin.Miter))
}

private fun formatShortDurationSec(durationSec: Double): String {
    val safe = if (durationSec.isFinite() && durationSec > 0.0) durationSec else 0.0
    return String.format(Locale.US, "%.1fs", safe)
}
