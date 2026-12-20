package com.example.features.panels.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.model.FilterSettings
import com.example.ui.theme.LocalS5Palette
import kotlin.math.roundToInt

/**
 * Dedicated Filter Option Panel tool.
 */
@Composable
fun FilterPanelBody(
    filter: FilterSettings,
    onUpdate: (FilterSettings) -> Unit
) {
    val palette = LocalS5Palette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CompactLabeledSlider("Brightness", filter.brightness, -1f..1f, "${(filter.brightness * 100).roundToInt()}", Modifier.fillMaxWidth()) {
            onUpdate(filter.copy(brightness = it))
        }
        CompactLabeledSlider("Contrast", filter.contrast, 0.5f..2f, "${(filter.contrast * 100).roundToInt()}%", Modifier.fillMaxWidth()) {
            onUpdate(filter.copy(contrast = it))
        }
        CompactLabeledSlider("Saturation", filter.saturation, 0f..2f, "${(filter.saturation * 100).roundToInt()}%", Modifier.fillMaxWidth()) {
            onUpdate(filter.copy(saturation = it))
        }
        CompactLabeledSlider("Warm", filter.warmth, 0f..1f, "${(filter.warmth * 100).roundToInt()}", Modifier.fillMaxWidth()) {
            onUpdate(filter.copy(warmth = it))
        }
        CompactLabeledSlider("Cool", filter.coolness, 0f..1f, "${(filter.coolness * 100).roundToInt()}", Modifier.fillMaxWidth()) {
            onUpdate(filter.copy(coolness = it))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Black & White", color = palette.textPrimary, fontWeight = FontWeight.Medium)
            Switch(
                checked = filter.blackAndWhite,
                onCheckedChange = { onUpdate(filter.copy(blackAndWhite = it)) },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = palette.onPrimaryAction,
                    checkedTrackColor = palette.textPrimary,
                    uncheckedThumbColor = palette.textSecondary,
                    uncheckedTrackColor = palette.cardElevated,
                    uncheckedBorderColor = palette.borderSubtle
                )
            )
        }
    }
}
