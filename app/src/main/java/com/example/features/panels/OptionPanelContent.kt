package com.example.features.panels

import android.net.Uri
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.model.BezierControlPoint
import com.example.core.model.BounceCurveData
import com.example.core.model.CanvasBackgroundSettings
import com.example.core.model.CanvasBackgroundTarget
import com.example.core.model.CropSettings
import com.example.core.model.DrawingEditorState
import com.example.core.model.FilterSettings
import com.example.core.model.KeyframeGraphTab
import com.example.core.model.LayerShadowBundle
import com.example.core.model.LayerType
import com.example.core.model.OptionPanelType
import com.example.core.model.ShadowToolTab
import com.example.core.model.StepCurveData
import com.example.core.model.TextStyleSettings
import com.example.core.model.TransformMoveAxis
import com.example.core.model.TransformRotationAxis
import com.example.core.model.TransformState
import com.example.core.model.TransformToolTab
import com.example.features.editor.S5UiState
import com.example.features.panels.tools.AudioPanelBody
import com.example.features.panels.tools.CurveGraphPanelBody
import com.example.features.panels.tools.DrawingPanelBody
import com.example.features.panels.tools.FilterPanelBody
import com.example.features.panels.tools.MediaPanelBody
import com.example.features.panels.tools.ShadowPanelBody
import com.example.features.panels.tools.SpeedPanelBody
import com.example.features.panels.tools.TextPanelBody
import com.example.features.panels.tools.TransformPanelBody
import com.example.features.panels.tools.VolumePanelBody
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalS5Palette

/**
 * Option Panel Mode router with strict header row:
 * Left [X] Cancel, Center Tool Name, Right [✓] Apply.
 * Each tool's implementation lives in its own dedicated file under features/panels/tools/.
 */
@Composable
fun OptionPanelSection(
    panel: OptionPanelType,
    state: S5UiState,
    onCancel: () -> Unit,
    onApply: () -> Unit,
    onSelectShadowTab: (ShadowToolTab) -> Unit = {},
    onUpdateShadow: (LayerShadowBundle) -> Unit = {},
    onResetActiveShadow: () -> Unit = {},
    onUpdateFade: (Float, Float) -> Unit,
    onUpdateFilter: (FilterSettings) -> Unit,
    onUpdateCrop: (CropSettings) -> Unit,
    onUpdateText: (TextStyleSettings) -> Unit,
    onUpdateVolume: (Float) -> Unit,
    onUpdateSpeed: (Float, Boolean, Float) -> Unit,
    onUpdateCanvasBackground: (CanvasBackgroundSettings) -> Unit,
    onSelectBackgroundTarget: (CanvasBackgroundTarget) -> Unit,
    onToggleEyedropper: () -> Unit,
    onAddMediaUri: (Uri?, Boolean, String, Boolean) -> Unit,
    onAddAudio: (String, String?) -> Unit,
    onExtractAudio: () -> Unit,
    onOpenSpeedGraph: () -> Unit,
    onOpenCurveGraph: () -> Unit,
    onOpenAudioFx: () -> Unit,
    onOpenEq: () -> Unit,
    onFlipSelected: () -> Unit,
    onSelectGraphTab: (KeyframeGraphTab) -> Unit = {},
    onUpdateBezierHandles: (BezierControlPoint, BezierControlPoint) -> Unit = { _, _ -> },
    onUpdateBounceCurve: (BounceCurveData) -> Unit = {},
    onUpdateStepCurve: (StepCurveData) -> Unit = {},
    onSelectTransformTab: (TransformToolTab) -> Unit = {},
    onSelectTransformMoveAxis: (TransformMoveAxis) -> Unit = {},
    onSelectTransformRotationAxis: (TransformRotationAxis) -> Unit = {},
    onToggleTransformScaleLinked: () -> Unit = {},
    onUpdateDraftTransform: (TransformState) -> Unit = {},
    onUpdateDrawingState: (DrawingEditorState) -> Unit = {},
    onDrawingUndo: () -> Unit = {},
    onDrawingRedo: () -> Unit = {},
    onDrawingClear: () -> Unit = {},
    onDrawingCutToNewLayer: () -> Unit = {},
    onDrawingSelectLayer: (String) -> Unit = {},
    onDrawingCreateNewLayer: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.backgroundBrush)
    ) {
        // Strict Header Row: [ X ]  Tool Name  [ (Reset for Drawing)  ✓ ]
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .background(palette.barSurface)
                .padding(horizontal = 8.dp)
        ) {
            IconButton(
                onClick = onCancel,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .testTag("option_panel_cancel")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.action_cancel),
                    tint = palette.textPrimary,
                    modifier = Modifier.size(26.dp)
                )
            }
            if (panel == OptionPanelType.CANVAS_BACKGROUND) {
                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.cardSurface)
                        .border(1.dp, palette.borderSubtle.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val tabs = listOf(
                        CanvasBackgroundTarget.BACKGROUND to "Background",
                        CanvasBackgroundTarget.CURRENT_LAYER to "Current Layer"
                    )
                    tabs.forEach { (target, label) ->
                        val isSelected = state.canvasBackgroundTarget == target
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSelected) palette.cardElevated else Color.Transparent)
                                .then(
                                    if (isSelected) {
                                        Modifier.border(1.dp, palette.selectionBorder, RoundedCornerShape(8.dp))
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable { onSelectBackgroundTarget(target) }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .testTag(
                                    if (target == CanvasBackgroundTarget.BACKGROUND) {
                                        "canvas_bg_tab_background"
                                    } else {
                                        "canvas_bg_tab_current_layer"
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = if (isSelected) palette.textPrimary else palette.textMuted,
                                fontFamily = InterFont,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 12.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = panel.title,
                    color = palette.textPrimary,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            Row(
                modifier = Modifier.align(Alignment.CenterEnd),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (panel == OptionPanelType.DRAWING) {
                    IconButton(
                        onClick = onDrawingClear,
                        modifier = Modifier.testTag("drawing_header_reset")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = stringResource(R.string.action_reset),
                            tint = palette.textPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                IconButton(
                    onClick = onApply,
                    modifier = Modifier.testTag("option_panel_apply")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = stringResource(R.string.action_apply),
                        tint = palette.textPrimary,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }

        // Body dispatched to each tool's dedicated file — all Option Panels stay compact,
        // centered, and gesture-safe inside generous outer margins so edge swipes never exit the app.
        val isDedicatedCompactCard = panel == OptionPanelType.CURVE_GRAPH ||
            panel == OptionPanelType.TRANSFORM ||
            panel == OptionPanelType.SHADOW ||
            panel == OptionPanelType.DRAWING

        if (isDedicatedCompactCard) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                when (panel) {
                    OptionPanelType.DRAWING -> DrawingPanelBody(
                        drawingState = state.drawingEditor,
                        drawingLayers = state.activeProject?.layers.orEmpty().filter { it.type == LayerType.DRAWING },
                        onUpdateState = onUpdateDrawingState,
                        onUndo = onDrawingUndo,
                        onRedo = onDrawingRedo,
                        onCutSelectionToNewLayer = onDrawingCutToNewLayer,
                        onSelectDrawingLayer = onDrawingSelectLayer,
                        onCreateNewDrawingLayer = onDrawingCreateNewLayer
                    )
                    OptionPanelType.SHADOW -> ShadowPanelBody(
                        effects = state.draftShadow,
                        activeTab = state.shadowTab,
                        onSelectTab = onSelectShadowTab,
                        onUpdateEffects = onUpdateShadow,
                        onResetActiveEffect = onResetActiveShadow
                    )
                    OptionPanelType.TRANSFORM -> TransformPanelBody(
                        transform = state.draftTransform,
                        activeTab = state.transformTab,
                        moveAxis = state.transformMoveAxis,
                        rotationAxis = state.transformRotationAxis,
                        isScaleLinked = state.isTransformScaleLinked,
                        onSelectTab = onSelectTransformTab,
                        onSelectMoveAxis = onSelectTransformMoveAxis,
                        onSelectRotationAxis = onSelectTransformRotationAxis,
                        onToggleScaleLinked = onToggleTransformScaleLinked,
                        onUpdateTransform = onUpdateDraftTransform
                    )
                    OptionPanelType.CURVE_GRAPH -> CurveGraphPanelBody(
                        state = state.graphEditor,
                        onSelectTab = onSelectGraphTab,
                        onUpdateBezierHandles = onUpdateBezierHandles,
                        onUpdateBounce = onUpdateBounceCurve,
                        onUpdateStep = onUpdateStepCurve
                    )
                    else -> Unit
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(palette.bgTop)
                    .padding(start = 28.dp, end = 28.dp, top = 10.dp, bottom = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 420.dp)
                        .fillMaxWidth()
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(18.dp))
                        .border(1.dp, palette.borderSubtle.copy(alpha = 0.65f), RoundedCornerShape(18.dp))
                        .background(palette.cardSurface.copy(alpha = 0.92f))
                        .systemGestureExclusion()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        when (panel) {
                            OptionPanelType.MEDIA -> MediaPanelBody(onAddMediaUri = onAddMediaUri)
                            OptionPanelType.AUDIO -> AudioPanelBody(
                                onAddAudio = onAddAudio,
                                onExtractAudio = onExtractAudio,
                                onOpenEq = onOpenEq,
                                onOpenAudioFx = onOpenAudioFx
                            )
                            OptionPanelType.TEXT -> TextPanelBody(
                                style = state.draftText,
                                focusTrigger = state.focusTextInputTrigger,
                                onUpdate = onUpdateText
                            )
                            OptionPanelType.FILTER -> FilterPanelBody(filter = state.draftFilter, onUpdate = onUpdateFilter)
                            OptionPanelType.SPEED -> SpeedPanelBody(
                                speed = state.draftSpeed,
                                keepPitch = state.draftKeepPitch,
                                pitch = state.draftPitch,
                                onUpdate = onUpdateSpeed,
                                onOpenSpeedGraph = onOpenSpeedGraph,
                                onOpenCurveGraph = onOpenCurveGraph
                            )
                            OptionPanelType.VOLUME -> VolumePanelBody(
                                volume = state.draftVolume,
                                fadeIn = state.draftFadeIn,
                                fadeOut = state.draftFadeOut,
                                onVolumeChange = onUpdateVolume,
                                onFadeChange = onUpdateFade
                            )
                            OptionPanelType.CANVAS_BACKGROUND -> {
                                val isLayerTab = state.canvasBackgroundTarget == CanvasBackgroundTarget.CURRENT_LAYER
                                val allLayers = state.activeProject?.layers.orEmpty()
                                val targetLayer = state.draftBackgroundTargetLayerId?.let { id ->
                                    allLayers.firstOrNull { it.id == id }
                                }
                                CanvasBackgroundPanelBody(
                                    background = if (isLayerTab) state.draftLayerBackground else state.draftCanvasBackground,
                                    referenceLayer = if (isLayerTab) targetLayer else findCanvasReferenceLayer(allLayers),
                                    isEyedropperActive = state.isEyedropperActive,
                                    onToggleEyedropper = onToggleEyedropper,
                                    onUpdate = onUpdateCanvasBackground,
                                    emptyTargetHint = if (isLayerTab && targetLayer == null) {
                                        "No visible layer at the current playhead."
                                    } else null
                                )
                            }
                            else -> Unit
                        }
                    }
                }
            }
        }
    }
}
