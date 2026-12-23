package com.example.features.editor

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Vignette
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.core.depth.DepthEffectData
import com.example.core.depth.ui.DepthEffectPreviewViewModel
import com.example.core.effects.UnifiedEffectData
import com.example.core.effects.UnifiedEffectsViewModel
import com.example.core.emboss.EmbossEffectData
import com.example.core.emboss.EmbossPreviewViewModel
import com.example.core.model.EditorMode
import com.example.core.model.ExportResolution
import com.example.core.model.LayerMaskShape
import com.example.core.model.LayerType
import com.example.core.model.OptionPanelType
import com.example.core.model.OverlayScreen
import com.example.core.model.TransformState
import com.example.core.service.TimelineTrackingService
import kotlin.math.roundToInt
import com.example.features.audiofx.EraserMaskScreen
import com.example.features.editor.tools.BottomToolItem
import com.example.features.editor.tools.CurveGraphToolButton
import com.example.features.editor.tools.DeleteLayerToolButton
import com.example.features.editor.tools.ExportPopupOverlay
import com.example.features.editor.tools.FullscreenPlayerOverlay
import com.example.features.editor.tools.KeyframeToolButton
import com.example.features.editor.tools.PlayPauseToolButton
import com.example.features.editor.tools.RedBeadedSplitterBar
import com.example.features.editor.tools.RedoToolButton
import com.example.features.editor.tools.SplitClipToolButton
import com.example.features.editor.tools.UndoToolButton
import com.example.features.graphs.SpeedGraphEditorScreen
import com.example.features.panels.CanvasBackgroundSurface
import com.example.features.panels.OptionPanelSection
import com.example.features.panels.findCanvasReferenceLayer
import com.example.features.panels.tools.EmbossLayerSourceLoader
import com.example.ui.components.AspectRatioSelectorButton
import com.example.ui.components.GlossyRedPillButton
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette
import com.example.ui.theme.S5Red

/**
 * Main Editor Screen orchestrating the 2-Mode Layout.
 * Each individual icon, control tool, overlay, and option panel lives in its own dedicated file
 * under features/editor/tools/ or features/panels/tools/ so edits stay completely isolated.
 */
@Composable
fun EditorScreen(
    state: S5UiState,
    viewModel: EditorViewModel
) {
    val project = state.activeProject ?: return
    val palette = LocalS5Palette.current
    var showResolutionMenu by remember { mutableStateOf(false) }
    var workspaceHeightPx by remember { mutableFloatStateOf(1f) }
    val canvasGestureBridge = rememberCanvasGestureBridge()
    var rootLayoutCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var maskPreviewBoundsInRoot by remember { mutableStateOf(Rect.Zero) }
    var maskOptionPanelBoundsInRoot by remember { mutableStateOf(Rect.Zero) }
    var activeMaskHandle by remember { mutableStateOf(MaskActiveHandle.NONE) }
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val liveTransformsState = viewModel.transformStateService.liveTransforms.collectAsStateWithLifecycle()
    val unifiedEffectsViewModel: UnifiedEffectsViewModel = viewModel()
    val unifiedEffectsUiState by unifiedEffectsViewModel.uiState.collectAsStateWithLifecycle()
    val depthPreviewViewModel: DepthEffectPreviewViewModel = viewModel()
    val depthUiState by depthPreviewViewModel.uiState.collectAsStateWithLifecycle()
    val embossPreviewViewModel: EmbossPreviewViewModel = viewModel()
    val embossUiState by embossPreviewViewModel.uiState.collectAsStateWithLifecycle()
    var effectSourceBitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    val toolbarPagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })

    LaunchedEffect(state.playback.isPlaying) {
        if (!state.playback.isPlaying) return@LaunchedEffect
        while (isActive) {
            withFrameNanos { frameNanos ->
                viewModel.onPlaybackFrameNanos(frameNanos)
            }
        }
    }

    val visibleCanvasLayers = remember(project.layers, state.playback.currentTimeUs) {
        project.layers
            .filter { !it.isHidden && it.type != LayerType.AUDIO && state.playback.currentTimeUs in it.startTimeUs..it.endTimeUs }
            .sortedBy { it.trackIndex }
    }
    var pendingPickerEyedropperCallback by remember { mutableStateOf<((Long) -> Unit)?>(null) }
    val isPickerEyedropperActive = pendingPickerEyedropperCallback != null

    val isMaskModeActive = state.editorMode == EditorMode.OPTION_PANEL &&
        state.activeOptionPanel == OptionPanelType.MASK &&
        !state.isFullscreenPreview &&
        state.activeOverlay == OverlayScreen.NONE &&
        !state.showExportSheet
    val maskTargetLayer = visibleCanvasLayers.firstOrNull { it.id == state.selectedLayerId }
        ?: visibleCanvasLayers.firstOrNull()
    val isFloatingMaskVisible = isMaskModeActive &&
        maskTargetLayer != null &&
        state.draftMask.canAdjustActiveMask()
    val maskLayerTransform = maskTargetLayer?.let {
        liveTransformsState.value[it.id] ?: it.baseTransform
    } ?: TransformState()

    LaunchedEffect(isFloatingMaskVisible) {
        if (!isFloatingMaskVisible) {
            activeMaskHandle = MaskActiveHandle.NONE
        }
    }

    val isEffectModeActive = state.editorMode == EditorMode.OPTION_PANEL &&
        state.activeOptionPanel == OptionPanelType.EFFECT
    val effectTargetLayer = remember(project.layers, state.draftEffectTargetLayerId, state.selectedLayerId) {
        val targetId = state.draftEffectTargetLayerId ?: state.selectedLayerId
        project.layers.firstOrNull { it.id == targetId }
            ?: project.layers.firstOrNull { !it.isHidden && it.type != LayerType.AUDIO }
    }
    val latestDraftUnified by rememberUpdatedState(state.draftUnifiedEffect)
    val latestDraftDepth by rememberUpdatedState(state.draftDepthEffect)
    val latestDraftEmboss by rememberUpdatedState(state.draftEffect)

    LaunchedEffect(isEffectModeActive, effectTargetLayer?.id, effectTargetLayer?.mediaUri, effectTargetLayer?.textStyle, effectTargetLayer?.drawingData) {
        if (!isEffectModeActive) {
            effectSourceBitmap = null
            unifiedEffectsViewModel.clearPreview()
            depthPreviewViewModel.clearPreview()
            embossPreviewViewModel.clearPreview()
            return@LaunchedEffect
        }
        val target = effectTargetLayer
        val src = if (target != null) {
            EmbossLayerSourceLoader.loadSourceBitmap(context, target, maxDecodeDim = 900)
        } else {
            EmbossLayerSourceLoader.loadDemoSampleBitmap(context)
        }
        effectSourceBitmap = src

        // Gallery sample thumbnails always showcase a crisp bold text sample ("Aa")
        // while tapping any card applies the effect to the real selected canvas object.
        val sampleTextBmp = EmbossLayerSourceLoader.loadEffectGallerySampleTextBitmap(context)
        val thumbKey = "effect_gallery_sample_text_v1"
        unifiedEffectsViewModel.loadThumbnails(thumbKey, sampleTextBmp)
        depthPreviewViewModel.loadThumbnails(thumbKey, sampleTextBmp)
        embossPreviewViewModel.loadThumbnails(thumbKey, sampleTextBmp)

        if (src != null) {
            when {
                latestDraftUnified.type != null && latestDraftUnified.isActive ->
                    unifiedEffectsViewModel.updatePreview(src, latestDraftUnified)
                latestDraftDepth.type != null && latestDraftDepth.isActive ->
                    depthPreviewViewModel.updatePreview(src, latestDraftDepth)
                latestDraftEmboss.style != null && latestDraftEmboss.isActive ->
                    embossPreviewViewModel.selectEffectAndPreview(src, latestDraftEmboss.style!!, latestDraftEmboss.depth)
            }
        }
    }

    val canvasGesturesEnabled = !state.isEyedropperActive &&
        !isPickerEyedropperActive &&
        state.activeOptionPanel != OptionPanelType.DRAWING &&
        state.activeOptionPanel != OptionPanelType.MASK &&
        !state.isFullscreenPreview &&
        state.activeOverlay == OverlayScreen.NONE &&
        !state.showExportSheet

    BackHandler {
        when {
            isPickerEyedropperActive -> pendingPickerEyedropperCallback = null
            state.activeOverlay != OverlayScreen.NONE -> viewModel.closeOverlay()
            state.showExportSheet -> viewModel.showExportSheet(false)
            isEffectModeActive && state.isEffectSettingsOpen -> {
                unifiedEffectsViewModel.setShowBeforeComparison(false)
                viewModel.backToEffectGallery()
            }
            state.editorMode == EditorMode.OPTION_PANEL -> {
                unifiedEffectsViewModel.clearPreview()
                depthPreviewViewModel.clearPreview()
                embossPreviewViewModel.clearPreview()
                viewModel.closeOptionPanel(false)
            }
            state.isFullscreenPreview -> viewModel.toggleFullscreenPreview()
            else -> viewModel.goHome()
        }
    }

    androidx.compose.runtime.CompositionLocalProvider(
        com.example.features.panels.tools.LocalColorPickerEyedropper provides { callback ->
            pendingPickerEyedropperCallback = callback
        }
    ) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.backgroundBrush)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .imePadding()
            .onGloballyPositioned { rootLayoutCoords = it }
            .continuousCanvasGestureTracking(
                bridge = canvasGestureBridge,
                rootCoordinatesProvider = { rootLayoutCoords },
                gesturesEnabled = canvasGesturesEnabled,
                visibleLayers = visibleCanvasLayers,
                selectedLayerId = state.selectedLayerId,
                transformStateService = viewModel.transformStateService,
                onSelectLayer = { viewModel.selectLayer(it) },
                onDoubleTapTextLayer = { viewModel.openTextEditorForLayer(it) },
                onBeginGesture = { id, source -> viewModel.beginGestureSession(id, source) },
                onUpdateGestureTransform = { id, transform, source ->
                    viewModel.updateGestureTransformLive(id, transform, source)
                },
                onEndGesture = { viewModel.endGestureSession() }
            )
            .continuousMaskGestureTracking(
                enabled = isFloatingMaskVisible,
                mask = state.draftMask,
                layerTransform = maskLayerTransform,
                frameBoundsInRoot = canvasGestureBridge.canvasFrameBoundsInRoot,
                previewBoundsInRoot = maskPreviewBoundsInRoot,
                optionPanelBoundsInRoot = maskOptionPanelBoundsInRoot,
                rootCoordinatesProvider = { rootLayoutCoords },
                onActiveHandleChange = { activeMaskHandle = it },
                onUpdateMask = { viewModel.updateDraftMask(it) }
            )
    ) {
        val activeCanvasBackground = if (state.activeOptionPanel == OptionPanelType.CANVAS_BACKGROUND) {
            state.draftCanvasBackground
        } else {
            project.canvasBackground
        }
        val bgReferenceLayer = remember(project.layers) {
            findCanvasReferenceLayer(project.layers)
        }

        Column(modifier = Modifier.fillMaxSize()) {
            // BAR 1 — TOP BAR (Hidden in fullscreen preview for true edge-to-edge playback)
            if (!state.isFullscreenPreview) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .background(palette.barSurface)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    // Position 1: Exit Button
                    IconButton(
                        onClick = { viewModel.goHome() },
                        modifier = Modifier.testTag("editor_exit_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_close),
                            tint = palette.textPrimary
                        )
                    }

                    // Position 2: Compact Canvas Background Preview Box + Arrow
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { viewModel.openOptionPanel(OptionPanelType.CANVAS_BACKGROUND) }
                            .testTag("editor_canvas_bg_selector"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.cardSurface)
                                .border(
                                    width = 1.dp,
                                    color = if (state.activeOptionPanel == OptionPanelType.CANVAS_BACKGROUND) {
                                        palette.selectionBorder
                                    } else {
                                        palette.borderSubtle
                                    },
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .padding(start = 5.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .border(1.dp, palette.borderSubtle, RoundedCornerShape(6.dp))
                            ) {
                                CanvasBackgroundSurface(
                                    background = activeCanvasBackground,
                                    referenceLayer = bgReferenceLayer,
                                    tileSizeDp = 5.dp,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Select canvas background",
                                tint = palette.textPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    // Position 3 (Centered): Dynamic Canvas Aspect Ratio Selector
                    AspectRatioSelectorButton(
                        currentPreset = project.aspectRatio,
                        onSelectPreset = { viewModel.setAspectRatio(it) }
                    )

                    Spacer(modifier = Modifier.weight(1f))

                    // Position 4: Resolution Selector
                    Box {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { showResolutionMenu = true }
                                .testTag("editor_resolution_selector"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.cardSurface)
                                    .border(1.dp, palette.borderSubtle.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                                    .padding(horizontal = 7.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                Text(
                                    text = state.exportResolution.label,
                                    color = palette.textPrimary,
                                    fontFamily = JetBrainsMonoFont,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    maxLines = 1
                                )
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "Select export resolution",
                                    tint = palette.textPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = showResolutionMenu,
                            onDismissRequest = { showResolutionMenu = false },
                            modifier = Modifier.background(palette.cardElevated)
                        ) {
                            ExportResolution.entries.forEach { res ->
                                val selected = res == state.exportResolution
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (selected) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = S5Red,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                            Text(
                                                text = res.label,
                                                color = if (selected) S5Red else palette.textPrimary,
                                                fontFamily = JetBrainsMonoFont,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                            )
                                        }
                                    },
                                    onClick = {
                                        showResolutionMenu = false
                                        viewModel.setExportResolution(res)
                                    }
                                )
                            }
                        }
                    }

                    // Position 5: Export Button
                    GlossyRedPillButton(
                        text = "Export",
                        icon = Icons.Rounded.Upload,
                        height = 32.dp,
                        fontSize = 11f,
                        onClick = { viewModel.showExportSheet(true) },
                        modifier = Modifier.testTag("editor_export_button")
                    )
                }
            }

            // Workspace area (bars 2-5)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .onSizeChanged { workspaceHeightPx = it.height.toFloat().coerceAtLeast(1f) }
            ) {
                val isOptionMode = state.editorMode == EditorMode.OPTION_PANEL
                val canvasWeight = when {
                    state.isFullscreenPreview -> 1f
                    isOptionMode -> 0.44f
                    else -> state.splitterFraction.coerceIn(0.28f, 0.78f)
                }

                // BAR 2 — CANVAS BAR
                CanvasPreviewSection(
                    project = project,
                    selectedLayerId = state.selectedLayerId,
                    currentTimeUs = state.playback.currentTimeUs,
                    isFullscreen = state.isFullscreenPreview,
                    activeOptionPanel = state.activeOptionPanel,
                    canvasBackground = activeCanvasBackground,
                    backgroundTargetLayerId = state.draftBackgroundTargetLayerId,
                    draftLayerBackground = if (state.activeOptionPanel == OptionPanelType.CANVAS_BACKGROUND) {
                        state.draftLayerBackground
                    } else null,
                    isEyedropperActive = state.isEyedropperActive || isPickerEyedropperActive,
                    draftFilter = state.draftFilter,
                    transformStateService = viewModel.transformStateService,
                    onSelectLayer = { viewModel.selectLayer(it) },
                    onBeginGesture = { id, source -> viewModel.beginGestureSession(id, source) },
                    onUpdateGestureTransform = { id, transform, source ->
                        viewModel.updateGestureTransformLive(id, transform, source)
                    },
                    onEndGesture = { viewModel.endGestureSession() },
                    onEyedropperColorPicked = { colorArgb ->
                        val cb = pendingPickerEyedropperCallback
                        if (cb != null) {
                            pendingPickerEyedropperCallback = null
                            cb(colorArgb)
                        } else {
                            viewModel.onEyedropperColorPicked(colorArgb)
                        }
                    },
                    onToggleFullscreen = { viewModel.toggleFullscreenPreview() },
                    onOpenMedia = { viewModel.openOptionPanel(OptionPanelType.MEDIA) },
                    isExporting = state.isExporting,
                    activeExportFormat = state.activeExportFormat,
                    isPlaying = state.playback.isPlaying,
                    draftText = if (state.activeOptionPanel == OptionPanelType.TEXT) state.draftText else null,
                    draftMask = if (state.activeOptionPanel == OptionPanelType.MASK) state.draftMask else null,
                    onUpdateDraftMask = { viewModel.updateDraftMask(it) },
                    draftShadowEffects = if (state.activeOptionPanel == OptionPanelType.SHADOW) state.draftShadow else null,
                    draftEffectTargetLayerId = if (isEffectModeActive) effectTargetLayer?.id else null,
                    draftEffectPreviewBitmap = if (isEffectModeActive && !unifiedEffectsUiState.showBeforeComparison) {
                        unifiedEffectsUiState.previewBitmap
                            ?: depthUiState.previewBitmap
                            ?: embossUiState.previewBitmap
                    } else null,
                    isDraftEffectCleared = isEffectModeActive && (
                        unifiedEffectsUiState.showBeforeComparison || (
                            state.draftUnifiedEffect.type == null &&
                                state.draftDepthEffect.type == null &&
                                state.draftEffect.style == null
                            )
                    ),
                    draftSpeedTargetLayerId = if (state.activeOptionPanel == OptionPanelType.SPEED) state.draftSpeedTargetLayerId else null,
                    draftSpeedMode = if (state.activeOptionPanel == OptionPanelType.SPEED) state.draftAppliedSpeedMode else null,
                    draftSpeedMultiplier = if (state.activeOptionPanel == OptionPanelType.SPEED) state.draftSpeed else null,
                    draftSpeedCurve = if (state.activeOptionPanel == OptionPanelType.SPEED) state.draftSpeedCurve else null,
                    draftKeepPitch = if (state.activeOptionPanel == OptionPanelType.SPEED) state.draftKeepPitch else null,
                    draftPitchSemitones = if (state.activeOptionPanel == OptionPanelType.SPEED) state.draftPitch else null,
                    drawingState = if (state.activeOptionPanel == OptionPanelType.DRAWING) state.drawingEditor else null,
                    onDrawingCommitStroke = { viewModel.commitDrawingStroke(it) },
                    onDrawingCommitMaskStroke = { viewModel.commitDrawingMaskStroke(it) },
                    onDrawingCommitLayerEraseStroke = { viewModel.commitLayerMaskEraseStroke(it) },
                    onDrawingEraseWholeStroke = { x, y, r -> viewModel.eraseWholeDrawingStrokeAt(x, y, r) },
                    onDrawingFillCanvas = { viewModel.fillDrawingCanvas() },
                    onDrawingEyedropperColor = { viewModel.onDrawingEyedropperColorPicked(it) },
                    onDrawingMaskEyedropperColor = { viewModel.onDrawingMaskEyedropperColorPicked(it) },
                    onDrawingUpdateRuler = { viewModel.updateDrawingRuler(it) },
                    onDrawingSelectStroke = { viewModel.selectDrawingStroke(it) },
                    onDrawingPushUndoBeforeTransform = { viewModel.pushDrawingUndoSnapshot() },
                    onDrawingUpdateStrokeLive = { viewModel.updateDrawingStrokeLive(it) },
                    onDrawingDeleteStroke = { viewModel.deleteDrawingStroke(it) },
                    onDoubleTapTextLayer = { viewModel.openTextEditorForLayer(it) },
                    gestureBridge = canvasGestureBridge,
                    onPreviewBoundsChanged = { maskPreviewBoundsInRoot = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(canvasWeight)
                )

                if (!state.isFullscreenPreview) {
                    // BAR 5 — SPLITTER BAR (dedicated file: SplitterBarTool.kt)
                    RedBeadedSplitterBar(
                        isLocked = isOptionMode,
                        onDragDeltaPx = { deltaPx -> viewModel.dragSplitterBy(deltaPx / workspaceHeightPx) },
                        onToggleFullscreen = { viewModel.toggleFullscreenPreview() }
                    )

                    // Lower workspace: Control Bar is ALWAYS visible above BOTH Timeline and every Option Panel.
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight((1f - canvasWeight).coerceAtLeast(0.32f))
                    ) {
                        // BAR 3 — CONTROL BAR (Always visible: Undo, Redo, Delete | Play/Pause + Time | Split, Keyframe, Curve Graph)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .background(palette.barSurface)
                        ) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(palette.divider)
                            )
                            // Left 3 controls: Undo, Redo, Delete
                            Row(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .fillMaxWidth(0.5f)
                                    .padding(end = 34.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                UndoToolButton(
                                    enabled = state.canUndo,
                                    onClick = { viewModel.undo() },
                                    modifier = Modifier.weight(1f)
                                )
                                RedoToolButton(
                                    enabled = state.canRedo,
                                    onClick = { viewModel.redo() },
                                    modifier = Modifier.weight(1f)
                                )
                                DeleteLayerToolButton(
                                    onClick = { viewModel.deleteSelectedLayer() },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            // Center Play/Pause + Time Readout
                            PlayPauseToolButton(
                                isPlaying = state.playback.isPlaying,
                                currentTimeUs = state.playback.currentTimeUs,
                                onTogglePlayPause = { viewModel.togglePlayPause() },
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .zIndex(2f)
                            )

                            // Right 3 controls: Split, Keyframe Add/Remove, Curve Graph
                            Row(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .fillMaxWidth(0.5f)
                                    .padding(start = 34.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SplitClipToolButton(
                                    onClick = { viewModel.splitSelectedLayerAtPlayhead() },
                                    modifier = Modifier.weight(1f)
                                )
                                val selectedTrackAtPlayhead = project.keyframeTracks[state.selectedLayerId]
                                val kfTouchToleranceUs = TimelineTrackingService.playheadTouchToleranceUs(state.timelineZoomPxPerSec)
                                val isAtExistingKeyframe = TimelineTrackingService.findKeyframeAt(
                                    selectedTrackAtPlayhead,
                                    state.playback.currentTimeUs,
                                    kfTouchToleranceUs
                                ) != null
                                KeyframeToolButton(
                                    isRemoveMode = isAtExistingKeyframe,
                                    onClick = { viewModel.addOrUpdateKeyframeAtPlayhead() },
                                    modifier = Modifier.weight(1f)
                                )
                                CurveGraphToolButton(
                                    onClick = { viewModel.openCurveGraphEditor() },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        if (isOptionMode && state.activeOptionPanel != null) {
                            if (state.activeOptionPanel == OptionPanelType.MASK) {
                                // Reserve exact layout slot while the real Mask Option Panel renders
                                // at root zIndex(20f) strictly above FloatingMaskOverlay (zIndex 10f).
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .onGloballyPositioned { coords ->
                                            maskOptionPanelBoundsInRoot = coords.boundsInRoot()
                                        }
                                )
                            } else {
                                // MODE 2 — OPTION PANEL (sits directly underneath the always-visible Control Bar)
                                OptionPanelSection(
                                    panel = state.activeOptionPanel,
                                    state = state,
                                    onCancel = {
                                        if (state.activeOptionPanel == OptionPanelType.EFFECT) {
                                            unifiedEffectsViewModel.clearPreview()
                                            depthPreviewViewModel.clearPreview()
                                            embossPreviewViewModel.clearPreview()
                                        }
                                        viewModel.closeOptionPanel(applyChanges = false)
                                    },
                                    onApply = {
                                        if (state.activeOptionPanel == OptionPanelType.EFFECT) {
                                            val draftUnified = state.draftUnifiedEffect
                                            val draftDepth = state.draftDepthEffect
                                            val draftEmboss = state.draftEffect
                                            val target = effectTargetLayer

                                            // Cancel in-flight preview jobs immediately so they don't hold CPU engine locks
                                            unifiedEffectsViewModel.cancelPreviewJobOnly()
                                            depthPreviewViewModel.cancelPreviewJobOnly()
                                            embossPreviewViewModel.cancelPreviewJobOnly()

                                            when {
                                                draftUnified.type != null -> {
                                                    val livePreview = unifiedEffectsUiState.previewBitmap
                                                    if (draftUnified.isActive && target != null && EmbossLayerSourceLoader.isRenderable(livePreview)) {
                                                        val previewKey = EmbossLayerSourceLoader.buildUnifiedEffectRenderKey(target, draftUnified, "PREVIEW")
                                                        EmbossLayerSourceLoader.putCachedRender(previewKey, livePreview!!)
                                                    }
                                                    viewModel.commitUnifiedEffectAndClose(draftUnified)
                                                }
                                                draftDepth.type != null -> {
                                                    val livePreview = depthUiState.previewBitmap
                                                    if (draftDepth.isActive && target != null && EmbossLayerSourceLoader.isRenderable(livePreview)) {
                                                        val previewKey = EmbossLayerSourceLoader.buildDepthRenderKey(target, draftDepth, "PREVIEW")
                                                        EmbossLayerSourceLoader.putCachedRender(previewKey, livePreview!!)
                                                    }
                                                    viewModel.commitDepthEffectAndClose(draftDepth)
                                                }
                                                draftEmboss.style != null -> {
                                                    val livePreview = embossUiState.previewBitmap
                                                    if (draftEmboss.isActive && target != null && EmbossLayerSourceLoader.isRenderable(livePreview)) {
                                                        val previewKey = EmbossLayerSourceLoader.buildRenderKey(target, draftEmboss, "PREVIEW")
                                                        EmbossLayerSourceLoader.putCachedRender(previewKey, livePreview!!)
                                                    }
                                                    viewModel.commitEffectAndClose(draftEmboss)
                                                }
                                                else -> {
                                                    viewModel.commitUnifiedEffectAndClose(draftUnified)
                                                }
                                            }
                                            unifiedEffectsViewModel.clearPreview()
                                            depthPreviewViewModel.clearPreview()
                                            embossPreviewViewModel.clearPreview()
                                        } else {
                                            viewModel.closeOptionPanel(applyChanges = true)
                                        }
                                    },
                                    onSelectShadowTab = { viewModel.selectShadowTab(it) },
                                    onUpdateShadow = { viewModel.updateDraftShadow(it) },
                                    onResetActiveShadow = { viewModel.resetActiveShadowEffect() },
                                    onUpdateFade = { i, o -> viewModel.updateDraftFade(i, o) },
                                    onUpdateFilter = { viewModel.updateDraftFilter(it) },
                                    onUpdateCrop = { viewModel.updateDraftCrop(it) },
                                    onUpdateText = { viewModel.updateDraftText(it) },
                                    onUpdateVolume = { viewModel.updateDraftVolume(it) },
                                    onUpdateSpeed = { s, kp, p -> viewModel.updateDraftSpeed(s, kp, p) },
                                    onSelectSpeedMode = { viewModel.updateDraftSpeedMode(it) },
                                    onSelectSpeedCurveCategory = { viewModel.selectSpeedCurveCategory(it) },
                                    onUpdateSpeedCurve = { viewModel.updateDraftSpeedCurve(it) },
                                    onSelectSpeedPreset = { viewModel.selectSpeedCurvePreset(it) },
                                    onResetActiveSpeedPreset = { viewModel.resetActiveSpeedPreset() },
                                    onBeginSpeedCurveEdit = { viewModel.beginSpeedCurveEditSnapshot() },
                                    onUpdateCanvasBackground = { viewModel.updateDraftCanvasBackground(it) },
                                    onSelectBackgroundTarget = { viewModel.setCanvasBackgroundTarget(it) },
                                    onToggleEyedropper = { viewModel.toggleEyedropper() },
                                    onAddMediaUri = { uri, isVid, name, demo -> viewModel.addMediaLayer(uri, isVid, name, demo) },
                                    onFlipSelected = { state.selectedLayerId?.let { viewModel.flipLayerHorizontal(it) } },
                                    onSelectGraphTab = { viewModel.selectCurveGraphTab(it) },
                                    onUpdateBezierHandles = { p1, p2 -> viewModel.updateCurveHandles(p1, p2) },
                                    onUpdateBounceCurve = { viewModel.updateBounceCurve(it) },
                                    onUpdateStepCurve = { viewModel.updateStepCurve(it) },
                                    onUpdateLineCurve = { viewModel.updateLineCurve(it) },
                                    onUpdatePresetStyleCurve = { tab, pt -> viewModel.updatePresetStyleCurve(tab, pt) },
                                    onUpdateGraphPlayheadX = { viewModel.updateGraphPlayheadX(it) },
                                    onResetCurveGraph = { viewModel.resetCurveGraph() },
                                    onToggleGraphKeyframePoint = { viewModel.toggleGraphKeyframePointAtPlayhead() },
                                    onMoveGraphCustomPoint = { id, x, y -> viewModel.moveGraphCustomPoint(id, x, y) },
                                    onBeginGraphEdit = { viewModel.beginGraphEditSnapshot() },
                                    onSelectTransformTab = { viewModel.selectTransformTab(it) },
                                    onSelectTransformMoveAxis = { viewModel.selectTransformMoveAxis(it) },
                                    onSelectTransformRotationAxis = { viewModel.selectTransformRotationAxis(it) },
                                    onToggleTransformScaleLinked = { viewModel.toggleTransformScaleLinked() },
                                    onUpdateDraftTransform = { viewModel.updateDraftTransform(it) },
                                    onUpdateDrawingState = { viewModel.updateDrawingEditorState(it) },
                                    onDrawingUndo = { viewModel.undoDrawingStroke() },
                                    onDrawingRedo = { viewModel.redoDrawingStroke() },
                                    onDrawingClear = { viewModel.clearDrawingCanvas() },
                                    onDrawingCutToNewLayer = { viewModel.cutDrawingMaskToNewLayer() },
                                    onSelectMaskShape = { viewModel.selectMaskShape(it) },
                                    onToggleMaskInvert = { viewModel.toggleDraftMaskInvert() },
                                    onUpdateMaskFade = { viewModel.updateDraftMaskFade(it) },
                                    onTriggerMaskAutoFit = { viewModel.triggerMaskAutoFit() },
                                    effectSourceBitmap = effectSourceBitmap,
                                    effectPreviewBitmap = unifiedEffectsUiState.previewBitmap
                                        ?: depthUiState.previewBitmap
                                        ?: embossUiState.previewBitmap,
                                    effectThumbnails = unifiedEffectsUiState.thumbnails,
                                    depthEffectThumbnails = depthUiState.thumbnails,
                                    embossEffectThumbnails = embossUiState.thumbnails,
                                    isGeneratingEffectThumbnails = unifiedEffectsUiState.isGeneratingThumbnails ||
                                        depthUiState.isGeneratingThumbnails ||
                                        embossUiState.isGeneratingThumbnails,
                                    isProcessingEffectPreview = unifiedEffectsUiState.isProcessingPreview ||
                                        depthUiState.isProcessingPreview ||
                                        embossUiState.isProcessingPreview,
                                    isRenderingEffectFinal = unifiedEffectsUiState.isRenderingFinal ||
                                        depthUiState.isRenderingFinal ||
                                        embossUiState.isRenderingFinal,
                                    showBeforeComparison = unifiedEffectsUiState.showBeforeComparison,
                                    effectErrorMessage = unifiedEffectsUiState.errorMessage
                                        ?: depthUiState.errorMessage
                                        ?: embossUiState.errorMessage,
                                    onSelectEffectType = { type ->
                                        unifiedEffectsViewModel.setShowBeforeComparison(false)
                                        depthPreviewViewModel.clearPreview()
                                        embossPreviewViewModel.clearPreview()
                                        viewModel.selectDraftUnifiedEffect(type)
                                        val nextData = if (state.draftUnifiedEffect.type == type) {
                                            state.draftUnifiedEffect
                                        } else {
                                            UnifiedEffectData(
                                                type = type,
                                                intensity = UnifiedEffectData.DEFAULT_INTENSITY,
                                                shadowColorArgb = state.draftUnifiedEffect.shadowColorArgb
                                            )
                                        }
                                        unifiedEffectsViewModel.updatePreview(effectSourceBitmap, nextData)
                                    },
                                    onUpdateEffectIntensity = { intensity ->
                                        unifiedEffectsViewModel.setShowBeforeComparison(false)
                                        viewModel.updateDraftUnifiedEffectIntensity(intensity)
                                        unifiedEffectsViewModel.updatePreview(
                                            effectSourceBitmap,
                                            state.draftUnifiedEffect.copy(intensity = intensity)
                                        )
                                    },
                                    onUpdateColoredShadowColor = { colorArgb ->
                                        unifiedEffectsViewModel.setShowBeforeComparison(false)
                                        viewModel.updateDraftColoredShadowColor(colorArgb)
                                        unifiedEffectsViewModel.updatePreview(
                                            effectSourceBitmap,
                                            state.draftUnifiedEffect.copy(shadowColorArgb = colorArgb)
                                        )
                                    },
                                    onSelectDepthEffectType = { type ->
                                        unifiedEffectsViewModel.clearPreview()
                                        embossPreviewViewModel.clearPreview()
                                        viewModel.selectDraftDepthEffect(type)
                                        val nextData = if (state.draftDepthEffect.type == type) {
                                            state.draftDepthEffect
                                        } else {
                                            DepthEffectData(
                                                type = type,
                                                depth = DepthEffectData.DEFAULT_DEPTH,
                                                colorBlend = DepthEffectData.DEFAULT_COLOR_BLEND,
                                                solidColorArgb = state.draftDepthEffect.solidColorArgb
                                            )
                                        }
                                        depthPreviewViewModel.updatePreview(effectSourceBitmap, nextData)
                                    },
                                    onUpdateDepthEffectValue = { depth ->
                                        unifiedEffectsViewModel.setShowBeforeComparison(false)
                                        viewModel.updateDraftDepthValue(depth)
                                        depthPreviewViewModel.updatePreview(
                                            effectSourceBitmap,
                                            state.draftDepthEffect.copy(depth = depth)
                                        )
                                    },
                                    onUpdateExtrusionColorBlend = { blend ->
                                        unifiedEffectsViewModel.setShowBeforeComparison(false)
                                        viewModel.updateDraftExtrusionColorBlend(blend)
                                        depthPreviewViewModel.updatePreview(
                                            effectSourceBitmap,
                                            state.draftDepthEffect.copy(colorBlend = blend)
                                        )
                                    },
                                    onUpdateExtrusionColor = { colorArgb ->
                                        unifiedEffectsViewModel.setShowBeforeComparison(false)
                                        viewModel.updateDraftExtrusionColor(colorArgb)
                                        depthPreviewViewModel.updatePreview(
                                            effectSourceBitmap,
                                            state.draftDepthEffect.copy(solidColorArgb = colorArgb)
                                        )
                                    },
                                    onSelectEmbossStyle = { style ->
                                        unifiedEffectsViewModel.clearPreview()
                                        depthPreviewViewModel.clearPreview()
                                        viewModel.selectDraftEffect(style)
                                        val nextDepth = if (state.draftEffect.style == style) {
                                            state.draftEffect.depth
                                        } else {
                                            EmbossEffectData.DEFAULT_DEPTH
                                        }
                                        embossPreviewViewModel.selectEffectAndPreview(
                                            sourceBitmap = effectSourceBitmap,
                                            style = style,
                                            depth = nextDepth
                                        )
                                    },
                                    onUpdateEmbossDepth = { depth ->
                                        unifiedEffectsViewModel.setShowBeforeComparison(false)
                                        viewModel.updateDraftEffectDepth(depth)
                                        embossPreviewViewModel.updateDepth(effectSourceBitmap, depth)
                                    },
                                    onToggleBeforeComparison = { showBefore ->
                                        unifiedEffectsViewModel.setShowBeforeComparison(showBefore)
                                    },
                                    onBackToEffectGallery = {
                                        unifiedEffectsViewModel.setShowBeforeComparison(false)
                                        viewModel.backToEffectGallery()
                                    },
                                    onClearEffect = {
                                        viewModel.clearDraftEffect()
                                        unifiedEffectsViewModel.clearPreview()
                                        depthPreviewViewModel.clearPreview()
                                        embossPreviewViewModel.clearPreview()
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                )
                            }
                        } else {
                            // BAR 4 — TIMELINE BAR
                            TimelineBarSection(
                                project = project,
                                selectedLayerId = state.selectedLayerId,
                                currentTimeUs = state.playback.currentTimeUs,
                                pxPerSec = state.timelineZoomPxPerSec,
                                isPlaying = state.playback.isPlaying,
                                onScrubTo = { viewModel.scrubTo(it) },
                                onZoomTimeline = { viewModel.zoomTimeline(it) },
                                onToggleSelectLayer = { viewModel.selectLayer(it, toggleIfSame = true) },
                                onSelectLayer = { viewModel.selectLayer(it, toggleIfSame = false) },
                                onDeselectAll = { viewModel.selectLayer(null) },
                                onBeginLayerDrag = { viewModel.beginTimelineLayerDrag() },
                                onSetLayerStart = { id, startUs -> viewModel.setLayerStartTime(id, startUs) },
                                onSetLayerRange = { id, startUs, durUs -> viewModel.setLayerRange(id, startUs, durUs) },
                                onDropLayerOnTrackOrGap = { id, targetRow, insertAsNewRow, startUs, ripplePushFromUs ->
                                    viewModel.dropLayerOnTrackOrGap(id, targetRow, insertAsNewRow, startUs, ripplePushFromUs)
                                },
                                onEndLayerDrag = { viewModel.endTimelineLayerDrag() },
                                onPausePlayback = { viewModel.stopPlayback() },
                                onThumbnailClick = { viewModel.openOptionPanel(OptionPanelType.MEDIA) },
                                onToggleRowHidden = { viewModel.toggleTrackRowHidden(it) },
                                onToggleRowLocked = { viewModel.toggleTrackRowLocked(it) },
                                onToggleRowMuted = { viewModel.toggleTrackRowMuted(it) },
                                onBeginKeyframeDrag = { viewModel.beginKeyframeDrag() },
                                onMoveKeyframe = { layerId, kfId, newTimeUs ->
                                    viewModel.moveKeyframeTimestamp(layerId, kfId, newTimeUs)
                                },
                                onEndKeyframeDrag = { viewModel.endKeyframeDrag() },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            )
                        }
                    }
                }
            }
        }

        // FLOATING MASK OVERLAY (zIndex 10f): floats cleanly above normal editor UI layers
        // while Mask Mode is active, and disappears completely on Cancel/Apply/Back.
        if (isFloatingMaskVisible) {
            val rootOrigin = rootLayoutCoords?.positionInRoot() ?: Offset.Zero
            FloatingMaskOverlay(
                mask = state.draftMask,
                layerTransform = maskLayerTransform,
                frameBoundsInRoot = canvasGestureBridge.canvasFrameBoundsInRoot,
                rootOriginInRoot = rootOrigin,
                activeHandle = activeMaskHandle,
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(10f)
            )
        }

        // ACTIVE MASK OPTION PANEL (zIndex 20f): sits strictly ABOVE the Floating Mask Overlay
        // so both the floating controls and the panel controls stay crisp and interactive.
        if (isMaskModeActive && maskOptionPanelBoundsInRoot.width > 1f && maskOptionPanelBoundsInRoot.height > 1f) {
            val rootOrigin = rootLayoutCoords?.positionInRoot() ?: Offset.Zero
            val offsetX = (maskOptionPanelBoundsInRoot.left - rootOrigin.x).roundToInt()
            val offsetY = (maskOptionPanelBoundsInRoot.top - rootOrigin.y).roundToInt()
            val panelWidthDp = with(density) { maskOptionPanelBoundsInRoot.width.toDp() }
            val panelHeightDp = with(density) { maskOptionPanelBoundsInRoot.height.toDp() }
            Box(
                modifier = Modifier
                    .offset { IntOffset(offsetX, offsetY) }
                    .size(width = panelWidthDp, height = panelHeightDp)
                    .zIndex(20f)
            ) {
                OptionPanelSection(
                    panel = OptionPanelType.MASK,
                    state = state,
                    onCancel = { viewModel.closeOptionPanel(applyChanges = false) },
                    onApply = { viewModel.closeOptionPanel(applyChanges = true) },
                    onUpdateFade = { i, o -> viewModel.updateDraftFade(i, o) },
                    onUpdateFilter = { viewModel.updateDraftFilter(it) },
                    onUpdateCrop = { viewModel.updateDraftCrop(it) },
                    onUpdateText = { viewModel.updateDraftText(it) },
                    onUpdateVolume = { viewModel.updateDraftVolume(it) },
                    onUpdateSpeed = { s, kp, p -> viewModel.updateDraftSpeed(s, kp, p) },
                    onUpdateCanvasBackground = { viewModel.updateDraftCanvasBackground(it) },
                    onSelectBackgroundTarget = { viewModel.setCanvasBackgroundTarget(it) },
                    onToggleEyedropper = { viewModel.toggleEyedropper() },
                    onAddMediaUri = { uri, isVid, name, demo -> viewModel.addMediaLayer(uri, isVid, name, demo) },
                    onFlipSelected = { state.selectedLayerId?.let { viewModel.flipLayerHorizontal(it) } },
                    onSelectMaskShape = { viewModel.selectMaskShape(it) },
                    onToggleMaskInvert = { viewModel.toggleDraftMaskInvert() },
                    onUpdateMaskFade = { viewModel.updateDraftMaskFade(it) },
                    onTriggerMaskAutoFit = { viewModel.triggerMaskAutoFit() },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // BAR 6 — FLOATING BOTTOM TOOLBAR (Horizontally paged: Row 1 has original 6 tabs, Row 2 has Effect)
        if (!state.isFullscreenPreview && state.editorMode == EditorMode.NORMAL) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .zIndex(12f)
                    .background(palette.toolbarSurface)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(palette.divider)
                )
                // Minimal 2-dot page indicator for horizontal swipe discovery
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(2) { idx ->
                        val active = toolbarPagerState.currentPage == idx
                        Box(
                            modifier = Modifier
                                .height(3.dp)
                                .width(if (active) 14.dp else 5.dp)
                                .clip(CircleShape)
                                .background(
                                    if (active) palette.textPrimary else palette.textMuted.copy(alpha = 0.45f)
                                )
                        )
                    }
                }
                HorizontalPager(
                    state = toolbarPagerState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(70.dp)
                        .pointerInput(state.playback.isPlaying) {
                            if (!state.playback.isPlaying) return@pointerInput
                            awaitEachGesture {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    if (event.changes.none { it.pressed }) break
                                    if (event.changes.any { it.isConsumed }) continue
                                    viewModel.stopPlayback()
                                }
                            }
                        }
                        .testTag("bottom_toolbar_pager")
                ) { page ->
                    if (page == 0) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            BottomToolItem(Icons.Rounded.PlayArrow, stringResource(R.string.tool_media), "tool_media") {
                                viewModel.openOptionPanel(OptionPanelType.MEDIA)
                            }
                            BottomToolItem(Icons.Rounded.Speed, stringResource(R.string.tool_speed), "tool_speed") {
                                viewModel.openOptionPanel(OptionPanelType.SPEED)
                            }
                            BottomToolItem(Icons.Rounded.OpenWith, stringResource(R.string.tool_transform), "tool_transform") {
                                viewModel.openOptionPanel(OptionPanelType.TRANSFORM)
                            }
                            BottomToolItem(Icons.Rounded.Vignette, stringResource(R.string.tool_mask), "tool_mask") {
                                viewModel.openOptionPanel(OptionPanelType.MASK)
                            }
                            BottomToolItem(Icons.Rounded.Brush, stringResource(R.string.tool_drawing), "tool_drawing") {
                                viewModel.openOptionPanel(OptionPanelType.DRAWING)
                            }
                            BottomToolItem(Icons.Rounded.Layers, stringResource(R.string.tool_shadow), "tool_shadow") {
                                viewModel.openOptionPanel(OptionPanelType.SHADOW)
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Start
                        ) {
                            BottomToolItem(Icons.Rounded.AutoAwesome, stringResource(R.string.tool_effect), "tool_effect") {
                                viewModel.openOptionPanel(OptionPanelType.EFFECT)
                            }
                        }
                    }
                }
            }
        }

        // FULLSCREEN VIDEO PLAYER OVERLAY (dedicated file: FullscreenPlayerTool.kt)
        if (state.isFullscreenPreview) {
            FullscreenPlayerOverlay(
                project = project,
                currentTimeUs = state.playback.currentTimeUs,
                isPlaying = state.playback.isPlaying,
                onBack = { viewModel.toggleFullscreenPreview() },
                onTogglePlayPause = { viewModel.togglePlayPause() },
                onPause = { viewModel.stopPlayback() },
                onScrubTo = { viewModel.scrubTo(it) },
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(25f)
            )
        }

        // Secondary Overlay Screens (each in its own dedicated file)
        when (state.activeOverlay) {
            OverlayScreen.CURVE_GRAPH -> Unit
            OverlayScreen.SPEED_GRAPH -> SpeedGraphEditorScreen(
                state = state.speedGraphEditor,
                onToggleAddPointMode = { viewModel.toggleSpeedAddPointMode() },
                onAddPoint = { x, s -> viewModel.addSpeedPoint(x, s) },
                onMovePoint = { id, x, s -> viewModel.moveSpeedPoint(id, x, s) },
                onSelectPoint = { viewModel.selectSpeedPoint(it) },
                onDeleteSelectedPoint = { viewModel.deleteSelectedSpeedPoint() },
                onSelectPreset = { viewModel.applySpeedPreset(it) },
                onReset = { viewModel.resetSpeedGraph() },
                onApply = { viewModel.confirmSpeedGraph() },
                onBack = { viewModel.closeOverlay() }
            )
            OverlayScreen.ERASER -> EraserMaskScreen(
                mask = state.draftEraserMask,
                onUpdateMask = { viewModel.updateDraftEraser(it) },
                onApply = { viewModel.confirmEraserMask() },
                onClose = { viewModel.closeOverlay() }
            )
            OverlayScreen.NONE -> Unit
        }

        // Export Popup Dialog (dedicated file: ExportTool.kt)
        if (state.showExportSheet) {
            ExportPopupOverlay(
                selectedResolution = state.exportResolution,
                canvasBackground = project.canvasBackground,
                onSelectResolution = { viewModel.setExportResolution(it) },
                isExporting = state.isExporting,
                progress = state.exportProgress,
                message = state.exportMessage,
                onRunExport = { res, fps, fmt, mb -> viewModel.runExport(res, fps, fmt, mb) },
                onDismiss = { viewModel.showExportSheet(false) }
            )
        }

        // Hint pill when Eyedropper (+) inside the Color Picker is sampling the live canvas
        if (isPickerEyedropperActive) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 62.dp)
                    .zIndex(32f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(palette.cardElevated)
                    .border(1.dp, palette.borderSubtle, RoundedCornerShape(18.dp))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("color_picker_eyedropper_hint")
            ) {
                Text(
                    text = "Drag on canvas & lift to pick color",
                    color = palette.textPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // Transient Toast pill
        state.statusToast?.let { msg ->
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 62.dp)
                    .zIndex(30f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(palette.cardElevated)
                    .border(1.dp, palette.borderSubtle, RoundedCornerShape(18.dp))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(msg, color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
    }
}
