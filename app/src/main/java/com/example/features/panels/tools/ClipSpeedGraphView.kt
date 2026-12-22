package com.example.features.panels.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.core.model.ClipSpeedCurveData
import com.example.core.model.ClipSpeedPreset
import com.example.core.service.ClipSpeedCurveService
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot

private val SpeedGraphAmber = Color(0xFFF5B700)
private val SpeedGraphCurveGold = Color(0xFFF0AE1D)
private val SpeedGraphBg = Color(0xFF1E1F23)
private val SpeedGraphBorder = Color(0xFF3E4047)
private val SpeedGraphGrid = Color(0xFF3A3C43)
private val SpeedGraphPopupBg = Color(0xFF282A30)

/**
 * Interactive logarithmic clip speed curve editor (0.1x .. 10x, centered at 1x)
 * with live Duration readout, add/remove point toggle at playhead, yellow drag tooltip,
 * and 2x3 preset curve grid popup (Montage, Hero Time, Bullet Time, Jump Cut, Fast In, Fast Out).
 */
@Composable
fun ClipSpeedGraphView(
    curve: ClipSpeedCurveData,
    originalDurationSec: Double,
    onUpdateCurve: (ClipSpeedCurveData) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeCurve = remember(curve) { ClipSpeedCurveService.normalize(curve) }
    val latestCurve by rememberUpdatedState(safeCurve)
    val latestOnUpdate by rememberUpdatedState(onUpdateCurve)

    var playheadX by remember { mutableFloatStateOf(0.5f) }
    var activePointId by remember { mutableStateOf<String?>(null) }
    var showPresetPopup by remember { mutableStateOf(false) }

    val effectiveDurationSec = remember(originalDurationSec, safeCurve) {
        ClipSpeedCurveService.computeEffectiveDurationSec(originalDurationSec, safeCurve)
    }
    val pointAtPlayhead = remember(safeCurve, playheadX) {
        ClipSpeedCurveService.findIntermediatePointNear(safeCurve, playheadX, toleranceX = 0.045f)
    }
    val isRemoveMode = pointAtPlayhead != null

    val presetLabel = when (safeCurve.preset) {
        ClipSpeedPreset.NONE, ClipSpeedPreset.CUSTOM -> "Preset"
        else -> safeCurve.preset.label
    }

    Box(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Top bar: Duration X.XXs -> Y.YYs | Add/Remove (+) | Preset v
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = String.format(Locale.US, "Duration %.2fs → ", originalDurationSec.coerceAtLeast(0.05)),
                        color = Color(0xFFE5E7EB),
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp
                    )
                    Text(
                        text = String.format(Locale.US, "%.2fs", effectiveDurationSec),
                        color = SpeedGraphAmber,
                        fontFamily = JetBrainsMonoFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Circular (+) / (-) Add/Remove point icon matching reference video
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(40.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .clickable {
                                showPresetPopup = false
                                val target = ClipSpeedCurveService.findIntermediatePointNear(
                                    safeCurve, playheadX, toleranceX = 0.045f
                                )
                                if (target != null) {
                                    activePointId = null
                                    onUpdateCurve(ClipSpeedCurveService.deletePoint(safeCurve, target.id))
                                } else {
                                    val curSpeed = ClipSpeedCurveService
                                        .evaluateSpeedAt(safeCurve, playheadX.toDouble())
                                        .toFloat()
                                    val (nextCurve, createdId) = ClipSpeedCurveService.addOrUpdatePoint(
                                        safeCurve, playheadX, curSpeed
                                    )
                                    activePointId = createdId
                                    onUpdateCurve(nextCurve)
                                }
                            }
                            .testTag("speed_graph_add_remove_point"),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.size(24.dp)) {
                            val cx = size.width * 0.45f
                            val cy = size.height * 0.56f
                            val r = size.width * 0.31f
                            drawCircle(
                                color = Color.White,
                                radius = r,
                                center = Offset(cx, cy),
                                style = Stroke(width = 1.7.dp.toPx())
                            )
                            val sx = cx + r * 0.78f
                            val sy = cy - r * 0.78f
                            val half = 4.dp.toPx()
                            drawLine(
                                color = Color.White,
                                start = Offset(sx - half, sy),
                                end = Offset(sx + half, sy),
                                strokeWidth = 1.7.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                            if (!isRemoveMode) {
                                drawLine(
                                    color = Color.White,
                                    start = Offset(sx, sy - half),
                                    end = Offset(sx, sy + half),
                                    strokeWidth = 1.7.dp.toPx(),
                                    cap = StrokeCap.Round
                                )
                            }
                        }
                    }

                    // Preset dropdown button
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF2D2F36))
                            .clickable { showPresetPopup = !showPresetPopup }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("speed_graph_preset_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = presetLabel,
                            color = Color.White,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp,
                            maxLines = 1
                        )
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Open speed presets",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Main interactive logarithmic Speed Graph canvas
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp)
                    .background(SpeedGraphBg, RoundedCornerShape(4.dp))
                    .border(1.dp, SpeedGraphBorder, RoundedCornerShape(4.dp))
                    .testTag("clip_speed_graph_canvas")
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                showPresetPopup = false
                                val padX = 12.dp.toPx()
                                val padY = 20.dp.toPx()
                                val w = (size.width - padX * 2f).coerceAtLeast(1f)
                                val h = (size.height - padY * 2f).coerceAtLeast(1f)

                                val cur = latestCurve
                                val hitRadius = 26.dp.toPx()
                                var grabbedId: String? = null
                                var bestDist = hitRadius

                                for (pt in cur.points) {
                                    val px = padX + pt.x * w
                                    val yNorm = ClipSpeedCurveService.speedToYNorm(pt.speed.toDouble()).toFloat()
                                    val py = padY + (1f - yNorm) * h
                                    val d = hypot(down.position.x - px, down.position.y - py)
                                    if (d < bestDist) {
                                        bestDist = d
                                        grabbedId = pt.id
                                    }
                                }

                                if (grabbedId != null) {
                                    activePointId = grabbedId
                                    val grabbedPt = cur.points.firstOrNull { it.id == grabbedId }
                                    if (grabbedPt != null) {
                                        playheadX = grabbedPt.x
                                    }
                                } else {
                                    activePointId = null
                                    playheadX = ((down.position.x - padX) / w).coerceIn(0f, 1f)
                                }
                                down.consume()

                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull() ?: break
                                    if (!change.pressed) {
                                        activePointId = null
                                        break
                                    }
                                    val pos = change.position
                                    val nx = ((pos.x - padX) / w).coerceIn(0f, 1f)
                                    val ny = ((pos.y - padY) / h).coerceIn(0f, 1f)
                                    if (grabbedId != null) {
                                        val nextSpeed = ClipSpeedCurveService
                                            .yNormToSpeed((1f - ny).toDouble())
                                            .toFloat()
                                        val nextCurve = ClipSpeedCurveService.movePoint(
                                            latestCurve, grabbedId, nx, nextSpeed
                                        )
                                        val moved = nextCurve.points.firstOrNull { it.id == grabbedId }
                                        if (moved != null) {
                                            playheadX = moved.x
                                        }
                                        latestOnUpdate(nextCurve)
                                    } else {
                                        playheadX = nx
                                    }
                                    change.consume()
                                }
                            }
                        }
                ) {
                    val padX = 12.dp.toPx()
                    val padY = 20.dp.toPx()
                    val w = (size.width - padX * 2f).coerceAtLeast(1f)
                    val h = (size.height - padY * 2f).coerceAtLeast(1f)

                    // Horizontal dashed gridlines at 10x, ~3.16x, 1x, ~0.32x, 0.1x
                    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()), 0f)
                    val gridLevels = floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f)
                    gridLevels.forEachIndexed { idx, frac ->
                        val gy = padY + frac * h
                        drawLine(
                            color = if (idx == 2) SpeedGraphGrid.copy(alpha = 0.85f) else SpeedGraphGrid.copy(alpha = 0.65f),
                            start = Offset(padX, gy),
                            end = Offset(padX + w, gy),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = if (idx == 2) null else dashEffect
                        )
                    }

                    // Y-axis speed labels: 10x, 1x, 0.1x
                    val labelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.argb(150, 180, 184, 192)
                        textSize = 11.sp.toPx()
                    }
                    drawContext.canvas.nativeCanvas.apply {
                        drawText("10x", padX + 4.dp.toPx(), padY + 4.dp.toPx() - 5.dp.toPx(), labelPaint)
                        drawText("1x", padX + 4.dp.toPx(), padY + h * 0.5f + 4.dp.toPx(), labelPaint)
                        drawText("0.1x", padX + 4.dp.toPx(), padY + h + 13.dp.toPx(), labelPaint)
                    }

                    // Vertical white playhead line spanning entire graph
                    val phX = padX + playheadX.coerceIn(0f, 1f) * w
                    drawLine(
                        color = Color.White,
                        start = Offset(phX, 0f),
                        end = Offset(phX, size.height),
                        strokeWidth = 1.5.dp.toPx()
                    )

                    // Smooth golden curve in log-speed space
                    val curvePath = Path()
                    val steps = 128
                    for (i in 0..steps) {
                        val t = i.toDouble() / steps.toDouble()
                        val sp = ClipSpeedCurveService.evaluateSpeedAt(safeCurve, t)
                        val yn = ClipSpeedCurveService.speedToYNorm(sp).toFloat()
                        val cx = padX + t.toFloat() * w
                        val cy = padY + (1f - yn) * h
                        if (i == 0) curvePath.moveTo(cx, cy) else curvePath.lineTo(cx, cy)
                    }
                    drawPath(
                        path = curvePath,
                        color = SpeedGraphCurveGold,
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )

                    // Circular white control point handles
                    var tooltipPos: Offset? = null
                    var tooltipText: String? = null
                    safeCurve.points.forEach { pt ->
                        val px = padX + pt.x * w
                        val yn = ClipSpeedCurveService.speedToYNorm(pt.speed.toDouble()).toFloat()
                        val py = padY + (1f - yn) * h
                        val isActive = pt.id == activePointId
                        if (isActive) {
                            drawCircle(Color(0xFF7A7E87), radius = 9.5.dp.toPx(), center = Offset(px, py))
                            drawCircle(
                                Color(0xFFD1D5DB),
                                radius = 9.5.dp.toPx(),
                                center = Offset(px, py),
                                style = Stroke(width = 1.5.dp.toPx())
                            )
                            tooltipPos = Offset(px, py)
                            tooltipText = String.format(Locale.US, "%.2fx", pt.speed)
                        } else {
                            drawCircle(Color.White, radius = 8.5.dp.toPx(), center = Offset(px, py))
                        }
                    }

                    // Active drag yellow tooltip bubble above handle
                    if (tooltipPos != null && tooltipText != null) {
                        val tp = tooltipPos!!
                        val txt = tooltipText!!
                        val bubbleW = 58.dp.toPx()
                        val bubbleH = 24.dp.toPx()
                        val bx = (tp.x - bubbleW * 0.5f).coerceIn(4.dp.toPx(), size.width - bubbleW - 4.dp.toPx())
                        val by = (tp.y - 16.dp.toPx() - bubbleH - 5.dp.toPx()).coerceAtLeast(2.dp.toPx())
                        drawRoundRect(
                            color = SpeedGraphAmber,
                            topLeft = Offset(bx, by),
                            size = Size(bubbleW, bubbleH),
                            cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                        )
                        val pointerPath = Path().apply {
                            val ptrX = tp.x.coerceIn(bx + 8.dp.toPx(), bx + bubbleW - 8.dp.toPx())
                            moveTo(ptrX - 5.dp.toPx(), by + bubbleH - 1f)
                            lineTo(ptrX + 5.dp.toPx(), by + bubbleH - 1f)
                            lineTo(ptrX, by + bubbleH + 5.dp.toPx())
                            close()
                        }
                        drawPath(pointerPath, color = SpeedGraphAmber)

                        val textPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            color = android.graphics.Color.BLACK
                            textSize = 11.5.sp.toPx()
                            typeface = android.graphics.Typeface.DEFAULT_BOLD
                            textAlign = android.graphics.Paint.Align.CENTER
                        }
                        drawContext.canvas.nativeCanvas.drawText(
                            txt,
                            bx + bubbleW * 0.5f,
                            by + bubbleH * 0.68f,
                            textPaint
                        )
                    }
                }
            }
        }

        // Preset 2x3 Grid Popup right over the graph when Preset v is tapped
        if (showPresetPopup) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 42.dp, end = 2.dp)
                    .width(248.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(SpeedGraphPopupBg)
                    .border(1.dp, SpeedGraphBorder, RoundedCornerShape(12.dp))
                    .padding(10.dp)
                    .zIndex(20f)
                    .testTag("speed_preset_popup")
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val rows = ClipSpeedCurveService.visiblePresets.chunked(3)
                    rows.forEach { rowPresets ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowPresets.forEach { preset ->
                                val isSelected = safeCurve.preset == preset
                                val presetData = remember(preset) {
                                    ClipSpeedCurveService.presetCurve(preset)
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            activePointId = null
                                            onUpdateCurve(presetData)
                                            showPresetPopup = false
                                        }
                                        .padding(bottom = 2.dp)
                                        .testTag("speed_preset_${preset.name.lowercase(Locale.US)}"),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(1.15f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xFF23252A))
                                            .border(
                                                width = if (isSelected) 1.5.dp else 1.dp,
                                                color = if (isSelected) Color.White else SpeedGraphBorder,
                                                shape = RoundedCornerShape(8.dp)
                                            )
                                            .padding(6.dp)
                                    ) {
                                        Canvas(modifier = Modifier.fillMaxSize()) {
                                            val padX = 4.dp.toPx()
                                            val padY = 4.dp.toPx()
                                            val w = (size.width - padX * 2f).coerceAtLeast(1f)
                                            val h = (size.height - padY * 2f).coerceAtLeast(1f)
                                            // Subtle mid 1x line
                                            drawLine(
                                                color = SpeedGraphGrid.copy(alpha = 0.7f),
                                                start = Offset(padX, padY + h * 0.5f),
                                                end = Offset(padX + w, padY + h * 0.5f),
                                                strokeWidth = 0.8.dp.toPx()
                                            )
                                            val path = Path()
                                            val steps = 40
                                            for (i in 0..steps) {
                                                val t = i.toDouble() / steps.toDouble()
                                                val sp = ClipSpeedCurveService.evaluateSpeedAt(presetData, t)
                                                val yn = ClipSpeedCurveService.speedToYNorm(sp).toFloat()
                                                val cx = padX + t.toFloat() * w
                                                val cy = padY + (1f - yn) * h
                                                if (i == 0) path.moveTo(cx, cy) else path.lineTo(cx, cy)
                                            }
                                            drawPath(
                                                path = path,
                                                color = SpeedGraphCurveGold,
                                                style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
                                            )
                                            // Endpoints in white & key peak/valley dots in subtle highlight
                                            presetData.points.forEachIndexed { idx, pt ->
                                                val px = padX + pt.x * w
                                                val yn = ClipSpeedCurveService.speedToYNorm(pt.speed.toDouble()).toFloat()
                                                val py = padY + (1f - yn) * h
                                                val isEnd = idx == 0 || idx == presetData.points.lastIndex
                                                if (isEnd) {
                                                    drawCircle(Color.White, radius = 3.dp.toPx(), center = Offset(px, py))
                                                } else if (abs(pt.speed - 1f) > 0.1f) {
                                                    drawCircle(Color(0xFFEF4444), radius = 2.8.dp.toPx(), center = Offset(px, py))
                                                }
                                            }
                                        }
                                    }
                                    Text(
                                        text = preset.label,
                                        color = if (isSelected) Color.White else Color(0xFFD1D5DB),
                                        fontFamily = InterFont,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        fontSize = 10.sp,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
