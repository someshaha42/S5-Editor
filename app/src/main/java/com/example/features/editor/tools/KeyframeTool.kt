package com.example.features.editor.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalS5Palette
import com.example.ui.theme.S5KeyframeRed

/**
 * Dedicated Keyframe Add/Remove dynamic toggle tool button & custom diamond icon
 * for the editor Control Bar.
 */
@Composable
fun KeyframeToolButton(
    isRemoveMode: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
    IconButton(
        onClick = onClick,
        modifier = modifier.testTag("control_keyframe_button")
    ) {
        KeyframePlusGlyph(
            color = palette.textPrimary,
            isRemoveMode = isRemoveMode,
            modifier = if (isRemoveMode) {
                Modifier.size(width = 42.dp, height = 44.dp)
            } else {
                Modifier.size(width = 30.dp, height = 34.dp)
            }
        )
    }
}

@Composable
fun KeyframePlusGlyph(
    color: Color,
    isRemoveMode: Boolean = false,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f

        if (isRemoveMode) {
            // Active Remove State: slightly wider vivid Red vertical diamond (same height)
            // with crisp white border and wide horizontal white Minus (-) bar across full middle width.
            val rx = w * 0.40f
            val ry = h * 0.45f
            val diamond = Path().apply {
                moveTo(cx, cy - ry)
                lineTo(cx + rx, cy)
                lineTo(cx, cy + ry)
                lineTo(cx - rx, cy)
                close()
            }
            drawPath(
                path = diamond,
                color = S5KeyframeRed
            )
            drawPath(
                path = diamond,
                color = Color.White,
                style = Stroke(width = 1.9.dp.toPx(), join = StrokeJoin.Miter)
            )
            drawLine(
                color = Color.White,
                start = Offset(0f, cy),
                end = Offset(w, cy),
                strokeWidth = 3.8.dp.toPx(),
                cap = StrokeCap.Butt
            )
        } else {
            // Normal Add State: slightly wider vertical diamond outline (same height) with '+' inside.
            val rx = w * 0.43f
            val ry = h * 0.45f
            val diamond = Path().apply {
                moveTo(cx, cy - ry)
                lineTo(cx + rx, cy)
                lineTo(cx, cy + ry)
                lineTo(cx - rx, cy)
                close()
            }
            val strokeW = 2.1.dp.toPx()
            val symbolLen = rx * 0.48f
            drawPath(
                path = diamond,
                color = color,
                style = Stroke(width = strokeW, join = StrokeJoin.Round)
            )
            drawLine(
                color = color,
                start = Offset(cx - symbolLen, cy),
                end = Offset(cx + symbolLen, cy),
                strokeWidth = strokeW,
                cap = StrokeCap.Round
            )
            drawLine(
                color = color,
                start = Offset(cx, cy - symbolLen),
                end = Offset(cx, cy + symbolLen),
                strokeWidth = strokeW,
                cap = StrokeCap.Round
            )
        }
    }
}
