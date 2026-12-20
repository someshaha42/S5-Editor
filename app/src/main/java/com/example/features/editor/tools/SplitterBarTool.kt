package com.example.features.editor.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.LocalS5Palette

/**
 * Dedicated Canvas-to-Timeline Splitter Bar tool & Fullscreen toggle icon.
 * - Left: Direct vertical drag splitter handle to resize Canvas vs Timeline height.
 * - Right: Fullscreen video player zoom button.
 */
@Composable
fun RedBeadedSplitterBar(
    isAdjustMode: Boolean = false,
    isLocked: Boolean,
    onDragDeltaPx: (Float) -> Unit,
    onConfirmAdjust: () -> Unit = {},
    onToggleAdjustMode: () -> Unit = {},
    onToggleFullscreen: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
    val barHeight = 30.dp
    val haptic = LocalHapticFeedback.current
    var isDraggingSplitter by remember { mutableStateOf(false) }
    val latestOnDragDeltaPx by rememberUpdatedState(onDragDeltaPx)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(barHeight)
            .background(palette.barSurface)
            .then(
                if (!isLocked) {
                    Modifier.pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = {
                                isDraggingSplitter = true
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            },
                            onDragEnd = { isDraggingSplitter = false },
                            onDragCancel = { isDraggingSplitter = false },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                latestOnDragDeltaPx(dragAmount)
                            }
                        )
                    }
                } else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
        ) {
            val cy = size.height / 2f
            val dashW = 14.dp.toPx()
            val gapW = 10.dp.toPx()
            val strokeH = if (isDraggingSplitter) 2.5.dp.toPx() else 1.5.dp.toPx()
            var x = 0f
            while (x < size.width) {
                val endX = (x + dashW).coerceAtMost(size.width)
                drawLine(
                    color = if (isDraggingSplitter) palette.selectionBorder else palette.borderSubtle,
                    start = Offset(x, cy),
                    end = Offset(endX, cy),
                    strokeWidth = strokeH,
                    cap = StrokeCap.Round
                )
                x += dashW + gapW
            }
        }

        if (!isLocked) {
            // Left: Direct vertical splitter drag handle
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 6.dp)
                    .width(52.dp)
                    .height(barHeight)
                    .testTag("splitter_direct_handle"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 34.dp, height = 22.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isDraggingSplitter) palette.textPrimary else palette.cardElevated)
                        .border(1.dp, if (isDraggingSplitter) palette.textPrimary else palette.borderSubtle, RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.UnfoldMore,
                        contentDescription = stringResource(R.string.cd_splitter_toggle),
                        tint = if (isDraggingSplitter) palette.onPrimaryAction else palette.textPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Right: Fullscreen video player zoom icon
            if (onToggleFullscreen != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 6.dp)
                        .minimumInteractiveComponentSize()
                        .size(width = 40.dp, height = barHeight)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onToggleFullscreen)
                        .testTag("canvas_fullscreen_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 30.dp, height = 22.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.cardElevated)
                            .border(1.dp, palette.borderSubtle, RoundedCornerShape(6.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Fullscreen,
                            contentDescription = stringResource(R.string.cd_fullscreen),
                            tint = palette.textPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}
