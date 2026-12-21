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

@Composable
internal fun PlacementSegmentedBar(selected: EffectPlacement, onSelect: (EffectPlacement) -> Unit) {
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
                Box(modifier = Modifier.width(1.dp).fillMaxHeight(0.62f).background(Color.White.copy(alpha = 0.14f)))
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
                Text(placement.label, color = if (isActive) ShadowAccentOrange else ShadowTextPrimary, fontFamily = InterFont, fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold, fontSize = 11.sp, maxLines = 1)
            }
        }
    }
}

@Composable
internal fun EffectColorRow(colorArgb: Long, onSelectColor: (Long) -> Unit) {
    UnifiedColorButton(
        label = "Color",
        colorArgb = colorArgb,
        onColorChange = onSelectColor,
        testTag = "shadow_color_row"
    )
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
        Box(modifier = Modifier.width(56.dp).height(32.dp).clip(RoundedCornerShape(6.dp)).background(ShadowControlBg.copy(alpha = 0.72f)), contentAlignment = Alignment.Center) {
            Text(label, color = ShadowTextPrimary, fontFamily = InterFont, fontWeight = FontWeight.Medium, fontSize = 11.sp, maxLines = 1)
        }
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(34.dp)
                .pointerInput(min, max, sensitivity) {
                    detectHorizontalDragGestures { change, dragAmount ->
                        change.consume()
                        tickPhase += dragAmount
                        latestOnValueChange((latestValue + dragAmount * sensitivity).coerceIn(min, max))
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
                    drawLine(Color.White.copy(alpha = alpha), Offset(x, if (isMajor) tickTop * 0.75f else tickTop), Offset(x, if (isMajor) tickBottom * 1.06f else tickBottom), if (isMajor) 1.4.dp.toPx() else 1.dp.toPx(), StrokeCap.Round)
                }
            }
            drawLine(ShadowAccentOrange, Offset(centerX, size.height * 0.08f), Offset(centerX, size.height * 0.92f), 2.dp.toPx(), StrokeCap.Round)
        }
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
            Text(valueText, color = ShadowTextPrimary, fontFamily = JetBrainsMonoFont, fontWeight = FontWeight.Medium, fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(horizontal = 7.dp))
        }
    }
}

@Composable
internal fun StrokeCornerStyleRow(selected: StrokeCornerStyle, onSelect: (StrokeCornerStyle) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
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
                    .border(if (isActive) 1.5.dp else 1.dp, if (isActive) ShadowAccentOrange else Color.White.copy(alpha = 0.25f), RoundedCornerShape(8.dp))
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
                            StrokeCornerStyle.MITER -> { lineTo(w * 0.14f, h * 0.18f); lineTo(w * 0.84f, h * 0.18f) }
                            StrokeCornerStyle.ROUND -> { lineTo(w * 0.14f, h * 0.48f); quadraticTo(w * 0.14f, h * 0.18f, w * 0.44f, h * 0.18f); lineTo(w * 0.84f, h * 0.18f) }
                            StrokeCornerStyle.BEVEL -> { lineTo(w * 0.14f, h * 0.44f); lineTo(w * 0.44f, h * 0.18f); lineTo(w * 0.84f, h * 0.18f) }
                        }
                    }
                    drawPath(cornerPath, Color.White, style = Stroke(3.2.dp.toPx(), cap = StrokeCap.Butt, join = StrokeJoin.Miter))
                    if (isActive) drawPath(cornerPath, ShadowAccentOrange, style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
        }
    }
}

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
        if (allowDecimal) "%.1f".format(initialValue).trimEnd('0').trimEnd('.').ifEmpty { "0" }
        else initialValue.roundToInt().toString()
    }
    var buffer by remember(startStr) { mutableStateOf(startStr) }
    fun append(ch: String) {
        if (ch == "." && (!allowDecimal || buffer.contains('.'))) return
        buffer = if (buffer == "0" && ch != ".") ch else if (buffer.length < 7) buffer + ch else buffer
    }
    fun toggleSign() {
        if (!allowNegative) return
        buffer = if (buffer.startsWith("-")) buffer.removePrefix("-") else "-$buffer"
    }
    fun confirm() = onConfirm((buffer.toFloatOrNull() ?: initialValue).coerceIn(min, max))

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFF1D2026)).padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().height(34.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF121418)).border(1.dp, ShadowAccentOrange, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(modifier = Modifier.minimumInteractiveComponentSize().size(22.dp).clip(RoundedCornerShape(4.dp)).clickable(onClick = onCancel), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cancel input", tint = ShadowTextMuted, modifier = Modifier.size(16.dp))
                }
                Text(label, color = ShadowTextMuted, fontFamily = InterFont, fontSize = 11.sp, maxLines = 1)
            }
            Text("$buffer$suffix", color = ShadowTextPrimary, fontFamily = JetBrainsMonoFont, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.testTag("shadow_keypad_display"))
        }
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
                    KeypadKey("±", Modifier.weight(1f), allowNegative) { toggleSign() }
                    KeypadKey("0", Modifier.weight(1f)) { append("0") }
                    KeypadKey(".", Modifier.weight(1f), allowDecimal) { append(".") }
                }
            }
            Column(modifier = Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(modifier = Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(6.dp)).background(ShadowSegmentBg).clickable { buffer = if (buffer.length > 1) buffer.dropLast(1) else "0" }.semantics { contentDescription = "Backspace" }.testTag("shadow_keypad_backspace"), contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Rounded.Backspace, contentDescription = null, tint = ShadowTextPrimary, modifier = Modifier.size(18.dp))
                }
                Box(modifier = Modifier.fillMaxWidth().weight(3f).clip(RoundedCornerShape(6.dp)).background(ShadowAccentOrange).clickable(onClick = ::confirm).semantics { contentDescription = "Confirm value" }.testTag("shadow_keypad_confirm"), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                }
            }
        }
    }
}

@Composable
private fun KeypadKey(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(modifier = modifier.fillMaxHeight().clip(RoundedCornerShape(6.dp)).background(if (enabled) Color(0xFF2B2F37) else Color(0xFF22252B)).clickable(enabled = enabled, onClick = onClick).testTag("shadow_key_$text"), contentAlignment = Alignment.Center) {
        Text(text, color = if (enabled) ShadowTextPrimary else ShadowTextMuted.copy(alpha = 0.35f), fontFamily = JetBrainsMonoFont, fontWeight = FontWeight.Medium, fontSize = 14.sp)
    }
}
