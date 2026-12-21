package com.example.features.panels.tools

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Flare
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.DrawingBrushType
import com.example.core.model.DrawingLayerData
import com.example.core.model.DrawingPoint
import com.example.core.model.DrawingRulerState
import com.example.core.model.DrawingRulerType
import com.example.core.model.DrawingStroke
import com.example.features.drawing.DrawingCanvasEngine
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import kotlin.math.roundToInt

internal val DrawPanelBg = Color(0xFF1F232A)
internal val DrawRailBg = Color(0xFF171A20)
internal val DrawControlBg = Color(0xFF2B303A)
internal val DrawAccent = Color(0xFFEF6C44)
internal val DrawTextPrimary = Color(0xFFF3F5F8)
internal val DrawTextMuted = Color(0xFFAEB6C4)
private val DrawPreviewCardBg = Color(0xFF12151B)

/**
 * Clean thin-track custom horizontal slider with coral-orange active fill and circular white thumb.
 * Replaces Material 3's default thick pill track artifact inside compact dark panels.
 */
@Composable
internal fun DrawingSliderRow(
    label: String? = null,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String,
    onValueChange: (Float) -> Unit,
    testTag: String
) {
    val span = (range.endInclusive - range.start).coerceAtLeast(1e-4f)
    val clamped = value.coerceIn(range.start, range.endInclusive)
    val fraction = ((clamped - range.start) / span).coerceIn(0f, 1f)
    val latestOnChange by rememberUpdatedState(onValueChange)

    fun emitAt(x: Float, widthPx: Float, thumbRadiusPx: Float) {
        val usable = (widthPx - thumbRadiusPx * 2f).coerceAtLeast(1f)
        val norm = ((x - thumbRadiusPx) / usable).coerceIn(0f, 1f)
        latestOnChange(range.start + norm * span)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (label != null) {
            Text(
                text = label,
                color = DrawTextMuted,
                fontFamily = InterFont,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                modifier = Modifier.width(74.dp)
            )
        }
        Canvas(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .pointerInput(range) {
                    val thumbR = 8.dp.toPx()
                    detectTapGestures { pos ->
                        emitAt(pos.x, size.width.toFloat(), thumbR)
                    }
                }
                .pointerInput(range) {
                    val thumbR = 8.dp.toPx()
                    detectDragGestures { change, _ ->
                        change.consume()
                        emitAt(change.position.x, size.width.toFloat(), thumbR)
                    }
                }
                .semantics { contentDescription = label ?: testTag }
                .testTag(testTag)
        ) {
            val trackHeight = 4.dp.toPx()
            val thumbRadius = 8.dp.toPx()
            val centerY = size.height * 0.5f
            val left = thumbRadius
            val usableWidth = (size.width - thumbRadius * 2f).coerceAtLeast(1f)
            val thumbX = left + usableWidth * fraction
            val corner = CornerRadius(trackHeight * 0.5f, trackHeight * 0.5f)

            drawRoundRect(
                color = DrawControlBg,
                topLeft = Offset(left, centerY - trackHeight * 0.5f),
                size = Size(usableWidth, trackHeight),
                cornerRadius = corner
            )
            if (thumbX > left) {
                drawRoundRect(
                    color = DrawAccent,
                    topLeft = Offset(left, centerY - trackHeight * 0.5f),
                    size = Size(thumbX - left, trackHeight),
                    cornerRadius = corner
                )
            }
            drawCircle(
                color = Color.Black.copy(alpha = 0.45f),
                radius = thumbRadius + 1.dp.toPx(),
                center = Offset(thumbX, centerY)
            )
            drawCircle(
                color = Color.White,
                radius = thumbRadius,
                center = Offset(thumbX, centerY)
            )
        }
        Box(
            modifier = Modifier
                .width(42.dp)
                .height(26.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(DrawRailBg)
                .border(1.dp, DrawAccent.copy(alpha = 0.8f), RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = valueText,
                color = DrawAccent,
                fontFamily = JetBrainsMonoFont,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
internal fun DrawingSegmentedRow(
    label: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    testTagPrefix: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = label,
            color = DrawTextMuted,
            fontFamily = InterFont,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            modifier = Modifier.width(62.dp)
        )
        Row(
            modifier = Modifier
                .weight(1f)
                .height(30.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(DrawRailBg)
                .padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            options.forEachIndexed { idx, opt ->
                val isActive = idx == selectedIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isActive) DrawAccent else Color.Transparent)
                        .clickable(role = Role.RadioButton) { onSelect(idx) }
                        .semantics {
                            selected = isActive
                            contentDescription = "$label $opt"
                        }
                        .testTag("${testTagPrefix}_$idx"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = opt,
                        color = if (isActive) Color.White else DrawTextMuted,
                        fontFamily = InterFont,
                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 10.sp,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Full HSV Color Picker matching the user's video:
 * 2D Saturation/Value square + Vertical Rainbow Hue strip + Vertical Checkerboard Alpha strip.
 */
@Composable
internal fun DrawingHsvColorPicker(
    colorArgb: Long,
    onColorChange: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val initialHsv = remember(colorArgb) {
        FloatArray(3).also { AndroidColor.colorToHSV(colorArgb.toInt(), it) }
    }
    var hue by remember { mutableFloatStateOf(initialHsv[0]) }
    var sat by remember { mutableFloatStateOf(initialHsv[1]) }
    var value by remember { mutableFloatStateOf(initialHsv[2]) }
    var alpha by remember {
        mutableFloatStateOf((AndroidColor.alpha(colorArgb.toInt()).takeIf { it > 0 } ?: 255) / 255f)
    }

    val currentInt = colorArgb.toInt()
    val rgbFromLocal = AndroidColor.HSVToColor(
        (alpha * 255f).roundToInt().coerceIn(0, 255),
        floatArrayOf(hue, sat, value)
    )
    if ((rgbFromLocal and 0xFFFFFF) != (currentInt and 0xFFFFFF)) {
        val extHsv = FloatArray(3)
        AndroidColor.colorToHSV(currentInt, extHsv)
        hue = extHsv[0]
        sat = extHsv[1]
        value = extHsv[2]
        alpha = (AndroidColor.alpha(currentInt).takeIf { it > 0 } ?: 255) / 255f
    }

    val latestOnColorChange by rememberUpdatedState(onColorChange)
    fun emit() {
        val argb = AndroidColor.HSVToColor(
            (alpha * 255f).roundToInt().coerceIn(10, 255),
            floatArrayOf(hue, sat, value)
        )
        latestOnColorChange(argb.toLong() and 0xFFFFFFFFL)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(126.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. 2D Saturation / Value gradient square
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(8.dp))
                .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(8.dp))
                .pointerInput(Unit) {
                    detectTapGestures { pos ->
                        sat = (pos.x / size.width).coerceIn(0f, 1f)
                        value = (1f - pos.y / size.height).coerceIn(0f, 1f)
                        emit()
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        sat = (change.position.x / size.width).coerceIn(0f, 1f)
                        value = (1f - change.position.y / size.height).coerceIn(0f, 1f)
                        emit()
                    }
                }
                .testTag("drawing_sv_picker")
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val hueColor = Color.hsv(hue, 1f, 1f)
                drawRect(Brush.horizontalGradient(listOf(Color.White, hueColor)))
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                val cx = sat * size.width
                val cy = (1f - value) * size.height
                drawCircle(Color.Black.copy(alpha = 0.6f), radius = 8.dp.toPx(), center = Offset(cx, cy), style = Stroke(3.dp.toPx()))
                drawCircle(Color.White, radius = 7.dp.toPx(), center = Offset(cx, cy), style = Stroke(2.dp.toPx()))
            }
        }

        // 2. Vertical Rainbow Hue bar
        val hueColors = remember {
            listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)
        }
        Box(
            modifier = Modifier
                .width(24.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(8.dp))
                .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(8.dp))
                .pointerInput(Unit) {
                    detectTapGestures { pos ->
                        hue = ((pos.y / size.height) * 360f).coerceIn(0f, 359.9f)
                        emit()
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        hue = ((change.position.y / size.height) * 360f).coerceIn(0f, 359.9f)
                        emit()
                    }
                }
                .testTag("drawing_hue_picker")
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(Brush.verticalGradient(hueColors))
                val cy = (hue / 360f) * size.height
                drawCircle(Color.White, radius = 7.dp.toPx(), center = Offset(size.width / 2f, cy), style = Stroke(2.dp.toPx()))
            }
        }

        // 3. Vertical Alpha Checkerboard bar
        Box(
            modifier = Modifier
                .width(24.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(8.dp))
                .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(8.dp))
                .pointerInput(Unit) {
                    detectTapGestures { pos ->
                        alpha = (1f - pos.y / size.height).coerceIn(0.05f, 1f)
                        emit()
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        alpha = (1f - change.position.y / size.height).coerceIn(0.05f, 1f)
                        emit()
                    }
                }
                .testTag("drawing_alpha_picker")
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cell = 6.dp.toPx()
                val cols = (size.width / cell).toInt() + 1
                val rows = (size.height / cell).toInt() + 1
                for (r in 0..rows) {
                    for (c in 0..cols) {
                        val isLight = (r + c) % 2 == 0
                        drawRect(
                            color = if (isLight) Color(0xFFD0D4DC) else Color(0xFF7B818E),
                            topLeft = Offset(c * cell, r * cell),
                            size = Size(cell, cell)
                        )
                    }
                }
                val solid = Color.hsv(hue, sat, value)
                drawRect(Brush.verticalGradient(listOf(solid, Color.Transparent)))
                val cy = (1f - alpha) * size.height
                drawCircle(Color.White, radius = 7.dp.toPx(), center = Offset(size.width / 2f, cy), style = Stroke(2.dp.toPx()))
            }
        }
    }
}

/**
 * 2-column square visual preview grid of all 16 Drawing Styles from the reference video.
 * Intentionally contains NO text labels inside any card — each square renders a live preview
 * directly through [DrawingCanvasEngine] so it matches what draws on the canvas.
 */
@Composable
internal fun DrawingBrushLibraryView(
    selectedBrush: DrawingBrushType,
    onSelectBrush: (DrawingBrushType) -> Unit
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier
            .fillMaxSize()
            .background(DrawPanelBg)
            .testTag("drawing_styles_grid"),
        contentPadding = PaddingValues(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(DrawingBrushType.entries) { brush ->
            val isSelected = brush == selectedBrush
            val previewData = remember(brush) { buildStylePreviewData(brush) }
            val a11yLabel = remember(brush) { brushAccessibilityName(brush) }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(DrawPreviewCardBg)
                    .border(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) DrawAccent else Color.White.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(10.dp)
                    )
                    .clickable(role = Role.Button) { onSelectBrush(brush) }
                    .semantics {
                        selected = isSelected
                        contentDescription = a11yLabel
                    }
                    .testTag("drawing_brush_${brush.name.lowercase()}"),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawIntoCanvas { composeCanvas ->
                        DrawingCanvasEngine.drawDrawingLayer(
                            canvas = composeCanvas.nativeCanvas,
                            width = size.width,
                            height = size.height,
                            data = previewData,
                            density = density * 0.62f
                        )
                    }
                }
            }
        }
    }
}

private fun sampleCurvePoints(
    count: Int,
    startX: Float = 0.16f,
    startY: Float = 0.72f,
    c1x: Float = 0.34f,
    c1y: Float = 0.12f,
    c2x: Float = 0.66f,
    c2y: Float = 0.90f,
    endX: Float = 0.84f,
    endY: Float = 0.28f
): List<DrawingPoint> {
    return List(count) { i ->
        val t = i.toFloat() / (count - 1).coerceAtLeast(1).toFloat()
        val u = 1f - t
        val x = u * u * u * startX + 3f * u * u * t * c1x + 3f * u * t * t * c2x + t * t * t * endX
        val y = u * u * u * startY + 3f * u * u * t * c1y + 3f * u * t * t * c2y + t * t * t * endY
        DrawingPoint(x = x, y = y, pressure = 1f, timestampMs = i * 16L)
    }
}

private fun buildStylePreviewData(brush: DrawingBrushType): DrawingLayerData {
    val stroke = when (brush) {
        DrawingBrushType.SOLID -> DrawingStroke(
            id = "prev_solid",
            points = sampleCurvePoints(22),
            colorArgb = 0xFFF4F6FAL,
            sizePx = 22f,
            smoothing = 0.6f,
            brushType = brush
        )
        DrawingBrushType.DASHED -> DrawingStroke(
            id = "prev_dashed",
            points = sampleCurvePoints(22, startY = 0.68f, c1y = 0.20f, c2y = 0.82f, endY = 0.32f),
            colorArgb = 0xFFF4F6FAL,
            sizePx = 16f,
            smoothing = 0.6f,
            brushType = brush
        )
        DrawingBrushType.FREEHAND_ARROW -> DrawingStroke(
            id = "prev_free_arrow",
            points = sampleCurvePoints(
                count = 20,
                startX = 0.20f, startY = 0.76f,
                c1x = 0.26f, c1y = 0.42f,
                c2x = 0.56f, c2y = 0.34f,
                endX = 0.78f, endY = 0.24f
            ),
            colorArgb = 0xFFFFD54FL,
            sizePx = 16f,
            smoothing = 0.6f,
            brushType = brush
        )
        DrawingBrushType.NEON_GLOW -> DrawingStroke(
            id = "prev_neon",
            points = sampleCurvePoints(22),
            colorArgb = 0xFFFF2EC4L,
            sizePx = 19f,
            smoothing = 0.6f,
            brushType = brush
        )
        DrawingBrushType.MARKER -> DrawingStroke(
            id = "prev_marker",
            points = sampleCurvePoints(
                count = 18,
                startX = 0.18f, startY = 0.72f,
                c1x = 0.38f, c1y = 0.56f,
                c2x = 0.62f, c2y = 0.44f,
                endX = 0.82f, endY = 0.28f
            ),
            colorArgb = 0xFF26C6DAL,
            sizePx = 30f,
            smoothing = 0.6f,
            brushType = brush
        )
        DrawingBrushType.CRAYON -> DrawingStroke(
            id = "prev_crayon",
            points = sampleCurvePoints(18),
            colorArgb = 0xFFD4E157L,
            sizePx = 24f,
            smoothing = 0.5f,
            brushType = brush
        )
        DrawingBrushType.LINE_ARROW -> DrawingStroke(
            id = "prev_line_arrow",
            points = listOf(DrawingPoint(0.22f, 0.76f), DrawingPoint(0.78f, 0.24f)),
            colorArgb = 0xFFFF3B30L,
            sizePx = 22f,
            brushType = brush
        )
        DrawingBrushType.DOUBLE_ARROW -> DrawingStroke(
            id = "prev_double_arrow",
            points = listOf(DrawingPoint(0.22f, 0.76f), DrawingPoint(0.78f, 0.24f)),
            colorArgb = 0xFFFF3B30L,
            sizePx = 22f,
            brushType = brush
        )
        DrawingBrushType.CROSS_X -> DrawingStroke(
            id = "prev_cross_x",
            points = listOf(DrawingPoint(0.26f, 0.26f), DrawingPoint(0.74f, 0.74f)),
            colorArgb = 0xFFFF3B30L,
            sizePx = 24f,
            brushType = brush
        )
        DrawingBrushType.RECT_FILLED -> DrawingStroke(
            id = "prev_rect_filled",
            points = listOf(DrawingPoint(0.22f, 0.28f), DrawingPoint(0.78f, 0.72f)),
            colorArgb = 0xFFFF3B30L,
            sizePx = 20f,
            brushType = brush
        )
        DrawingBrushType.OVAL_FILLED -> DrawingStroke(
            id = "prev_oval_filled",
            points = listOf(DrawingPoint(0.24f, 0.24f), DrawingPoint(0.76f, 0.76f)),
            colorArgb = 0xFFFF3B30L,
            sizePx = 20f,
            brushType = brush
        )
        DrawingBrushType.RECT_OUTLINE -> DrawingStroke(
            id = "prev_rect_outline",
            points = listOf(DrawingPoint(0.22f, 0.28f), DrawingPoint(0.78f, 0.72f)),
            colorArgb = 0xFFFF3B30L,
            sizePx = 24f,
            brushType = brush
        )
        DrawingBrushType.OVAL_OUTLINE -> DrawingStroke(
            id = "prev_oval_outline",
            points = listOf(DrawingPoint(0.24f, 0.24f), DrawingPoint(0.76f, 0.76f)),
            colorArgb = 0xFFFF3B30L,
            sizePx = 24f,
            brushType = brush
        )
        DrawingBrushType.MOSAIC -> DrawingStroke(
            id = "prev_mosaic",
            points = sampleCurvePoints(
                count = 14,
                startX = 0.20f, startY = 0.70f,
                c1x = 0.40f, c1y = 0.48f,
                c2x = 0.60f, c2y = 0.52f,
                endX = 0.80f, endY = 0.30f
            ),
            colorArgb = 0xFF42A5F5L,
            sizePx = 28f,
            brushType = brush
        )
        DrawingBrushType.BLUR -> DrawingStroke(
            id = "prev_blur",
            points = sampleCurvePoints(
                count = 16,
                startX = 0.20f, startY = 0.70f,
                c1x = 0.38f, c1y = 0.35f,
                c2x = 0.62f, c2y = 0.65f,
                endX = 0.80f, endY = 0.30f
            ),
            colorArgb = 0xFF64B5F6L,
            sizePx = 30f,
            smoothing = 0.7f,
            brushType = brush
        )
        DrawingBrushType.DIP_PEN -> DrawingStroke(
            id = "prev_dip_pen",
            points = sampleCurvePoints(28),
            colorArgb = 0xFFF4F6FAL,
            sizePx = 28f,
            smoothing = 0.7f,
            brushType = brush
        )
    }
    return DrawingLayerData(strokes = listOf(stroke))
}

private fun brushAccessibilityName(brush: DrawingBrushType): String = when (brush) {
    DrawingBrushType.SOLID -> "Solid stroke style"
    DrawingBrushType.DASHED -> "Dashed stroke style"
    DrawingBrushType.FREEHAND_ARROW -> "Freehand arrow style"
    DrawingBrushType.NEON_GLOW -> "Neon glow style"
    DrawingBrushType.MARKER -> "Marker style"
    DrawingBrushType.CRAYON -> "Crayon style"
    DrawingBrushType.LINE_ARROW -> "Straight arrow style"
    DrawingBrushType.DOUBLE_ARROW -> "Double arrow style"
    DrawingBrushType.CROSS_X -> "Cross X style"
    DrawingBrushType.RECT_FILLED -> "Filled rectangle style"
    DrawingBrushType.OVAL_FILLED -> "Filled oval style"
    DrawingBrushType.RECT_OUTLINE -> "Outline rectangle style"
    DrawingBrushType.OVAL_OUTLINE -> "Outline oval style"
    DrawingBrushType.MOSAIC -> "Mosaic style"
    DrawingBrushType.BLUR -> "Blur style"
    DrawingBrushType.DIP_PEN -> "Dip pen style"
}

@Composable
internal fun DrawingScaleAndStabilizerView(
    ruler: DrawingRulerState,
    stabilizerConstant: Int,
    stabilizerFastStrokes: Int,
    onSelectRulerType: (DrawingRulerType) -> Unit,
    onResetRuler: () -> Unit,
    onConstantChange: (Int) -> Unit,
    onFastStrokesChange: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DrawPanelBg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 12.dp)
            .testTag("drawing_scale_stabilizer_scroll"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Section 1: Scale (Ruler) — ONLY the 4 rulers + OFF used in the video
        Text(
            text = "Scale",
            color = DrawTextPrimary,
            fontFamily = InterFont,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(DrawRailBg)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DrawingRulerType.entries.forEach { rulerType ->
                val isActive = ruler.type == rulerType
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .height(40.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isActive) DrawAccent else Color.Transparent)
                        .clickable(role = Role.RadioButton) { onSelectRulerType(rulerType) }
                        .semantics {
                            selected = isActive
                            contentDescription = "Scale ${rulerType.label}"
                        }
                        .testTag("drawing_ruler_${rulerType.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    when (rulerType) {
                        DrawingRulerType.OFF -> {
                            Text(
                                text = "OFF",
                                color = if (isActive) Color.White else DrawTextMuted,
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                maxLines = 1
                            )
                        }
                        DrawingRulerType.STRAIGHT -> {
                            Canvas(modifier = Modifier.size(18.dp)) {
                                val c = if (isActive) Color.White else DrawTextPrimary
                                drawLine(c, Offset(2f, size.height - 2f), Offset(size.width - 2f, 2f), strokeWidth = 2.2.dp.toPx())
                            }
                        }
                        DrawingRulerType.CIRCULAR -> {
                            Icon(
                                imageVector = Icons.Rounded.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (isActive) Color.White else DrawTextPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        DrawingRulerType.ELLIPTICAL -> {
                            Canvas(modifier = Modifier.size(20.dp)) {
                                val c = if (isActive) Color.White else DrawTextPrimary
                                drawOval(
                                    color = c,
                                    topLeft = Offset(size.width * 0.22f, size.height * 0.08f),
                                    size = Size(size.width * 0.56f, size.height * 0.84f),
                                    style = Stroke(width = 2.dp.toPx())
                                )
                            }
                        }
                        DrawingRulerType.RADIAL -> {
                            Icon(
                                imageVector = Icons.Rounded.Flare,
                                contentDescription = null,
                                tint = if (isActive) Color.White else DrawTextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        if (ruler.type != DrawingRulerType.OFF) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${ruler.type.label} Ruler active",
                    color = DrawAccent,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp
                )
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(6.dp))
                        .background(DrawControlBg)
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
                        .clickable(onClick = onResetRuler)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .testTag("drawing_ruler_reset"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Center",
                        color = DrawTextPrimary,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 10.sp
                    )
                }
            }
            Text(
                text = "Drag + to move, ○ to adjust, draw anywhere to snap.",
                color = DrawTextMuted,
                fontFamily = InterFont,
                fontSize = 10.sp
            )
        }

        HorizontalDivider(color = Color.White.copy(alpha = 0.10f), thickness = 1.dp)

        // Section 2: Stabilizer — Real Time ONLY (Constant + Fast Strokes)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Stabilizer",
                color = DrawTextPrimary,
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(DrawAccent.copy(alpha = 0.18f))
                    .border(1.dp, DrawAccent.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "Real Time",
                    color = DrawAccent,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp
                )
            }
        }

        StabilizerSliderRow(
            label = "Constant",
            value = stabilizerConstant,
            onValueChange = onConstantChange,
            testTag = "drawing_stabilizer_constant"
        )

        StabilizerSliderRow(
            label = "Fast Strokes",
            value = stabilizerFastStrokes,
            onValueChange = onFastStrokesChange,
            testTag = "drawing_stabilizer_fast"
        )

        Spacer(modifier = Modifier.height(6.dp))
    }
}

@Composable
private fun StabilizerSliderRow(
    label: String,
    value: Int,
    onValueChange: (Int) -> Unit,
    testTag: String
) {
    val clamped = value.coerceIn(0, 100)
    val fraction = clamped / 100f
    val latestOnChange by rememberUpdatedState(onValueChange)

    fun emitAt(x: Float, widthPx: Float, thumbRadiusPx: Float) {
        val usable = (widthPx - thumbRadiusPx * 2f).coerceAtLeast(1f)
        val norm = ((x - thumbRadiusPx) / usable).coerceIn(0f, 1f)
        latestOnChange((norm * 100f).roundToInt().coerceIn(0, 100))
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                color = DrawTextPrimary,
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp
            )
            Text(
                text = if (clamped == 0) "OFF" else clamped.toString(),
                color = if (clamped == 0) DrawTextMuted else DrawAccent,
                fontFamily = JetBrainsMonoFont,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(DrawRailBg)
                    .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                    .clickable(enabled = clamped > 0) { onValueChange((clamped - 5).coerceAtLeast(0)) }
                    .semantics { contentDescription = "Decrease $label" }
                    .testTag("${testTag}_minus"),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Remove, contentDescription = null, tint = DrawTextPrimary, modifier = Modifier.size(14.dp))
            }

            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .pointerInput(Unit) {
                        val thumbR = 8.dp.toPx()
                        detectTapGestures { pos -> emitAt(pos.x, size.width.toFloat(), thumbR) }
                    }
                    .pointerInput(Unit) {
                        val thumbR = 8.dp.toPx()
                        detectDragGestures { change, _ ->
                            change.consume()
                            emitAt(change.position.x, size.width.toFloat(), thumbR)
                        }
                    }
                    .semantics { contentDescription = label }
                    .testTag(testTag)
            ) {
                val trackHeight = 4.dp.toPx()
                val thumbRadius = 8.dp.toPx()
                val centerY = size.height * 0.5f
                val left = thumbRadius
                val usableWidth = (size.width - thumbRadius * 2f).coerceAtLeast(1f)
                val thumbX = left + usableWidth * fraction
                val corner = CornerRadius(trackHeight * 0.5f, trackHeight * 0.5f)

                drawRoundRect(
                    color = DrawControlBg,
                    topLeft = Offset(left, centerY - trackHeight * 0.5f),
                    size = Size(usableWidth, trackHeight),
                    cornerRadius = corner
                )
                if (thumbX > left) {
                    drawRoundRect(
                        color = DrawAccent,
                        topLeft = Offset(left, centerY - trackHeight * 0.5f),
                        size = Size(thumbX - left, trackHeight),
                        cornerRadius = corner
                    )
                }
                drawCircle(
                    color = Color.Black.copy(alpha = 0.45f),
                    radius = thumbRadius + 1.dp.toPx(),
                    center = Offset(thumbX, centerY)
                )
                drawCircle(
                    color = Color.White,
                    radius = thumbRadius,
                    center = Offset(thumbX, centerY)
                )
            }

            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(DrawRailBg)
                    .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                    .clickable(enabled = clamped < 100) { onValueChange((clamped + 5).coerceAtMost(100)) }
                    .semantics { contentDescription = "Increase $label" }
                    .testTag("${testTag}_plus"),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = DrawTextPrimary, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
internal fun DrawingColorDot(colorArgb: Long, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(20.dp)
            .clip(CircleShape)
            .background(Color(colorArgb))
            .border(1.5.dp, Color.White, CircleShape)
            .clickable(onClick = onClick)
    )
}
