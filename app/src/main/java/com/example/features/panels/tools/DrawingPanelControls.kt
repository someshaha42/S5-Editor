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
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import kotlin.math.roundToInt

internal val DrawPanelBg = Color(0xFF1F232A)
internal val DrawRailBg = Color(0xFF171A20)
internal val DrawControlBg = Color(0xFF2B303A)
internal val DrawAccent = Color(0xFFEF6C44)
internal val DrawTextPrimary = Color(0xFFF3F5F8)
internal val DrawTextMuted = Color(0xFFAEB6C4)

@Composable
internal fun DrawingSliderRow(
    label: String? = null,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String,
    onValueChange: (Float) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (label != null) {
            Text(
                text = label,
                color = DrawTextMuted,
                fontFamily = InterFont,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                modifier = Modifier.width(62.dp)
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = DrawAccent,
                inactiveTrackColor = DrawControlBg
            ),
            modifier = Modifier
                .weight(1f)
                .testTag(testTag)
        )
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

    // Keep synced when external eyedropper changes color
    val currentInt = colorArgb.toInt()
    val rgbFromLocal = AndroidColor.HSVToColor((alpha * 255f).roundToInt().coerceIn(0, 255), floatArrayOf(hue, sat, value))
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
            listOf(
                Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red
            )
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
 * Inline Brush Library grid matching the video's brush picker (`Classic`, `Digital Pen`, `Hard`,
 * `Soft`, `Airbrush`, `Dip Pen`, `Felt Tip`, `Pencil`, `Chalk`) with live wavy preview strokes.
 */
@Composable
internal fun DrawingBrushLibraryView(
    selectedBrush: DrawingBrushType,
    onSelectBrush: (DrawingBrushType) -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DrawPanelBg)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Built-in Brushes",
                color = DrawTextPrimary,
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
            IconButton(onClick = onClose, modifier = Modifier.testTag("drawing_brushes_close")) {
                Icon(Icons.Rounded.Close, contentDescription = "Close brushes", tint = DrawTextMuted, modifier = Modifier.size(18.dp))
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(DrawingBrushType.entries) { brush ->
                val isSelected = brush == selectedBrush
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(DrawControlBg)
                        .border(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) DrawAccent else Color.White.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable {
                            onSelectBrush(brush)
                            onClose()
                        }
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                        .testTag("drawing_brush_${brush.name.lowercase()}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxWidth().height(22.dp)) {
                        val w = size.width
                        val h = size.height
                        val path = Path().apply {
                            moveTo(w * 0.08f, h * 0.65f)
                            cubicTo(w * 0.32f, h * 0.08f, w * 0.68f, h * 1.1f, w * 0.92f, h * 0.35f)
                        }
                        val sw = when (brush) {
                            DrawingBrushType.DIGITAL_PEN -> 2.4.dp.toPx()
                            DrawingBrushType.HARD -> 5.5.dp.toPx()
                            DrawingBrushType.AIRBRUSH -> 6.5.dp.toPx()
                            DrawingBrushType.FELT_TIP -> 5.0.dp.toPx()
                            DrawingBrushType.PENCIL -> 2.0.dp.toPx()
                            else -> 4.0.dp.toPx()
                        }
                        val alpha = when (brush) {
                            DrawingBrushType.AIRBRUSH -> 0.45f
                            DrawingBrushType.SOFT -> 0.65f
                            DrawingBrushType.FELT_TIP -> 0.78f
                            DrawingBrushType.CHALK -> 0.72f
                            else -> 1f
                        }
                        drawPath(
                            path = path,
                            color = Color.White.copy(alpha = alpha),
                            style = Stroke(width = sw, cap = if (brush == DrawingBrushType.FELT_TIP) StrokeCap.Square else StrokeCap.Round)
                        )
                    }
                    Text(
                        text = brush.label,
                        color = if (isSelected) DrawAccent else DrawTextPrimary,
                        fontFamily = InterFont,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                }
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
