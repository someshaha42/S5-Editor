package com.example.features.editor.tools

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.LocalS5Palette
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Integrated Control Bar pair: [ Play/Pause  |  Vertical Stretch ].
 * - Play/Pause: Single tap toggles play/pause. Quick double-tap with one finger toggles fullscreen.
 * - Vertical Stretch: Single tap or single-touch drag does nothing. Double-tap and hold on the
 *   second tap to drag canvas/bottom split up or down; lifting finger leaves the split there.
 */
@Composable
fun PlayPauseToolButton(
    isPlaying: Boolean,
    onTogglePlayPause: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onDragSplitterDeltaPx: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val playInteraction = remember { MutableInteractionSource() }

    val latestOnTogglePlayPause by rememberUpdatedState(onTogglePlayPause)
    val latestOnToggleFullscreen by rememberUpdatedState(onToggleFullscreen)
    val latestOnDragSplitterDeltaPx by rememberUpdatedState(onDragSplitterDeltaPx)

    var isStretching by remember { mutableStateOf(false) }
    var stretchCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    val playDesc = stringResource(R.string.cd_play_pause)
    val stretchDesc = stringResource(R.string.cd_splitter_toggle)

    Row(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (isStretching) palette.cardElevated else palette.cardSurface.copy(alpha = 0.6f)
            )
            .border(
                width = 1.dp,
                color = if (isStretching) palette.selectionBorder else palette.borderSubtle.copy(alpha = 0.65f),
                shape = RoundedCornerShape(12.dp)
            )
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        // Left: Play / Pause (single tap) + Fullscreen (quick double-tap)
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .indication(playInteraction, ripple(bounded = true))
                .semantics {
                    role = Role.Button
                    contentDescription = playDesc
                }
                .pointerInput(Unit) {
                    val touchSlop = viewConfiguration.touchSlop
                    val doubleTapTimeoutMs = 250L
                    val maxSingleTapHoldMs = 360L
                    awaitEachGesture {
                        val down1 = awaitFirstDown(requireUnconsumed = false)
                        down1.consume()
                        val down1Time = SystemClock.uptimeMillis()
                        val press1 = PressInteraction.Press(down1.position)
                        scope.launch { playInteraction.emit(press1) }

                        var up1Time = -1L
                        var tap1SlopExceeded = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down1.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                up1Time = SystemClock.uptimeMillis()
                                break
                            }
                            if ((change.position - down1.position).getDistance() > touchSlop) {
                                tap1SlopExceeded = true
                            }
                        }
                        scope.launch { playInteraction.emit(PressInteraction.Release(press1)) }

                        if (tap1SlopExceeded || up1Time < 0L || (up1Time - down1Time) > maxSingleTapHoldMs) {
                            return@awaitEachGesture
                        }

                        // Wait briefly for a rapid second tap; slow second taps won't arrive in time.
                        val down2 = withTimeoutOrNull(doubleTapTimeoutMs) {
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.firstOrNull {
                                    it.pressed && it.changedToDownIgnoreConsumed()
                                }
                                if (pressed != null) {
                                    return@withTimeoutOrNull pressed
                                }
                            }
                            @Suppress("UNREACHABLE_CODE")
                            null
                        }

                        if (down2 == null) {
                            latestOnTogglePlayPause()
                        } else {
                            down2.consume()
                            val press2 = PressInteraction.Press(down2.position)
                            scope.launch { playInteraction.emit(press2) }
                            var tap2Valid = (down2.position - down1.position).getDistance() <= touchSlop * 2.5f
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down2.id } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    break
                                }
                                if ((change.position - down2.position).getDistance() > touchSlop) {
                                    tap2Valid = false
                                }
                            }
                            scope.launch { playInteraction.emit(PressInteraction.Release(press2)) }
                            if (tap2Valid) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                latestOnToggleFullscreen()
                            }
                        }
                    }
                }
                .testTag("control_play_button"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = playDesc,
                tint = palette.textPrimary,
                modifier = Modifier.size(26.dp)
            )
        }

        // Thin vertical divider bar (|) matching paired icon bar
        Box(
            modifier = Modifier
                .width(1.5.dp)
                .height(20.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(palette.textSecondary.copy(alpha = 0.55f))
        )

        // Right: Vertical Stretch handle — NO single-tap/single-drag response; double-tap & hold to drag up/down
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .onGloballyPositioned { stretchCoords = it }
                .semantics {
                    role = Role.Button
                    contentDescription = stretchDesc
                }
                .pointerInput(Unit) {
                    val touchSlop = viewConfiguration.touchSlop
                    val doubleTapTimeoutMs = 300L
                    val maxFirstTapHoldMs = 300L
                    awaitEachGesture {
                        val down1 = awaitFirstDown(requireUnconsumed = false)
                        val down1Time = SystemClock.uptimeMillis()
                        var movedDuringFirstTouch = false
                        var up1Time = -1L

                        // Ignore single-tap or single-touch drag completely (zero side effects).
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down1.id } ?: break
                            if (!change.pressed) {
                                up1Time = SystemClock.uptimeMillis()
                                break
                            }
                            if ((change.position - down1.position).getDistance() > touchSlop) {
                                movedDuringFirstTouch = true
                            }
                        }

                        if (movedDuringFirstTouch || up1Time < 0L || (up1Time - down1Time) > maxFirstTapHoldMs) {
                            return@awaitEachGesture
                        }

                        // Wait for rapid second tap & hold
                        val down2 = withTimeoutOrNull(doubleTapTimeoutMs) {
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.firstOrNull {
                                    it.pressed && it.changedToDownIgnoreConsumed()
                                }
                                if (pressed != null) {
                                    return@withTimeoutOrNull pressed
                                }
                            }
                            @Suppress("UNREACHABLE_CODE")
                            null
                        } ?: return@awaitEachGesture

                        if ((down2.position - down1.position).getDistance() > touchSlop * 3f) {
                            return@awaitEachGesture
                        }

                        // Double-tap held -> active vertical drag until finger lifts
                        down2.consume()
                        isStretching = true
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        var prevRootY = stretchCoords?.let { coords ->
                            if (coords.isAttached) coords.localToRoot(down2.position).y else null
                        } ?: down2.position.y

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down2.id } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    break
                                }
                                val currRootY = stretchCoords?.let { coords ->
                                    if (coords.isAttached) coords.localToRoot(change.position).y else null
                                } ?: change.position.y
                                val deltaY = currRootY - prevRootY
                                prevRootY = currRootY
                                if (abs(deltaY) > 0.05f) {
                                    change.consume()
                                    latestOnDragSplitterDeltaPx(deltaY)
                                }
                            }
                        } finally {
                            isStretching = false
                        }
                    }
                }
                .testTag("control_stretch_button"),
            contentAlignment = Alignment.Center
        ) {
            VerticalStretchArrowsGlyph(
                color = if (isStretching) palette.selectionBorder else palette.textPrimary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun VerticalStretchArrowsGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val stroke = 2.4.dp.toPx()
        val headW = w * 0.28f
        val headH = h * 0.22f
        val gap = h * 0.07f

        // Upper arrow (↑)
        val topTipY = h * 0.08f
        val upperBottomY = h * 0.5f - gap
        drawLine(
            color = color,
            start = Offset(cx, upperBottomY),
            end = Offset(cx, topTipY + stroke * 0.4f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        val topHead = Path().apply {
            moveTo(cx - headW, topTipY + headH)
            lineTo(cx, topTipY)
            lineTo(cx + headW, topTipY + headH)
        }
        drawPath(
            path = topHead,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Lower arrow (↓)
        val bottomTipY = h * 0.92f
        val lowerTopY = h * 0.5f + gap
        drawLine(
            color = color,
            start = Offset(cx, lowerTopY),
            end = Offset(cx, bottomTipY - stroke * 0.4f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        val bottomHead = Path().apply {
            moveTo(cx - headW, bottomTipY - headH)
            lineTo(cx, bottomTipY)
            lineTo(cx + headW, bottomTipY - headH)
        }
        drawPath(
            path = bottomHead,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}
