package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.AspectRatioPreset
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette

/**
 * Dynamic mini outline shape reflecting the exact [AspectRatioPreset] geometry
 * (phone frame for 9:16/5.8, square for 1:1, landscape box for 16:9/4:3, corner marks for Original).
 */
@Composable
fun AspectRatioShapeIcon(
    preset: AspectRatioPreset,
    tint: Color,
    boxSize: Dp = 18.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(boxSize)) {
        val strokePx = 1.6.dp.toPx()
        val pad = strokePx
        val maxW = size.width - pad * 2f
        val maxH = size.height - pad * 2f

        val rawRatio = when (preset) {
            AspectRatioPreset.ORIGINAL -> 1.38f
            else -> preset.ratio.coerceIn(0.4f, 2.2f)
        }
        val (w, h) = if (rawRatio >= 1f) {
            val drawW = maxW
            val drawH = (maxW / rawRatio).coerceAtMost(maxH)
            drawW to drawH
        } else {
            val drawH = maxH
            val drawW = (maxH * rawRatio).coerceAtMost(maxW)
            drawW to drawH
        }
        val left = (size.width - w) / 2f
        val top = (size.height - h) / 2f
        val radius = CornerRadius(2.2.dp.toPx(), 2.2.dp.toPx())

        drawRoundRect(
            color = tint,
            topLeft = Offset(left, top),
            size = Size(w, h),
            cornerRadius = radius,
            style = Stroke(width = strokePx)
        )

        if (preset == AspectRatioPreset.ORIGINAL) {
            // Subtle inner corner crop brackets matching reference icon
            val inset = 2.6.dp.toPx()
            val arm = 3.2.dp.toPx()
            drawLine(tint, Offset(left + inset, top + inset), Offset(left + inset + arm, top + inset), strokePx * 0.85f, cap = StrokeCap.Round)
            drawLine(tint, Offset(left + inset, top + inset), Offset(left + inset, top + inset + arm), strokePx * 0.85f, cap = StrokeCap.Round)
            drawLine(tint, Offset(left + w - inset, top + h - inset), Offset(left + w - inset - arm, top + h - inset), strokePx * 0.85f, cap = StrokeCap.Round)
            drawLine(tint, Offset(left + w - inset, top + h - inset), Offset(left + w - inset, top + h - inset - arm), strokePx * 0.85f, cap = StrokeCap.Round)
        } else if (preset == AspectRatioPreset.RATIO_9_16) {
            // Tiny bottom home dot like reference phone outline
            drawCircle(
                color = tint,
                radius = 1.dp.toPx(),
                center = Offset(left + w / 2f, top + h - 2.4.dp.toPx())
            )
        } else if (preset == AspectRatioPreset.RATIO_5_8) {
            // Tiny top notch line
            drawLine(
                color = tint,
                start = Offset(left + w * 0.3f, top + 2.2.dp.toPx()),
                end = Offset(left + w * 0.7f, top + 2.2.dp.toPx()),
                strokeWidth = 1.2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * Centered Top Bar pill showing the active Canvas aspect ratio shape, label, and dropdown arrow.
 * Tapping opens a dark rounded menu matching the reference screenshot.
 */
@Composable
fun AspectRatioSelectorButton(
    currentPreset: AspectRatioPreset,
    onSelectPreset: (AspectRatioPreset) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(10.dp))
                .clickable { expanded = true }
                .testTag("editor_aspect_ratio_selector"),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.cardSurface)
                    .border(
                        width = 1.dp,
                        color = if (expanded) palette.selectionBorder else palette.borderSubtle,
                        shape = RoundedCornerShape(10.dp)
                    )
                    .padding(start = 7.dp, end = 2.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AspectRatioShapeIcon(
                    preset = currentPreset,
                    tint = palette.textPrimary,
                    boxSize = 15.dp
                )
                Text(
                    text = if (currentPreset == AspectRatioPreset.ORIGINAL) "Orig" else currentPreset.label,
                    color = palette.textPrimary,
                    fontFamily = JetBrainsMonoFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    maxLines = 1
                )
                Icon(
                    imageVector = Icons.Rounded.ArrowDropDown,
                    contentDescription = "Change canvas aspect ratio",
                    tint = palette.textPrimary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = RoundedCornerShape(16.dp),
            containerColor = palette.cardElevated,
            modifier = Modifier
                .width(156.dp)
                .border(1.dp, palette.borderSubtle.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AspectRatioPreset.entries
                    .filter { it != AspectRatioPreset.ORIGINAL }
                    .forEach { preset ->
                    val isSelected = preset == currentPreset
                    val bgColor = if (isSelected) palette.textPrimary else palette.cardSurface
                    val fgColor = if (isSelected) palette.onPrimaryAction else palette.textPrimary
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(bgColor)
                            .clickable {
                                expanded = false
                                onSelectPreset(preset)
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp)
                            .testTag("aspect_ratio_option_${preset.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AspectRatioShapeIcon(
                            preset = preset,
                            tint = fgColor,
                            boxSize = 20.dp
                        )
                        Text(
                            text = preset.label,
                            color = fgColor,
                            fontFamily = InterFont,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 14.sp,
                            maxLines = 1,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}
