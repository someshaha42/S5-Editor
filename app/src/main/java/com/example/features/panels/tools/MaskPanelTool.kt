package com.example.features.panels.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.LayerMaskData
import com.example.core.model.LayerMaskShape
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import java.util.Locale
import kotlin.math.roundToInt

private val MaskPanelBg = Color(0xFF141519)
private val MaskPanelCapsule = Color(0xFF23252C)
private val MaskIconInactive = Color(0xFF6B7280)
private val MaskAccentGreen = Color(0xFF47E3B5)

/**
 * Clean Mask Option Panel:
 *  - Header Row: [◄|► Invert]   Mask (+ Auto-Fit for Rectangle/Circle/Oval)   [X] [✓]
 *  - Strictly the 6 mask shapes: None, Split, Mirror, Rectangle, Circle, Oval (Stadium)
 *  - ONE Universal `Fade` slider positioned directly underneath the mask shape row,
 *    dynamically controlling edge feather/fade for whichever mask tool is active.
 *  - Zero Color options, zero Color Picker, zero border width slider.
 */
@Composable
fun MaskPanelBody(
    mask: LayerMaskData,
    isAutoFitting: Boolean = false,
    autoFitMessage: String? = null,
    onSelectShape: (LayerMaskShape) -> Unit,
    onToggleInvert: () -> Unit,
    onUpdateFade: (Float) -> Unit,
    onTriggerAutoFit: () -> Unit,
    onCancel: () -> Unit,
    onApply: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasActiveMask = mask.shape != LayerMaskShape.NONE

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaskPanelBg)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        // Header Row: [◄|► Invert]    Mask (+ Auto)    [X] [✓]
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = onToggleInvert,
                enabled = hasActiveMask,
                modifier = Modifier
                    .alpha(if (hasActiveMask) 1f else 0.3f)
                    .testTag("mask_invert_button")
                    .semantics { contentDescription = if (mask.inverted) "Un-invert mask" else "Invert mask" }
            ) {
                InvertSplitIcon(
                    tint = if (mask.inverted && hasActiveMask) Color.White else Color(0xFFD1D5DB),
                    highlighted = mask.inverted && hasActiveMask,
                    modifier = Modifier.size(26.dp)
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Mask",
                    color = Color.White,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
                if (mask.shape.supportsAutoFit) {
                    if (isAutoFitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = MaskAccentGreen
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaskPanelCapsule)
                                .clickable(onClick = onTriggerAutoFit)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("mask_autofit_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoFixHigh,
                                    contentDescription = "Auto fit object edges",
                                    tint = MaskAccentGreen,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "Auto",
                                    color = MaskAccentGreen,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onCancel,
                    modifier = Modifier.testTag("option_panel_cancel")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Cancel mask",
                        tint = Color(0xFFB4BAC6),
                        modifier = Modifier.size(22.dp)
                    )
                }
                IconButton(
                    onClick = onApply,
                    modifier = Modifier.testTag("option_panel_apply")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Apply mask",
                        tint = Color.White,
                        modifier = Modifier.size(25.dp)
                    )
                }
            }
        }

        // Main Mask Tool Row — strictly the 6 mask shapes
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            LayerMaskShape.entries.forEach { shape ->
                val isSelected = mask.shape == shape
                Column(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelectShape(shape) }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag("mask_shape_${shape.name.lowercase(Locale.US)}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    MaskShapeIcon(
                        shape = shape,
                        tint = if (isSelected) Color.White else MaskIconInactive,
                        modifier = Modifier.size(28.dp)
                    )
                    Text(
                        text = shape.label,
                        color = if (isSelected) Color.White else MaskIconInactive,
                        fontFamily = InterFont,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        fontSize = 9.5.sp,
                        maxLines = 1
                    )
                }
            }
        }

        // ONE Universal Fade Slider directly underneath the Mask Tool Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaskPanelCapsule)
                .alpha(if (hasActiveMask) 1f else 0.38f)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Fade",
                color = Color.White,
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp
            )
            Slider(
                value = mask.feather.coerceIn(0f, 1f),
                onValueChange = { onUpdateFade(it.coerceIn(0f, 1f)) },
                enabled = hasActiveMask,
                valueRange = 0f..1f,
                colors = SliderDefaults.colors(
                    thumbColor = MaskAccentGreen,
                    activeTrackColor = MaskAccentGreen,
                    inactiveTrackColor = Color(0xFF454954),
                    disabledThumbColor = Color(0xFF6B7280),
                    disabledActiveTrackColor = Color(0xFF4B5563)
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("mask_fade_slider")
                    .semantics { contentDescription = "Mask fade" }
            )
            Text(
                text = (mask.feather.coerceIn(0f, 1f) * 100f).roundToInt().toString(),
                color = if (hasActiveMask) Color.White else MaskIconInactive,
                fontFamily = JetBrainsMonoFont,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
            )
        }

        if (autoFitMessage != null && hasActiveMask && mask.shape.supportsAutoFit) {
            Text(
                text = autoFitMessage,
                color = MaskAccentGreen.copy(alpha = 0.85f),
                fontFamily = InterFont,
                fontSize = 10.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
    }
}

@Composable
private fun InvertSplitIcon(
    tint: Color,
    highlighted: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val gap = 2.6.dp.toPx()
        val halfH = size.height * 0.28f
        val triW = size.width * 0.24f

        drawLine(
            color = tint,
            start = Offset(cx, cy - halfH - 2.dp.toPx()),
            end = Offset(cx, cy + halfH + 2.dp.toPx()),
            strokeWidth = 1.6.dp.toPx(),
            cap = StrokeCap.Round
        )
        val left = Path().apply {
            moveTo(cx - gap, cy - halfH)
            lineTo(cx - gap, cy + halfH)
            lineTo(cx - gap - triW, cy)
            close()
        }
        drawPath(
            path = left,
            color = tint,
            style = if (highlighted) Stroke(width = 1.5.dp.toPx(), join = StrokeJoin.Round) else Fill
        )
        val right = Path().apply {
            moveTo(cx + gap, cy - halfH)
            lineTo(cx + gap, cy + halfH)
            lineTo(cx + gap + triW, cy)
            close()
        }
        drawPath(
            path = right,
            color = tint,
            style = if (!highlighted) Stroke(width = 1.5.dp.toPx(), join = StrokeJoin.Round) else Fill
        )
    }
}

@Composable
private fun MaskShapeIcon(
    shape: LayerMaskShape,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val pad = 3.dp.toPx()
        val stroke = 2.dp.toPx()
        when (shape) {
            LayerMaskShape.NONE -> {
                val r = (minOf(w, h) * 0.5f) - pad
                val c = Offset(w * 0.5f, h * 0.5f)
                drawCircle(color = tint, radius = r, center = c, style = Stroke(width = stroke))
                val off = r * 0.707f
                drawLine(
                    color = tint,
                    start = Offset(c.x - off, c.y - off),
                    end = Offset(c.x + off, c.y + off),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
            }

            LayerMaskShape.SPLIT -> {
                val rw = w - pad * 2f
                val rh = h - pad * 2f
                drawRoundRect(
                    color = tint.copy(alpha = 0.25f),
                    topLeft = Offset(pad, pad),
                    size = Size(rw, rh),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                )
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(pad, h * 0.5f),
                    size = Size(rw, rh * 0.5f),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                )
            }

            LayerMaskShape.MIRROR -> {
                val rw = w - pad * 2f
                val rh = h - pad * 2f
                drawRoundRect(
                    color = tint.copy(alpha = 0.25f),
                    topLeft = Offset(pad, pad),
                    size = Size(rw, rh),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                )
                val bandH = rh * 0.42f
                drawRect(
                    color = tint,
                    topLeft = Offset(pad, (h - bandH) * 0.5f),
                    size = Size(rw, bandH)
                )
            }

            LayerMaskShape.ROUND_SQUARE -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(pad + 1.dp.toPx(), pad + 1.dp.toPx()),
                    size = Size(w - (pad + 1.dp.toPx()) * 2f, h - (pad + 1.dp.toPx()) * 2f),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                    style = Stroke(width = 2.6.dp.toPx())
                )
            }

            LayerMaskShape.CIRCLE -> {
                val r = (minOf(w, h) * 0.5f) - pad - 1.dp.toPx()
                drawCircle(
                    color = tint,
                    radius = r,
                    center = Offset(w * 0.5f, h * 0.5f)
                )
            }

            LayerMaskShape.OVAL -> {
                // Stadium icon: flat parallel top/bottom + rounded ends
                val ovalH = (h - pad * 2f) * 0.68f
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(pad, (h - ovalH) * 0.5f),
                    size = Size(w - pad * 2f, ovalH),
                    cornerRadius = CornerRadius(ovalH * 0.5f, ovalH * 0.5f)
                )
            }
        }
    }
}
