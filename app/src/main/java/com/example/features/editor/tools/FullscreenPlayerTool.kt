package com.example.features.editor.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.core.model.EditorProject
import com.example.core.model.LayerType
import com.example.core.model.formatShortTimeUs
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette

/**
 * Dedicated Fullscreen Video Player overlay tool.
 */
@Composable
fun FullscreenPlayerOverlay(
    project: EditorProject,
    currentTimeUs: Long,
    isPlaying: Boolean,
    onBack: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPause: () -> Unit,
    onScrubTo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
    val context = LocalContext.current
    val endingUs = project.endingPointUs.coerceAtLeast(1_000_000L)
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    val activeFraction = if (isScrubbing) {
        scrubFraction
    } else {
        (currentTimeUs.toFloat() / endingUs.toFloat()).coerceIn(0f, 1f)
    }
    val displayTimeUs = if (isScrubbing) {
        (scrubFraction * endingUs).toLong().coerceIn(0L, endingUs)
    } else {
        currentTimeUs.coerceIn(0L, endingUs)
    }
    val previewLayer = remember(project.layers, displayTimeUs) {
        project.layers
            .filter {
                !it.isHidden &&
                    displayTimeUs in it.startTimeUs..it.endTimeUs &&
                    (it.type == LayerType.VIDEO || it.type == LayerType.PHOTO || it.type == LayerType.PNG || it.type == LayerType.TEXT)
            }
            .maxByOrNull { it.trackIndex }
    }

    Box(modifier = modifier) {
        // Top-left Exit / Back arrow
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(palette.barSurface.copy(alpha = 0.82f))
                    .border(1.dp, palette.borderSubtle, CircleShape)
                    .testTag("fullscreen_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_close),
                    tint = palette.textPrimary
                )
            }
        }

        // Bottom flat charcoal playback & seek bar
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(palette.barSurface.copy(alpha = 0.90f))
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Live scrub preview thumbnail + timestamp card while dragging scrubber
            if (isScrubbing) {
                Column(
                    modifier = Modifier
                        .padding(bottom = 10.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.cardSurface)
                        .border(1.dp, palette.borderSubtle, RoundedCornerShape(10.dp))
                        .padding(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 112.dp, height = 64.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(palette.canvasBackdrop),
                        contentAlignment = Alignment.Center
                    ) {
                        val uriStr = previewLayer?.mediaUri
                        if (!uriStr.isNullOrBlank()) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(uriStr)
                                    .crossfade(false)
                                    .build(),
                                contentDescription = "Scrub frame preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else if (previewLayer?.type == LayerType.TEXT) {
                            Text(
                                text = previewLayer.textStyle?.text.orEmpty().ifBlank { previewLayer.name },
                                color = palette.textPrimary,
                                fontSize = 11.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(6.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Videocam,
                                contentDescription = null,
                                tint = palette.textSecondary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = formatShortTimeUs(displayTimeUs),
                        color = palette.textPrimary,
                        fontFamily = JetBrainsMonoFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    )
                }
            }

            Slider(
                value = activeFraction,
                onValueChange = { frac ->
                    if (!isScrubbing) {
                        isScrubbing = true
                        onPause()
                    }
                    scrubFraction = frac.coerceIn(0f, 1f)
                    onScrubTo((scrubFraction * endingUs).toLong().coerceIn(0L, endingUs))
                },
                onValueChangeFinished = {
                    isScrubbing = false
                },
                colors = SliderDefaults.colors(
                    thumbColor = palette.textPrimary,
                    activeTrackColor = palette.textPrimary,
                    inactiveTrackColor = palette.borderSubtle
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("fullscreen_seek_slider")
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = formatShortTimeUs(displayTimeUs),
                    color = palette.textPrimary,
                    fontFamily = JetBrainsMonoFont,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = formatShortTimeUs(endingUs),
                    color = palette.textSecondary,
                    fontFamily = JetBrainsMonoFont,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(Modifier.height(10.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        onScrubTo((currentTimeUs - 10_000_000L).coerceAtLeast(0L))
                    },
                    modifier = Modifier.testTag("fullscreen_replay_10s")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Replay10,
                        contentDescription = "Back 10 seconds",
                        tint = palette.textPrimary,
                        modifier = Modifier.size(32.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clip(CircleShape)
                        .background(palette.textPrimary)
                        .clickable { onTogglePlayPause() }
                        .testTag("fullscreen_play_pause"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(R.string.cd_play_pause),
                        tint = palette.onPrimaryAction,
                        modifier = Modifier.size(36.dp)
                    )
                }

                IconButton(
                    onClick = {
                        onScrubTo((currentTimeUs + 10_000_000L).coerceAtMost(endingUs))
                    },
                    modifier = Modifier.testTag("fullscreen_forward_10s")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Forward10,
                        contentDescription = "Forward 10 seconds",
                        tint = palette.textPrimary,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }
        }
    }
}
