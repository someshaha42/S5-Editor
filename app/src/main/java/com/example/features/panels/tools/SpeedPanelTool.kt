package com.example.features.panels.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.ClipSpeedCurveData
import com.example.core.model.ClipSpeedMode
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalS5Palette

private val SpeedAccentBlue = Color(0xFF5B9BF0)
private val SpeedTrackGray = Color(0xFF525A66)
private val SpeedDividerColor = Color(0xFF2E3440)
private val SPEED_STOPS = floatArrayOf(0.5f, 1.0f, 2.0f, 3.0f, 4.0f, 5.0f)

/**
 * Speed Option Panel replacing the removed Audio tab.
 * Matches IMG_20261221_221359.jpg:
 *  - Keep Pitch toggle
 *  - Mic/waveform Pitch tick-marked slider
 *  - Speed Mode section with Speed / Or Graph radio buttons
 *  - Speed mode: 0.5 / 1x / 2x / 3x / 4x / 5x tick-marked blue slider
 *  - Or Graph mode: logarithmic ClipSpeedGraphView matching screenshot & video
 */
@Composable
fun SpeedPanelBody(
    speed: Float,
    keepPitch: Boolean,
    pitch: Float,
    speedMode: ClipSpeedMode,
    speedCurve: ClipSpeedCurveData,
    originalDurationSec: Double,
    onUpdate: (Float, Boolean, Float) -> Unit,
    onSelectMode: (ClipSpeedMode) -> Unit,
    onUpdateSpeedCurve: (ClipSpeedCurveData) -> Unit
) {
    val palette = LocalS5Palette.current
    val pitchNormalized = ((pitch.coerceIn(-12f, 12f) + 12f) / 24f).coerceIn(0f, 1f)
    val speedNormalized = speedToTickFraction(speed)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Row 1: Keep Pitch + Switch
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Keep Pitch",
                color = palette.textPrimary,
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp
            )
            Switch(
                checked = keepPitch,
                onCheckedChange = { onUpdate(speed, it, pitch) },
                modifier = Modifier.testTag("speed_keep_pitch_switch"),
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = SpeedAccentBlue,
                    uncheckedThumbColor = Color(0xFFB4BCC8),
                    uncheckedTrackColor = Color(0xFF3E4552),
                    uncheckedBorderColor = Color.Transparent
                )
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(SpeedDividerColor)
        )

        // Row 2: Mic + Waveform icon + Pitch tick-marked slider
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (keepPitch) 0.5f else 1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = "Pitch",
                    tint = Color(0xFF9AA3B2),
                    modifier = Modifier.size(22.dp)
                )
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = Color(0xFF9AA3B2),
                    modifier = Modifier.size(16.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Pitch",
                    color = palette.textPrimary,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 14.sp
                )
                TickedBlueSlider(
                    fraction = pitchNormalized,
                    tickCount = 7,
                    enabled = !keepPitch,
                    onFractionChange = { frac ->
                        val nextPitch = (frac * 24f - 12f).coerceIn(-12f, 12f)
                        onUpdate(speed, keepPitch, nextPitch)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(30.dp)
                        .testTag("speed_pitch_slider")
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(SpeedDividerColor)
        )

        // Row 3: Speed Mode header + icon
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Speed,
                contentDescription = "Speed Mode",
                tint = SpeedAccentBlue,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = "Speed Mode",
                color = palette.textPrimary,
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
        }

        // Row 4: Radio buttons (•) Speed   ( ) Or Graph
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            SpeedModeRadioOption(
                label = "Speed",
                selected = speedMode == ClipSpeedMode.SPEED,
                onClick = { onSelectMode(ClipSpeedMode.SPEED) },
                testTag = "speed_mode_radio_speed"
            )
            SpeedModeRadioOption(
                label = "Or Graph",
                selected = speedMode == ClipSpeedMode.GRAPH,
                onClick = { onSelectMode(ClipSpeedMode.GRAPH) },
                testTag = "speed_mode_radio_graph"
            )
        }

        // Row 5: Selected mode content
        if (speedMode == ClipSpeedMode.SPEED) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Spacer(modifier = Modifier.width(62.dp))
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val labels = listOf("0.5", "1x", "2x", "3x", "4x", "5x")
                        labels.forEach { label ->
                            Text(
                                text = label,
                                color = Color(0xFFD1D5DB),
                                fontFamily = InterFont,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Speed",
                        color = palette.textPrimary,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 15.sp,
                        modifier = Modifier.width(52.dp)
                    )
                    TickedBlueSlider(
                        fraction = speedNormalized,
                        tickCount = SPEED_STOPS.size,
                        enabled = true,
                        onFractionChange = { frac ->
                            val nextSpeed = tickFractionToSpeed(frac)
                            onUpdate(nextSpeed, keepPitch, pitch)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .testTag("speed_multiplier_slider")
                    )
                }
            }
        } else {
            ClipSpeedGraphView(
                curve = speedCurve,
                originalDurationSec = originalDurationSec,
                onUpdateCurve = onUpdateSpeedCurve,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp)
            )
        }
    }
}

@Composable
private fun SpeedModeRadioOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .padding(end = 8.dp, top = 4.dp, bottom = 4.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Canvas(modifier = Modifier.size(20.dp)) {
            val r = size.minDimension * 0.44f
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            drawCircle(
                color = if (selected) SpeedAccentBlue else Color(0xFF7B8392),
                radius = r,
                center = center,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
            )
            if (selected) {
                drawCircle(
                    color = SpeedAccentBlue,
                    radius = r * 0.5f,
                    center = center
                )
            }
        }
        Text(
            text = label,
            color = Color(0xFFE5E7EB),
            fontFamily = InterFont,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp
        )
    }
}

@Composable
private fun TickedBlueSlider(
    fraction: Float,
    tickCount: Int,
    enabled: Boolean,
    onFractionChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestOnChange by rememberUpdatedState(onFractionChange)
    val safeFrac = fraction.coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val padX = 10.dp.toPx()
                    val usable = (size.width - padX * 2f).coerceAtLeast(1f)
                    latestOnChange(((down.position.x - padX) / usable).coerceIn(0f, 1f))
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: break
                        if (!change.pressed) break
                        latestOnChange(((change.position.x - padX) / usable).coerceIn(0f, 1f))
                        change.consume()
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val padX = 10.dp.toPx()
            val cy = size.height * 0.5f
            val usable = (size.width - padX * 2f).coerceAtLeast(1f)
            val thumbX = padX + safeFrac * usable
            val tickHalfH = 5.5.dp.toPx()

            // Base inactive track
            drawLine(
                color = SpeedTrackGray,
                start = Offset(padX, cy),
                end = Offset(padX + usable, cy),
                strokeWidth = 3.5.dp.toPx(),
                cap = StrokeCap.Round
            )

            // Active blue track
            drawLine(
                color = SpeedAccentBlue,
                start = Offset(padX, cy),
                end = Offset(thumbX, cy),
                strokeWidth = 3.5.dp.toPx(),
                cap = StrokeCap.Round
            )

            // Vertical tick marks evenly spaced across the bar
            val intervals = (tickCount - 1).coerceAtLeast(1)
            for (i in 0 until tickCount) {
                val tx = padX + (i.toFloat() / intervals.toFloat()) * usable
                val active = tx <= thumbX + 0.5f
                drawLine(
                    color = if (active) SpeedAccentBlue else SpeedTrackGray,
                    start = Offset(tx, cy - tickHalfH),
                    end = Offset(tx, cy + tickHalfH),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Blue circular thumb
            drawCircle(
                color = SpeedAccentBlue,
                radius = 8.5.dp.toPx(),
                center = Offset(thumbX, cy)
            )
        }
    }
}

internal fun speedToTickFraction(speed: Float): Float {
    val s = speed.coerceIn(SPEED_STOPS.first(), SPEED_STOPS.last())
    val maxIdx = SPEED_STOPS.lastIndex
    for (i in 0 until maxIdx) {
        val a = SPEED_STOPS[i]
        val b = SPEED_STOPS[i + 1]
        if (s <= b) {
            val local = ((s - a) / (b - a)).coerceIn(0f, 1f)
            return (i + local) / maxIdx.toFloat()
        }
    }
    return 1f
}

internal fun tickFractionToSpeed(fraction: Float): Float {
    val f = fraction.coerceIn(0f, 1f)
    val maxIdx = SPEED_STOPS.lastIndex
    val scaled = f * maxIdx
    val idx = scaled.toInt().coerceIn(0, maxIdx - 1)
    val local = (scaled - idx).coerceIn(0f, 1f)
    return SPEED_STOPS[idx] + (SPEED_STOPS[idx + 1] - SPEED_STOPS[idx]) * local
}
