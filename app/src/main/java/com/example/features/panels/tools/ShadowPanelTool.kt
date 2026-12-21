package com.example.features.panels.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.BorderEffectData
import com.example.core.model.LayerShadowBundle
import com.example.core.model.ShadowEffectData
import com.example.core.model.ShadowToolTab
import com.example.core.model.StrokeEffectData
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalS5Palette
import kotlin.math.roundToInt

internal val ShadowPanelBackdrop = Color(0xFF474C57)
internal val ShadowRailBg = Color(0xFF2B2F37)
internal val ShadowActiveTabBg = Color(0xFF191C22)
internal val ShadowControlBg = Color(0xFF23272E)
internal val ShadowSegmentBg = Color(0xFF3A3F49)
internal val ShadowAccentOrange = Color(0xFFEF6C44)
internal val ShadowInactiveIcon = Color(0xFFDDE1E8)
internal val ShadowTextPrimary = Color(0xFFF3F5F8)
internal val ShadowTextMuted = Color(0xFFB4BCC8)

private enum class ShadowKeypadField(
    val label: String,
    val min: Float,
    val max: Float,
    val allowDecimal: Boolean,
    val allowNegative: Boolean,
    val suffix: String = ""
) {
    STROKE_SIZE("Stroke Size", 0f, 150f, true, false),
    BORDER_SIZE("Border Size", 0f, 150f, true, false),
    SHADOW_SIZE("Shadow Size", 0f, 350f, false, false),
    SHADOW_ALPHA("Shadow Alpha", 0f, 100f, false, false, "%"),
    SHADOW_POS_X("Position X", -800f, 800f, false, true),
    SHADOW_POS_Y("Position Y", -800f, 800f, false, true)
}

@Composable
fun ShadowPanelBody(
    effects: LayerShadowBundle,
    activeTab: ShadowToolTab,
    onSelectTab: (ShadowToolTab) -> Unit,
    onUpdateEffects: (LayerShadowBundle) -> Unit,
    onResetActiveEffect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
    var activeKeypad by remember(activeTab) { mutableStateOf<ShadowKeypadField?>(null) }
    var showColorPicker by remember(activeTab) { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.bgTop)
            .padding(start = 34.dp, end = 28.dp, top = 12.dp, bottom = 18.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .heightIn(max = 264.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(18.dp))
                .border(1.dp, palette.borderSubtle.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
                .background(ShadowPanelBackdrop)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .systemGestureExclusion()
            ) {
                val keypadField = activeKeypad
                if (keypadField != null) {
                    val currentValue = when (keypadField) {
                        ShadowKeypadField.STROKE_SIZE -> effects.stroke.size
                        ShadowKeypadField.BORDER_SIZE -> effects.border.size
                        ShadowKeypadField.SHADOW_SIZE -> effects.shadow.size
                        ShadowKeypadField.SHADOW_ALPHA -> effects.shadow.alpha * 100f
                        ShadowKeypadField.SHADOW_POS_X -> effects.shadow.offsetX
                        ShadowKeypadField.SHADOW_POS_Y -> effects.shadow.offsetY
                    }
                    ShadowInlineNumericKeypad(
                        label = keypadField.label,
                        initialValue = currentValue,
                        min = keypadField.min,
                        max = keypadField.max,
                        allowDecimal = keypadField.allowDecimal,
                        allowNegative = keypadField.allowNegative,
                        suffix = keypadField.suffix,
                        onCancel = { activeKeypad = null },
                        onConfirm = { newVal ->
                            val clamped = newVal.coerceIn(keypadField.min, keypadField.max)
                            val updated = when (keypadField) {
                                ShadowKeypadField.STROKE_SIZE -> effects.copy(
                                    stroke = effects.stroke.copy(size = clamped, enabled = true)
                                )
                                ShadowKeypadField.BORDER_SIZE -> effects.copy(
                                    border = effects.border.copy(size = clamped, enabled = true)
                                )
                                ShadowKeypadField.SHADOW_SIZE -> effects.copy(
                                    shadow = effects.shadow.copy(size = clamped, enabled = true)
                                )
                                ShadowKeypadField.SHADOW_ALPHA -> effects.copy(
                                    shadow = effects.shadow.copy(alpha = (clamped / 100f).coerceIn(0f, 1f), enabled = true)
                                )
                                ShadowKeypadField.SHADOW_POS_X -> effects.copy(
                                    shadow = effects.shadow.copy(offsetX = clamped, enabled = true)
                                )
                                ShadowKeypadField.SHADOW_POS_Y -> effects.copy(
                                    shadow = effects.shadow.copy(offsetY = clamped, enabled = true)
                                )
                            }
                            onUpdateEffects(updated)
                            activeKeypad = null
                        }
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        when (activeTab) {
                            ShadowToolTab.STROKE -> StrokeTabContent(
                                stroke = effects.stroke,
                                showColorPicker = showColorPicker,
                                onToggleColorPicker = { showColorPicker = !showColorPicker },
                                onReset = onResetActiveEffect,
                                onUpdate = { onUpdateEffects(effects.copy(stroke = it)) },
                                onOpenKeypad = { activeKeypad = it }
                            )
                            ShadowToolTab.BORDER -> BorderTabContent(
                                border = effects.border,
                                showColorPicker = showColorPicker,
                                onToggleColorPicker = { showColorPicker = !showColorPicker },
                                onReset = onResetActiveEffect,
                                onUpdate = { onUpdateEffects(effects.copy(border = it)) },
                                onOpenKeypad = { activeKeypad = it }
                            )
                            ShadowToolTab.SHADOW -> ShadowTabContent(
                                shadow = effects.shadow,
                                showColorPicker = showColorPicker,
                                onToggleColorPicker = { showColorPicker = !showColorPicker },
                                onReset = onResetActiveEffect,
                                onUpdate = { onUpdateEffects(effects.copy(shadow = it)) },
                                onOpenKeypad = { activeKeypad = it }
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                }
            }

            Column(
                modifier = Modifier
                    .width(62.dp)
                    .fillMaxHeight()
                    .background(ShadowRailBg)
                    .padding(vertical = 8.dp, horizontal = 5.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                ShadowRailTabButton(ShadowToolTab.STROKE, activeTab == ShadowToolTab.STROKE, { onSelectTab(ShadowToolTab.STROKE) }, Modifier.weight(1f))
                ShadowRailTabButton(ShadowToolTab.BORDER, activeTab == ShadowToolTab.BORDER, { onSelectTab(ShadowToolTab.BORDER) }, Modifier.weight(1f))
                ShadowRailTabButton(ShadowToolTab.SHADOW, activeTab == ShadowToolTab.SHADOW, { onSelectTab(ShadowToolTab.SHADOW) }, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun StrokeTabContent(
    stroke: StrokeEffectData,
    showColorPicker: Boolean,
    onToggleColorPicker: () -> Unit,
    onReset: () -> Unit,
    onUpdate: (StrokeEffectData) -> Unit,
    onOpenKeypad: (ShadowKeypadField) -> Unit
) {
    EffectHeaderRow("Stroke", stroke.enabled, { onUpdate(stroke.copy(enabled = it)) }, onReset)
    PlacementSegmentedBar(stroke.placement) { onUpdate(stroke.copy(placement = it, enabled = true)) }
    EffectColorRow(stroke.colorArgb, showColorPicker, onToggleColorPicker) { onUpdate(stroke.copy(colorArgb = it, enabled = true)) }
    RulerScrubberRow("Size", stroke.size, 0f, 150f, "%.1f".format(stroke.size), 0.45f, { onUpdate(stroke.copy(size = it, enabled = true)) }, { onOpenKeypad(ShadowKeypadField.STROKE_SIZE) }, "shadow_stroke_size")
    StrokeCornerStyleRow(stroke.cornerStyle) { onUpdate(stroke.copy(cornerStyle = it, enabled = true)) }
}

@Composable
private fun BorderTabContent(
    border: BorderEffectData,
    showColorPicker: Boolean,
    onToggleColorPicker: () -> Unit,
    onReset: () -> Unit,
    onUpdate: (BorderEffectData) -> Unit,
    onOpenKeypad: (ShadowKeypadField) -> Unit
) {
    EffectHeaderRow("Border", border.enabled, { onUpdate(border.copy(enabled = it)) }, onReset)
    PlacementSegmentedBar(border.placement) { onUpdate(border.copy(placement = it, enabled = true)) }
    EffectColorRow(border.colorArgb, showColorPicker, onToggleColorPicker) { onUpdate(border.copy(colorArgb = it, enabled = true)) }
    RulerScrubberRow("Size", border.size, 0f, 150f, border.size.roundToInt().toString(), 0.45f, { onUpdate(border.copy(size = it, enabled = true)) }, { onOpenKeypad(ShadowKeypadField.BORDER_SIZE) }, "shadow_border_size")
}

@Composable
private fun ShadowTabContent(
    shadow: ShadowEffectData,
    showColorPicker: Boolean,
    onToggleColorPicker: () -> Unit,
    onReset: () -> Unit,
    onUpdate: (ShadowEffectData) -> Unit,
    onOpenKeypad: (ShadowKeypadField) -> Unit
) {
    EffectHeaderRow("Shadow", shadow.enabled, { onUpdate(shadow.copy(enabled = it)) }, onReset)
    PlacementSegmentedBar(shadow.placement) { onUpdate(shadow.copy(placement = it, enabled = true)) }
    EffectColorRow(shadow.colorArgb, showColorPicker, onToggleColorPicker) { onUpdate(shadow.copy(colorArgb = it, enabled = true)) }
    RulerScrubberRow("Size", shadow.size, 0f, 350f, shadow.size.roundToInt().toString(), 0.8f, { onUpdate(shadow.copy(size = it, enabled = true)) }, { onOpenKeypad(ShadowKeypadField.SHADOW_SIZE) }, "shadow_blur_size")
    RulerScrubberRow("Alpha", shadow.alpha * 100f, 0f, 100f, "${(shadow.alpha * 100f).roundToInt()}%", 0.45f, { onUpdate(shadow.copy(alpha = (it / 100f).coerceIn(0f, 1f), enabled = true)) }, { onOpenKeypad(ShadowKeypadField.SHADOW_ALPHA) }, "shadow_alpha")
    RulerScrubberRow("Pos X", shadow.offsetX, -800f, 800f, shadow.offsetX.roundToInt().toString(), 1.6f, { onUpdate(shadow.copy(offsetX = it, enabled = true)) }, { onOpenKeypad(ShadowKeypadField.SHADOW_POS_X) }, "shadow_pos_x")
    RulerScrubberRow("Pos Y", shadow.offsetY, -800f, 800f, shadow.offsetY.roundToInt().toString(), 1.6f, { onUpdate(shadow.copy(offsetY = it, enabled = true)) }, { onOpenKeypad(ShadowKeypadField.SHADOW_POS_Y) }, "shadow_pos_y")
}

@Composable
private fun EffectHeaderRow(
    title: String,
    enabled: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onReset: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(ShadowSegmentBg)
            .padding(start = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = ShadowTextPrimary, fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
        IconButton(onClick = onReset, modifier = Modifier.testTag("shadow_reset_effect")) {
            Icon(Icons.Rounded.RestartAlt, contentDescription = "Reset $title", tint = ShadowInactiveIcon, modifier = Modifier.size(20.dp))
        }
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(14.dp))
                .clickable(role = Role.Switch) { onToggleEnabled(!enabled) }
                .semantics { contentDescription = if (enabled) "Disable $title" else "Enable $title" }
                .padding(horizontal = 4.dp, vertical = 6.dp)
                .testTag("shadow_enable_toggle"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .width(38.dp)
                    .height(20.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (enabled) ShadowAccentOrange.copy(alpha = 0.45f) else ShadowActiveTabBg)
                    .border(1.dp, if (enabled) ShadowAccentOrange else ShadowTextMuted.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
            ) {
                Box(
                    modifier = Modifier
                        .align(if (enabled) Alignment.CenterEnd else Alignment.CenterStart)
                        .padding(horizontal = 2.dp)
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(if (enabled) ShadowAccentOrange else ShadowInactiveIcon)
                )
            }
        }
    }
}

@Composable
private fun ShadowRailTabButton(
    tab: ShadowToolTab,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val iconColor = if (isSelected) ShadowAccentOrange else ShadowInactiveIcon
    Box(
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isSelected) ShadowActiveTabBg else Color.Transparent)
            .then(if (isSelected) Modifier.border(1.dp, ShadowAccentOrange.copy(alpha = 0.65f), RoundedCornerShape(12.dp)) else Modifier)
            .clickable(onClick = onClick)
            .semantics {
                selected = isSelected
                contentDescription = "${tab.label} tab"
            }
            .testTag("shadow_tab_${tab.name.lowercase()}"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(26.dp)) {
            val w = size.width
            val h = size.height
            val sw = 2.dp.toPx()
            when (tab) {
                ShadowToolTab.STROKE -> {
                    val path = Path().apply {
                        moveTo(w * 0.25f, h * 0.22f)
                        lineTo(w * 0.68f, h * 0.22f)
                        cubicTo(w * 0.90f, h * 0.22f, w * 0.90f, h * 0.50f, w * 0.68f, h * 0.50f)
                        lineTo(w * 0.32f, h * 0.50f)
                        cubicTo(w * 0.10f, h * 0.50f, w * 0.10f, h * 0.78f, w * 0.32f, h * 0.78f)
                        lineTo(w * 0.75f, h * 0.78f)
                    }
                    drawPath(path, iconColor, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawCircle(ShadowRailBg, radius = 3.2.dp.toPx(), center = Offset(w * 0.22f, h * 0.22f))
                    drawCircle(iconColor, radius = 3.2.dp.toPx(), center = Offset(w * 0.22f, h * 0.22f), style = Stroke(sw))
                    drawCircle(ShadowRailBg, radius = 3.2.dp.toPx(), center = Offset(w * 0.78f, h * 0.78f))
                    drawCircle(iconColor, radius = 3.2.dp.toPx(), center = Offset(w * 0.78f, h * 0.78f), style = Stroke(sw))
                }
                ShadowToolTab.BORDER -> {
                    drawRoundRect(
                        color = iconColor,
                        topLeft = Offset(w * 0.16f, h * 0.16f),
                        size = Size(w * 0.68f, h * 0.68f),
                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                        style = Stroke(width = sw)
                    )
                }
                ShadowToolTab.SHADOW -> {
                    val backPath = Path().apply {
                        moveTo(w * 0.36f, h * 0.28f)
                        lineTo(w * 0.74f, h * 0.28f)
                        quadraticTo(w * 0.84f, h * 0.28f, w * 0.84f, h * 0.38f)
                        lineTo(w * 0.84f, h * 0.74f)
                        quadraticTo(w * 0.84f, h * 0.84f, w * 0.74f, h * 0.84f)
                        lineTo(w * 0.38f, h * 0.84f)
                        quadraticTo(w * 0.28f, h * 0.84f, w * 0.28f, h * 0.74f)
                        lineTo(w * 0.28f, h * 0.62f)
                    }
                    drawPath(backPath, iconColor.copy(alpha = 0.75f), style = Stroke(sw, cap = StrokeCap.Round))
                    drawRoundRect(
                        color = iconColor,
                        topLeft = Offset(w * 0.14f, h * 0.14f),
                        size = Size(w * 0.52f, h * 0.52f),
                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                        style = Stroke(width = sw)
                    )
                }
            }
        }
    }
}
