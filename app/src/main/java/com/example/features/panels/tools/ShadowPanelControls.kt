package com.example.features.panels.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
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
import com.example.core.model.EffectPlacement
import com.example.core.model.StrokeCornerStyle
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import kotlin.math.roundToInt

private val ShadowPaletteSwatches = listOf(
    0xFF000000L,
    0xFFFFFFFFL,
    0xFFEF4444L,
    0xFFEF6C44L,
    0xFFF6C334L,
    0xFF22C55EL,
    0xFF06B6D4L,
    0xFF3B82F6L,
    0xFF8B5CF6L,
    0xFFEC4899L,
    0xFF6B7280L
)

@Composable
internal fun PlacementSegmentedBar(
    selected: EffectPlacement,
    onSelect: (EffectPlacement) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(ShadowSegmentBg),
        verticalAlignment = Alignment.CenterVertically
    ) {
        EffectPlacement.entries.forEachIndexed { idx, placement ->
            if (idx > 0) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight(0.62f)
                        .background(Color.White.copy(alpha = 0.14f))
                )
            }
            val isActive = selected == placement
            Box(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .fillMaxHeight()
                    .clickable(role = Role.RadioButton) { onSelect(placement) }
                    .semantics {
                        this.selected = isActive
                        contentDescription = "Placement ${placement.label}"
                    }
                    .testTag("shadow_placement_${placement.name.lowercase()}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = placement.label,
                    color = if (isActive) ShadowAccentOrange else ShadowTextPrimary,
                    fontFamily = InterFont,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                    fontSize = 11.sp,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
internal fun EffectColorRow(
    colorArgb: Long,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onSelectColor: (Long) -> Unit
) {
    val r = ((colorArgb shr 16) and 0xFF).toInt()
    val g = ((colorArgb shr 8) and 0xFF).toInt()
    val b = (colorArgb and 0xFF).toInt()

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(ShadowSegmentBg)
                .clickable(onClick = onToggleExpanded)
                .padding(horizontal = 4.dp)
                .testTag("shadow_color_row"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(6.dp))
                    .background(ShadowControlBg)
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Color",
                    color = ShadowAccentOrange,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                )
            }
            Box(modifier = Modifier.weight(1f))
            Text(
                text = "$r $g $b",
                color = ShadowTextMuted,
                fontFamily = JetBrainsMonoFont,
                fontSize = 11.sp,
                modifier = Modifier.padding(end = 10.dp)
            )
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(colorArgb))
                    .border(2.dp, Color.White, RoundedCornerShape(5.dp))
            )
            Box(modifier = Modifier.width(6.dp))
        }

        if (expanded) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(ShadowControlBg)
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ShadowPaletteSwatches.forEach { swatch ->
                    val isSelected = (swatch and 0xFFFFFFL) == (colorArgb and 0xFFFFFFL)
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(18.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(swatch))
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) ShadowAccentOrange else Color.White.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(4.dp)
                            )
                            .clickable { onSelectColor(swatch) }
                            .semantics {
                                contentDescription = "Pick color"
                                selected = isSelected
                            }
                    )
                }
            }
        }
    }
}

@Composable
internal fun RulerScrubberRow(
    label: String,
    value: Float,
    min: Float,
    max: Float,
    valueText: String,
    sensitivity: Float,
    onValueChange: (Float) -> Unit,
    onValueTap: () -> Unit,
    testTag: String
) {
    val latestValue by rememberUpdatedState(value)
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    var tickPhase by remember { mutableStateOf(0f) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(ShadowSegmentBg)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .width(56.dp)
                .height(32.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(ShadowControlBg.copy(alpha = 0.72f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = ShadowTextPrimary,
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                maxLines = 1
            )
        }

        // Tick-mark ruler with coral-orange center needle
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(34.dp)
                .pointerInput(min, max, sensitivity) {
                    detectHorizontalDragGestures { change, dragAmount ->
                        change.consume()
                        tickPhase += dragAmount
                        val next = (latestValue + dragAmount * sensitivity).coerceIn(min, max)
                        latestOnValueChange(next)
                    }
                }
                .testTag(testTag)
        ) {
            val spacing = 5.5.dp.toPx()
            val centerX = size.width / 2f
            val offset = ((tickPhase + value * 2.5f) % spacing + spacing) % spacing
            val count = (size.width / spacing).toInt() + 2
            val tickTop = size.height * 0.24f
            val tickBottom = size.height * 0.76f
            for (i in -1..count) {
                val x = i * spacing + offset
                if (x in 0f..size.width) {
                    val dist = kotlin.math.abs(x - centerX) / (size.width / 2f)
                    val alpha = (1f - dist * 0.8f).coerceIn(0.15f, 0.75f)
                    val isMajor = ((i + 100) % 5 == 0)
                    drawLine(
                        color = Color.White.copy(alpha = alpha),
                        start = Offset(x, if (isMajor) tickTop * 0.75f else tickTop),
                        end = Offset(x, if (isMajor) tickBottom * 1.06f else tickBottom),
                        strokeWidth = if (isMajor) 1.4.dp.toPx() else 1.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }
            // Center coral-orange needle
            drawLine(
                color = ShadowAccentOrange,
                start = Offset(centerX, size.height * 0.08f),
                end = Offset(centerX, size.height * 0.92f),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

        // Tappable value box opening inline custom numeric keypad
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .width(56.dp)
                .height(32.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(ShadowControlBg)
                .clickable(onClick = onValueTap)
                .semantics { contentDescription = "Edit $label value" }
                .testTag("${testTag}_value"),
            contentAlignment = Alignment.CenterEnd
        ) {
            Text(
                text = valueText,
                color = ShadowTextPrimary,
                fontFamily = JetBrainsMonoFont,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 7.dp)
            )
        }
    }
}

@Composable
internal fun StrokeCornerStyleRow(
    selected: StrokeCornerStyle,
    onSelect: (StrokeCornerStyle) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StrokeCornerStyle.entries.forEach { style ->
            val isActive = selected == style
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isActive) ShadowActiveTabBg else ShadowSegmentBg)
                    .border(
                        width = if (isActive) 1.5.dp else 1.dp,
                        color = if (isActive) ShadowAccentOrange else Color.White.copy(alpha = 0.25f),
                        shape = RoundedCornerShape(8.dp)
                    )
                    .clickable { onSelect(style) }
                    .semantics {
                        this.selected = isActive
                        contentDescription = "${style.label} corner"
                    }
                    .testTag("shadow_corner_${style.name.lowercase()}"),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(22.dp)) {
                    val w = size.width
                    val h = size.height
                    val cornerPath = Path().apply {
                        moveTo(w * 0.14f, h * 0.84f)
                        when (style) {
                            StrokeCornerStyle.MITER -> {
                                lineTo(w * 0.14f, h * 0.18f)
                                lineTo(w * 0.84f, h * 0.18f)
                            }
                            StrokeCornerStyle.ROUND -> {
                                lineTo(w * 0.14f, h * 0.48f)
                                quadraticTo(w * 0.14f, h * 0.18f, w * 0.44f, h * 0.18f)
                                lineTo(w * 0.84f, h * 0.18f)
                            }
                            StrokeCornerStyle.BEVEL -> {
                                lineTo(w * 0.14f, h * 0.44f)
                                lineTo(w * 0.44f, h * 0.18f)
                                lineTo(w * 0.84f, h * 0.18f)
                            }
                        }
                    }
                    drawPath(
                        path = cornerPath,
                        color = Color.White,
                        style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Butt, join = StrokeJoin.Miter)
                    )
                    if (isActive) {
                        drawPath(
                            path = cornerPath,
                            color = ShadowAccentOrange,
                            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Sleek dark inline custom numeric keypad matching the user's screenshot (no system IME popup).
 */
@Composable
internal fun ShadowInlineNumericKeypad(
    label: String,
    initialValue: Float,
    min: Float,
    max: Float,
    allowDecimal: Boolean,
    allowNegative: Boolean,
    suffix: String,
    onCancel: () -> Unit,
    onConfirm: (Float) -> Unit
) {
    val startStr = remember(initialValue, allowDecimal) {
        if (allowDecimal) {
            "%.1f".format(initialValue).trimEnd('0').trimEnd('.').ifEmpty { "0" }
        } else {
            initialValue.roundToInt().toString()
        }
    }
    var buffer by remember(startStr) { mutableStateOf(startStr) }

    fun append(ch: String) {
        if (ch == "." && (!allowDecimal || buffer.contains('.'))) return
        if (buffer == "0" && ch != ".") {
            buffer = ch
        } else if (buffer.length < 7) {
            buffer += ch
        }
    }

    fun toggleSign() {
        if (!allowNegative) return
        buffer = if (buffer.startsWith("-")) buffer.removePrefix("-") else "-$buffer"
    }

    fun confirm() {
        val parsed = buffer.toFloatOrNull() ?: initialValue
        onConfirm(parsed.coerceIn(min, max))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF1D2026))
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Coral-orange bordered display header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF121418))
                .border(1.dp, ShadowAccentOrange, RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(22.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(onClick = onCancel),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cancel input", tint = ShadowTextMuted, modifier = Modifier.size(16.dp))
                }
                Text(label, color = ShadowTextMuted, fontFamily = InterFont, fontSize = 11.sp, maxLines = 1)
            }
            Text(
                text = "$buffer$suffix",
                color = ShadowTextPrimary,
                fontFamily = JetBrainsMonoFont,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                modifier = Modifier.testTag("shadow_keypad_display")
            )
        }

        // 4x4 dark numeric grid
        Row(modifier = Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Column(modifier = Modifier.weight(3f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(modifier = Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    KeypadKey("7", Modifier.weight(1f)) { append("7") }
                    KeypadKey("8", Modifier.weight(1f)) { append("8") }
                    KeypadKey("9", Modifier.weight(1f)) { append("9") }
                }
                Row(modifier = Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    KeypadKey("4", Modifier.weight(1f)) { append("4") }
                    KeypadKey("5", Modifier.weight(1f)) { append("5") }
                    KeypadKey("6", Modifier.weight(1f)) { append("6") }
                }
                Row(modifier = Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    KeypadKey("1", Modifier.weight(1f)) { append("1") }
                    KeypadKey("2", Modifier.weight(1f)) { append("2") }
                    KeypadKey("3", Modifier.weight(1f)) { append("3") }
                }
                Row(modifier = Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    KeypadKey("±", Modifier.weight(1f), enabled = allowNegative) { toggleSign() }
                    KeypadKey("0", Modifier.weight(1f)) { append("0") }
                    KeypadKey(".", Modifier.weight(1f), enabled = allowDecimal) { append(".") }
                }
            }
            Column(modifier = Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(ShadowSegmentBg)
                        .clickable {
                            buffer = if (buffer.length > 1) buffer.dropLast(1) else "0"
                        }
                        .semantics { contentDescription = "Backspace" }
                        .testTag("shadow_keypad_backspace"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Backspace, contentDescription = null, tint = ShadowTextPrimary, modifier = Modifier.size(18.dp))
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(3f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(ShadowAccentOrange)
                        .clickable(onClick = ::confirm)
                        .semantics { contentDescription = "Confirm value" }
                        .testTag("shadow_keypad_confirm"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                }
            }
        }
    }
}

@Composable
private fun KeypadKey(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(6.dp))
            .background(if (enabled) Color(0xFF2B2F37) else Color(0xFF22252B))
            .clickable(enabled = enabled, onClick = onClick)
            .testTag("shadow_key_$text"),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (enabled) ShadowTextPrimary else ShadowTextMuted.copy(alpha = 0.35f),
            fontFamily = JetBrainsMonoFont,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp
        )
    }
}
