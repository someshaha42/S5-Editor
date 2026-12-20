package com.example.features.editor.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.model.formatShortTimeUs
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette

/**
 * Dedicated Play/Pause tool button with centered playhead time readout for the Control Bar.
 */
@Composable
fun PlayPauseToolButton(
    isPlaying: Boolean,
    currentTimeUs: Long,
    onTogglePlayPause: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(48.dp, 36.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onTogglePlayPause)
                .testTag("control_play_button"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = stringResource(R.string.cd_play_pause),
                tint = palette.textPrimary,
                modifier = Modifier.size(34.dp)
            )
        }
        Text(
            text = formatShortTimeUs(currentTimeUs),
            color = palette.textPrimary,
            fontFamily = JetBrainsMonoFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.5.sp,
            letterSpacing = 0.4.sp,
            modifier = Modifier
                .background(palette.barSurface, RoundedCornerShape(4.dp))
                .padding(horizontal = 4.dp)
                .testTag("control_time_readout")
        )
    }
}
