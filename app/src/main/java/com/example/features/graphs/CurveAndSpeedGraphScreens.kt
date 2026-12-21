package com.example.features.graphs

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.model.BezierControlPoint
import com.example.core.model.CurvePreset
import com.example.core.model.GraphEditorState
import com.example.core.model.SpeedGraphEditorState
import com.example.core.model.SpeedGraphPreset
import com.example.core.service.BezierCurveService
import com.example.core.service.PlaybackClockService
import com.example.core.service.SpeedGraphCalculationService
import com.example.features.panels.tools.drawFourWayArrowHandle
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette
import com.example.ui.theme.S5Green
import com.example.ui.theme.S5Red
import kotlinx.coroutines.isActive
import kotlin.math.hypot

/**
 * Full-screen/overlay Value Graph Editor unified with the bottom panel style:
 * - Dark card, crisp white rounded outer border, uniform subtle grid
 * - Bold white "Value Graph" label inside top-left
 * - Bold red curve (#FF2A1A), solid red endpoints, solid red tangent arms
 * - Draggable red circular handles with 4 diagonal red mini-arrows
 */
@Composable
fun CurveGraphEditorOverlay(
    state: GraphEditorState,
    onUpdateHandles: (BezierControlPoint, BezierControlPoint) -> Unit,
    onSelectPreset: (CurvePreset) -> Unit,
    onReset: () -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)
    val palette = LocalS5Palette.current
    val graphOuterBg = Color(0xFF141820)
    val graphCardBg = Color(0xFF1A1E26)
    val graphGridLine = Color(0x16FFFFFF)
    val graphRed = Color(0xFFFF2A1A)
    val graphWhite = Color(0xFFF3F5F8)

    var showPresets by remember { mutableStateOf(false) }
    var activeHandle by remember { mutableStateOf(0) } // 1 or 2

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.scrim)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(graphOuterBg)
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(20.dp))
                .clickable(enabled = false) {}
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Value Graph",
                    color = graphWhite,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
                Text(
                    text = "P1(${"%.2f".format(state.draftCurve.controlPoint1.x)}, ${"%.2f".format(state.draftCurve.controlPoint1.y)})  " +
                        "P2(${"%.2f".format(state.draftCurve.controlPoint2.x)}, ${"%.2f".format(state.draftCurve.controlPoint2.y)})",
                    color = Color(0xFFB4BCC8),
                    fontFamily = JetBrainsMonoFont,
                    fontSize = 11.sp
                )
            }

            // Interactive Value Graph Canvas
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(248.dp)
                    .pointerInput(state.draftCurve) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                val padX = 22.dp.toPx()
                                val padY = 20.dp.toPx()
                                val w = (size.width - padX * 2).coerceAtLeast(1f)
                                val h = (size.height - padY * 2).coerceAtLeast(1f)
                                val p1 = Offset(padX + state.draftCurve.controlPoint1.x * w, padY + (1f - state.draftCurve.controlPoint1.y) * h)
                                val p2 = Offset(padX + state.draftCurve.controlPoint2.x * w, padY + (1f - state.draftCurve.controlPoint2.y) * h)
                                val d1 = hypot(offset.x - p1.x, offset.y - p1.y)
                                val d2 = hypot(offset.x - p2.x, offset.y - p2.y)
                                activeHandle = if (d1 <= d2) 1 else 2
                            },
                            onDragEnd = { activeHandle = 0 },
                            onDragCancel = { activeHandle = 0 }
                        ) { change, _ ->
                            change.consume()
                            val padX = 22.dp.toPx()
                            val padY = 20.dp.toPx()
                            val w = (size.width - padX * 2).coerceAtLeast(1f)
                            val h = (size.height - padY * 2).coerceAtLeast(1f)
                            val nx = ((change.position.x - padX) / w).coerceIn(0f, 1f)
                            val ny = (1f - (change.position.y - padY) / h).coerceIn(0f, 1f)
                            val updatedPt = BezierControlPoint(nx, ny)
                            if (activeHandle == 1) {
                                onUpdateHandles(updatedPt, state.draftCurve.controlPoint2)
                            } else if (activeHandle == 2) {
                                onUpdateHandles(state.draftCurve.controlPoint1, updatedPt)
                            }
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val padX = 22.dp.toPx()
                    val padY = 20.dp.toPx()
                    val w = size.width - padX * 2
                    val h = size.height - padY * 2
                    val cornerPx = 14.dp.toPx()

                    drawRoundRect(
                        color = graphCardBg,
                        topLeft = Offset(padX, padY),
                        size = androidx.compose.ui.geometry.Size(w, h),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(cornerPx, cornerPx)
                    )

                    val clipRectPath = Path().apply {
                        addRoundRect(
                            androidx.compose.ui.geometry.RoundRect(
                                left = padX,
                                top = padY,
                                right = padX + w,
                                bottom = padY + h,
                                radiusX = cornerPx,
                                radiusY = cornerPx
                            )
                        )
                    }
                    clipPath(clipRectPath) {
                        for (i in 1 until 12) {
                            val x = padX + (w / 12f) * i
                            drawLine(graphGridLine, Offset(x, padY), Offset(x, padY + h), 0.9.dp.toPx())
                        }
                        for (j in 1 until 7) {
                            val y = padY + (h / 7f) * j
                            drawLine(graphGridLine, Offset(padX, y), Offset(padX + w, y), 0.9.dp.toPx())
                        }
                    }

                    drawRoundRect(
                        color = graphWhite,
                        topLeft = Offset(padX, padY),
                        size = androidx.compose.ui.geometry.Size(w, h),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(cornerPx, cornerPx),
                        style = Stroke(width = 2.6.dp.toPx())
                    )

                    val p0 = Offset(padX, padY + h)
                    val p3 = Offset(padX + w, padY)
                    val p1 = Offset(padX + state.draftCurve.controlPoint1.x * w, padY + (1f - state.draftCurve.controlPoint1.y) * h)
                    val p2 = Offset(padX + state.draftCurve.controlPoint2.x * w, padY + (1f - state.draftCurve.controlPoint2.y) * h)

                    // Solid red tangent arms
                    drawLine(graphRed, p0, p1, strokeWidth = 3.6.dp.toPx(), cap = StrokeCap.Round)
                    drawLine(graphRed, p3, p2, strokeWidth = 3.6.dp.toPx(), cap = StrokeCap.Round)

                    // Bold red cubic Bezier curve
                    val curvePath = Path()
                    val steps = 72
                    for (i in 0..steps) {
                        val t = i.toFloat() / steps.toFloat()
                        val eval = BezierCurveService.evaluate(t, state.draftCurve)
                        val cx = padX + t * w
                        val cy = padY + (1f - eval.progress) * h
                        if (i == 0) curvePath.moveTo(cx, cy) else curvePath.lineTo(cx, cy)
                    }
                    drawPath(curvePath, color = graphRed, style = Stroke(width = 3.6.dp.toPx(), cap = StrokeCap.Round))

                    // Solid red endpoints
                    drawCircle(graphRed, radius = 8.dp.toPx(), center = p0)
                    drawCircle(graphRed, radius = 8.dp.toPx(), center = p3)

                    // 4-way red arrow handles
                    drawFourWayArrowHandle(p1, activeHandle == 1, graphRed)
                    drawFourWayArrowHandle(p2, activeHandle == 2, graphRed)
                }

                Text(
                    text = "Value\nGraph",
                    color = graphWhite,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 20.sp,
                    lineHeight = 21.sp,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 36.dp, top = 32.dp)
                )
            }

            // Bottom row: [Reset]  [Preset Dropdown]  [Confirm ✓]
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onReset,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(graphCardBg)
                        .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(10.dp))
                ) {
                    Icon(Icons.Rounded.Refresh, stringResource(R.string.action_reset), tint = graphWhite)
                }

                Box {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(graphCardBg)
                            .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
                            .clickable { showPresets = true }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(state.draftPreset.label, color = graphWhite, fontWeight = FontWeight.SemiBold)
                        Icon(Icons.Rounded.ArrowDropDown, null, tint = graphWhite)
                    }
                    DropdownMenu(
                        expanded = showPresets,
                        onDismissRequest = { showPresets = false },
                        modifier = Modifier.background(graphCardBg)
                    ) {
                        CurvePreset.entries.forEach { preset ->
                            DropdownMenuItem(
                                text = {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        if (preset == state.draftPreset) {
                                            Icon(Icons.Rounded.Check, null, tint = graphRed)
                                        }
                                        Text(preset.label, color = graphWhite)
                                    }
                                },
                                onClick = {
                                    showPresets = false
                                    onSelectPreset(preset)
                                }
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onConfirm,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(graphRed)
                        .testTag("curve_confirm_button")
                ) {
                    Icon(Icons.Rounded.Check, stringResource(R.string.action_apply), tint = Color.White)
                }
            }
        }
    }
}

/**
 * Dedicated Point-Based Speed Graph Editor matching file_00000000da0082089e707a884b778529.png
 * and Speed Graph.txt:
 * - Default state: completely flat horizontal speed line at 1.0x
 * - Unlimited arbitrary intermediate points via "+ Add Point"
 * - Drag points vertically (speed) and horizontally (timing)
 * - Smooth Monotone Cubic Hermite curve with cumulative-integral progress preview!
 */
@Composable
fun SpeedGraphEditorScreen(
    state: SpeedGraphEditorState,
    onToggleAddPointMode: () -> Unit,
    onAddPoint: (Float, Float) -> Unit,
    onMovePoint: (String, Float, Float) -> Unit,
    onSelectPoint: (String?) -> Unit,
    onDeleteSelectedPoint: () -> Unit,
    onSelectPreset: (SpeedGraphPreset) -> Unit,
    onReset: () -> Unit,
    onApply: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val palette = LocalS5Palette.current
    var isPreviewing by remember { mutableStateOf(false) }
    var previewT by remember { mutableFloatStateOf(0f) }
    var draggingPointId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(isPreviewing) {
        if (isPreviewing) {
            previewT = 0f
            val durationNanos = 1_100_000_000L
            var startFrameNanos = 0L
            while (isActive && previewT < 1f) {
                withFrameNanos { frameNanos ->
                    if (startFrameNanos == 0L) startFrameNanos = frameNanos
                    previewT = PlaybackClockService.computeNormalizedProgress(
                        startFrameNanos = startFrameNanos,
                        currentFrameNanos = frameNanos,
                        durationNanos = durationNanos
                    ).toFloat()
                }
            }
            isPreviewing = false
        }
    }

    val previewProgress = remember(previewT, state.draftGraph) {
        SpeedGraphCalculationService.evaluate(previewT, state.draftGraph).cumulativeProgress
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.backgroundBrush)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header row matching reference
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.cd_close), tint = palette.textPrimary)
                }
                Icon(Icons.Rounded.Speed, null, tint = S5Red, modifier = Modifier.size(28.dp))
                Text(
                    text = stringResource(R.string.tool_speed_graph),
                    color = palette.textPrimary,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp
                )
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.textPrimary)
                    .clickable(onClick = onApply)
                    .testTag("speed_graph_apply_top"),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Check, stringResource(R.string.action_apply), tint = palette.onPrimaryAction)
            }
        }

        // Visual Film Strip Preview & Cumulative Progress Indicator
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(palette.cardSurface)
                .border(1.dp, palette.borderSubtle, RoundedCornerShape(16.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.canvasBackdrop),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                repeat(4) {
                    Image(
                        painter = painterResource(R.drawable.img_demo_scene),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.weight(1f).fillMaxSize()
                    )
                }
            }
            // Progress bar demonstrating actual cumulative speed integral P(t)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(palette.borderSubtle)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(previewProgress.coerceIn(0.01f, 1f))
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(S5Red)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("0.0s", color = palette.textMuted, fontFamily = JetBrainsMonoFont, fontSize = 11.sp)
                Text("Progress ${(previewProgress * 100).toInt()}%", color = palette.textPrimary, fontFamily = JetBrainsMonoFont, fontSize = 11.sp)
                Text("5.0s", color = palette.textMuted, fontFamily = JetBrainsMonoFont, fontSize = 11.sp)
            }
        }

        // Speed Graph Plotting Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(18.dp))
                .background(palette.cardSurface)
                .border(1.dp, palette.borderSubtle, RoundedCornerShape(18.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (state.isAddPointMode) "Tap graph to insert point" else "Speed (0.0x - ${state.draftGraph.maxSpeed}x)",
                    color = if (state.isAddPointMode) S5Green else palette.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (state.selectedPointId != null) {
                        IconButton(onClick = onDeleteSelectedPoint) {
                            Icon(Icons.Rounded.Delete, stringResource(R.string.action_delete_point), tint = S5Red)
                        }
                    }
                    Button(
                        onClick = onToggleAddPointMode,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (state.isAddPointMode) palette.effectAccent else palette.textPrimary,
                            contentColor = palette.onPrimaryAction
                        ),
                        modifier = Modifier.testTag("speed_graph_add_point")
                    ) {
                        Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (state.isAddPointMode) "Tap Graph" else "Add Point", fontSize = 12.sp)
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.canvasBackdrop)
                    .pointerInput(state.isAddPointMode, state.draftGraph) {
                        detectTapGestures { offset ->
                            val pad = 28f
                            val w = (size.width - pad * 2).coerceAtLeast(1f)
                            val h = (size.height - pad * 2).coerceAtLeast(1f)
                            val nx = ((offset.x - pad) / w).coerceIn(0.03f, 0.97f)
                            val nySpeed = (1f - (offset.y - pad) / h).coerceIn(0f, 1f) * state.draftGraph.maxSpeed
                            if (state.isAddPointMode) {
                                onAddPoint(nx, nySpeed)
                            } else {
                                // Select nearest point
                                val nearest = state.draftGraph.points.minByOrNull { pt ->
                                    val px = pad + pt.x * w
                                    val py = pad + (1f - pt.speed / state.draftGraph.maxSpeed) * h
                                    hypot(offset.x - px, offset.y - py)
                                }
                                onSelectPoint(nearest?.id)
                            }
                        }
                    }
                    .pointerInput(state.draftGraph) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                val pad = 28f
                                val w = (size.width - pad * 2).coerceAtLeast(1f)
                                val h = (size.height - pad * 2).coerceAtLeast(1f)
                                val hit = state.draftGraph.points.minByOrNull { pt ->
                                    val px = pad + pt.x * w
                                    val py = pad + (1f - pt.speed / state.draftGraph.maxSpeed) * h
                                    hypot(offset.x - px, offset.y - py)
                                }
                                if (hit != null) {
                                    draggingPointId = hit.id
                                    onSelectPoint(hit.id)
                                }
                            },
                            onDragEnd = { draggingPointId = null },
                            onDragCancel = { draggingPointId = null }
                        ) { change, _ ->
                            val id = draggingPointId ?: return@detectDragGestures
                            change.consume()
                            val pad = 28f
                            val w = (size.width - pad * 2).coerceAtLeast(1f)
                            val h = (size.height - pad * 2).coerceAtLeast(1f)
                            val nx = ((change.position.x - pad) / w).coerceIn(0.03f, 0.97f)
                            val speed = ((1f - (change.position.y - pad) / h).coerceIn(0f, 1f)) * state.draftGraph.maxSpeed
                            onMovePoint(id, nx, speed)
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val pad = 28f
                    val w = size.width - pad * 2
                    val h = size.height - pad * 2
                    val maxS = state.draftGraph.maxSpeed.coerceAtLeast(1f)

                    // Grid lines
                    for (i in 0..4) {
                        val x = pad + (w / 4f) * i
                        drawLine(palette.divider, Offset(x, pad), Offset(x, pad + h), 1.2f)
                    }
                    for (i in 0..3) {
                        val y = pad + (h / 3f) * i
                        val isDefault1x = i == 2
                        drawLine(
                            color = if (isDefault1x) palette.textSecondary.copy(alpha = 0.55f) else palette.divider,
                            start = Offset(pad, y),
                            end = Offset(pad + w, y),
                            strokeWidth = if (isDefault1x) 2f else 1.2f,
                            pathEffect = if (isDefault1x) PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f) else null
                        )
                    }

                    // Smooth monotone Hermite speed curve
                    val path = Path()
                    val steps = 80
                    for (i in 0..steps) {
                        val t = i.toFloat() / steps.toFloat()
                        val v = SpeedGraphCalculationService.evaluateSpeed(t, state.draftGraph)
                        val cx = pad + t * w
                        val cy = pad + (1f - (v / maxS).coerceIn(0f, 1f)) * h
                        if (i == 0) path.moveTo(cx, cy) else path.lineTo(cx, cy)
                    }
                    drawPath(path, color = S5Red, style = Stroke(width = 5f, cap = StrokeCap.Round))

                    // Playhead line during preview
                    val pxPlay = pad + previewT * w
                    drawLine(Color.White.copy(alpha = 0.7f), Offset(pxPlay, pad), Offset(pxPlay, pad + h), 2f)

                    // Fixed start/end boundary points at 1.0x
                    val yOne = pad + (1f - 1f / maxS) * h
                    drawCircle(S5Green, 10f, Offset(pad, yOne))
                    drawCircle(S5Green, 10f, Offset(pad + w, yOne))

                    // Intermediate draggable points
                    state.draftGraph.points.forEach { pt ->
                        val px = pad + pt.x * w
                        val py = pad + (1f - (pt.speed / maxS).coerceIn(0f, 1f)) * h
                        val selected = pt.id == state.selectedPointId
                        drawCircle(if (selected) S5Red else Color.White, radius = if (selected) 13f else 10f, center = Offset(px, py))
                        drawCircle(Color.White, radius = if (selected) 13f else 10f, center = Offset(px, py), style = Stroke(2.5f))
                    }
                }
            }
        }

        // Presets horizontal row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SpeedGraphPreset.entries.forEach { preset ->
                val selected = state.draftGraph.preset == preset
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) palette.textPrimary else palette.cardSurface)
                        .border(1.dp, if (selected) palette.textPrimary else palette.borderSubtle, RoundedCornerShape(12.dp))
                        .clickable { onSelectPreset(preset) }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = preset.label,
                        color = if (selected) palette.onPrimaryAction else palette.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // Bottom controls: [Reset]  [Preview]  [Apply]
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(onClick = onReset, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Refresh, null, tint = palette.textPrimary)
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.action_reset), color = palette.textPrimary)
            }
            OutlinedButton(onClick = { isPreviewing = true }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.PlayArrow, null, tint = palette.textPrimary)
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.action_preview), color = palette.textPrimary)
            }
            Button(
                onClick = onApply,
                colors = ButtonDefaults.buttonColors(containerColor = palette.textPrimary, contentColor = palette.onPrimaryAction),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Check, null)
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.action_apply))
            }
        }
    }
}
