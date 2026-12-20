package com.example.features.panels.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.FormatAlignLeft
import androidx.compose.material.icons.rounded.FormatAlignRight
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatItalic
import androidx.compose.material.icons.rounded.FormatUnderlined
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.TextAlignMode
import com.example.core.model.TextAnimationType
import com.example.core.model.TextCaseMode
import com.example.core.model.TextStyleSettings
import com.example.ui.theme.BebasNeueFont
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette
import com.example.ui.theme.PermanentMarkerFont
import com.example.ui.theme.S5Red
import kotlin.math.roundToInt

/**
 * Dedicated Text Editor Option Panel tool.
 */
@Composable
fun TextPanelBody(
    style: TextStyleSettings,
    focusTrigger: Int,
    onUpdate: (TextStyleSettings) -> Unit
) {
    val palette = LocalS5Palette.current
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val fonts = listOf("Bebas Neue", "Permanent Marker", "Inter", "JetBrains Mono")
    val colors = listOf(0xFFFFFFFF, 0xFF000000, 0xFFE51E2A, 0xFFFFD54F, 0xFF22C55E, 0xFF38BDF8, 0xFFE879F9)

    LaunchedEffect(focusTrigger) {
        if (focusTrigger > 0) {
            runCatching {
                focusRequester.requestFocus()
                keyboardController?.show()
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedTextField(
            value = style.text,
            onValueChange = { onUpdate(style.copy(text = it)) },
            maxLines = 2,
            placeholder = { Text("Type text...", color = palette.textMuted) },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .testTag("text_editor_input")
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row {
                    IconButton(onClick = { onUpdate(style.copy(isBold = !style.isBold)) }) {
                        Icon(Icons.Rounded.FormatBold, "Bold", tint = if (style.isBold) S5Red else palette.textPrimary)
                    }
                    IconButton(onClick = { onUpdate(style.copy(isItalic = !style.isItalic)) }) {
                        Icon(Icons.Rounded.FormatItalic, "Italic", tint = if (style.isItalic) S5Red else palette.textPrimary)
                    }
                    IconButton(onClick = { onUpdate(style.copy(isUnderline = !style.isUnderline)) }) {
                        Icon(Icons.Rounded.FormatUnderlined, "Underline", tint = if (style.isUnderline) S5Red else palette.textPrimary)
                    }
                }
                Row {
                    IconButton(onClick = { onUpdate(style.copy(alignMode = TextAlignMode.START)) }) {
                        Icon(Icons.Rounded.FormatAlignLeft, "Align Left", tint = if (style.alignMode == TextAlignMode.START) S5Red else palette.textMuted)
                    }
                    IconButton(onClick = { onUpdate(style.copy(alignMode = TextAlignMode.CENTER)) }) {
                        Icon(Icons.Rounded.FormatAlignCenter, "Align Center", tint = if (style.alignMode == TextAlignMode.CENTER) S5Red else palette.textMuted)
                    }
                    IconButton(onClick = { onUpdate(style.copy(alignMode = TextAlignMode.END)) }) {
                        Icon(Icons.Rounded.FormatAlignRight, "Align Right", tint = if (style.alignMode == TextAlignMode.END) S5Red else palette.textMuted)
                    }
                }
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                fonts.forEach { fontName ->
                    val selected = style.fontName == fontName
                    val ff = when (fontName) {
                        "Bebas Neue" -> BebasNeueFont
                        "Permanent Marker" -> PermanentMarkerFont
                        "JetBrains Mono" -> JetBrainsMonoFont
                        else -> InterFont
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) palette.textPrimary else palette.cardSurface)
                            .border(1.dp, if (selected) palette.textPrimary else palette.borderSubtle, RoundedCornerShape(10.dp))
                            .clickable { onUpdate(style.copy(fontName = fontName)) }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(fontName, color = if (selected) palette.onPrimaryAction else palette.textPrimary, fontFamily = ff, fontSize = 14.sp)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                colors.forEach { c ->
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(c))
                            .border(
                                width = if (style.colorArgb == c) 2.5.dp else 1.dp,
                                color = if (style.colorArgb == c) S5Red else Color.Gray,
                                shape = CircleShape
                            )
                            .clickable { onUpdate(style.copy(colorArgb = c)) }
                    )
                }
            }
            CompactLabeledSlider("Size", style.fontSizeSp, 14f..96f, "${style.fontSizeSp.roundToInt()}", Modifier.fillMaxWidth()) {
                onUpdate(style.copy(fontSizeSp = it))
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextAnimationType.entries.forEach { anim ->
                    FilterChip(
                        selected = style.animation == anim,
                        onClick = { onUpdate(style.copy(animation = anim)) },
                        label = { Text(anim.label) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = palette.textPrimary, selectedLabelColor = palette.onPrimaryAction)
                    )
                }
                TextCaseMode.entries.forEach { cm ->
                    FilterChip(
                        selected = style.caseMode == cm,
                        onClick = { onUpdate(style.copy(caseMode = cm)) },
                        label = { Text(when (cm) { TextCaseMode.UPPER -> "AA"; TextCaseMode.TITLE -> "Aa"; TextCaseMode.LOWER -> "aa" }) }
                    )
                }
            }
        }
    }
}
