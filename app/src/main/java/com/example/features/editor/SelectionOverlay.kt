package com.example.features.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.model.TransformState
import com.example.core.service.SelectionService
import com.example.ui.theme.LocalS5Palette

private val BoundaryStrokeWidth = 1.25.dp
private val CornerDotRadius = 5.dp

/**
 * Minimal selection boundary:
 * - One thin, crisp soft-white rectangular outline aligned directly to the object's four edges (zero gap).
 * - Four identical, empty, solid soft-white circular points positioned precisely at the four corners.
 */
@Composable
fun SelectionOverlay(
    layerId: String,
    isFullFrameLayer: Boolean,
    baseSize: SelectionService.Size2D,
    liveTransformsState: State<Map<String, TransformState>>,
    fallbackTransform: TransformState,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
    val density = LocalDensity.current
    val strokeWidthPx = with(density) { BoundaryStrokeWidth.toPx() }
    val cornerRadiusPx = with(density) { CornerDotRadius.toPx() }
    val outlineColor = palette.selectionBorder

    val boundaryStroke = remember(strokeWidthPx) {
        Stroke(
            width = strokeWidthPx,
            cap = StrokeCap.Square,
            join = StrokeJoin.Miter
        )
    }
    val outlinePath = remember { Path() }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag("selection_boundary_overlay")
    ) {
        val drawCanvasSize = SelectionService.Size2D(size.width, size.height)
        if (!drawCanvasSize.isValid) return@Canvas
        val effectiveBaseSize = if (isFullFrameLayer) drawCanvasSize else baseSize
        if (!effectiveBaseSize.isValid) return@Canvas

        val currentTransform = SelectionService.sanitizeTransform(
            liveTransformsState.value[layerId] ?: fallbackTransform
        )
        val corners = SelectionService.objectCornersInCanvas(
            canvasSize = drawCanvasSize,
            baseSize = effectiveBaseSize,
            transform = currentTransform
        )

        outlinePath.reset()
        outlinePath.moveTo(corners.topLeft.x, corners.topLeft.y)
        outlinePath.lineTo(corners.topRight.x, corners.topRight.y)
        outlinePath.lineTo(corners.bottomRight.x, corners.bottomRight.y)
        outlinePath.lineTo(corners.bottomLeft.x, corners.bottomLeft.y)
        outlinePath.close()

        drawPath(
            path = outlinePath,
            color = outlineColor,
            style = boundaryStroke
        )

        drawCircle(
            color = outlineColor,
            radius = cornerRadiusPx,
            center = Offset(corners.topLeft.x, corners.topLeft.y)
        )
        drawCircle(
            color = outlineColor,
            radius = cornerRadiusPx,
            center = Offset(corners.topRight.x, corners.topRight.y)
        )
        drawCircle(
            color = outlineColor,
            radius = cornerRadiusPx,
            center = Offset(corners.bottomRight.x, corners.bottomRight.y)
        )
        drawCircle(
            color = outlineColor,
            radius = cornerRadiusPx,
            center = Offset(corners.bottomLeft.x, corners.bottomLeft.y)
        )
    }
}
