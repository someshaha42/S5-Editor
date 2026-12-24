package com.example.features.panels

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.depth.DepthEffectType
import com.example.core.effects.UnifiedEffectType
import com.example.core.emboss.EmbossStyle
import com.example.core.model.BezierControlPoint
import com.example.core.model.BounceCurveData
import com.example.core.model.CanvasBackgroundSettings
import com.example.core.model.CanvasBackgroundTarget
import com.example.core.model.ClipSpeedCurveData
import com.example.core.model.ClipSpeedMode
import com.example.core.model.ClipSpeedPreset
import com.example.core.model.CropSettings
import com.example.core.model.DrawingEditorState
import com.example.core.model.FilterSettings
import com.example.core.model.KeyframeGraphTab
import com.example.core.model.LayerShadowBundle
import com.example.core.model.LayerType
import com.example.core.model.LayerMaskData
import com.example.core.model.LayerMaskShape
import com.example.core.model.LineCurveData
import com.example.core.model.OptionPanelType
import com.example.core.model.ShadowToolTab
import com.example.core.model.SpeedCurveCategory
import com.example.core.model.StepCurveData
import com.example.core.model.TextStyleSettings
import com.example.core.model.TransformMoveAxis
import com.example.core.model.TransformRotationAxis
import com.example.core.model.TransformState
import com.example.core.model.TransformToolTab
import com.example.core.service.KeyframeGraphService
import com.example.features.editor.S5UiState
import com.example.features.panels.tools.CurveGraphPanelBody
import com.example.features.panels.tools.DrawingPanelBody
import com.example.features.panels.tools.EffectPanelBody
import com.example.features.panels.tools.FilterPanelBody
import com.example.features.panels.tools.MaskPanelBody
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
    onSelectSpeedMode: (ClipSpeedMode) -> Unit = {},
    onSelectSpeedCurveCategory: (SpeedCurveCategory) -> Unit = {},
    onUpdateSpeedCurve: (ClipSpeedCurveData) -> Unit = {},
    onSelectSpeedPreset: (ClipSpeedPreset) -> Unit = {},
    onResetActiveSpeedPreset: () -> Unit = {},
    onBeginSpeedCurveEdit: () -> Unit = {},
    onUpdateCanvasBackground: (CanvasBackgroundSettings) -> Unit,
    onSelectBackgroundTarget: (CanvasBackgroundTarget) -> Unit,
    onToggleEyedropper: () -> Unit,
    onAddMediaUri: (Uri?, Boolean, String, Boolean) -> Unit,
    onFlipSelected: () -> Unit,
    onSelectGraphTab: (KeyframeGraphTab) -> Unit = {},
    onUpdateBezierHandles: (BezierControlPoint, BezierControlPoint) -> Unit = { _, _ -> },
    onUpdateBounceCurve: (BounceCurveData) -> Unit = {},
    onUpdateStepCurve: (StepCurveData) -> Unit = {},
    onUpdateLineCurve: (LineCurveData) -> Unit = {},
    onUpdatePresetStyleCurve: (KeyframeGraphTab, BezierControlPoint) -> Unit = { _, _ -> },
    onUpdateGraphPlayheadX: (Float) -> Unit = {},
    onResetCurveGraph: () -> Unit = {},
    onToggleGraphKeyframePoint: () -> Unit = {},
    onMoveGraphCustomPoint: (String, Float, Float) -> Unit = { _, _, _ -> },
    onBeginGraphEdit: () -> Unit = {},
    onSelectTransformTab: (TransformToolTab) -> Unit = {},
    onSelectTransformMoveAxis: (TransformMoveAxis) -> Unit = {},
    onSelectTransformRotationAxis: (TransformRotationAxis) -> Unit = {},
    onToggleTransformScaleLinked: () -> Unit = {},
    onUpdateDraftTransform: (TransformState) -> Unit = {},
    onResetActiveTransform: () -> Unit = {},
    onUpdateDrawingState: (DrawingEditorState) -> Unit = {},
    onDrawingUndo: () -> Unit = {},
    onDrawingRedo: () -> Unit = {},
    onDrawingClear: () -> Unit = {},
    onDrawingCutToNewLayer: () -> Unit = {},
    onSelectMaskShape: (LayerMaskShape) -> Unit = {},
    onToggleMaskInvert: () -> Unit = {},
    onUpdateMaskFade: (Float) -> Unit = {},
    onTriggerMaskAutoFit: () -> Unit = {},
    effectThumbnails: Map<UnifiedEffectType, Bitmap> = emptyMap(),
    depthEffectThumbnails: Map<DepthEffectType, Bitmap> = emptyMap(),
    embossEffectThumbnails: Map<EmbossStyle, Bitmap> = emptyMap(),
    isGeneratingEffectThumbnails: Boolean = false,
    isProcessingEffectPreview: Boolean = false,
    isRenderingEffectFinal: Boolean = false,
    effectErrorMessage: String? = null,
    onSelectEffectType: (UnifiedEffectType) -> Unit = {},
    onUpdateEffectIntensity: (Float) -> Unit = {},
    onUpdateColoredShadowColor: (Long) -> Unit = {},
    onSelectDepthEffectType: (DepthEffectType) -> Unit = {},
    onUpdateDepthEffectValue: (Float) -> Unit = {},
    onUpdateExtrusionColorBlend: (Float) -> Unit = {},
    onUpdateExtrusionColor: (Long) -> Unit = {},
    onSelectEmbossStyle: (EmbossStyle) -> Unit = {},
    onUpdateEmbossDepth: (Float) -> Unit = {},
    onClearEffect: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.backgroundBrush)
    ) {
        // Strict Header Row (Mask panel owns its own video-matched border slider + header row)
        if (panel != OptionPanelType.MASK) {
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
                val headerTitle = if (panel == OptionPanelType.EFFECT && state.isEffectSettingsOpen) {
                    state.draftUnifiedEffect.type?.displayName
                        ?: state.draftDepthEffect.type?.shortName
                        ?: state.draftEffect.style?.shortName
                        ?: panel.title
                } else {
                    panel.title
                }
                Text(
                    text = headerTitle,
                    color = palette.textPrimary,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 56.dp)
                )
            }
            Row(
                modifier = Modifier.align(Alignment.CenterEnd),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (panel == OptionPanelType.TRANSFORM) {
                    IconButton(
                        onClick = onResetActiveTransform,
                        modifier = Modifier.testTag("transform_header_reset")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = stringResource(R.string.action_reset),
                            tint = palette.textPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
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
                if (panel == OptionPanelType.CURVE_GRAPH) {
                    val allowKeypoints = state.graphEditor.activeTab.supportsSliderAndKeypoints
                    val hasPointAtPlayhead = allowKeypoints && KeyframeGraphService.findCustomPointNear(
                        points = state.graphEditor.activePoints,
                        x = state.graphEditor.activePlayheadX,
                        toleranceX = 0.045f
                    ) != null
                    IconButton(
                        onClick = onResetCurveGraph,
                        modifier = Modifier.testTag("graph_header_reset")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = stringResource(R.string.action_reset),
                            tint = palette.textPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    IconButton(
                        onClick = onToggleGraphKeyframePoint,
                        enabled = allowKeypoints,
                        modifier = Modifier
                            .alpha(if (allowKeypoints) 1f else 0.25f)
                            .testTag("graph_header_add_remove_point")
                            .semantics {
                                contentDescription = if (hasPointAtPlayhead) {
                                    "Remove keyframe point"
                                } else {
                                    "Add keyframe point"
                                }
                            }
                    ) {
                        GraphKeyframeToggleIcon(
                            isRemove = hasPointAtPlayhead,
                            tint = palette.textPrimary,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
                if (panel == OptionPanelType.EFFECT && (isProcessingEffectPreview || isRenderingEffectFinal)) {
                    CircularProgressIndicator(
                        color = palette.textPrimary,
                        strokeWidth = 2.dp,
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .size(16.dp)
                    )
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
        }

        // Body dispatched to each tool's dedicated file — all Option Panels stay compact,
        // centered, and gesture-safe inside generous outer margins so edge swipes never exit the app.
        val isDedicatedCompactCard = panel == OptionPanelType.CURVE_GRAPH ||
            panel == OptionPanelType.TRANSFORM ||
            panel == OptionPanelType.SHADOW ||
            panel == OptionPanelType.DRAWING ||
            panel == OptionPanelType.SPEED ||
            panel == OptionPanelType.MASK ||
            panel == OptionPanelType.EFFECT

        if (isDedicatedCompactCard) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                when (panel) {
                    OptionPanelType.DRAWING -> DrawingPanelBody(
                        drawingState = state.drawingEditor,
                        onUpdateState = onUpdateDrawingState,
                        onUndo = onDrawingUndo,
                        onRedo = onDrawingRedo,
                        onCutSelectionToNewLayer = onDrawingCutToNewLayer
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
                        onUpdateStep = onUpdateStepCurve,
                        onUpdateLine = onUpdateLineCurve,
                        onUpdatePresetStyle = onUpdatePresetStyleCurve,
                        onUpdatePlayheadX = onUpdateGraphPlayheadX,
                        onMoveCustomPoint = onMoveGraphCustomPoint,
                        onBeginGraphEdit = onBeginGraphEdit
                    )
                    OptionPanelType.SPEED -> SpeedPanelBody(
                        speed = state.draftSpeed,
                        keepPitch = state.draftKeepPitch,
                        pitch = state.draftPitch,
                        speedMode = state.draftSpeedMode,
                        curveCategory = state.draftSpeedCurveCategory,
                        speedCurve = state.draftSpeedCurve,
                        activeSpeedPreset = state.draftSpeedActivePreset,
                        savedSpeedCurves = state.draftSavedSpeedCurves,
                        originalDurationSec = state.draftSpeedBaseDurationUs.coerceAtLeast(50_000L).toDouble() / 1_000_000.0,
                        onUpdate = onUpdateSpeed,
                        onSelectMode = onSelectSpeedMode,
                        onSelectCurveCategory = onSelectSpeedCurveCategory,
                        onUpdateSpeedCurve = onUpdateSpeedCurve,
                        onSelectSpeedPreset = onSelectSpeedPreset,
                        onResetActiveSpeedPreset = onResetActiveSpeedPreset,
                        onBeginCurveEdit = onBeginSpeedCurveEdit
                    )
                    OptionPanelType.MASK -> MaskPanelBody(
                        mask = state.draftMask,
                        isAutoFitting = state.isMaskAutoFitting,
                        autoFitMessage = state.maskAutoFitMessage,
                        onSelectShape = onSelectMaskShape,
                        onToggleInvert = onToggleMaskInvert,
                        onUpdateFade = onUpdateMaskFade,
                        onTriggerAutoFit = onTriggerMaskAutoFit,
                        onCancel = onCancel,
                        onApply = onApply
                    )
                    OptionPanelType.EFFECT -> {
                        val targetLayer = state.draftEffectTargetLayerId?.let { id ->
                            state.activeProject?.layers?.firstOrNull { it.id == id }
                        } ?: state.selectedLayer
                        EffectPanelBody(
                            draftUnifiedEffect = state.draftUnifiedEffect,
                            savedUnifiedEffect = targetLayer?.unifiedEffect,
                            draftDepthEffect = state.draftDepthEffect,
                            savedDepthEffect = targetLayer?.depthEffect,
                            draftEmbossEffect = state.draftEffect,
                            savedEmbossEffect = targetLayer?.embossEffect,
                            isShowingSettings = state.isEffectSettingsOpen,
                            unifiedThumbnails = effectThumbnails,
                            depthThumbnails = depthEffectThumbnails,
                            embossThumbnails = embossEffectThumbnails,
                            isGeneratingThumbnails = isGeneratingEffectThumbnails,
                            errorMessage = effectErrorMessage,
                            onSelectUnifiedEffect = onSelectEffectType,
                            onUnifiedIntensityChange = onUpdateEffectIntensity,
                            onColoredShadowColorChange = onUpdateColoredShadowColor,
                            onSelectDepthEffect = onSelectDepthEffectType,
                            onDepthValueChange = onUpdateDepthEffectValue,
                            onExtrusionColorBlendChange = onUpdateExtrusionColorBlend,
                            onExtrusionColorChange = onUpdateExtrusionColor,
                            onSelectEmbossStyle = onSelectEmbossStyle,
                            onEmbossDepthChange = onUpdateEmbossDepth,
                            onClearEffect = onClearEffect
                        )
                    }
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
                            OptionPanelType.TEXT -> TextPanelBody(
                                style = state.draftText,
                                focusTrigger = state.focusTextInputTrigger,
                                onUpdate = onUpdateText
                            )
                            OptionPanelType.FILTER -> FilterPanelBody(filter = state.draftFilter, onUpdate = onUpdateFilter)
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

/**
 * Outlined circle with a `+` or `-` badge at the upper-right, matching the graph header keyframe icon.
 */
@Composable
private fun GraphKeyframeToggleIcon(
    isRemove: Boolean,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val stroke = 2.dp.toPx()
        val circleRadius = size.minDimension * 0.30f
        val circleCenter = Offset(size.width * 0.42f, size.height * 0.58f)
        drawCircle(
            color = tint,
            radius = circleRadius,
            center = circleCenter,
            style = Stroke(width = stroke)
        )

        val badgeCenter = Offset(size.width * 0.78f, size.height * 0.24f)
        val arm = size.minDimension * 0.14f
        drawLine(
            color = tint,
            start = Offset(badgeCenter.x - arm, badgeCenter.y),
            end = Offset(badgeCenter.x + arm, badgeCenter.y),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        if (!isRemove) {
            drawLine(
                color = tint,
                start = Offset(badgeCenter.x, badgeCenter.y - arm),
                end = Offset(badgeCenter.x, badgeCenter.y + arm),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
        }
    }
}
