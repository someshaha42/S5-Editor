package com.example.core.export.intelligence

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette
import com.example.ui.theme.S5Red
import kotlin.math.roundToInt

/**
 * Compact one-time initialization dialog shown only on first launch or when the saved
 * device hardware profile is invalidated by an OS/hardware/driver change.
 * Never blocks the user from entering the Home Screen.
 */
@Composable
fun EngineInitializationDialog(
    isRefreshNeeded: Boolean,
    onStartEngineTest: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalS5Palette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.cardElevated,
        shape = RoundedCornerShape(20.dp),
        icon = {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(S5Red.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Speed,
                    contentDescription = null,
                    tint = S5Red,
                    modifier = Modifier.size(26.dp)
                )
            }
        },
        title = {
            Text(
                text = stringResource(R.string.hw_init_dialog_title),
                color = palette.textPrimary,
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
        },
        text = {
            Text(
                text = stringResource(
                    if (isRefreshNeeded) R.string.hw_init_dialog_invalidated_message
                    else R.string.hw_init_dialog_message
                ),
                color = palette.textSecondary,
                fontFamily = InterFont,
                fontSize = 13.5.sp,
                lineHeight = 20.sp
            )
        },
        confirmButton = {
            Button(
                onClick = onStartEngineTest,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = S5Red),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("hw_init_start_button")
            ) {
                Text(
                    text = stringResource(R.string.hw_init_start_button),
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("hw_init_not_now_button")
            ) {
                Text(
                    text = stringResource(R.string.hw_init_not_now),
                    color = palette.textSecondary,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    )
}

/**
 * Compact status card displayed directly below the existing Create Project button on the Home Screen.
 * Automatically disappears once initialization succeeds.
 */
@Composable
fun HomeEngineInitStatusCard(
    initState: InitializationState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
    val visible = initState is InitializationState.Running || initState is InitializationState.Failed

    AnimatedVisibility(
        visible = visible,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
        modifier = modifier
    ) {
        when (initState) {
            is InitializationState.Running -> {
                val pct = (initState.progress.coerceIn(0f, 1f) * 100f).roundToInt()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.cardSurface)
                        .border(1.dp, palette.borderSubtle, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                        .testTag("home_hw_init_status_card"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Speed,
                            contentDescription = null,
                            tint = S5Red,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = initState.stage.label,
                            color = palette.textPrimary,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f),
                            maxLines = 1
                        )
                        Text(
                            text = "$pct%",
                            color = S5Red,
                            fontFamily = JetBrainsMonoFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                    LinearProgressIndicator(
                        progress = { initState.progress.coerceIn(0f, 1f) },
                        color = S5Red,
                        trackColor = palette.cardElevated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
                    Text(
                        text = initState.message,
                        color = palette.textSecondary,
                        fontFamily = InterFont,
                        fontSize = 11.5.sp,
                        maxLines = 2
                    )
                }
            }
            is InitializationState.Failed -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.cardSurface)
                        .border(1.dp, S5Red.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                        .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
                        .testTag("home_hw_init_failed_card"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = S5Red,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = initState.message,
                        color = palette.textSecondary,
                        fontFamily = InterFont,
                        fontSize = 11.5.sp,
                        modifier = Modifier.weight(1f),
                        maxLines = 2
                    )
                    TextButton(
                        onClick = onRetry,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("home_hw_init_retry_button")
                    ) {
                        Text(
                            text = stringResource(R.string.hw_init_retry),
                            color = S5Red,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
            }
            else -> Unit
        }
    }
}
