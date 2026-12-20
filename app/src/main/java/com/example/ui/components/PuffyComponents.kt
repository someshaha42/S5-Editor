package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette
import com.example.ui.theme.S5Green
import com.example.ui.theme.S5Red
import com.example.ui.theme.S5RedBright
import com.example.ui.theme.S5RedDeep
import kotlin.math.roundToInt

/**
 * Glossy Red 3D pill button matching Top Bar "1080p Export" and Home "Create New Project".
 */
@Composable
fun GlossyRedPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    height: Dp = 36.dp,
    fontSize: Float = 13f
) {
    val palette = LocalS5Palette.current
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(height)
            .shadow(6.dp, RoundedCornerShape(height / 2), ambientColor = Color.Black, spotColor = S5Red)
            .clip(RoundedCornerShape(height / 2))
            .background(palette.redGlossyBrush)
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.45f), Color.Transparent)
                ),
                shape = RoundedCornerShape(height / 2)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = text,
                color = Color.White,
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = fontSize.sp,
                maxLines = 1
            )
        }
    }
}

/**
 * Puffy 3D embossed icon for Bottom Toolbar and Control Bar.
 * Sits cleanly above a flat dark surface — no blue glow.
 */
@Composable
fun PuffyIconBadge(
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    iconSize: Dp = 22.dp,
    isActive: Boolean = false
) {
    val topColor = if (isActive) Color(0xFFFFFFFF) else Color(0xFFF6F7FA)
    val midColor = if (isActive) Color(0xFFE0E3EA) else Color(0xFFD2D5DC)
    val bottomColor = if (isActive) Color(0xFFC2C6D0) else Color(0xFFA2A6B0)
    val corner = RoundedCornerShape((size.value * 0.28f).dp)
    Box(
        modifier = modifier
            .size(size)
            .shadow(
                elevation = if (isActive) 8.dp else 5.dp,
                shape = corner,
                ambientColor = Color.Black,
                spotColor = Color.Black
            )
            .clip(corner)
            .background(Brush.verticalGradient(listOf(topColor, midColor, bottomColor)))
            .border(
                width = 1.2.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.92f), Color.White.copy(alpha = 0.22f), Color.Black.copy(alpha = 0.25f))
                ),
                shape = corner
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (isActive) S5Red else Color(0xFF1D1E22),
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Glossy 3D circular play/pause button matching Control Bar center hero control.
 */
@Composable
fun PuffyPlayButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(52.dp)
            .shadow(10.dp, CircleShape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(CircleShape)
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFFFFFFFF), Color(0xFFD7DAE2), Color(0xFF9498A3))
                )
            )
            .border(
                width = 1.4.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.95f), Color.White.copy(alpha = 0.25f), Color.Black.copy(alpha = 0.25f))
                ),
                shape = CircleShape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color(0xFF141518),
            modifier = Modifier.size(30.dp)
        )
    }
}

/**
 * Sleek red dashed Canvas-to-Timeline seam bar matching the redesigned editor layout:
 * - Left: Direct vertical drag splitter handle (⌃/⌄) — tap alone does NOTHING; hold & drag up/down
 *   directly resizes the Canvas preview vs Timeline height live!
 * - Right: Fullscreen zoom button ([ ]) — launches the full-screen video player overlay.
 * - Option Panel mode: locked clean red dashed divider.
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
    val barHeight = 32.dp
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    var isDraggingSplitter by remember { mutableStateOf(false) }
    val latestOnDragDeltaPx by androidx.compose.runtime.rememberUpdatedState(onDragDeltaPx)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(barHeight)
            .background(Color(0xFF15161A))
            .then(
                if (!isLocked) {
                    Modifier.pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = {
                                isDraggingSplitter = true
                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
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
        // Horizontal red dashed divider line spanning the entire seam
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
        ) {
            val cy = size.height / 2f
            val dashW = 16.dp.toPx()
            val gapW = 10.dp.toPx()
            val strokeH = if (isDraggingSplitter) 3.4.dp.toPx() else 2.6.dp.toPx()
            var x = 0f
            while (x < size.width) {
                val endX = (x + dashW).coerceAtMost(size.width)
                drawLine(
                    color = if (isDraggingSplitter) Color(0xFFFF4D5A) else S5Red,
                    start = Offset(x, cy),
                    end = Offset(endX, cy),
                    strokeWidth = strokeH,
                    cap = StrokeCap.Round
                )
                x += dashW + gapW
            }
        }

        if (!isLocked) {
            // Left: Direct vertical splitter drag handle (tap does nothing; drag up/down resizes live!)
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
                        .size(width = 34.dp, height = 24.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(
                            if (isDraggingSplitter) S5Red else Color(0xFF1F2229).copy(alpha = 0.94f)
                        )
                        .border(
                            width = 1.dp,
                            color = if (isDraggingSplitter) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(7.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.UnfoldMore,
                        contentDescription = stringResource(R.string.cd_splitter_toggle),
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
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
                            .background(Color(0xFF1B1D22).copy(alpha = 0.85f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Fullscreen,
                            contentDescription = stringResource(R.string.cd_fullscreen),
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Tick-mark ruler slider matching the Opacity Panel reference (IMG-20261219-WA5465.jpg):
 * big percentage value above, white down pointer triangle, vertical red indicator needle,
 * crisp white graduated tick marks.
 */
@Composable
fun TickRulerSlider(
    value: Float,
    minValue: Float,
    maxValue: Float,
    labelFormatter: (Float) -> String,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    tickLabels: List<Int> = emptyList(),
    accentColor: Color = S5Red
) {
    val palette = LocalS5Palette.current
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = labelFormatter(value),
            color = palette.textPrimary,
            fontFamily = InterFont,
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp
        )
        Spacer(Modifier.height(4.dp))
        // Down pointer triangle
        Canvas(modifier = Modifier.size(12.dp, 8.dp)) {
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(0f, 0f)
                lineTo(size.width, 0f)
                lineTo(size.width / 2f, size.height)
                close()
            }
            drawPath(path, color = palette.textPrimary)
        }
        if (tickLabels.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                tickLabels.forEach { t ->
                    Text(
                        text = t.toString(),
                        color = palette.textMuted,
                        fontFamily = JetBrainsMonoFont,
                        fontSize = 11.sp
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 8.dp)
                .pointerInput(minValue, maxValue, value) {
                    detectHorizontalDragGestures { change, dragAmount ->
                        change.consume()
                        val range = maxValue - minValue
                        val deltaValue = -(dragAmount / size.width.toFloat()) * range
                        val next = (value + deltaValue).coerceIn(minValue, maxValue)
                        onValueChange(next)
                    }
                }
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val range = (maxValue - minValue).coerceAtLeast(0.001f)
                val centerX = size.width / 2f
                val step = (range / 70f).coerceAtLeast(0.1f)
                val pxPerUnit = size.width / range
                val midY = size.height / 2f

                var v = (value - range * 0.6f).coerceAtLeast(minValue)
                var tickIdx = ((v - minValue) / step).roundToInt()
                while (v <= (value + range * 0.6f).coerceAtMost(maxValue)) {
                    val x = centerX + (v - value) * pxPerUnit
                    if (x in 0f..size.width) {
                        val isMajor = tickIdx % 10 == 0
                        val halfH = if (isMajor) 18.dp.toPx() else 9.dp.toPx()
                        drawLine(
                            color = palette.textPrimary.copy(alpha = if (isMajor) 0.9f else 0.45f),
                            start = Offset(x, midY - halfH),
                            end = Offset(x, midY + halfH),
                            strokeWidth = if (isMajor) 2.5.dp.toPx() else 1.5.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                    v += step
                    tickIdx++
                }

                // Fixed centered glossy red indicator needle
                drawLine(
                    color = accentColor,
                    start = Offset(centerX, 2.dp.toPx()),
                    end = Offset(centerX, size.height - 2.dp.toPx()),
                    strokeWidth = 4.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
    }
}
