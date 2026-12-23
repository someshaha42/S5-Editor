package com.example.core.emboss

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette

/**
 * The ONLY user-adjustable controller for the Emboss & Deboss Engine.
 * Range: 0..100, Default: 50.
 * Strictly no extra sliders or controls for light angle, blur, bevel size, highlight, shadow, etc.
 */
@Composable
fun EmbossDepthController(
    depth: Float,
    onDepthChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
    val clamped = depth.coerceIn(EmbossEffectData.MIN_DEPTH, EmbossEffectData.MAX_DEPTH)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Depth",
                color = palette.textPrimary,
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp
            )
            Text(
                text = "${clamped.toInt()}",
                color = palette.textPrimary,
                fontFamily = JetBrainsMonoFont,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                modifier = Modifier.testTag("emboss_depth_value")
            )
        }

        Slider(
            value = clamped,
            onValueChange = onDepthChange,
            valueRange = EmbossEffectData.MIN_DEPTH..EmbossEffectData.MAX_DEPTH,
            colors = SliderDefaults.colors(
                thumbColor = palette.textPrimary,
                activeTrackColor = palette.textPrimary,
                inactiveTrackColor = palette.borderSubtle
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("emboss_depth_slider")
        )
    }
}
