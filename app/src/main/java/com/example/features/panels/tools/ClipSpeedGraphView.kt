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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.ClipSpeedCurveData
import com.example.core.model.ClipSpeedPreset
import com.example.core.service.ClipSpeedCurveService
import com.example.ui.theme.InterFont
import java.util.Locale
import kotlin.math.hypot

internal val SpeedPanelAccentPink = Color(0xFFFF2D6C)
internal val SpeedPanelBg = Color(0xFF111216)
internal val SpeedPanelSurface = Color(0xFF191A20)
internal val SpeedPanelBorder = Color(0xFF2D303A)
internal val SpeedPanelGrid = Color(0xFF353844)
internal val SpeedPanelPillInactive = Color(0xFF24262E)
internal val SpeedPanelTextMuted = Color(0xFF9CA3AF)

private val SPEED_GRID_TICKS = listOf(
    10.0 to "10x",
    5.0 to "5x",
    1.0 to "1x",
    0.5 to "0.5x",
    0.1 to "0.1x"
)

/**
 * Interactive logarithmic clip speed curve editor (0.1x .. 10x, centered at 1x)
 * styled after the reference video:
 *  - Smooth white curve with magenta/pink white-ringed control dots
 *  - Dashed log-scale gridlines labeled 10x, 5x, 1x, 0.5x, 0.1x
 *  - Vertical white playhead line spanning the full graph
 *  - Floating pink callout pill directly above the dragged point
 *  - Right-side vertical scrollable preset strip (Normal + 6 speed ramp presets)
 */
@Composable
fun ClipSpeedGraphView(
    curve: ClipSpeedCurveData,
    playheadX: Float,
    onPlayheadXChange: (Float) -> Unit,
    onUpdateCurve: (ClipSpeedCurveData) -> Unit,
    onRecordUndoSnapshot: (ClipSpeedCurveData) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeCurve = remember(curve) { ClipSpeedCurveService.normalize(curve) }
    val latestCurve by rememberUpdatedState(safeCurve)
    val latestOnUpdate by rememberUpdatedState(onUpdateCurve)
    val latestOnPlayhead by rememberUpdatedState(onPlayheadXChange)
    val latestOnUndoSnapshot by rememberUpdatedState(onRecordUndoSnapshot)

    var activePointId by remember { mutableStateOf<String?>(null) }

    val allPresets = remember {
        listOf(ClipSpeedPreset.NONE) + ClipSpeedCurveService.visiblePresets
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .fillMaxHeight(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left: Main logarithmic curve editor canvas
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(10.dp))
                .background(SpeedPanelSurface)
                .border(1.dp, SpeedPanelBorder, RoundedCornerShape(10.dp))
                .testTag("clip_speed_graph_canvas")
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val padLeft = 36.dp.toPx()
                            val padRight = 16.dp.toPx()
                            val padTop = 32.dp.toPx()
                            val padBottom = 18.dp.toPx()
                            val w = (size.width - padLeft - padRight).coerceAtLeast(1f)
                            val h = (size.height - padTop - padBottom).coerceAtLeast(1f)

                            val cur = latestCurve
                            val hitRadius = 26.dp.toPx()
                            var grabbedId: String? = null
                            var bestDist = hitRadius

                            for (pt in cur.points) {
                                val px = padLeft + pt.x * w
                                val yNorm = ClipSpeedCurveService.speedToYNorm(pt.speed.toDouble()).toFloat()
                                val py = padTop + (1f - yNorm) * h
                                val d = hypot(down.position.x - px, down.position.y - py)
                                if (d < bestDist) {
                                    bestDist = d
                                    grabbedId = pt.id
                                }
                            }

                            var recordedSnapshot = false
                            if (grabbedId != null) {
                                activePointId = grabbedId
                                val grabbedPt = cur.points.firstOrNull { it.id == grabbedId }
                                if (grabbedPt != null) {
                                    latestOnPlayhead(grabbedPt.x)
                                }
                            } else {
                                activePointId = null
                                latestOnPlayhead(((down.position.x - padLeft) / w).coerceIn(0f, 1f))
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
                                val nx = ((pos.x - padLeft) / w).coerceIn(0f, 1f)
                                val ny = ((pos.y - padTop) / h).coerceIn(0f, 1f)
                                if (grabbedId != null) {
                                    if (!recordedSnapshot) {
                                        latestOnUndoSnapshot(latestCurve)
                                        recordedSnapshot = true
                                    }
                                    val nextSpeed = ClipSpeedCurveService
                                        .yNormToSpeed((1f - ny).toDouble())
                                        .toFloat()
                                    val nextCurve = ClipSpeedCurveService.movePoint(
                                        latestCurve, grabbedId, nx, nextSpeed
                                    )
                                    val moved = nextCurve.points.firstOrNull { it.id == grabbedId }
                                    if (moved != null) {
                                        latestOnPlayhead(moved.x)
                                    }
                                    latestOnUpdate(nextCurve)
                                } else {
                                    latestOnPlayhead(nx)
                                }
                                change.consume()
                            }
                        }
                    }
            ) {
                val padLeft = 36.dp.toPx()
                val padRight = 16.dp.toPx()
                val padTop = 32.dp.toPx()
                val padBottom = 18.dp.toPx()
                val w = (size.width - padLeft - padRight).coerceAtLeast(1f)
                val h = (size.height - padTop - padBottom).coerceAtLeast(1f)

                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx()), 0f)
                val labelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.argb(175, 166, 173, 186)
                    textSize = 10.sp.toPx()
                    textAlign = android.graphics.Paint.Align.RIGHT
                }

                // Exact log-scale horizontal dashed gridlines + labels (10x, 5x, 1x, 0.5x, 0.1x)
                SPEED_GRID_TICKS.forEach { (speedVal, label) ->
                    val yn = ClipSpeedCurveService.speedToYNorm(speedVal).toFloat()
                    val gy = padTop + (1f - yn) * h
                    val isBaseline = speedVal == 1.0
                    drawLine(
                        color = if (isBaseline) SpeedPanelGrid.copy(alpha = 0.95f) else SpeedPanelGrid.copy(alpha = 0.65f),
                        start = Offset(padLeft, gy),
                        end = Offset(padLeft + w, gy),
                        strokeWidth = if (isBaseline) 1.1.dp.toPx() else 0.9.dp.toPx(),
                        pathEffect = dashEffect
                    )
                    drawContext.canvas.nativeCanvas.drawText(
                        label,
                        padLeft - 6.dp.toPx(),
                        gy + 3.5.dp.toPx(),
                        labelPaint
                    )
                }

                // Vertical white playhead line spanning the entire graph height
                val phX = padLeft + playheadX.coerceIn(0f, 1f) * w
                drawLine(
                    color = Color.White.copy(alpha = 0.92f),
                    start = Offset(phX, 0f),
                    end = Offset(phX, size.height),
                    strokeWidth = 1.5.dp.toPx()
                )

                // Smooth white logarithmic curve
                val curvePath = Path()
                val steps = 128
                for (i in 0..steps) {
                    val t = i.toDouble() / steps.toDouble()
                    val sp = ClipSpeedCurveService.evaluateSpeedAt(safeCurve, t)
                    val yn = ClipSpeedCurveService.speedToYNorm(sp).toFloat()
                    val cx = padLeft + t.toFloat() * w
                    val cy = padTop + (1f - yn) * h
                    if (i == 0) curvePath.moveTo(cx, cy) else curvePath.lineTo(cx, cy)
                }
                drawPath(
                    path = curvePath,
                    color = Color.White,
                    style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )

                // Magenta/pink control dots with crisp white border rings
                var tooltipPos: Offset? = null
                var tooltipText: String? = null
                safeCurve.points.forEach { pt ->
                    val px = padLeft + pt.x * w
                    val yn = ClipSpeedCurveService.speedToYNorm(pt.speed.toDouble()).toFloat()
                    val py = padTop + (1f - yn) * h
                    val isActive = pt.id == activePointId
                    val outerRadius = if (isActive) 8.dp.toPx() else 6.5.dp.toPx()
                    if (isActive) {
                        drawCircle(
                            color = SpeedPanelAccentPink.copy(alpha = 0.28f),
                            radius = 13.dp.toPx(),
                            center = Offset(px, py)
                        )
                        tooltipPos = Offset(px, py)
                        tooltipText = String.format(Locale.US, "%.2fx", pt.speed)
                    }
                    drawCircle(
                        color = SpeedPanelAccentPink,
                        radius = outerRadius,
                        center = Offset(px, py)
                    )
                    drawCircle(
                        color = Color.White,
                        radius = outerRadius,
                        center = Offset(px, py),
                        style = Stroke(width = if (isActive) 2.2.dp.toPx() else 1.7.dp.toPx())
                    )
                }

                // Floating pink speed readout callout above active dragged point
                if (tooltipPos != null && tooltipText != null) {
                    val tp = tooltipPos!!
                    val txt = tooltipText!!
                    val bubbleW = 54.dp.toPx()
                    val bubbleH = 22.dp.toPx()
                    val bx = (tp.x - bubbleW * 0.5f).coerceIn(
                        4.dp.toPx(),
                        size.width - bubbleW - 4.dp.toPx()
                    )
                    val by = (tp.y - 14.dp.toPx() - bubbleH - 4.dp.toPx()).coerceAtLeast(3.dp.toPx())

                    drawRoundRect(
                        color = SpeedPanelAccentPink,
                        topLeft = Offset(bx, by),
                        size = Size(bubbleW, bubbleH),
                        cornerRadius = CornerRadius(bubbleH * 0.5f, bubbleH * 0.5f)
                    )
                    val ptrX = tp.x.coerceIn(bx + 10.dp.toPx(), bx + bubbleW - 10.dp.toPx())
                    val pointerPath = Path().apply {
                        moveTo(ptrX - 4.5.dp.toPx(), by + bubbleH - 1f)
                        lineTo(ptrX + 4.5.dp.toPx(), by + bubbleH - 1f)
                        lineTo(ptrX, by + bubbleH + 4.5.dp.toPx())
                        close()
                    }
                    drawPath(pointerPath, color = SpeedPanelAccentPink)

                    val textPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.WHITE
                        textSize = 11.sp.toPx()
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

        // Right: Vertical scrollable strip of speed curve preset cards
        Column(
            modifier = Modifier
                .width(74.dp)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .testTag("speed_preset_strip"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            allPresets.forEach { preset ->
                val isSelected = safeCurve.preset == preset
                val presetData = remember(preset) {
                    ClipSpeedCurveService.presetCurve(preset)
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            if (safeCurve.preset != preset || safeCurve.points != presetData.points) {
                                onRecordUndoSnapshot(safeCurve)
                                activePointId = null
                                onUpdateCurve(presetData)
                            }
                        }
                        .testTag("speed_preset_${preset.name.lowercase(Locale.US)}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSelected) Color(0xFF231820) else SpeedPanelSurface)
                            .border(
                                width = if (isSelected) 1.8.dp else 1.dp,
                                color = if (isSelected) SpeedPanelAccentPink else SpeedPanelBorder,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .padding(horizontal = 6.dp, vertical = 7.dp)
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val padX = 3.dp.toPx()
                            val padY = 3.dp.toPx()
                            val w = (size.width - padX * 2f).coerceAtLeast(1f)
                            val h = (size.height - padY * 2f).coerceAtLeast(1f)

                            // Subtle 1x baseline
                            drawLine(
                                color = SpeedPanelGrid.copy(alpha = 0.65f),
                                start = Offset(padX, padY + h * 0.5f),
                                end = Offset(padX + w, padY + h * 0.5f),
                                strokeWidth = 0.8.dp.toPx()
                            )

                            val path = Path()
                            val steps = 36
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
                                color = if (isSelected) Color.White else Color(0xFFD5D9E2),
                                style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )

                            presetData.points.forEachIndexed { idx, pt ->
                                val px = padX + pt.x * w
                                val yn = ClipSpeedCurveService.speedToYNorm(pt.speed.toDouble()).toFloat()
                                val py = padY + (1f - yn) * h
                                val isEndpoint = idx == 0 || idx == presetData.points.lastIndex
                                drawCircle(
                                    color = if (isSelected || !isEndpoint) SpeedPanelAccentPink else Color.White,
                                    radius = if (isEndpoint) 2.2.dp.toPx() else 2.dp.toPx(),
                                    center = Offset(px, py)
                                )
                            }
                        }
                    }
                    Text(
                        text = preset.label,
                        color = if (isSelected) Color.White else SpeedPanelTextMuted,
                        fontFamily = InterFont,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
