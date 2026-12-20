package com.example.features.editor.tools

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.core.service.TimelineTrackingService
import com.example.ui.theme.S5KeyframeRed

/**
 * Dedicated Timeline Keyframe diamond marker visual glyph.
 * Isolated from timeline scroll/drag logic so styling changes never affect other timeline behaviors.
 */
@Composable
fun KeyframeDiamondMarker(
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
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
        drawPath(
            path = diamond,
            color = if (isActive) S5KeyframeRed else Color.White
        )
        drawPath(
            path = diamond,
            color = if (isActive) Color.White else Color(0xFF0A0C10),
            style = Stroke(
                width = (if (isActive) 1.7.dp else 1.5.dp).toPx(),
                join = if (isActive) StrokeJoin.Miter else StrokeJoin.Round
            )
        )
    }
}
