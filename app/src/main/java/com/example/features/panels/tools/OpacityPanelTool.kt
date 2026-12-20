package com.example.features.panels.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.ui.components.TickRulerSlider
import kotlin.math.roundToInt

/**
 * Dedicated Opacity Option Panel tool.
 */
@Composable
fun OpacityPanelBody(
    opacity: Float,
    fadeIn: Float,
    fadeOut: Float,
    onOpacityChange: (Float) -> Unit,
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
            value = opacity * 100f,
            minValue = 0f,
            maxValue = 100f,
            labelFormatter = { "${it.roundToInt()}%" },
            onValueChange = { onOpacityChange(it / 100f) },
            tickLabels = listOf(0, 20, 40, 60, 80, 100)
        )
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CompactLabeledSlider("Fade In", fadeIn, 0f..3f, "${"%.1f".format(fadeIn)}s", Modifier.weight(1f)) {
                onFadeChange(it, fadeOut)
            }
            CompactLabeledSlider("Fade Out", fadeOut, 0f..3f, "${"%.1f".format(fadeOut)}s", Modifier.weight(1f)) {
                onFadeChange(fadeIn, it)
            }
        }
    }
}
