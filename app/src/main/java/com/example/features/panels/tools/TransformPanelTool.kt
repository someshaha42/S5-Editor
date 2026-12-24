package com.example.features.panels.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.TransformMoveAxis
import com.example.core.model.TransformRotationAxis
import com.example.core.model.TransformState
import com.example.core.model.TransformToolTab
import com.example.core.service.SelectionService
import com.example.core.service.TransformDialService
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val TransformPanelBackdrop = Color(0xFF474C57)
private val TransformRailBg = Color(0xFF2B2F37)
private val TransformActiveTabBg = Color(0xFF191C22)
private val TransformReadoutBg = Color(0xFF2B2F37)
private val TransformAccentGold = Color(0xFFF6C334)
private val TransformInactiveIcon = Color(0xFFDDE1E8)
private val TransformHintText = Color(0xFFC9CED8)
private val TransformFrameColor = Color(0x88FFFFFF)

/**
 * Compact centered Transform Option Panel matching the Curve Graph panel's exact
 * outer safe margins, rounded card theme, right vertical 3-tab rail, and gesture exclusion:
 * 1. Move (X, Y trackpad + Z depth swipe + inline numeric entry)
 * 2. Rotate (3D X / Y / Z continuous circular dial)
 * 3. Scale (Uniform linked scrubber or independent X / Y dual scrubbers)
 */
@Composable
fun TransformPanelBody(
    transform: TransformState,
    activeTab: TransformToolTab,
    moveAxis: TransformMoveAxis,
    rotationAxis: TransformRotationAxis,
    isScaleLinked: Boolean,
    onSelectTab: (TransformToolTab) -> Unit,
    onSelectMoveAxis: (TransformMoveAxis) -> Unit,
    onSelectRotationAxis: (TransformRotationAxis) -> Unit,
    onToggleScaleLinked: () -> Unit,
    onUpdateTransform: (TransformState) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current

    // Match the exact compact centered layout & safe edge margins of CurveGraphPanelBody.
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.bgTop)
            .padding(start = 34.dp, end = 28.dp, top = 12.dp, bottom = 18.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .heightIn(max = 260.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(18.dp))
                .border(1.dp, palette.borderSubtle.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
                .background(TransformPanelBackdrop)
        ) {
            // Left: Active Transform Control Box
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .systemGestureExclusion()
            ) {
                when (activeTab) {
                    TransformToolTab.MOVE -> MoveTransformContent(
                        transform = transform,
                        moveAxis = moveAxis,
                        onSelectMoveAxis = onSelectMoveAxis,
                        onUpdateTransform = onUpdateTransform
                    )
                    TransformToolTab.ROTATE -> RotateTransformContent(
                        transform = transform,
                        rotationAxis = rotationAxis,
                        onSelectRotationAxis = onSelectRotationAxis,
                        onUpdateTransform = onUpdateTransform
                    )
                    TransformToolTab.SCALE -> ScaleTransformContent(
                        transform = transform,
                        isLinked = isScaleLinked,
                        onToggleLinked = onToggleScaleLinked,
                        onUpdateTransform = onUpdateTransform
                    )
                }
            }

            // Right: Vertical 3-Tab Rail (Move / Rotate / Scale) matching CurveGraphPanelBody
            Column(
                modifier = Modifier
                    .width(62.dp)
                    .fillMaxHeight()
                    .background(TransformRailBg)
                    .padding(horizontal = 6.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                TransformToolTab.entries.forEach { tab ->
                    val isSelected = activeTab == tab
                    val icon = when (tab) {
                        TransformToolTab.MOVE -> Icons.Rounded.OpenWith
                        TransformToolTab.ROTATE -> Icons.Rounded.Sync
                        TransformToolTab.SCALE -> Icons.Rounded.AspectRatio
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSelected) TransformActiveTabBg else Color.Transparent)
                            .then(
                                if (isSelected) {
                                    Modifier.border(1.dp, TransformAccentGold.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                                } else {
                                    Modifier
                                }
                            )
                            .semantics {
                                contentDescription = "${tab.label} tool"
                                selected = isSelected
                            }
                            .clickable(role = Role.Tab) { onSelectTab(tab) }
                            .testTag("transform_tab_${tab.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (isSelected) TransformAccentGold else TransformInactiveIcon,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            }
        }
    }
}

// ---- Tab 1: Move / Position (XY Trackpad + Z Depth) ----

@Composable
private fun MoveTransformContent(
    transform: TransformState,
    moveAxis: TransformMoveAxis,
    onSelectMoveAxis: (TransformMoveAxis) -> Unit,
    onUpdateTransform: (TransformState) -> Unit
) {
    val latestTransform by rememberUpdatedState(transform)
    val latestOnUpdate by rememberUpdatedState(onUpdateTransform)
    val latestAxis by rememberUpdatedState(moveAxis)
    var editingField by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp)
    ) {
        // Trackpad Canvas with subtle corner brackets (XY) or depth arrows (Z)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(moveAxis) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val t = latestTransform
                        if (latestAxis == TransformMoveAxis.XY) {
                            latestOnUpdate(
                                t.copy(
                                    positionX = t.positionX + dragAmount.x,
                                    positionY = t.positionY + dragAmount.y
                                )
                            )
                        } else {
                            // Drag up -> zoom closer (+Z), drag down -> move away (-Z)
                            val nextZ = (t.positionZ - dragAmount.y * 3.5f).coerceIn(-850f, 3000f)
                            latestOnUpdate(t.copy(positionZ = nextZ))
                        }
                    }
                }
                .testTag("transform_move_pad"),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val b = 14.dp.toPx()
                val stroke = 1.6.dp.toPx()
                val w = size.width
                val h = size.height
                // 4 subtle corner L-brackets matching the video
                drawLine(TransformFrameColor, Offset(0f, 0f), Offset(b, 0f), stroke)
                drawLine(TransformFrameColor, Offset(0f, 0f), Offset(0f, b), stroke)
                drawLine(TransformFrameColor, Offset(w - b, 0f), Offset(w, 0f), stroke)
                drawLine(TransformFrameColor, Offset(w, 0f), Offset(w, b), stroke)
                drawLine(TransformFrameColor, Offset(0f, h), Offset(b, h), stroke)
                drawLine(TransformFrameColor, Offset(0f, h - b), Offset(0f, h), stroke)
                drawLine(TransformFrameColor, Offset(w - b, h), Offset(w, h), stroke)
                drawLine(TransformFrameColor, Offset(w, h - b), Offset(w, h), stroke)

                if (moveAxis == TransformMoveAxis.Z) {
                    val cx = w * 0.5f
                    val triW = 14.dp.toPx()
                    val triH = 9.dp.toPx()
                    val upY = h * 0.30f
                    val downY = h * 0.72f
                    val upPath = Path().apply {
                        moveTo(cx, upY - triH * 0.5f)
                        lineTo(cx - triW, upY + triH * 0.5f)
                        lineTo(cx + triW, upY + triH * 0.5f)
                        close()
                    }
                    val downPath = Path().apply {
                        moveTo(cx, downY + triH * 0.5f)
                        lineTo(cx - triW, downY - triH * 0.5f)
                        lineTo(cx + triW, downY - triH * 0.5f)
                        close()
                    }
                    drawPath(upPath, color = Color(0x55191C22))
                    drawPath(downPath, color = Color(0x55191C22))
                }
            }

            Text(
                text = if (moveAxis == TransformMoveAxis.XY) {
                    "Swipe here to move layer"
                } else {
                    "Swipe here to adjust Z position"
                },
                color = TransformHintText,
                fontFamily = InterFont,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }

        // Top 3 Numeric Readout Pills: X | Y | Z
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NumericReadoutPill(
                value = transform.positionX,
                isActive = moveAxis == TransformMoveAxis.XY,
                isEditing = editingField == "X",
                contentDesc = "X position",
                onClick = {
                    if (moveAxis == TransformMoveAxis.XY) {
                        editingField = "X"
                    } else {
                        onSelectMoveAxis(TransformMoveAxis.XY)
                    }
                },
                onCommit = { v ->
                    editingField = null
                    onUpdateTransform(transform.copy(positionX = v))
                },
                modifier = Modifier.testTag("transform_pill_x")
            )
            NumericReadoutPill(
                value = transform.positionY,
                isActive = moveAxis == TransformMoveAxis.XY,
                isEditing = editingField == "Y",
                contentDesc = "Y position",
                onClick = {
                    if (moveAxis == TransformMoveAxis.XY) {
                        editingField = "Y"
                    } else {
                        onSelectMoveAxis(TransformMoveAxis.XY)
                    }
                },
                onCommit = { v ->
                    editingField = null
                    onUpdateTransform(transform.copy(positionY = v))
                },
                modifier = Modifier.testTag("transform_pill_y")
            )
            NumericReadoutPill(
                value = transform.positionZ,
                isActive = moveAxis == TransformMoveAxis.Z,
                isEditing = editingField == "Z",
                contentDesc = "Z position",
                onClick = {
                    if (moveAxis == TransformMoveAxis.Z) {
                        editingField = "Z"
                    } else {
                        onSelectMoveAxis(TransformMoveAxis.Z)
                    }
                },
                onCommit = { v ->
                    editingField = null
                    onUpdateTransform(transform.copy(positionZ = v.coerceIn(-850f, 3000f)))
                },
                modifier = Modifier.testTag("transform_pill_z")
            )
        }
    }
}

// ---- Tab 2: Rotation (3D X / Y / Z Circular Dial) ----

@Composable
private fun RotateTransformContent(
    transform: TransformState,
    rotationAxis: TransformRotationAxis,
    onSelectRotationAxis: (TransformRotationAxis) -> Unit,
    onUpdateTransform: (TransformState) -> Unit
) {
    val latestTransform by rememberUpdatedState(transform)
    val latestAxis by rememberUpdatedState(rotationAxis)
    val latestOnUpdate by rememberUpdatedState(onUpdateTransform)

    val currentAngle = when (rotationAxis) {
        TransformRotationAxis.X -> transform.rotationXDeg
        TransformRotationAxis.Y -> transform.rotationYDeg
        TransformRotationAxis.Z -> transform.rotationDeg
    }
    val dialAngleDeg = TransformDialService.layerToDialDegrees(currentAngle, rotationAxis)
    val haptic = LocalHapticFeedback.current
    val latestHaptic by rememberUpdatedState(haptic)
    var lastPointerAngleDeg by remember { mutableFloatStateOf(0f) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Axis selector pills: [ X ] [ Y ] [ Z ]
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(TransformRailBg)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TransformRotationAxis.entries.forEach { axis ->
                val isSelected = rotationAxis == axis
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isSelected) TransformActiveTabBg else Color.Transparent)
                        .clickable(role = Role.Tab) { onSelectRotationAxis(axis) }
                        .padding(horizontal = 18.dp, vertical = 5.dp)
                        .testTag("transform_rot_axis_${axis.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = axis.label,
                        color = if (isSelected) TransformAccentGold else TransformInactiveIcon,
                        fontFamily = JetBrainsMonoFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }
        }

        // Interactive Circular Rotation Dial
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(rotationAxis) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        val cx = size.width * 0.5f
                        val cy = size.height * 0.5f
                        lastPointerAngleDeg = Math.toDegrees(
                            atan2((down.position.y - cy).toDouble(), (down.position.x - cx).toDouble())
                        ).toFloat()

                        val startLayerAngle = when (latestAxis) {
                            TransformRotationAxis.X -> latestTransform.rotationXDeg
                            TransformRotationAxis.Y -> latestTransform.rotationYDeg
                            TransformRotationAxis.Z -> latestTransform.rotationDeg
                        }
                        val detentSession = TransformDialService.DialDetentSession(
                            startDialDeg = TransformDialService.layerToDialDegrees(startLayerAngle, latestAxis)
                        )

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                            if (change == null || !change.pressed) break
                            change.consume()
                            val dx = change.position.x - cx
                            val dy = change.position.y - cy
                            if (dx * dx + dy * dy < 100f) continue
                            val nextPointerAngleDeg = Math.toDegrees(
                                atan2(dy.toDouble(), dx.toDouble())
                            ).toFloat()
                            val deltaDeg = SelectionService.unwrapAngleDeltaDeg(lastPointerAngleDeg, nextPointerAngleDeg)
                            lastPointerAngleDeg = nextPointerAngleDeg

                            val step = detentSession.step(deltaDeg, change.uptimeMillis)
                            if (step.justLatchedDetent) {
                                latestHaptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                            val nextLayerAngle = TransformDialService.dialToLayerDegrees(step.dialAngleDeg, latestAxis)
                            val t = latestTransform
                            val updated = when (latestAxis) {
                                TransformRotationAxis.X -> t.copy(rotationXDeg = nextLayerAngle)
                                TransformRotationAxis.Y -> t.copy(rotationYDeg = nextLayerAngle)
                                TransformRotationAxis.Z -> t.copy(rotationDeg = nextLayerAngle)
                            }
                            latestOnUpdate(updated)
                        }
                    }
                }
                .testTag("transform_rotate_dial"),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val radius = (minOf(size.width, size.height) * 0.42f).coerceAtLeast(36.dp.toPx())
                val center = Offset(size.width * 0.5f, size.height * 0.5f)
                val trackStroke = 3.dp.toPx()

                // Outer subtle dark ring
                drawCircle(
                    color = Color(0x55191C22),
                    radius = radius,
                    center = center,
                    style = Stroke(width = trackStroke)
                )

                // Golden progress arc showing wheel sweep (1 full wheel turn = 180° X/Y or 360° Z)
                val rawMod = dialAngleDeg % 360f
                val sweep = when {
                    dialAngleDeg > 0f && abs(rawMod) < 0.01f -> 360f
                    dialAngleDeg < 0f && abs(rawMod) < 0.01f -> -360f
                    else -> rawMod
                }
                drawArc(
                    color = TransformAccentGold,
                    startAngle = 0f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(center.x - radius, center.y - radius),
                    size = Size(radius * 2f, radius * 2f),
                    style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                )

                // Draggable crisp white knob on circumference
                val rad = sweep * (PI / 180.0)
                val knobCenter = Offset(
                    center.x + (cos(rad) * radius).toFloat(),
                    center.y + (sin(rad) * radius).toFloat()
                )
                drawCircle(Color.Black.copy(alpha = 0.25f), radius = 14.dp.toPx(), center = knobCenter)
                drawCircle(Color.White, radius = 12.dp.toPx(), center = knobCenter)
            }

            // Center readout pill (tap to reset active axis to 0°)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(TransformReadoutBg)
                    .clickable {
                        val updated = when (rotationAxis) {
                            TransformRotationAxis.X -> transform.copy(rotationXDeg = 0f)
                            TransformRotationAxis.Y -> transform.copy(rotationYDeg = 0f)
                            TransformRotationAxis.Z -> transform.copy(rotationDeg = 0f)
                        }
                        onUpdateTransform(updated)
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("transform_rotate_reset"),
                contentAlignment = Alignment.Center
            ) {
                val rounded = currentAngle.roundToInt()
                val label = if (rounded > 0) "+${rounded}°" else "${rounded}°"
                Text(
                    text = label,
                    color = TransformAccentGold,
                    fontFamily = JetBrainsMonoFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }
        }
    }
}

// ---- Tab 3: Scale (Uniform Linked & Independent X/Y Dual Scrubbers) ----

@Composable
private fun ScaleTransformContent(
    transform: TransformState,
    isLinked: Boolean,
    onToggleLinked: () -> Unit,
    onUpdateTransform: (TransformState) -> Unit
) {
    val latestTransform by rememberUpdatedState(transform)
    val latestOnUpdate by rememberUpdatedState(onUpdateTransform)
    val latestLinked by rememberUpdatedState(isLinked)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Top numeric readout row: [Scale X %]  [Link Toggle]  [Scale Y %]
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(TransformReadoutBg)
                    .clickable {
                        onUpdateTransform(
                            if (isLinked) transform.copy(scaleX = 1f, scaleY = 1f)
                            else transform.copy(scaleX = 1f)
                        )
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("transform_scale_x_readout"),
                contentAlignment = Alignment.Center
            ) {
                val pctX = transform.scaleX * 100f
                Text(
                    text = if (pctX < 1f) "${"%.2f".format(pctX)}%" else "${"%.0f".format(pctX)}%",
                    color = TransformAccentGold,
                    fontFamily = JetBrainsMonoFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }

            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isLinked) TransformReadoutBg else TransformActiveTabBg)
                    .border(
                        width = 1.dp,
                        color = if (isLinked) TransformFrameColor else TransformAccentGold.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(8.dp)
                    )
                    .clickable { onToggleLinked() }
                    .testTag("transform_scale_link_toggle"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isLinked) Icons.Rounded.Link else Icons.Rounded.LinkOff,
                    contentDescription = if (isLinked) "Unlink X and Y scale" else "Link X and Y scale",
                    tint = if (isLinked) TransformInactiveIcon else TransformAccentGold,
                    modifier = Modifier.size(18.dp)
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(TransformReadoutBg)
                    .clickable {
                        onUpdateTransform(
                            if (isLinked) transform.copy(scaleX = 1f, scaleY = 1f)
                            else transform.copy(scaleY = 1f)
                        )
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("transform_scale_y_readout"),
                contentAlignment = Alignment.Center
            ) {
                val pctY = transform.scaleY * 100f
                Text(
                    text = if (pctY < 1f) "${"%.2f".format(pctY)}%" else "${"%.0f".format(pctY)}%",
                    color = TransformAccentGold,
                    fontFamily = JetBrainsMonoFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }
        }

        // Ruler scrubber(s)
        if (isLinked) {
            ScaleRulerScrubber(
                value = transform.scaleX,
                onScrubDeltaPx = { dx ->
                    val t = latestTransform
                    val factor = (1f + dx / 220f).coerceIn(0.8f, 1.25f)
                    val rawX = t.scaleX * factor
                    val nextX = if (rawX.isFinite() && rawX > 0f) rawX else t.scaleX
                    val ratio = if (t.scaleX > 0f) nextX / t.scaleX else 1f
                    val rawY = t.scaleY * ratio
                    val nextY = if (rawY.isFinite() && rawY > 0f) rawY else t.scaleY
                    if (latestLinked) {
                        latestOnUpdate(t.copy(scaleX = nextX, scaleY = nextY))
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("transform_scale_ruler_uniform")
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ScaleRulerScrubber(
                    value = transform.scaleX,
                    onScrubDeltaPx = { dx ->
                        val t = latestTransform
                        val factor = (1f + dx / 220f).coerceIn(0.8f, 1.25f)
                        val rawX = t.scaleX * factor
                        val nextX = if (rawX.isFinite() && rawX > 0f) rawX else t.scaleX
                        latestOnUpdate(t.copy(scaleX = nextX))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("transform_scale_ruler_x")
                )
                ScaleRulerScrubber(
                    value = transform.scaleY,
                    onScrubDeltaPx = { dx ->
                        val t = latestTransform
                        val factor = (1f + dx / 220f).coerceIn(0.8f, 1.25f)
                        val rawY = t.scaleY * factor
                        val nextY = if (rawY.isFinite() && rawY > 0f) rawY else t.scaleY
                        latestOnUpdate(t.copy(scaleY = nextY))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("transform_scale_ruler_y")
                )
            }
        }
    }
}

@Composable
private fun ScaleRulerScrubber(
    value: Float,
    onScrubDeltaPx: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestOnScrub by rememberUpdatedState(onScrubDeltaPx)
    var scrollOffsetPx by remember { mutableFloatStateOf(0f) }

    Canvas(
        modifier = modifier
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    scrollOffsetPx = (scrollOffsetPx + dragAmount.x) % 2800f
                    latestOnScrub(dragAmount.x)
                }
            }
    ) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val spacing = 10.dp.toPx()
        val phase = ((scrollOffsetPx + value * 180f) % spacing + spacing) % spacing

        var x = phase
        var index = 0
        while (x < w) {
            val isMajor = ((index + (scrollOffsetPx / spacing).toInt()) % 5 == 0)
            val tickColor = if (isMajor) Color(0x88FFFFFF) else Color(0x38FFFFFF)
            val distFromCenter = kotlin.math.abs(x - cx) / (w * 0.5f).coerceAtLeast(1f)
            val fade = (1f - distFromCenter * 0.72f).coerceIn(0.18f, 1f)
            drawLine(
                color = tickColor.copy(alpha = tickColor.alpha * fade),
                start = Offset(x, h * 0.14f),
                end = Offset(x, h * 0.86f),
                strokeWidth = if (isMajor) 1.6.dp.toPx() else 1.dp.toPx(),
                cap = StrokeCap.Round
            )
            x += spacing
            index++
        }

        // Fixed glowing golden-yellow center needle matching the reference video
        drawLine(
            color = TransformAccentGold,
            start = Offset(cx, h * 0.04f),
            end = Offset(cx, h * 0.96f),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun NumericReadoutPill(
    value: Float,
    isActive: Boolean,
    isEditing: Boolean,
    contentDesc: String,
    onClick: () -> Unit,
    onCommit: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var text by remember(value, isEditing) { mutableStateOf("%.1f".format(value)) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(isEditing) {
        if (isEditing) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    Box(
        modifier = modifier
            .width(68.dp)
            .height(30.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (isActive) TransformActiveTabBg else TransformReadoutBg)
            .border(
                width = 1.dp,
                color = if (isActive) TransformAccentGold.copy(alpha = 0.65f) else Color.Transparent,
                shape = RoundedCornerShape(6.dp)
            )
            .semantics { contentDescription = contentDesc }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (isEditing) {
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                textStyle = TextStyle(
                    color = TransformAccentGold,
                    fontFamily = JetBrainsMonoFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center
                ),
                cursorBrush = SolidColor(TransformAccentGold),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        val parsed = text.toFloatOrNull()
                        if (parsed != null && parsed.isFinite()) onCommit(parsed) else onCommit(value)
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .focusRequester(focusRequester)
            )
        } else {
            Text(
                text = "%.1f".format(value),
                color = if (isActive) TransformAccentGold else TransformInactiveIcon,
                fontFamily = JetBrainsMonoFont,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                maxLines = 1
            )
        }
    }
}
