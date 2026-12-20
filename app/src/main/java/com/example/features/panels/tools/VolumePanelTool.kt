package com.example.features.panels.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.ui.components.TickRulerSlider
import com.example.ui.theme.S5Green
import kotlin.math.roundToInt

/**
 * Dedicated Volume Option Panel tool.
 */
@Composable
fun VolumePanelBody(
    volume: Float,
    fadeIn: Float,
    fadeOut: Float,
    onVolumeChange: (Float) -> Unit,
    onFadeChange: (Float, Float) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        TickRulerSlider(
            value = volume * 100f,
            minValue = 0f,
            maxValue = 200f,
            labelFormatter = { "${it.roundToInt()}%" },
            onValueChange = { onVolumeChange(it / 100f) },
            tickLabels = listOf(0, 50, 100, 150, 200),
            accentColor = S5Green
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CompactLabeledSlider("Fade In", fadeIn, 0f..5f, "${"%.1f".format(fadeIn)}s", Modifier.weight(1f)) {
                onFadeChange(it, fadeOut)
            }
            CompactLabeledSlider("Fade Out", fadeOut, 0f..5f, "${"%.1f".format(fadeOut)}s", Modifier.weight(1f)) {
                onFadeChange(fadeIn, it)
            }
        }
    }
}
