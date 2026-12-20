package com.example.features.audiofx

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.InvertColors
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.model.AudioFxChain
import com.example.core.model.EraserMaskData
import com.example.core.model.MaskStroke
import com.example.core.model.MaskStrokePoint
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette
import com.example.ui.theme.S5Green
import com.example.ui.theme.S5Purple
import com.example.ui.theme.S5Red
import kotlin.math.roundToInt

/**
 * Audio FX Chain Screen matching Screenshot_20261219_184626.jpg:
 * Expandable cards for Noise Gate, Low-pass, High-pass, Reverb, Echo, and Hall.
 */
@Composable
fun AudioFxScreen(
    fx: AudioFxChain,
    onUpdateFx: (AudioFxChain) -> Unit,
    onReset: () -> Unit,
    onApply: () -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    val palette = LocalS5Palette.current
    var expandedCard by remember { mutableStateOf<String?>("Noise Gate") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.backgroundBrush)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.barSurface)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, stringResource(R.string.cd_close), tint = palette.textPrimary)
            }
            Text("Audio FX", color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Row {
                IconButton(onClick = onReset) {
                    Icon(Icons.Rounded.Refresh, stringResource(R.string.action_reset), tint = palette.textPrimary)
                }
                IconButton(onClick = onApply) {
                    Icon(Icons.Rounded.Check, stringResource(R.string.action_apply), tint = S5Green)
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FxCard(
                title = "Noise Gate",
                enabled = fx.noiseGate.enabled,
                expanded = expandedCard == "Noise Gate",
                onToggleExpand = { expandedCard = if (expandedCard == "Noise Gate") null else "Noise Gate" },
                onToggleEnabled = { onUpdateFx(fx.copy(noiseGate = fx.noiseGate.copy(enabled = it))) }
            ) {
                FxSlider("Mix", fx.noiseGate.mix, 0f..100f, "${fx.noiseGate.mix.roundToInt()}%") {
                    onUpdateFx(fx.copy(noiseGate = fx.noiseGate.copy(mix = it)))
                }
                FxSlider("Threshold", fx.noiseGate.thresholdDb, -90f..0f, "${"%.1f".format(fx.noiseGate.thresholdDb)} dB") {
                    onUpdateFx(fx.copy(noiseGate = fx.noiseGate.copy(thresholdDb = it)))
                }
                FxSlider("Attack", fx.noiseGate.attackMs, 1f..50f, "${"%.1f".format(fx.noiseGate.attackMs)} ms") {
                    onUpdateFx(fx.copy(noiseGate = fx.noiseGate.copy(attackMs = it)))
                }
                FxSlider("Hold", fx.noiseGate.holdMs, 0f..300f, "${fx.noiseGate.holdMs.roundToInt()} ms") {
                    onUpdateFx(fx.copy(noiseGate = fx.noiseGate.copy(holdMs = it)))
                }
                FxSlider("Release", fx.noiseGate.releaseMs, 10f..500f, "${fx.noiseGate.releaseMs.roundToInt()} ms") {
                    onUpdateFx(fx.copy(noiseGate = fx.noiseGate.copy(releaseMs = it)))
                }
                FxSlider("Range", fx.noiseGate.rangeDb, 0f..100f, "${"%.1f".format(fx.noiseGate.rangeDb)} dB") {
                    onUpdateFx(fx.copy(noiseGate = fx.noiseGate.copy(rangeDb = it)))
                }
            }

            FxCard(
                title = "Low-pass",
                enabled = fx.lowPass.enabled,
                expanded = expandedCard == "Low-pass",
                onToggleExpand = { expandedCard = if (expandedCard == "Low-pass") null else "Low-pass" },
                onToggleEnabled = { onUpdateFx(fx.copy(lowPass = fx.lowPass.copy(enabled = it))) }
            ) {
                FxSlider("Mix", fx.lowPass.mix, 0f..100f, "${fx.lowPass.mix.roundToInt()}%") {
                    onUpdateFx(fx.copy(lowPass = fx.lowPass.copy(mix = it)))
                }
                FxSlider("Cutoff", fx.lowPass.cutoffHz, 200f..18000f, "${"%.2f".format(fx.lowPass.cutoffHz / 1000f)} kHz") {
                    onUpdateFx(fx.copy(lowPass = fx.lowPass.copy(cutoffHz = it)))
                }
                FxSlider("Resonance", fx.lowPass.resonance, 0.1f..5f, "${"%.2f".format(fx.lowPass.resonance)}") {
                    onUpdateFx(fx.copy(lowPass = fx.lowPass.copy(resonance = it)))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !fx.lowPass.slope24Db, onClick = { onUpdateFx(fx.copy(lowPass = fx.lowPass.copy(slope24Db = false))) }, label = { Text("12 dB/oct") }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = palette.effectAccent, selectedLabelColor = palette.onPrimaryAction))
                    FilterChip(selected = fx.lowPass.slope24Db, onClick = { onUpdateFx(fx.copy(lowPass = fx.lowPass.copy(slope24Db = true))) }, label = { Text("24 dB/oct") }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = palette.effectAccent, selectedLabelColor = palette.onPrimaryAction))
                }
            }

            FxCard(
                title = "High-pass",
                enabled = fx.highPass.enabled,
                expanded = expandedCard == "High-pass",
                onToggleExpand = { expandedCard = if (expandedCard == "High-pass") null else "High-pass" },
                onToggleEnabled = { onUpdateFx(fx.copy(highPass = fx.highPass.copy(enabled = it))) }
            ) {
                FxSlider("Mix", fx.highPass.mix, 0f..100f, "${fx.highPass.mix.roundToInt()}%") {
                    onUpdateFx(fx.copy(highPass = fx.highPass.copy(mix = it)))
                }
                FxSlider("Cutoff", fx.highPass.cutoffHz, 20f..4000f, "${fx.highPass.cutoffHz.roundToInt()} Hz") {
                    onUpdateFx(fx.copy(highPass = fx.highPass.copy(cutoffHz = it)))
                }
                FxSlider("Resonance", fx.highPass.resonance, 0.1f..5f, "${"%.2f".format(fx.highPass.resonance)}") {
                    onUpdateFx(fx.copy(highPass = fx.highPass.copy(resonance = it)))
                }
            }

            FxCard(
                title = "Reverb",
                enabled = fx.reverb.enabled,
                expanded = expandedCard == "Reverb",
                onToggleExpand = { expandedCard = if (expandedCard == "Reverb") null else "Reverb" },
                onToggleEnabled = { onUpdateFx(fx.copy(reverb = fx.reverb.copy(enabled = it))) }
            ) {
                FxSlider("Mix", fx.reverb.mix, 0f..100f, "${fx.reverb.mix.roundToInt()}%") {
                    onUpdateFx(fx.copy(reverb = fx.reverb.copy(mix = it)))
                }
                FxSlider("Room Size", fx.reverb.roomSize, 0f..100f, "${fx.reverb.roomSize.roundToInt()}%") {
                    onUpdateFx(fx.copy(reverb = fx.reverb.copy(roomSize = it)))
                }
                FxSlider("Decay Time", fx.reverb.decayTimeSec, 0.1f..10f, "${"%.1f".format(fx.reverb.decayTimeSec)} s") {
                    onUpdateFx(fx.copy(reverb = fx.reverb.copy(decayTimeSec = it)))
                }
                FxSlider("Damping", fx.reverb.damping, 0f..100f, "${fx.reverb.damping.roundToInt()}%") {
                    onUpdateFx(fx.copy(reverb = fx.reverb.copy(damping = it)))
                }
                FxSlider("Wet", fx.reverb.wet, 0f..100f, "${fx.reverb.wet.roundToInt()}%") {
                    onUpdateFx(fx.copy(reverb = fx.reverb.copy(wet = it)))
                }
                FxSlider("Dry", fx.reverb.dry, 0f..100f, "${fx.reverb.dry.roundToInt()}%") {
                    onUpdateFx(fx.copy(reverb = fx.reverb.copy(dry = it)))
                }
            }

            FxCard(
                title = "Echo",
                enabled = fx.echo.enabled,
                expanded = expandedCard == "Echo",
                onToggleExpand = { expandedCard = if (expandedCard == "Echo") null else "Echo" },
                onToggleEnabled = { onUpdateFx(fx.copy(echo = fx.echo.copy(enabled = it))) }
            ) {
                FxSlider("Mix", fx.echo.mix, 0f..100f, "${fx.echo.mix.roundToInt()}%") {
                    onUpdateFx(fx.copy(echo = fx.echo.copy(mix = it)))
                }
                FxSlider("Time", fx.echo.timeMs, 10f..1000f, "${fx.echo.timeMs.roundToInt()} ms") {
                    onUpdateFx(fx.copy(echo = fx.echo.copy(timeMs = it)))
                }
                FxSlider("Feedback", fx.echo.feedback, 0f..95f, "${fx.echo.feedback.roundToInt()}%") {
                    onUpdateFx(fx.copy(echo = fx.echo.copy(feedback = it)))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !fx.echo.pingPong, onClick = { onUpdateFx(fx.copy(echo = fx.echo.copy(pingPong = false))) }, label = { Text("Ping-pong Off") }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = palette.effectAccent, selectedLabelColor = palette.onPrimaryAction))
                    FilterChip(selected = fx.echo.pingPong, onClick = { onUpdateFx(fx.copy(echo = fx.echo.copy(pingPong = true))) }, label = { Text("On") }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = palette.effectAccent, selectedLabelColor = palette.onPrimaryAction))
                }
            }

            FxCard(
                title = "Hall",
                enabled = fx.hall.enabled,
                expanded = expandedCard == "Hall",
                onToggleExpand = { expandedCard = if (expandedCard == "Hall") null else "Hall" },
                onToggleEnabled = { onUpdateFx(fx.copy(hall = fx.hall.copy(enabled = it))) }
            ) {
                FxSlider("Echo", fx.hall.echo, 0f..100f, "${fx.hall.echo.roundToInt()}") {
                    onUpdateFx(fx.copy(hall = fx.hall.copy(echo = it)))
                }
                FxSlider("Reverberation", fx.hall.reverberation, 0f..100f, "${fx.hall.reverberation.roundToInt()}") {
                    onUpdateFx(fx.copy(hall = fx.hall.copy(reverberation = it)))
                }
            }
        }
    }
}

@Composable
private fun FxCard(
    title: String,
    enabled: Boolean,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    content: @Composable () -> Unit
) {
    val palette = LocalS5Palette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.cardSurface)
            .border(1.dp, if (enabled) S5Green else palette.borderSubtle, RoundedCornerShape(14.dp))
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleExpand),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Switch(
                checked = enabled,
                onCheckedChange = onToggleEnabled,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = palette.onPrimaryAction,
                    checkedTrackColor = palette.effectAccent,
                    uncheckedThumbColor = palette.textSecondary,
                    uncheckedTrackColor = palette.cardElevated,
                    uncheckedBorderColor = palette.borderSubtle
                )
            )
        }
        if (expanded) {
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun FxSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    formatted: String,
    onChange: (Float) -> Unit
) {
    val palette = LocalS5Palette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(label, color = palette.textSecondary, fontSize = 12.sp, modifier = Modifier.weight(0.28f))
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = palette.textPrimary,
                activeTrackColor = palette.effectAccent,
                inactiveTrackColor = palette.borderSubtle
            ),
            modifier = Modifier.weight(0.50f)
        )
        Text(
            text = formatted,
            color = palette.textPrimary,
            fontFamily = JetBrainsMonoFont,
            fontSize = 11.sp,
            modifier = Modifier.weight(0.22f)
        )
    }
}

/**
 * 10-Band Audio Equalizer matching Screenshot_20261219_184740.jpg.
 */
@Composable
fun EqualizerScreen(
    bandsDb: List<Float>,
    onUpdateBand: (Int, Float) -> Unit,
    onReset: () -> Unit,
    onApply: () -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    val palette = LocalS5Palette.current
    val labels = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.backgroundBrush)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.barSurface)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, stringResource(R.string.cd_close), tint = palette.textPrimary)
            }
            Text("Equalizer", color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Row {
                IconButton(onClick = onReset) {
                    Icon(Icons.Rounded.Refresh, stringResource(R.string.action_reset), tint = palette.textPrimary)
                }
                IconButton(onClick = onApply) {
                    Icon(Icons.Rounded.Check, stringResource(R.string.action_apply), tint = S5Green)
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // 10 Vertical drag bars
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.cardSurface)
                    .border(1.dp, palette.borderSubtle, RoundedCornerShape(16.dp))
                    .padding(horizontal = 8.dp, vertical = 18.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                labels.forEachIndexed { idx, freq ->
                    val db = bandsDb.getOrElse(idx) { 0f }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "${if (db > 0) "+" else ""}${db.roundToInt()}",
                            color = palette.textSecondary,
                            fontFamily = JetBrainsMonoFont,
                            fontSize = 10.sp
                        )
                        Spacer(Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .pointerInput(idx, db) {
                                    detectDragGestures { change, _ ->
                                        change.consume()
                                        val frac = 1f - (change.position.y / size.height.toFloat()).coerceIn(0f, 1f)
                                        onUpdateBand(idx, -12f + frac * 24f)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val cx = size.width / 2f
                                val pad = 16f
                                val usable = (size.height - pad * 2).coerceAtLeast(1f)
                                val frac = (db + 12f) / 24f
                                val thumbY = pad + (1f - frac) * usable
                                drawLine(palette.borderSubtle, Offset(cx, pad), Offset(cx, pad + usable), 6f, cap = StrokeCap.Round)
                                drawLine(palette.textClip, Offset(cx, pad + usable), Offset(cx, thumbY), 6f, cap = StrokeCap.Round)
                                drawCircle(palette.textPrimary, radius = 14f, center = Offset(cx, thumbY))
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(freq, color = palette.textMuted, fontFamily = JetBrainsMonoFont, fontSize = 10.sp)
                    }
                }
            }
        }
    }
}

/**
 * Interactive Eraser & Masking Tool matching Screenshot_20261219_184657.jpg.
 */
@Composable
fun EraserMaskScreen(
    mask: EraserMaskData,
    onUpdateMask: (EraserMaskData) -> Unit,
    onApply: () -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    val palette = LocalS5Palette.current
    var brushSize by remember { mutableFloatStateOf(68f) }
    var brushOpacity by remember { mutableFloatStateOf(100f) }
    var brushHardness by remember { mutableFloatStateOf(53f) }
    var isRestoreMode by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.backgroundBrush)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.barSurface)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, stringResource(R.string.cd_close), tint = palette.textPrimary)
            }
            Text(stringResource(R.string.tool_eraser), color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            IconButton(onClick = onApply) {
                Icon(Icons.Rounded.Check, stringResource(R.string.action_apply), tint = S5Green)
            }
        }

        // Checkerboard Canvas Preview with paintable strokes
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(16.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(palette.cardElevated)
                .pointerInput(brushSize, brushOpacity, brushHardness, isRestoreMode, mask) {
                    var activePoints = mutableListOf<MaskStrokePoint>()
                    detectDragGestures(
                        onDragStart = { start ->
                            activePoints = mutableListOf(MaskStrokePoint(start.x / size.width, start.y / size.height))
                        },
                        onDragEnd = {
                            if (activePoints.size > 1) {
                                val nextStroke = MaskStroke(
                                    points = activePoints.toList(),
                                    brushSize = brushSize,
                                    opacity = brushOpacity / 100f,
                                    hardness = brushHardness / 100f,
                                    isRestore = isRestoreMode
                                )
                                onUpdateMask(mask.copy(enabled = true, strokes = mask.strokes + nextStroke))
                            }
                        }
                    ) { change, _ ->
                        change.consume()
                        activePoints.add(MaskStrokePoint(change.position.x / size.width, change.position.y / size.height))
                        val tempStroke = MaskStroke(
                            points = activePoints.toList(),
                            brushSize = brushSize,
                            opacity = brushOpacity / 100f,
                            hardness = brushHardness / 100f,
                            isRestore = isRestoreMode
                        )
                        onUpdateMask(mask.copy(enabled = true, strokes = mask.strokes.dropLast(if (activePoints.size > 2) 1 else 0) + tempStroke))
                    }
                }
        ) {
            Image(
                painter = painterResource(R.drawable.img_demo_scene),
                contentDescription = "Eraser canvas",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Canvas(modifier = Modifier.fillMaxSize()) {
                mask.strokes.forEach { stroke ->
                    if (stroke.points.size < 2) return@forEach
                    val path = Path().apply {
                        val p0 = stroke.points.first()
                        moveTo(p0.x * size.width, p0.y * size.height)
                        stroke.points.drop(1).forEach { pt ->
                            lineTo(pt.x * size.width, pt.y * size.height)
                        }
                    }
                    drawPath(
                        path = path,
                        color = if (stroke.isRestore) Color.White.copy(alpha = stroke.opacity * 0.5f)
                        else S5Purple.copy(alpha = stroke.opacity * 0.72f),
                        style = Stroke(width = stroke.brushSize, cap = StrokeCap.Round, join = StrokeJoin.Round),
                        blendMode = BlendMode.SrcOver
                    )
                }
            }
        }

        // Sliders + Erase / Restore / Invert bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.barSurface)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FxSlider("Size", brushSize, 10f..140f, "${brushSize.roundToInt()}") { brushSize = it }
            FxSlider("Opacity", brushOpacity, 10f..100f, "${brushOpacity.roundToInt()}%") { brushOpacity = it }
            FxSlider("Hardness", brushHardness, 0f..100f, "${brushHardness.roundToInt()}%") { brushHardness = it }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                FilterChip(
                    selected = isRestoreMode,
                    onClick = { isRestoreMode = true },
                    label = { Text("Restore") },
                    leadingIcon = { Icon(Icons.Rounded.Restore, null, Modifier.size(16.dp)) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = palette.textClip, selectedLabelColor = palette.textPrimary)
                )
                FilterChip(
                    selected = !isRestoreMode,
                    onClick = { isRestoreMode = false },
                    label = { Text("Erase") },
                    leadingIcon = { Icon(Icons.Rounded.AutoFixHigh, null, Modifier.size(16.dp)) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = palette.textClip, selectedLabelColor = palette.textPrimary)
                )
                FilterChip(
                    selected = mask.inverted,
                    onClick = { onUpdateMask(mask.copy(inverted = !mask.inverted)) },
                    label = { Text("Invert") },
                    leadingIcon = { Icon(Icons.Rounded.InvertColors, null, Modifier.size(16.dp)) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = palette.textPrimary, selectedLabelColor = palette.onPrimaryAction)
                )
            }
        }
    }
}
