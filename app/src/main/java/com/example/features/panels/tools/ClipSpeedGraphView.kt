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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.ClipSpeedCurveData
import com.example.core.model.ClipSpeedPoint
import com.example.core.model.ClipSpeedPreset
import com.example.core.model.SpeedCurveCategory
import com.example.core.service.ClipSpeedCurveService
import com.example.ui.theme.InterFont
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.roundToInt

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

private val REMAP_GRID_TICKS = listOf(
    1.0 to "100%",
    0.5 to "50%",
    0.0 to "0%"
)

private enum class SpeedGraphDragTarget {
    PLAYHEAD,
    POINT,
    TANGENT_IN,
    TANGENT_OUT
}

/**
 * Interactive clip speed & time-remap curve editor inside the existing Speed -> Curve panel:
 *  - Preserves the app's existing dark matte panel, pink accents, and vertical preset strip
 *  - Supports BOTH traditional log-scale speed-rate curves (0.1x..10x) AND all reference-video
 *    cubic Bezier time-remap presets (Direct, Reverse, Smooth rev, Boomerang, Ping-pong, Rewind,
 *    Speed ramp, Slow down, Speed up, Pulse, Impact, Replay, Freeze, Stutter)
 *  - Diamond control nodes + draggable Bezier tangent handle lines (`●- - -◆- - -●`) on the
 *    selected point, matching the control interaction style of the reference video
 *  - Diagonal hatched fill under reverse (negative-slope) segments for clear visual feedback
 */
@Composable
fun ClipSpeedGraphView(
    curve: ClipSpeedCurveData,
    category: SpeedCurveCategory = SpeedCurveCategory.SPEED,
    activePreset: ClipSpeedPreset = ClipSpeedPreset.NONE,
    savedCurves: Map<ClipSpeedPreset, ClipSpeedCurveData> = emptyMap(),
    playheadX: Float,
    onPlayheadXChange: (Float) -> Unit,
    onUpdateCurve: (ClipSpeedCurveData) -> Unit,
    onSelectPreset: (ClipSpeedPreset) -> Unit = {},
    onBeginCurveEdit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val safeCurve = remember(curve) { ClipSpeedCurveService.normalize(curve) }
    val latestCurve by rememberUpdatedState(safeCurve)
    val latestOnUpdate by rememberUpdatedState(onUpdateCurve)
    val latestOnPlayhead by rememberUpdatedState(onPlayheadXChange)
    val latestOnBeginEdit by rememberUpdatedState(onBeginCurveEdit)

    var selectedPointId by remember(category) {
        mutableStateOf(
            if (safeCurve.points.size > 2) safeCurve.points[safeCurve.points.size / 2].id else null
        )
    }
    var activeDragTarget by remember(category) { mutableStateOf<SpeedGraphDragTarget?>(null) }

    val allPresets = remember(category) {
        ClipSpeedCurveService.presetsForCategory(category)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .fillMaxHeight(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left: Main interactive curve editor canvas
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
                            val padLeft = 38.dp.toPx()
                            val padRight = 16.dp.toPx()
                            val padTop = 30.dp.toPx()
                            val padBottom = 18.dp.toPx()
                            val w = (size.width - padLeft - padRight).coerceAtLeast(1f)
                            val h = (size.height - padTop - padBottom).coerceAtLeast(1f)

                            val cur = latestCurve
                            val hitRadius = 26.dp.toPx()
                            var grabbedId: String? = null
                            var dragTarget = SpeedGraphDragTarget.PLAYHEAD

                            // 1) Check selected point's Bezier tangent handles first (only on time-remap curves)
                            val selId = selectedPointId
                            if (cur.isTimeRemap && selId != null) {
                                val selIdx = cur.points.indexOfFirst { it.id == selId }
                                if (selIdx != -1) {
                                    val pt = cur.points[selIdx]
                                    val px = padLeft + pt.x * w
                                    val pyNorm = ClipSpeedCurveService.pointYNorm(pt, isTimeRemap = true).toFloat()
                                    val py = padTop + (1f - pyNorm) * h

                                    var bestHandleDist = hitRadius
                                    if (selIdx > 0) {
                                        val hx = px + pt.inTangentDx * w
                                        val hy = py - pt.inTangentDy * h
                                        val d = hypot(down.position.x - hx, down.position.y - hy)
                                        if (d < bestHandleDist) {
                                            bestHandleDist = d
                                            grabbedId = pt.id
                                            dragTarget = SpeedGraphDragTarget.TANGENT_IN
                                        }
                                    }
                                    if (selIdx < cur.points.lastIndex) {
                                        val hx = px + pt.outTangentDx * w
                                        val hy = py - pt.outTangentDy * h
                                        val d = hypot(down.position.x - hx, down.position.y - hy)
                                        if (d < bestHandleDist) {
                                            bestHandleDist = d
                                            grabbedId = pt.id
                                            dragTarget = SpeedGraphDragTarget.TANGENT_OUT
                                        }
                                    }
                                }
                            }

                            // 2) If no handle grabbed, hit-test diamond control nodes
                            if (grabbedId == null) {
                                var bestDist = hitRadius
                                for (pt in cur.points) {
                                    val px = padLeft + pt.x * w
                                    val yNorm = ClipSpeedCurveService.pointYNorm(pt, cur.isTimeRemap).toFloat()
                                    val py = padTop + (1f - yNorm) * h
                                    val d = hypot(down.position.x - px, down.position.y - py)
                                    if (d < bestDist) {
                                        bestDist = d
                                        grabbedId = pt.id
                                        dragTarget = SpeedGraphDragTarget.POINT
                                    }
                                }
                            }

                            var recordedSnapshot = false
                            if (grabbedId != null) {
                                selectedPointId = grabbedId
                                activeDragTarget = dragTarget
                                if (dragTarget == SpeedGraphDragTarget.POINT) {
                                    val grabbedPt = cur.points.firstOrNull { it.id == grabbedId }
                                    if (grabbedPt != null) {
                                        latestOnPlayhead(grabbedPt.x)
                                    }
                                }
                            } else {
                                activeDragTarget = SpeedGraphDragTarget.PLAYHEAD
                                latestOnPlayhead(((down.position.x - padLeft) / w).coerceIn(0f, 1f))
                            }
                            down.consume()

                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull() ?: break
                                if (!change.pressed) {
                                    activeDragTarget = null
                                    break
                                }
                                val pos = change.position
                                val nx = ((pos.x - padLeft) / w).coerceIn(0f, 1f)
                                val ny = ((pos.y - padTop) / h).coerceIn(0f, 1f)
                                val targetId = grabbedId

                                when (dragTarget) {
                                    SpeedGraphDragTarget.TANGENT_IN,
                                    SpeedGraphDragTarget.TANGENT_OUT -> if (targetId != null) {
                                        val cNow = latestCurve
                                        val pt = cNow.points.firstOrNull { it.id == targetId }
                                        if (pt != null) {
                                            if (!recordedSnapshot) {
                                                latestOnBeginEdit()
                                                recordedSnapshot = true
                                            }
                                            val px = padLeft + pt.x * w
                                            val pyNorm = ClipSpeedCurveService.pointYNorm(pt, cNow.isTimeRemap).toFloat()
                                            val py = padTop + (1f - pyNorm) * h
                                            val rawDx = (pos.x - px) / w
                                            val rawDy = (py - pos.y) / h
                                            val next = ClipSpeedCurveService.updateTangent(
                                                curve = cNow,
                                                pointId = targetId,
                                                isInHandle = dragTarget == SpeedGraphDragTarget.TANGENT_IN,
                                                newDx = rawDx,
                                                newDy = rawDy
                                            )
                                            latestOnUpdate(next)
                                        }
                                    }

                                    SpeedGraphDragTarget.POINT -> if (targetId != null) {
                                        val cNow = latestCurve
                                        if (!recordedSnapshot) {
                                            latestOnBeginEdit()
                                            recordedSnapshot = true
                                        }
                                        val nextCurve = if (cNow.isTimeRemap) {
                                            ClipSpeedCurveService.moveRemapPoint(
                                                cNow, targetId, nx, (1f - ny).coerceIn(0f, 1f)
                                            )
                                        } else {
                                            val nextSpeed = ClipSpeedCurveService
                                                .yNormToSpeed((1f - ny).toDouble())
                                                .toFloat()
                                            ClipSpeedCurveService.movePoint(cNow, targetId, nx, nextSpeed)
                                        }
                                        val moved = nextCurve.points.firstOrNull { it.id == targetId }
                                        if (moved != null) {
                                            latestOnPlayhead(moved.x)
                                        }
                                        latestOnUpdate(nextCurve)
                                    }

                                    SpeedGraphDragTarget.PLAYHEAD -> {
                                        latestOnPlayhead(nx)
                                    }
                                }
                                change.consume()
                            }
                        }
                    }
            ) {
                val padLeft = 38.dp.toPx()
                val padRight = 16.dp.toPx()
                val padTop = 30.dp.toPx()
                val padBottom = 18.dp.toPx()
                val w = (size.width - padLeft - padRight).coerceAtLeast(1f)
                val h = (size.height - padTop - padBottom).coerceAtLeast(1f)
                val bottomY = padTop + h

                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx()), 0f)
                val handleDashEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()), 0f)
                val labelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.argb(175, 166, 173, 186)
                    textSize = 9.5.sp.toPx()
                    textAlign = android.graphics.Paint.Align.RIGHT
                }

                // Subtle vertical gridlines (quarter steps)
                for (i in 1..3) {
                    val vx = padLeft + (i / 4f) * w
                    drawLine(
                        color = SpeedPanelGrid.copy(alpha = 0.35f),
                        start = Offset(vx, padTop),
                        end = Offset(vx, bottomY),
                        strokeWidth = 0.8.dp.toPx(),
                        pathEffect = dashEffect
                    )
                }

                // Horizontal gridlines & labels
                if (safeCurve.isTimeRemap) {
                    REMAP_GRID_TICKS.forEach { (valNorm, label) ->
                        val gy = padTop + (1f - valNorm.toFloat()) * h
                        drawLine(
                            color = SpeedPanelGrid.copy(alpha = if (valNorm == 0.5) 0.8f else 0.55f),
                            start = Offset(padLeft, gy),
                            end = Offset(padLeft + w, gy),
                            strokeWidth = 0.9.dp.toPx(),
                            pathEffect = dashEffect
                        )
                        drawContext.canvas.nativeCanvas.drawText(
                            label,
                            padLeft - 6.dp.toPx(),
                            gy + 3.5.dp.toPx(),
                            labelPaint
                        )
                    }
                    // Subtle diagonal 1x reference line for time-remap curves
                    drawLine(
                        color = SpeedPanelGrid.copy(alpha = 0.45f),
                        start = Offset(padLeft, bottomY),
                        end = Offset(padLeft + w, padTop),
                        strokeWidth = 0.9.dp.toPx(),
                        pathEffect = dashEffect
                    )
                } else {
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
                }

                // Sample curve points + track forward vs reverse (negative slope) segments
                val steps = 128
                val xs = FloatArray(steps + 1)
                val ys = FloatArray(steps + 1)
                val isReverse = BooleanArray(steps + 1)
                val curvePath = Path()
                val fullFillPath = Path()
                val reverseFillPath = Path()

                for (i in 0..steps) {
                    val t = i.toDouble() / steps.toDouble()
                    val yn = if (safeCurve.isTimeRemap) {
                        ClipSpeedCurveService.evaluateFrameProgress(safeCurve, t).toFloat()
                    } else {
                        val sp = ClipSpeedCurveService.evaluateSpeedAt(safeCurve, t)
                        ClipSpeedCurveService.speedToYNorm(sp).toFloat()
                    }
                    val cx = padLeft + t.toFloat() * w
                    val cy = padTop + (1f - yn) * h
                    xs[i] = cx
                    ys[i] = cy
                    isReverse[i] = safeCurve.isTimeRemap &&
                        ClipSpeedCurveService.evaluateFrameSlope(safeCurve, t) < -0.02
                    if (i == 0) {
                        curvePath.moveTo(cx, cy)
                        fullFillPath.moveTo(cx, bottomY)
                        fullFillPath.lineTo(cx, cy)
                    } else {
                        curvePath.lineTo(cx, cy)
                        fullFillPath.lineTo(cx, cy)
                    }
                }
                fullFillPath.lineTo(xs[steps], bottomY)
                fullFillPath.close()

                // Soft translucent area fill under forward curve (matching existing dark panel style)
                drawPath(
                    path = fullFillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            SpeedPanelAccentPink.copy(alpha = 0.22f),
                            SpeedPanelAccentPink.copy(alpha = 0.03f)
                        ),
                        startY = padTop,
                        endY = bottomY
                    )
                )

                // Subtle diagonal hatched fill under reverse (negative-speed) segments
                if (safeCurve.isTimeRemap) {
                    var segStart = -1
                    for (i in 0..steps) {
                        if (isReverse[i] && segStart == -1) segStart = i
                        val closing = segStart != -1 && (!isReverse[i] || i == steps)
                        if (closing) {
                            val endIdx = if (isReverse[i]) i else (i - 1).coerceAtLeast(segStart)
                            if (endIdx > segStart) {
                                reverseFillPath.moveTo(xs[segStart], bottomY)
                                for (k in segStart..endIdx) {
                                    reverseFillPath.lineTo(xs[k], ys[k])
                                }
                                reverseFillPath.lineTo(xs[endIdx], bottomY)
                                reverseFillPath.close()
                            }
                            segStart = -1
                        }
                    }
                    if (!reverseFillPath.isEmpty) {
                        clipPath(reverseFillPath) {
                            val spacing = 6.dp.toPx()
                            val span = h + w
                            var ox = -h
                            while (ox < span) {
                                drawLine(
                                    color = SpeedPanelAccentPink.copy(alpha = 0.40f),
                                    start = Offset(padLeft + ox, bottomY),
                                    end = Offset(padLeft + ox + h, padTop),
                                    strokeWidth = 1.1.dp.toPx()
                                )
                                ox += spacing
                            }
                        }
                    }
                }

                // Vertical white playhead line spanning the entire graph height
                val phX = padLeft + playheadX.coerceIn(0f, 1f) * w
                drawLine(
                    color = Color.White.copy(alpha = 0.85f),
                    start = Offset(phX, 0f),
                    end = Offset(phX, size.height),
                    strokeWidth = 1.3.dp.toPx()
                )

                // Smooth crisp white curve stroke
                drawPath(
                    path = curvePath,
                    color = Color.White,
                    style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )

                // Selected node's Bezier tangent handle lines + circular dots (●- - -◆- - -●)
                val selIdx = safeCurve.points.indexOfFirst { it.id == selectedPointId }
                if (safeCurve.isTimeRemap && selIdx != -1) {
                    val pt = safeCurve.points[selIdx]
                    val px = padLeft + pt.x * w
                    val pyNorm = ClipSpeedCurveService.pointYNorm(pt, isTimeRemap = true).toFloat()
                    val py = padTop + (1f - pyNorm) * h

                    if (selIdx > 0) {
                        val hx = px + pt.inTangentDx * w
                        val hy = py - pt.inTangentDy * h
                        drawLine(
                            color = Color.White.copy(alpha = 0.8f),
                            start = Offset(px, py),
                            end = Offset(hx, hy),
                            strokeWidth = 1.3.dp.toPx(),
                            pathEffect = handleDashEffect
                        )
                        val isActiveHandle = activeDragTarget == SpeedGraphDragTarget.TANGENT_IN
                        drawCircle(
                            color = SpeedPanelAccentPink,
                            radius = if (isActiveHandle) 6.5.dp.toPx() else 5.2.dp.toPx(),
                            center = Offset(hx, hy)
                        )
                        drawCircle(
                            color = Color.White,
                            radius = if (isActiveHandle) 6.5.dp.toPx() else 5.2.dp.toPx(),
                            center = Offset(hx, hy),
                            style = Stroke(width = 1.6.dp.toPx())
                        )
                    }
                    if (selIdx < safeCurve.points.lastIndex) {
                        val hx = px + pt.outTangentDx * w
                        val hy = py - pt.outTangentDy * h
                        drawLine(
                            color = Color.White.copy(alpha = 0.8f),
                            start = Offset(px, py),
                            end = Offset(hx, hy),
                            strokeWidth = 1.3.dp.toPx(),
                            pathEffect = handleDashEffect
                        )
                        val isActiveHandle = activeDragTarget == SpeedGraphDragTarget.TANGENT_OUT
                        drawCircle(
                            color = SpeedPanelAccentPink,
                            radius = if (isActiveHandle) 6.5.dp.toPx() else 5.2.dp.toPx(),
                            center = Offset(hx, hy)
                        )
                        drawCircle(
                            color = Color.White,
                            radius = if (isActiveHandle) 6.5.dp.toPx() else 5.2.dp.toPx(),
                            center = Offset(hx, hy),
                            style = Stroke(width = 1.6.dp.toPx())
                        )
                    }
                }

                // Diamond control nodes (◆) matching the reference video interaction style
                var tooltipPos: Offset? = null
                var tooltipText: String? = null
                safeCurve.points.forEach { pt ->
                    val px = padLeft + pt.x * w
                    val yn = ClipSpeedCurveService.pointYNorm(pt, safeCurve.isTimeRemap).toFloat()
                    val py = padTop + (1f - yn) * h
                    val isSelected = pt.id == selectedPointId
                    val isActivelyDragged = isSelected && activeDragTarget != null &&
                        activeDragTarget != SpeedGraphDragTarget.PLAYHEAD
                    val dRadius = if (isSelected) 7.5.dp.toPx() else 5.8.dp.toPx()

                    if (isActivelyDragged) {
                        drawCircle(
                            color = SpeedPanelAccentPink.copy(alpha = 0.25f),
                            radius = 13.dp.toPx(),
                            center = Offset(px, py)
                        )
                        tooltipPos = Offset(px, py)
                        tooltipText = if (safeCurve.isTimeRemap) {
                            val pct = ((pt.frameProgress ?: pt.x) * 100f).roundToInt()
                            "$pct%"
                        } else {
                            String.format(Locale.US, "%.2fx", pt.speed)
                        }
                    }

                    drawDiamondNode(
                        center = Offset(px, py),
                        halfSize = dRadius,
                        fillColor = if (isSelected) SpeedPanelAccentPink else Color.White,
                        strokeColor = if (isSelected) Color.White else SpeedPanelBg,
                        strokeWidthPx = if (isSelected) 2.dp.toPx() else 1.2.dp.toPx()
                    )
                }

                // Floating pink readout callout above active dragged diamond node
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

        // Right: Vertical scrollable strip containing existing + all 14 video curve presets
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
                val isSelected = activePreset == preset
                val presetData = remember(preset, savedCurves) {
                    savedCurves[preset]?.let { ClipSpeedCurveService.normalize(it) }
                        ?: ClipSpeedCurveService.presetCurve(preset)
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            if (activePreset != preset) {
                                // Auto-select an interior diamond node on multi-point presets so handles appear immediately
                                selectedPointId = presetData.points.getOrNull(presetData.points.size / 2)?.id
                                activeDragTarget = null
                                onSelectPreset(preset)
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
                            val bottomY = padY + h

                            // Baseline
                            if (presetData.isTimeRemap) {
                                drawLine(
                                    color = SpeedPanelGrid.copy(alpha = 0.5f),
                                    start = Offset(padX, bottomY),
                                    end = Offset(padX + w, padY),
                                    strokeWidth = 0.8.dp.toPx()
                                )
                            } else {
                                drawLine(
                                    color = SpeedPanelGrid.copy(alpha = 0.65f),
                                    start = Offset(padX, padY + h * 0.5f),
                                    end = Offset(padX + w, padY + h * 0.5f),
                                    strokeWidth = 0.8.dp.toPx()
                                )
                            }

                            val path = Path()
                            val fillPath = Path()
                            val steps = 36
                            for (i in 0..steps) {
                                val t = i.toDouble() / steps.toDouble()
                                val yn = if (presetData.isTimeRemap) {
                                    ClipSpeedCurveService.evaluateFrameProgress(presetData, t).toFloat()
                                } else {
                                    val sp = ClipSpeedCurveService.evaluateSpeedAt(presetData, t)
                                    ClipSpeedCurveService.speedToYNorm(sp).toFloat()
                                }
                                val cx = padX + t.toFloat() * w
                                val cy = padY + (1f - yn) * h
                                if (i == 0) {
                                    path.moveTo(cx, cy)
                                    fillPath.moveTo(cx, bottomY)
                                    fillPath.lineTo(cx, cy)
                                } else {
                                    path.lineTo(cx, cy)
                                    fillPath.lineTo(cx, cy)
                                }
                            }
                            fillPath.lineTo(padX + w, bottomY)
                            fillPath.close()

                            if (presetData.isTimeRemap) {
                                drawPath(
                                    path = fillPath,
                                    color = SpeedPanelAccentPink.copy(alpha = if (isSelected) 0.24f else 0.10f)
                                )
                            }

                            drawPath(
                                path = path,
                                color = if (isSelected) Color.White else Color(0xFFD5D9E2),
                                style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )

                            presetData.points.forEachIndexed { idx, pt ->
                                val px = padX + pt.x * w
                                val yn = ClipSpeedCurveService.pointYNorm(pt, presetData.isTimeRemap).toFloat()
                                val py = padY + (1f - yn) * h
                                val isEndpoint = idx == 0 || idx == presetData.points.lastIndex
                                drawDiamondNode(
                                    center = Offset(px, py),
                                    halfSize = if (isEndpoint) 2.2.dp.toPx() else 1.9.dp.toPx(),
                                    fillColor = if (isSelected || !isEndpoint) SpeedPanelAccentPink else Color.White,
                                    strokeColor = SpeedPanelBg,
                                    strokeWidthPx = 0.5.dp.toPx()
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

private fun DrawScope.drawDiamondNode(
    center: Offset,
    halfSize: Float,
    fillColor: Color,
    strokeColor: Color,
    strokeWidthPx: Float
) {
    val diamond = Path().apply {
        moveTo(center.x, center.y - halfSize)
        lineTo(center.x + halfSize, center.y)
        lineTo(center.x, center.y + halfSize)
        lineTo(center.x - halfSize, center.y)
        close()
    }
    drawPath(path = diamond, color = fillColor)
    if (strokeWidthPx > 0f) {
        drawPath(
            path = diamond,
            color = strokeColor,
            style = Stroke(width = strokeWidthPx, join = StrokeJoin.Miter)
        )
    }
}
