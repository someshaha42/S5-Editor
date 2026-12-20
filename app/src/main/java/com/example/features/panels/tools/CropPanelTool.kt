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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Rotate90DegreesCw
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.model.CropSettings
import com.example.ui.theme.LocalS5Palette
import com.example.ui.theme.S5Red
import kotlin.math.roundToInt

/**
 * Dedicated Crop Option Panel tool.
 */
@Composable
fun CropPanelBody(
    crop: CropSettings,
    onUpdate: (CropSettings) -> Unit,
    onFlip: () -> Unit
) {
    val palette = LocalS5Palette.current
    val presets = listOf("Free", "9:16", "16:9", "1:1", "4:5", "2:3")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            IconButton(onClick = onFlip) {
                Icon(Icons.Rounded.SwapHoriz, "Flip Horizontal", tint = palette.textPrimary)
            }
            IconButton(onClick = { onUpdate(crop.copy(quarterTurns = (crop.quarterTurns + 1) % 4)) }) {
                Icon(Icons.Rounded.Rotate90DegreesCw, "Rotate 90", tint = palette.textPrimary)
            }
            IconButton(onClick = { onUpdate(crop.copy(hideOuterMask = !crop.hideOuterMask)) }) {
                Icon(Icons.Rounded.SwapVert, "Toggle Outer Mask", tint = if (crop.hideOuterMask) S5Red else palette.textPrimary)
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            presets.forEach { preset ->
                val selected = crop.preset == preset
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) palette.textPrimary else palette.cardSurface)
                        .border(1.dp, if (selected) palette.textPrimary else palette.borderSubtle, RoundedCornerShape(12.dp))
                        .clickable { onUpdate(crop.copy(preset = preset)) }
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = preset,
                        color = if (selected) palette.onPrimaryAction else palette.textPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        CompactLabeledSlider("Feather", crop.feather, -20f..20f, "${crop.feather.roundToInt()}", Modifier.fillMaxWidth()) {
            onUpdate(crop.copy(feather = it))
        }
    }
}
