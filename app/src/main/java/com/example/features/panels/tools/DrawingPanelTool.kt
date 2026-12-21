package com.example.features.panels.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixOff
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FormatColorFill
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.DrawingBrushType
import com.example.core.model.DrawingEditorState
import com.example.core.model.DrawingEraseMode
import com.example.core.model.DrawingPressureMode
import com.example.core.model.DrawingToolTab
import com.example.core.model.EditorLayer
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalS5Palette
import kotlin.math.roundToInt

/**
 * Compact centered Drawing Option Panel matching the user's reference video:
 * - Top action bar: Undo, Redo, Eyedropper, Drawing Layers, Mask Cut, Clear
 * - Right vertical 4-tab rail: Brush, Eraser, Fill, Settings
 * - Left pane: Size slider + HSV/Alpha picker, Eraser mode/hardness/smoothing,
 *   Fill color, Brush settings + Pressure + Brush type library + Advanced sliders.
 */
@Composable
fun DrawingPanelBody(
    drawingState: DrawingEditorState,
    drawingLayers: List<EditorLayer>,
    onUpdateState: (DrawingEditorState) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onClearCanvas: () -> Unit,
    onCutSelectionToNewLayer: () -> Unit,
    onSelectDrawingLayer: (String) -> Unit,
    onCreateNewDrawingLayer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
    var showBrushDropdown by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.bgTop)
            .padding(start = 24.dp, end = 22.dp, top = 8.dp, bottom = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 410.dp)
                .fillMaxWidth()
                .heightIn(max = 280.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(16.dp))
                .border(1.dp, palette.borderSubtle.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                .background(DrawPanelBg)
        ) {
            // Left: Top mini action bar + active tab content
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .systemGestureExclusion()
            ) {
                // Top Mini Action Bar: Undo | Redo | Eyedropper | Layers | Mask Cut | Clear
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .background(DrawRailBg)
                        .padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    TopActionIcon(
                        icon = Icons.AutoMirrored.Rounded.Undo,
                        desc = "Undo stroke",
                        enabled = drawingState.undoStack.isNotEmpty(),
                        active = false,
                        testTag = "drawing_undo",
                        onClick = onUndo
                    )
                    TopActionIcon(
                        icon = Icons.AutoMirrored.Rounded.Redo,
                        desc = "Redo stroke",
                        enabled = drawingState.redoStack.isNotEmpty(),
                        active = false,
                        testTag = "drawing_redo",
                        onClick = onRedo
                    )
                    TopActionIcon(
                        icon = Icons.Rounded.Colorize,
                        desc = "Eyedropper",
                        enabled = true,
                        active = drawingState.isEyedropperActive,
                        testTag = "drawing_eyedropper",
                        onClick = {
                            onUpdateState(
                                drawingState.copy(
                                    isEyedropperActive = !drawingState.isEyedropperActive,
                                    isMaskBrushActive = false
                                )
                            )
                        }
                    )
                    TopActionIcon(
                        icon = Icons.Rounded.Layers,
                        desc = "Drawing layers",
                        enabled = true,
                        active = drawingState.showLayersMenu,
                        testTag = "drawing_layers_toggle",
                        onClick = {
                            onUpdateState(
                                drawingState.copy(
                                    showLayersMenu = !drawingState.showLayersMenu,
                                    showBrushLibrary = false
                                )
                            )
                        }
                    )
                    TopActionIcon(
                        icon = Icons.Rounded.SelectAll,
                        desc = "Mask brush cut",
                        enabled = true,
                        active = drawingState.isMaskBrushActive,
                        testTag = "drawing_mask_toggle",
                        onClick = {
                            onUpdateState(
                                drawingState.copy(
                                    isMaskBrushActive = !drawingState.isMaskBrushActive,
                                    isEyedropperActive = false,
                                    showLayersMenu = false,
                                    showBrushLibrary = false
                                )
                            )
                        }
                    )
                    TopActionIcon(
                        icon = Icons.Rounded.DeleteOutline,
                        desc = "Clear drawing",
                        enabled = drawingState.draftData.strokes.isNotEmpty() || drawingState.draftData.fillColorArgb != null,
                        active = false,
                        testTag = "drawing_clear",
                        onClick = onClearCanvas
                    )
                }

                // Inline Layers strip when Layers icon is toggled
                if (drawingState.showLayersMenu) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF262B34))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        drawingLayers.take(3).forEach { dl ->
                            val isActive = dl.id == drawingState.activeDrawingLayerId
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (isActive) DrawAccent else DrawControlBg)
                                    .clickable { onSelectDrawingLayer(dl.id) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = dl.name.take(10),
                                    color = if (isActive) Color.White else DrawTextPrimary,
                                    fontFamily = InterFont,
                                    fontSize = 10.sp,
                                    maxLines = 1
                                )
                            }
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(6.dp))
                                .background(DrawControlBg)
                                .border(1.dp, DrawAccent, RoundedCornerShape(6.dp))
                                .clickable(onClick = onCreateNewDrawingLayer)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("drawing_new_layer"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                Icon(Icons.Rounded.Add, contentDescription = null, tint = DrawAccent, modifier = Modifier.size(14.dp))
                                Text("New", color = DrawAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Active inner pane
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        drawingState.showBrushLibrary -> {
                            DrawingBrushLibraryView(
                                selectedBrush = drawingState.brushType,
                                onSelectBrush = { brush ->
                                    onUpdateState(
                                        drawingState.copy(
                                            brushType = brush,
                                            brushHardness = when (brush) {
                                                DrawingBrushType.AIRBRUSH -> 0.12f
                                                DrawingBrushType.SOFT -> 0.45f
                                                DrawingBrushType.CHALK -> 0.65f
                                                else -> 1f
                                            },
                                            showBrushLibrary = false
                                        )
                                    )
                                },
                                onClose = { onUpdateState(drawingState.copy(showBrushLibrary = false)) }
                            )
                        }

                        drawingState.isMaskBrushActive -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                DrawingSliderRow(
                                    value = drawingState.eraserSize,
                                    range = 8f..160f,
                                    valueText = drawingState.eraserSize.roundToInt().toString(),
                                    onValueChange = { onUpdateState(drawingState.copy(eraserSize = it)) },
                                    testTag = "drawing_mask_size"
                                )
                                DrawingSegmentedRow(
                                    label = "Mask Brush",
                                    options = listOf("On", "Off"),
                                    selectedIndex = if (drawingState.maskBrushOn) 0 else 1,
                                    onSelect = { idx -> onUpdateState(drawingState.copy(maskBrushOn = idx == 0)) },
                                    testTagPrefix = "drawing_mask_brush"
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(40.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (drawingState.maskStrokes.isNotEmpty()) DrawAccent else DrawControlBg)
                                        .clickable(enabled = drawingState.maskStrokes.isNotEmpty(), onClick = onCutSelectionToNewLayer)
                                        .testTag("drawing_cut_to_new_layer"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Cut Selection to New Layer",
                                        color = if (drawingState.maskStrokes.isNotEmpty()) Color.White else DrawTextMuted,
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp
                                    )
                                }
                                Text(
                                    text = "Brush over strokes on the canvas to select them for cutting.",
                                    color = DrawTextMuted,
                                    fontFamily = InterFont,
                                    fontSize = 10.sp
                                )
                            }
                        }

                        else -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                when (drawingState.activeTab) {
                                    DrawingToolTab.BRUSH -> {
                                        DrawingSliderRow(
                                            value = drawingState.brushSize,
                                            range = 4f..160f,
                                            valueText = drawingState.brushSize.roundToInt().toString(),
                                            onValueChange = { onUpdateState(drawingState.copy(brushSize = it)) },
                                            testTag = "drawing_brush_size"
                                        )
                                        DrawingHsvColorPicker(
                                            colorArgb = drawingState.brushColorArgb,
                                            onColorChange = { onUpdateState(drawingState.copy(brushColorArgb = it)) }
                                        )
                                    }

                                    DrawingToolTab.ERASER -> {
                                        DrawingSliderRow(
                                            value = drawingState.eraserSize,
                                            range = 4f..180f,
                                            valueText = drawingState.eraserSize.roundToInt().toString(),
                                            onValueChange = { onUpdateState(drawingState.copy(eraserSize = it)) },
                                            testTag = "drawing_eraser_size"
                                        )
                                        DrawingSegmentedRow(
                                            label = "Erase",
                                            options = DrawingEraseMode.entries.map { it.label },
                                            selectedIndex = drawingState.eraseMode.ordinal,
                                            onSelect = { idx ->
                                                onUpdateState(drawingState.copy(eraseMode = DrawingEraseMode.entries[idx]))
                                            },
                                            testTagPrefix = "drawing_erase_mode"
                                        )
                                        DrawingSliderRow(
                                            label = "Hardness",
                                            value = drawingState.eraserHardness * 100f,
                                            range = 0f..100f,
                                            valueText = "${(drawingState.eraserHardness * 100f).roundToInt()}%",
                                            onValueChange = { onUpdateState(drawingState.copy(eraserHardness = (it / 100f).coerceIn(0f, 1f))) },
                                            testTag = "drawing_eraser_hardness"
                                        )
                                        DrawingSliderRow(
                                            label = "Smoothing",
                                            value = drawingState.eraserSmoothing * 100f,
                                            range = 0f..100f,
                                            valueText = "${(drawingState.eraserSmoothing * 100f).roundToInt()}%",
                                            onValueChange = { onUpdateState(drawingState.copy(eraserSmoothing = (it / 100f).coerceIn(0f, 1f))) },
                                            testTag = "drawing_eraser_smoothing"
                                        )
                                    }

                                    DrawingToolTab.FILL -> {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "Tap canvas to fill layer",
                                                color = DrawTextMuted,
                                                fontFamily = InterFont,
                                                fontSize = 11.sp
                                            )
                                            if (drawingState.draftData.fillColorArgb != null) {
                                                Box(
                                                    modifier = Modifier
                                                        .minimumInteractiveComponentSize()
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background(DrawControlBg)
                                                        .clickable {
                                                            onUpdateState(
                                                                drawingState.copy(
                                                                    undoStack = drawingState.undoStack + drawingState.draftData,
                                                                    redoStack = emptyList(),
                                                                    draftData = drawingState.draftData.copy(fillColorArgb = null)
                                                                )
                                                            )
                                                        }
                                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                                        .testTag("drawing_clear_fill")
                                                ) {
                                                    Text("Clear Fill", color = DrawAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                        DrawingHsvColorPicker(
                                            colorArgb = drawingState.brushColorArgb,
                                            onColorChange = { onUpdateState(drawingState.copy(brushColorArgb = it)) }
                                        )
                                    }

                                    DrawingToolTab.SETTINGS -> {
                                        DrawingSliderRow(
                                            value = drawingState.brushSize,
                                            range = 4f..160f,
                                            valueText = drawingState.brushSize.roundToInt().toString(),
                                            onValueChange = { onUpdateState(drawingState.copy(brushSize = it)) },
                                            testTag = "drawing_settings_size"
                                        )
                                        DrawingSliderRow(
                                            label = "Opacity",
                                            value = drawingState.brushOpacity * 100f,
                                            range = 5f..100f,
                                            valueText = "${(drawingState.brushOpacity * 100f).roundToInt()}%",
                                            onValueChange = { onUpdateState(drawingState.copy(brushOpacity = (it / 100f).coerceIn(0.05f, 1f))) },
                                            testTag = "drawing_settings_opacity"
                                        )
                                        DrawingSliderRow(
                                            label = "Hardness",
                                            value = drawingState.brushHardness * 100f,
                                            range = 0f..100f,
                                            valueText = "${(drawingState.brushHardness * 100f).roundToInt()}%",
                                            onValueChange = { onUpdateState(drawingState.copy(brushHardness = (it / 100f).coerceIn(0f, 1f))) },
                                            testTag = "drawing_settings_hardness"
                                        )
                                        DrawingSliderRow(
                                            label = "Smoothing",
                                            value = drawingState.brushSmoothing * 100f,
                                            range = 0f..100f,
                                            valueText = "${(drawingState.brushSmoothing * 100f).roundToInt()}%",
                                            onValueChange = { onUpdateState(drawingState.copy(brushSmoothing = (it / 100f).coerceIn(0f, 1f))) },
                                            testTag = "drawing_settings_smoothing"
                                        )
                                        DrawingSegmentedRow(
                                            label = "Pressure",
                                            options = DrawingPressureMode.entries.map { it.label },
                                            selectedIndex = drawingState.pressureMode.ordinal,
                                            onSelect = { idx ->
                                                onUpdateState(drawingState.copy(pressureMode = DrawingPressureMode.entries[idx]))
                                            },
                                            testTagPrefix = "drawing_pressure"
                                        )
                                        // Brush Type Dropdown + "More brushes..."
                                        Box {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(34.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(DrawRailBg)
                                                    .clickable { showBrushDropdown = true }
                                                    .padding(horizontal = 10.dp)
                                                    .testTag("drawing_brush_type_button"),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text("Brush type", color = DrawTextMuted, fontFamily = InterFont, fontSize = 11.sp)
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    Text(drawingState.brushType.label, color = DrawAccent, fontFamily = InterFont, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                                                    Icon(Icons.Rounded.ExpandMore, contentDescription = null, tint = DrawTextMuted, modifier = Modifier.size(16.dp))
                                                }
                                            }
                                            DropdownMenu(
                                                expanded = showBrushDropdown,
                                                onDismissRequest = { showBrushDropdown = false },
                                                modifier = Modifier.background(Color(0xFF262A33))
                                            ) {
                                                DrawingBrushType.entries.forEach { b ->
                                                    DropdownMenuItem(
                                                        text = {
                                                            Text(
                                                                text = b.label,
                                                                color = if (b == drawingState.brushType) DrawAccent else DrawTextPrimary,
                                                                fontFamily = InterFont,
                                                                fontWeight = if (b == drawingState.brushType) FontWeight.Bold else FontWeight.Normal
                                                            )
                                                        },
                                                        onClick = {
                                                            showBrushDropdown = false
                                                            onUpdateState(
                                                                drawingState.copy(
                                                                    brushType = b,
                                                                    brushHardness = when (b) {
                                                                        DrawingBrushType.AIRBRUSH -> 0.12f
                                                                        DrawingBrushType.SOFT -> 0.45f
                                                                        DrawingBrushType.CHALK -> 0.65f
                                                                        else -> 1f
                                                                    }
                                                                )
                                                            )
                                                        }
                                                    )
                                                }
                                                DropdownMenuItem(
                                                    text = {
                                                        Text("More brushes...", color = DrawAccent, fontWeight = FontWeight.SemiBold)
                                                    },
                                                    onClick = {
                                                        showBrushDropdown = false
                                                        onUpdateState(drawingState.copy(showBrushLibrary = true))
                                                    }
                                                )
                                            }
                                        }

                                        // Expandable Advanced Section (Spacing / Flow / Grain)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(30.dp)
                                                .clickable {
                                                    onUpdateState(drawingState.copy(showAdvancedSettings = !drawingState.showAdvancedSettings))
                                                }
                                                .padding(horizontal = 4.dp)
                                                .testTag("drawing_advanced_toggle"),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text("Advanced", color = DrawTextMuted, fontFamily = InterFont, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                            Icon(
                                                imageVector = if (drawingState.showAdvancedSettings) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                                contentDescription = null,
                                                tint = DrawTextMuted,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        if (drawingState.showAdvancedSettings) {
                                            DrawingSliderRow(
                                                label = "Spacing",
                                                value = drawingState.spacing * 100f,
                                                range = 0f..100f,
                                                valueText = "${(drawingState.spacing * 100f).roundToInt()}%",
                                                onValueChange = { onUpdateState(drawingState.copy(spacing = (it / 100f).coerceIn(0f, 1f))) },
                                                testTag = "drawing_spacing"
                                            )
                                            DrawingSliderRow(
                                                label = "Flow",
                                                value = drawingState.flow * 100f,
                                                range = 5f..100f,
                                                valueText = "${(drawingState.flow * 100f).roundToInt()}%",
                                                onValueChange = { onUpdateState(drawingState.copy(flow = (it / 100f).coerceIn(0.05f, 1f))) },
                                                testTag = "drawing_flow"
                                            )
                                            DrawingSliderRow(
                                                label = "Grain",
                                                value = drawingState.grain * 100f,
                                                range = 0f..100f,
                                                valueText = "${(drawingState.grain * 100f).roundToInt()}%",
                                                onValueChange = { onUpdateState(drawingState.copy(grain = (it / 100f).coerceIn(0f, 1f))) },
                                                testTag = "drawing_grain"
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Right: Vertical 4-Tab Tool Rail (Brush / Eraser / Fill / Settings)
            Column(
                modifier = Modifier
                    .width(52.dp)
                    .fillMaxHeight()
                    .background(DrawRailBg)
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                DrawingRailButton(Icons.Rounded.Brush, "Brush", drawingState.activeTab == DrawingToolTab.BRUSH && !drawingState.isMaskBrushActive, "drawing_tab_brush") {
                    onUpdateState(drawingState.copy(activeTab = DrawingToolTab.BRUSH, isMaskBrushActive = false, showBrushLibrary = false, isEyedropperActive = false))
                }
                DrawingRailButton(Icons.Rounded.AutoFixOff, "Eraser", drawingState.activeTab == DrawingToolTab.ERASER && !drawingState.isMaskBrushActive, "drawing_tab_eraser") {
                    onUpdateState(drawingState.copy(activeTab = DrawingToolTab.ERASER, isMaskBrushActive = false, showBrushLibrary = false, isEyedropperActive = false))
                }
                DrawingRailButton(Icons.Rounded.FormatColorFill, "Fill", drawingState.activeTab == DrawingToolTab.FILL && !drawingState.isMaskBrushActive, "drawing_tab_fill") {
                    onUpdateState(drawingState.copy(activeTab = DrawingToolTab.FILL, isMaskBrushActive = false, showBrushLibrary = false, isEyedropperActive = false))
                }
                DrawingRailButton(Icons.Rounded.Tune, "Settings", drawingState.activeTab == DrawingToolTab.SETTINGS && !drawingState.isMaskBrushActive, "drawing_tab_settings") {
                    onUpdateState(drawingState.copy(activeTab = DrawingToolTab.SETTINGS, isMaskBrushActive = false, showBrushLibrary = false, isEyedropperActive = false))
                }
            }
        }
    }
}

@Composable
private fun TopActionIcon(
    icon: ImageVector,
    desc: String,
    enabled: Boolean,
    active: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.testTag(testTag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = desc,
            tint = when {
                !enabled -> DrawTextMuted.copy(alpha = 0.35f)
                active -> DrawAccent
                else -> DrawTextPrimary
            },
            modifier = Modifier.size(19.dp)
        )
    }
}

@Composable
private fun DrawingRailButton(
    icon: ImageVector,
    desc: String,
    isSelected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .height(42.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (isSelected) DrawAccent.copy(alpha = 0.16f) else Color.Transparent)
            .then(if (isSelected) Modifier.border(1.dp, DrawAccent.copy(alpha = 0.55f), RoundedCornerShape(10.dp)) else Modifier)
            .clickable(onClick = onClick)
            .semantics {
                selected = isSelected
                contentDescription = "$desc tool"
            }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isSelected) DrawAccent else DrawTextPrimary,
            modifier = Modifier.size(21.dp)
        )
    }
}
