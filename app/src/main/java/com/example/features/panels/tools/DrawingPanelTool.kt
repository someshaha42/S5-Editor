package com.example.features.panels.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AutoFixOff
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.FormatColorFill
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.DrawingBrushType
import com.example.core.model.DrawingEditorState
import com.example.core.model.DrawingEraseMode
import com.example.core.model.DrawingRulerState
import com.example.core.model.DrawingToolTab
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette
import kotlin.math.roundToInt

/**
 * Compact centered Drawing Option Panel:
 * - Top action bar: Undo, Redo, Eyedropper, Scale & Stabilizer, Mask Cut, Drawing Styles Grid
 * - Right vertical 4-tab rail: Brush, Eraser, Fill, Settings
 * - Left pane: Active tool controls, vertically scrollable Scale + Real-Time Stabilizer view,
 *   or the label-free 2-column square Drawing Styles gallery.
 *   (Full canvas Reset sits in the Option Panel top header directly to the left of [✓].)
 */
@Composable
fun DrawingPanelBody(
    drawingState: DrawingEditorState,
    onUpdateState: (DrawingEditorState) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onCutSelectionToNewLayer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current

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
                // Top Mini Action Bar: Undo | Redo | Eyedropper | Scale & Stabilizer | Mask Cut | Drawing Styles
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
                        icon = Icons.Rounded.Straighten,
                        desc = "Scale and Stabilizer",
                        enabled = true,
                        active = drawingState.showScalePanel,
                        testTag = "drawing_scale_toggle",
                        onClick = {
                            onUpdateState(
                                drawingState.copy(
                                    showScalePanel = !drawingState.showScalePanel,
                                    showBrushLibrary = false,
                                    isEyedropperActive = false,
                                    isMaskBrushActive = false,
                                    selectedStrokeId = null
                                )
                            )
                        }
                    )
                    IconButton(
                        onClick = {
                            onUpdateState(
                                drawingState.copy(
                                    isMaskBrushActive = !drawingState.isMaskBrushActive,
                                    isEyedropperActive = false,
                                    isMaskEyedropperActive = false,
                                    showScalePanel = false,
                                    showBrushLibrary = false,
                                    selectedStrokeId = null
                                )
                            )
                        },
                        modifier = Modifier.testTag("drawing_mask_toggle")
                    ) {
                        ScissorsIcon(
                            tint = if (drawingState.isMaskBrushActive) DrawAccent else DrawTextPrimary,
                            modifier = Modifier
                                .size(20.dp)
                                .semantics { contentDescription = "Mask layer eraser" }
                        )
                    }
                    TopActionIcon(
                        icon = Icons.Rounded.GridView,
                        desc = "Drawing styles",
                        enabled = true,
                        active = drawingState.showBrushLibrary,
                        testTag = "drawing_styles_toggle",
                        onClick = {
                            onUpdateState(
                                drawingState.copy(
                                    showBrushLibrary = !drawingState.showBrushLibrary,
                                    showScalePanel = false,
                                    isEyedropperActive = false,
                                    isMaskBrushActive = false,
                                    selectedStrokeId = null
                                )
                            )
                        }
                    )
                }

                // Active inner pane
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        drawingState.showBrushLibrary -> {
                            DrawingBrushLibraryView(
                                selectedBrush = drawingState.brushType,
                                onSelectBrush = { brush ->
                                    val prevIsEffect = drawingState.brushType.isImageEffectBrush
                                    val nextIsEffect = brush.isImageEffectBrush
                                    val nextSavedHardness = if (!prevIsEffect) drawingState.brushHardness else drawingState.savedNormalHardness
                                    val nextSavedSmoothing = if (!prevIsEffect) drawingState.brushSmoothing else drawingState.savedNormalSmoothing
                                    val (nextHardness, nextSmoothing) = when {
                                        nextIsEffect -> 0f to 1f
                                        prevIsEffect -> nextSavedHardness to nextSavedSmoothing
                                        else -> drawingState.brushHardness to drawingState.brushSmoothing
                                    }
                                    onUpdateState(
                                        drawingState.copy(
                                            activeTab = DrawingToolTab.BRUSH,
                                            brushType = brush,
                                            brushHardness = nextHardness,
                                            brushSmoothing = nextSmoothing,
                                            savedNormalHardness = nextSavedHardness,
                                            savedNormalSmoothing = nextSavedSmoothing,
                                            showBrushLibrary = false
                                        )
                                    )
                                }
                            )
                        }

                        drawingState.showScalePanel -> {
                            DrawingScaleAndStabilizerView(
                                ruler = drawingState.ruler,
                                stabilizerConstant = drawingState.stabilizerConstant,
                                stabilizerFastStrokes = drawingState.stabilizerFastStrokes,
                                onSelectRulerType = { type ->
                                    onUpdateState(
                                        drawingState.copy(
                                            ruler = if (type == drawingState.ruler.type) {
                                                drawingState.ruler
                                            } else {
                                                DrawingRulerState(type = type)
                                            }
                                        )
                                    )
                                },
                                onResetRuler = {
                                    onUpdateState(
                                        drawingState.copy(
                                            ruler = DrawingRulerState(type = drawingState.ruler.type)
                                        )
                                    )
                                },
                                onConstantChange = { value ->
                                    onUpdateState(drawingState.copy(stabilizerConstant = value))
                                },
                                onFastStrokesChange = { value ->
                                    onUpdateState(drawingState.copy(stabilizerFastStrokes = value))
                                }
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
                                DrawingSegmentedRow(
                                    label = "Mask",
                                    options = listOf("On", "Off"),
                                    selectedIndex = if (drawingState.maskBrushOn) 0 else 1,
                                    onSelect = { idx ->
                                        val turnedOn = idx == 0
                                        onUpdateState(
                                            drawingState.copy(
                                                maskBrushOn = turnedOn,
                                                isMaskEyedropperActive = if (turnedOn) drawingState.isMaskEyedropperActive else false,
                                                draftLayerEraserMask = drawingState.draftLayerEraserMask.copy(
                                                    enabled = turnedOn
                                                )
                                            )
                                        )
                                    },
                                    testTagPrefix = "drawing_mask_brush"
                                )
                                DrawingSliderRow(
                                    label = "Size",
                                    value = drawingState.eraserSize,
                                    range = 8f..160f,
                                    valueText = drawingState.eraserSize.roundToInt().toString(),
                                    onValueChange = { onUpdateState(drawingState.copy(eraserSize = it)) },
                                    testTag = "drawing_mask_size"
                                )
                                DrawingSliderRow(
                                    label = "Hardness",
                                    value = drawingState.maskHardness * 100f,
                                    range = 0f..100f,
                                    valueText = "${(drawingState.maskHardness * 100f).roundToInt()}%",
                                    onValueChange = {
                                        onUpdateState(drawingState.copy(maskHardness = (it / 100f).coerceIn(0f, 1f)))
                                    },
                                    testTag = "drawing_mask_hardness"
                                )
                                DrawingSliderRow(
                                    label = "Smoothness",
                                    value = drawingState.maskSmoothing * 100f,
                                    range = 0f..100f,
                                    valueText = "${(drawingState.maskSmoothing * 100f).roundToInt()}%",
                                    onValueChange = {
                                        onUpdateState(drawingState.copy(maskSmoothing = (it / 100f).coerceIn(0f, 1f)))
                                    },
                                    testTag = "drawing_mask_smoothness"
                                )
                                MaskColorEraserRow(
                                    selectedColorArgb = drawingState.draftLayerEraserMask.colorEraseArgb,
                                    isEyedropperActive = drawingState.isMaskEyedropperActive,
                                    onToggleEyedropper = {
                                        onUpdateState(
                                            drawingState.copy(
                                                isMaskEyedropperActive = !drawingState.isMaskEyedropperActive,
                                                isEyedropperActive = false,
                                                maskBrushOn = true
                                            )
                                        )
                                    },
                                    onPickColor = { pickedArgb ->
                                        onUpdateState(
                                            drawingState.copy(
                                                isMaskEyedropperActive = false,
                                                maskBrushOn = true,
                                                draftLayerEraserMask = drawingState.draftLayerEraserMask.copy(
                                                    enabled = true,
                                                    colorEraseArgb = pickedArgb
                                                )
                                            )
                                        )
                                    }
                                )
                            }
                        }

                        else -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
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
                                        UnifiedColorButton(
                                            label = "Color",
                                            colorArgb = drawingState.brushColorArgb,
                                            onColorChange = { onUpdateState(drawingState.copy(brushColorArgb = it)) },
                                            testTag = "drawing_brush_color_button"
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
                                        UnifiedColorButton(
                                            label = "Color",
                                            colorArgb = drawingState.brushColorArgb,
                                            onColorChange = { onUpdateState(drawingState.copy(brushColorArgb = it)) },
                                            testTag = "drawing_fill_color_button"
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
                                        if (drawingState.brushType.isImageEffectBrush) {
                                            DrawingSliderRow(
                                                label = "Opacity",
                                                value = drawingState.brushOpacity * 100f,
                                                range = 5f..100f,
                                                valueText = "${(drawingState.brushOpacity * 100f).roundToInt()}%",
                                                onValueChange = { onUpdateState(drawingState.copy(brushOpacity = (it / 100f).coerceIn(0.05f, 1f))) },
                                                testTag = "drawing_settings_opacity"
                                            )
                                        }
                                        DrawingSliderRow(
                                            label = "Hardness",
                                            value = drawingState.brushHardness * 100f,
                                            range = 0f..100f,
                                            valueText = "${(drawingState.brushHardness * 100f).roundToInt()}%",
                                            onValueChange = {
                                                val v = (it / 100f).coerceIn(0f, 1f)
                                                onUpdateState(
                                                    if (drawingState.brushType.isImageEffectBrush) {
                                                        drawingState.copy(brushHardness = v)
                                                    } else {
                                                        drawingState.copy(brushHardness = v, savedNormalHardness = v)
                                                    }
                                                )
                                            },
                                            testTag = "drawing_settings_hardness"
                                        )
                                        DrawingSliderRow(
                                            label = "Smoothing",
                                            value = drawingState.brushSmoothing * 100f,
                                            range = 0f..100f,
                                            valueText = "${(drawingState.brushSmoothing * 100f).roundToInt()}%",
                                            onValueChange = {
                                                val v = (it / 100f).coerceIn(0f, 1f)
                                                onUpdateState(
                                                    if (drawingState.brushType.isImageEffectBrush) {
                                                        drawingState.copy(brushSmoothing = v)
                                                    } else {
                                                        drawingState.copy(brushSmoothing = v, savedNormalSmoothing = v)
                                                    }
                                                )
                                            },
                                            testTag = "drawing_settings_smoothing"
                                        )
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
                DrawingRailButton(
                    Icons.Rounded.Brush,
                    "Brush",
                    drawingState.activeTab == DrawingToolTab.BRUSH && !drawingState.isMaskBrushActive && !drawingState.showBrushLibrary && !drawingState.showScalePanel,
                    "drawing_tab_brush"
                ) {
                    onUpdateState(drawingState.copy(activeTab = DrawingToolTab.BRUSH, isMaskBrushActive = false, showBrushLibrary = false, showScalePanel = false, isEyedropperActive = false))
                }
                DrawingRailButton(
                    Icons.Rounded.AutoFixOff,
                    "Eraser",
                    drawingState.activeTab == DrawingToolTab.ERASER && !drawingState.isMaskBrushActive && !drawingState.showBrushLibrary && !drawingState.showScalePanel,
                    "drawing_tab_eraser"
                ) {
                    onUpdateState(drawingState.copy(activeTab = DrawingToolTab.ERASER, isMaskBrushActive = false, showBrushLibrary = false, showScalePanel = false, isEyedropperActive = false, selectedStrokeId = null))
                }
                DrawingRailButton(
                    Icons.Rounded.FormatColorFill,
                    "Fill",
                    drawingState.activeTab == DrawingToolTab.FILL && !drawingState.isMaskBrushActive && !drawingState.showBrushLibrary && !drawingState.showScalePanel,
                    "drawing_tab_fill"
                ) {
                    onUpdateState(drawingState.copy(activeTab = DrawingToolTab.FILL, isMaskBrushActive = false, showBrushLibrary = false, showScalePanel = false, isEyedropperActive = false, selectedStrokeId = null))
                }
                DrawingRailButton(
                    Icons.Rounded.Tune,
                    "Settings",
                    drawingState.activeTab == DrawingToolTab.SETTINGS && !drawingState.isMaskBrushActive && !drawingState.showBrushLibrary && !drawingState.showScalePanel,
                    "drawing_tab_settings"
                ) {
                    onUpdateState(drawingState.copy(activeTab = DrawingToolTab.SETTINGS, isMaskBrushActive = false, showBrushLibrary = false, showScalePanel = false, isEyedropperActive = false))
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

/**
 * Symmetric upright scissors icon matching the user's reference screenshot:
 * two crossed blades pointing straight up with two circular finger rings below.
 */
@Composable
private fun ScissorsIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokePx = size.minDimension * 0.115f
        val ringR = size.minDimension * 0.165f
        val ringCy = h * 0.76f
        val leftCx = w * 0.27f
        val rightCx = w * 0.73f

        // Two crossed blades from handle tops up through center pivot to sharp upper V tips
        drawLine(
            color = tint,
            start = Offset(w * 0.37f, h * 0.63f),
            end = Offset(w * 0.72f, h * 0.14f),
            strokeWidth = strokePx,
            cap = StrokeCap.Round
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.63f, h * 0.63f),
            end = Offset(w * 0.28f, h * 0.14f),
            strokeWidth = strokePx,
            cap = StrokeCap.Round
        )

        // Two symmetric bottom handle rings
        drawCircle(
            color = tint,
            radius = ringR,
            center = Offset(leftCx, ringCy),
            style = Stroke(width = strokePx)
        )
        drawCircle(
            color = tint,
            radius = ringR,
            center = Offset(rightCx, ringCy),
            style = Stroke(width = strokePx)
        )
    }
}

/**
 * Color Eraser control row inside the Drawing Mask tab:
 *  - Left (outside): Eyedropper button that activates the draggable circular canvas loupe
 *  - Right: Rounded square swatch (transparent checkerboard by default, no "Color" label) + HEX code only.
 *    Tapping opens the exact existing [UnifiedColorPickerDialog] unchanged.
 */
@Composable
private fun MaskColorEraserRow(
    selectedColorArgb: Long?,
    isEyedropperActive: Boolean,
    onToggleEyedropper: () -> Unit,
    onPickColor: (Long?) -> Unit
) {
    val eyedropperHost = LocalColorPickerEyedropper.current
    var showPicker by remember { mutableStateOf(false) }
    var activePickerColor by remember { mutableStateOf(selectedColorArgb ?: 0x00FFFFFFL) }
    if (!showPicker) {
        activePickerColor = selectedColorArgb ?: 0x00FFFFFFL
    }

    val hexLabel = if (selectedColorArgb == null) {
        "#------"
    } else {
        "#%06X".format(selectedColorArgb.toInt() and 0xFFFFFF)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Outside Eyedropper button on the left
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(44.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (isEyedropperActive) DrawAccent.copy(alpha = 0.22f) else DrawControlBg)
                .border(
                    width = if (isEyedropperActive) 1.5.dp else 1.dp,
                    color = if (isEyedropperActive) DrawAccent else Color(0xFF3A4150),
                    shape = RoundedCornerShape(10.dp)
                )
                .clickable(role = Role.Button, onClick = onToggleEyedropper)
                .semantics {
                    contentDescription = "Pick erase color from canvas"
                    selected = isEyedropperActive
                }
                .testTag("drawing_mask_eyedropper_button"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Colorize,
                contentDescription = null,
                tint = if (isEyedropperActive) DrawAccent else DrawTextPrimary,
                modifier = Modifier.size(20.dp)
            )
        }

        // Right: Swatch + HEX code box (NO "Color" word, transparent checkerboard until user picks)
        Row(
            modifier = Modifier
                .weight(1f)
                .minimumInteractiveComponentSize()
                .height(44.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(DrawControlBg)
                .border(1.dp, Color(0xFF3A4150), RoundedCornerShape(10.dp))
                .clickable(role = Role.Button) {
                    activePickerColor = selectedColorArgb ?: 0x00FFFFFFL
                    showPicker = true
                }
                .padding(horizontal = 12.dp)
                .semantics {
                    contentDescription = "Erase color $hexLabel, tap to choose"
                }
                .testTag("drawing_mask_color_button"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .border(1.8.dp, Color.White, RoundedCornerShape(6.dp))
            ) {
                if (selectedColorArgb == null) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cell = 6.dp.toPx()
                        val cols = (size.width / cell).toInt() + 1
                        val rows = (size.height / cell).toInt() + 1
                        for (r in 0..rows) {
                            for (c in 0..cols) {
                                drawRect(
                                    color = if ((r + c) % 2 == 0) Color(0xFFFFFFFF) else Color(0xFFC8CED8),
                                    topLeft = Offset(c * cell, r * cell),
                                    size = Size(cell, cell)
                                )
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(selectedColorArgb.toInt()))
                    )
                }
            }

            Text(
                text = hexLabel,
                color = if (selectedColorArgb == null) DrawTextMuted else DrawTextPrimary,
                fontFamily = JetBrainsMonoFont,
                fontWeight = FontWeight.Medium,
                fontSize = 12.5.sp,
                maxLines = 1
            )
        }
    }

    if (showPicker) {
        UnifiedColorPickerDialog(
            initialColorArgb = activePickerColor,
            onColorChange = { updated ->
                activePickerColor = updated
                // Any color selected from the unchanged dialog immediately erases matching pixels
                val solidArgb = (updated and 0x00FFFFFFL) or 0xFF000000L
                onPickColor(solidArgb)
            },
            onRequestEyedropper = if (eyedropperHost != null) {
                {
                    showPicker = false
                    eyedropperHost { pickedRgb ->
                        val solidArgb = (pickedRgb and 0x00FFFFFFL) or 0xFF000000L
                        activePickerColor = solidArgb
                        onPickColor(solidArgb)
                        showPicker = true
                    }
                }
            } else null,
            onDismiss = { showPicker = false }
        )
    }
}

