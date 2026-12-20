package com.example.features.editor.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalS5Palette

/**
 * Dedicated Split Clip tool button & custom icon for the editor Control Bar.
 */
@Composable
fun SplitClipToolButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
    IconButton(
        onClick = onClick,
        modifier = modifier.testTag("control_split_button")
    ) {
        SplitClipGlyph(
            color = palette.textPrimary,
            modifier = Modifier.size(23.dp)
        )
    }
}

@Composable
fun SplitClipGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = 2.dp.toPx()
        val boxTop = h * 0.22f
        val boxBottom = h * 0.78f
        val gap = w * 0.14f
        val radius = 3.dp.toPx()

        // Left clip half bracket
        val leftPath = Path().apply {
            moveTo(w / 2f - gap, boxTop)
            lineTo(radius + stroke / 2f, boxTop)
            quadraticTo(stroke / 2f, boxTop, stroke / 2f, boxTop + radius)
            lineTo(stroke / 2f, boxBottom - radius)
            quadraticTo(stroke / 2f, boxBottom, radius + stroke / 2f, boxBottom)
            lineTo(w / 2f - gap, boxBottom)
        }
        drawPath(
            path = leftPath,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Right clip half bracket
        val rightPath = Path().apply {
            moveTo(w / 2f + gap, boxTop)
            lineTo(w - radius - stroke / 2f, boxTop)
            quadraticTo(w - stroke / 2f, boxTop, w - stroke / 2f, boxTop + radius)
            lineTo(w - stroke / 2f, boxBottom - radius)
            quadraticTo(w - stroke / 2f, boxBottom, w - radius - stroke / 2f, boxBottom)
            lineTo(w / 2f + gap, boxBottom)
        }
        drawPath(
            path = rightPath,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Center dashed cut line
        drawLine(
            color = color,
            start = Offset(w / 2f, h * 0.06f),
            end = Offset(w / 2f, h * 0.94f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(stroke * 1.4f, stroke * 1.4f), 0f)
        )
    }
}
