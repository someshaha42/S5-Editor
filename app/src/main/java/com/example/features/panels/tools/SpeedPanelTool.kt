package com.example.features.panels.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalS5Palette
import kotlin.math.roundToInt

/**
 * Dedicated Speed & Pitch Option Panel tool.
 */
@Composable
fun SpeedPanelBody(
    speed: Float,
    keepPitch: Boolean,
    pitch: Float,
    onUpdate: (Float, Boolean, Float) -> Unit,
    onOpenSpeedGraph: () -> Unit,
    onOpenCurveGraph: () -> Unit
) {
    val palette = LocalS5Palette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("KeepPitch", color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Switch(
                checked = keepPitch,
                onCheckedChange = { onUpdate(speed, it, pitch) },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = palette.onPrimaryAction,
                    checkedTrackColor = palette.textPrimary,
                    uncheckedThumbColor = palette.textSecondary,
                    uncheckedTrackColor = palette.cardElevated,
                    uncheckedBorderColor = palette.borderSubtle
                )
            )
        }
        if (!keepPitch) {
            CompactLabeledSlider("Pitch", pitch, -12f..12f, "${pitch.roundToInt()} st", Modifier.fillMaxWidth()) {
                onUpdate(speed, keepPitch, it)
            }
        }
        CompactLabeledSlider("Speed", speed, 0.5f..5f, "${"%.2f".format(speed)}x", Modifier.fillMaxWidth()) {
            onUpdate(it, keepPitch, pitch)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onOpenSpeedGraph,
                modifier = Modifier.weight(1f).testTag("open_speed_graph_button")
            ) {
                Icon(Icons.Rounded.Speed, null, tint = palette.textPrimary)
                Spacer(Modifier.width(6.dp))
                Text("Speed Graph", color = palette.textPrimary)
            }
            OutlinedButton(
                onClick = onOpenCurveGraph,
                modifier = Modifier.weight(1f).testTag("open_curve_graph_button")
            ) {
                Text("Curve Graph", color = palette.textPrimary)
            }
        }
    }
}
