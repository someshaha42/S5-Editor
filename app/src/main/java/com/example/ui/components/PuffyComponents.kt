package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette
import com.example.ui.theme.S5Green
import com.example.ui.theme.S5Red
import com.example.ui.theme.S5RedBright
import com.example.ui.theme.S5RedDeep
import kotlin.math.roundToInt

/**
 * Flat crisp pill button (zero shadow, zero gradient) matching reference video top CTA ("Next >" / "Export").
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
    val bgColor = palette.textPrimary
    val fgColor = palette.onPrimaryAction
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(height)
            .clip(RoundedCornerShape(height / 2))
            .background(bgColor)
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
                    tint = fgColor,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = text,
                color = fgColor,
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = fontSize.sp,
                maxLines = 1
            )
        }
    }
}

/**
 * Lightweight flat icon badge for Bottom Toolbar (no shadow, no gradient overdraw).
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
    val palette = LocalS5Palette.current
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp))
            .background(if (isActive) palette.cardElevated else Color.Transparent),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (isActive) palette.textPrimary else palette.textSecondary,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Clean flat circular play/pause button (no shadow, no gradient).
 */
@Composable
fun PuffyPlayButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(palette.textPrimary)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = palette.onPrimaryAction,
            modifier = Modifier.size(28.dp)
        )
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
