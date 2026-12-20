package com.example.features.editor

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Gradient
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.core.model.CanvasBackgroundMode
import com.example.core.model.CanvasBackgroundSettings
import com.example.core.model.EditorMode
import com.example.core.model.EditorProject
import com.example.core.model.ExportResolution
import com.example.core.model.LayerType
import com.example.core.model.OptionPanelType
import com.example.core.model.OverlayScreen
import com.example.core.model.formatShortTimeUs
import com.example.features.audiofx.AudioFxScreen
import com.example.features.audiofx.EqualizerScreen
import com.example.features.audiofx.EraserMaskScreen
import com.example.features.graphs.CurveGraphEditorOverlay
import com.example.features.graphs.SpeedGraphEditorScreen
import com.example.features.panels.CanvasBackgroundSurface
import com.example.features.panels.OptionPanelSection
import com.example.features.panels.findCanvasReferenceLayer
import com.example.ui.components.AspectRatioSelectorButton
import com.example.ui.components.GlossyRedPillButton
import com.example.ui.components.PuffyIconBadge
import com.example.ui.components.RedBeadedSplitterBar
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette
import com.example.ui.theme.S5Green
import com.example.ui.theme.S5KeyframeRed
import com.example.ui.theme.S5Red

/**
 * Main Editor Screen implementing the exact 2-Mode Layout (Layout.txt):
 * - MODE 1: NORMAL EDIT MODE (6 Bars: Top, Canvas, Splitter, Control, Timeline, Bottom Toolbar)
 * - MODE 2: OPTION PANEL MODE (3 Bars: Top, Canvas 60%, Locked Splitter + Option Panel 40%)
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
    var rootLayoutCoords by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }

    val visibleCanvasLayers = remember(project.layers, state.playback.currentTimeUs) {
        project.layers
            .filter { !it.isHidden && it.type != com.example.core.model.LayerType.AUDIO && state.playback.currentTimeUs in it.startTimeUs..it.endTimeUs }
            .sortedBy { it.trackIndex }
    }
    val canvasGesturesEnabled = !state.isEyedropperActive &&
        !state.isFullscreenPreview &&
        state.activeOverlay == OverlayScreen.NONE &&
        !state.showExportSheet

    BackHandler {
        when {
            state.activeOverlay != OverlayScreen.NONE -> viewModel.closeOverlay()
            state.showExportSheet -> viewModel.showExportSheet(false)
            state.editorMode == EditorMode.OPTION_PANEL -> viewModel.closeOptionPanel(false)
            state.isFullscreenPreview -> viewModel.toggleFullscreenPreview()
            else -> viewModel.goHome()
        }
    }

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

                    // Position 2: Compact Canvas Background Preview Box + Arrow (opens Background Option Panel)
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

                    // Position 3 (Centered): Dynamic Canvas Aspect Ratio Shape + Label Selector
                    AspectRatioSelectorButton(
                        currentPreset = project.aspectRatio,
                        onSelectPreset = { viewModel.setAspectRatio(it) }
                    )

                    Spacer(modifier = Modifier.weight(1f))

                    // Position 4: Resolution Selector (720p, 1080p, 1440p, 2160p — synced with Export Panel)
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

                    // Position 5: Export Button (Export icon + "Export" label)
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
                        isOptionMode -> 0.58f
                        else -> state.splitterFraction.coerceIn(0.28f, 0.78f)
                    }

                    // BAR 2 — CANVAS BAR (Always visible in both modes)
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
                        isEyedropperActive = state.isEyedropperActive,
                        draftFilter = state.draftFilter,
                        transformStateService = viewModel.transformStateService,
                        onSelectLayer = { viewModel.selectLayer(it) },
                        onBeginGesture = { id, source -> viewModel.beginGestureSession(id, source) },
                        onUpdateGestureTransform = { id, transform, source ->
                            viewModel.updateGestureTransformLive(id, transform, source)
                        },
                        onEndGesture = { viewModel.endGestureSession() },
                        onEyedropperColorPicked = { colorArgb -> viewModel.onEyedropperColorPicked(colorArgb) },
                        onToggleFullscreen = { viewModel.toggleFullscreenPreview() },
                        onOpenMedia = { viewModel.openOptionPanel(OptionPanelType.MEDIA) },
                        isExporting = state.isExporting,
                        activeExportFormat = state.activeExportFormat,
                        isPlaying = state.playback.isPlaying,
                        draftText = if (state.activeOptionPanel == OptionPanelType.TEXT) state.draftText else null,
                        onDoubleTapTextLayer = { viewModel.openTextEditorForLayer(it) },
                        gestureBridge = canvasGestureBridge,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(canvasWeight)
                    )

                    if (!state.isFullscreenPreview) {
                        // BAR 5 — RED DASHED SPLITTER BAR (Direct drag handle on left, Fullscreen toggle on right)
                        RedBeadedSplitterBar(
                            isLocked = isOptionMode,
                            onDragDeltaPx = { deltaPx -> viewModel.dragSplitterBy(deltaPx / workspaceHeightPx) },
                            onToggleFullscreen = { viewModel.toggleFullscreenPreview() }
                        )

                        if (isOptionMode && state.activeOptionPanel != null) {
                            // MODE 2 — OPTION PANEL (Bottom ~40%, hides Control, Timeline, and Bottom Toolbar)
                            OptionPanelSection(
                                panel = state.activeOptionPanel,
                                state = state,
                                onCancel = { viewModel.closeOptionPanel(applyChanges = false) },
                                onApply = { viewModel.closeOptionPanel(applyChanges = true) },
                                onUpdateOpacity = { viewModel.updateDraftOpacity(it) },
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
                                onAddAudio = { name, uri -> viewModel.addAudioLayer(name, uri) },
                                onExtractAudio = { viewModel.extractAudioFromSelectedVideo() },
                                onOpenSpeedGraph = { viewModel.openSpeedGraphEditor() },
                                onOpenCurveGraph = { viewModel.openCurveGraphEditor() },
                                onOpenAudioFx = { viewModel.openAudioFxTool() },
                                onOpenEq = { viewModel.openEqTool() },
                                onFlipSelected = { state.selectedLayerId?.let { viewModel.flipLayerHorizontal(it) } },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight((1f - canvasWeight).coerceAtLeast(0.24f))
                            )
                        } else {
                            // MODE 1 — CONTROL BAR + TIMELINE BAR
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight((1f - canvasWeight).coerceAtLeast(0.24f))
                            ) {
                                // BAR 3 — CONTROL BAR (Exact 7-item layout: Undo | Redo | Delete | Play+00:00 | Split | Keyframe+ | Curve)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(60.dp)
                                        .background(palette.barSurface)
                                ) {
                                    // Subtle bottom hairline separating Control Bar and Timeline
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
                                        IconButton(
                                            onClick = { viewModel.undo() },
                                            enabled = state.canUndo,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("control_undo_button")
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Rounded.Undo,
                                                stringResource(R.string.cd_undo),
                                                tint = if (state.canUndo) palette.textPrimary else palette.textMuted,
                                                modifier = Modifier.size(25.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { viewModel.redo() },
                                            enabled = state.canRedo,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("control_redo_button")
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Rounded.Redo,
                                                stringResource(R.string.cd_redo),
                                                tint = if (state.canRedo) palette.textPrimary else palette.textMuted,
                                                modifier = Modifier.size(25.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { viewModel.deleteSelectedLayer() },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("control_delete_button")
                                        ) {
                                            Icon(
                                                Icons.Outlined.Delete,
                                                stringResource(R.string.cd_delete_layer),
                                                tint = palette.textPrimary,
                                                modifier = Modifier.size(25.dp)
                                            )
                                        }
                                    }

                                    // Center Play/Pause + crisp soft-white 00:00 readout strictly aligned above the playhead
                                    Column(
                                        modifier = Modifier
                                            .align(Alignment.Center)
                                            .zIndex(2f),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(48.dp, 36.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable { viewModel.togglePlayPause() }
                                                .testTag("control_play_button"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = if (state.playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                contentDescription = stringResource(R.string.cd_play_pause),
                                                tint = palette.textPrimary,
                                                modifier = Modifier.size(34.dp)
                                            )
                                        }
                                        Text(
                                            text = formatShortTimeUs(state.playback.currentTimeUs),
                                            color = palette.textPrimary,
                                            fontFamily = JetBrainsMonoFont,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 11.5.sp,
                                            letterSpacing = 0.4.sp,
                                            modifier = Modifier
                                                .background(palette.barSurface, RoundedCornerShape(4.dp))
                                                .padding(horizontal = 4.dp)
                                                .testTag("control_time_readout")
                                        )
                                    }

                                    // Right 3 controls: Split, Keyframe+, Curve Graph
                                    Row(
                                        modifier = Modifier
                                            .align(Alignment.CenterEnd)
                                            .fillMaxWidth(0.5f)
                                            .padding(start = 34.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconButton(
                                            onClick = { viewModel.splitSelectedLayerAtPlayhead() },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("control_split_button")
                                        ) {
                                            SplitClipGlyph(
                                                color = palette.textPrimary,
                                                modifier = Modifier.size(23.dp)
                                            )
                                        }
                                        val selectedTrackAtPlayhead = project.keyframeTracks[state.selectedLayerId]
                                        val kfTouchToleranceUs = com.example.core.service.TimelineTrackingService.playheadTouchToleranceUs(state.timelineZoomPxPerSec)
                                        val isAtExistingKeyframe = com.example.core.service.TimelineTrackingService.findKeyframeAt(
                                            selectedTrackAtPlayhead,
                                            state.playback.currentTimeUs,
                                            kfTouchToleranceUs
                                        ) != null
                                        IconButton(
                                            onClick = { viewModel.addOrUpdateKeyframeAtPlayhead() },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("control_keyframe_button")
                                        ) {
                                            KeyframePlusGlyph(
                                                color = palette.textPrimary,
                                                isRemoveMode = isAtExistingKeyframe,
                                                modifier = if (isAtExistingKeyframe) {
                                                    Modifier.size(width = 42.dp, height = 44.dp)
                                                } else {
                                                    Modifier.size(width = 30.dp, height = 34.dp)
                                                }
                                            )
                                        }
                                        IconButton(
                                            onClick = { viewModel.openCurveGraphEditor() },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("control_curve_button")
                                        ) {
                                            CurveGraphGlyph(
                                                color = palette.textPrimary,
                                                modifier = Modifier.size(23.dp)
                                            )
                                        }
                                    }
                                }

                                // BAR 4 — TIMELINE BAR (Fixed center white playhead extends behind floating bottom toolbar)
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

            // BAR 6 — FLOATING BOTTOM TOOLBAR (flat matte #0F0F0F matching reference video, white playhead runs behind)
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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(74.dp)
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
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        BottomToolItem(Icons.Rounded.PlayArrow, stringResource(R.string.tool_media), "tool_media") {
                            viewModel.openOptionPanel(OptionPanelType.MEDIA)
                        }
                        BottomToolItem(Icons.Rounded.MusicNote, stringResource(R.string.tool_audio), "tool_audio") {
                            viewModel.openOptionPanel(OptionPanelType.AUDIO)
                        }
                        BottomToolItem(Icons.Rounded.Mic, stringResource(R.string.tool_rec), "tool_rec") {
                            viewModel.openOptionPanel(OptionPanelType.REC)
                        }
                        BottomToolItem(Icons.Rounded.TextFields, stringResource(R.string.tool_text), "tool_text") {
                            viewModel.openOptionPanel(OptionPanelType.TEXT)
                        }
                        BottomToolItem(Icons.Rounded.Crop, stringResource(R.string.tool_crop), "tool_crop") {
                            viewModel.openOptionPanel(OptionPanelType.CROP)
                        }
                        BottomToolItem(Icons.Rounded.Gradient, stringResource(R.string.tool_opacity), "tool_opacity") {
                            viewModel.openOptionPanel(OptionPanelType.OPACITY)
                        }
                    }
                }
            }

            // ENHANCED FULLSCREEN VIDEO PLAYER CONTROLS OVERLAY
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

            // Secondary Overlay Screens (Curve Graph, Speed Graph, Audio FX, EQ, Eraser)
            when (state.activeOverlay) {
                OverlayScreen.CURVE_GRAPH -> CurveGraphEditorOverlay(
                    state = state.graphEditor,
                    onUpdateHandles = { p1, p2 -> viewModel.updateCurveHandles(p1, p2) },
                    onSelectPreset = { viewModel.selectCurvePreset(it) },
                    onReset = { viewModel.resetCurveGraph() },
                    onConfirm = { viewModel.confirmCurveGraph() },
                    onDismiss = { viewModel.closeOverlay() }
                )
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
                OverlayScreen.AUDIO_FX -> AudioFxScreen(
                    fx = state.draftAudioFx,
                    onUpdateFx = { viewModel.updateDraftAudioFx(it) },
                    onReset = { viewModel.updateDraftAudioFx(com.example.core.model.AudioFxChain()) },
                    onApply = { viewModel.confirmAudioFx() },
                    onClose = { viewModel.closeOverlay() }
                )
                OverlayScreen.EQ -> EqualizerScreen(
                    bandsDb = state.draftEqBands,
                    onUpdateBand = { i, db -> viewModel.updateDraftEqBand(i, db) },
                    onReset = { viewModel.resetDraftEq() },
                    onApply = { viewModel.confirmEq() },
                    onClose = { viewModel.closeOverlay() }
                )
                OverlayScreen.ERASER -> EraserMaskScreen(
                    mask = state.draftEraserMask,
                    onUpdateMask = { viewModel.updateDraftEraser(it) },
                    onApply = { viewModel.confirmEraserMask() },
                    onClose = { viewModel.closeOverlay() }
                )
                OverlayScreen.NONE -> Unit
            }

            // Export Popup Dialog synced with Top Toolbar resolution selector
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

@Composable
private fun SplitClipGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = 2.dp.toPx()
        val boxTop = h * 0.22f
        val boxBottom = h * 0.78f
        val gap = w * 0.14f
        val radius = 3.dp.toPx()

        // Left clip half bracket
        val leftPath = Path().apply {
            moveTo(w / 2f - gap, boxTop)
            lineTo(radius + stroke / 2f, boxTop)
            quadraticTo(stroke / 2f, boxTop, stroke / 2f, boxTop + radius)
            lineTo(stroke / 2f, boxBottom - radius)
            quadraticTo(stroke / 2f, boxBottom, radius + stroke / 2f, boxBottom)
            lineTo(w / 2f - gap, boxBottom)
        }
        drawPath(
            path = leftPath,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Right clip half bracket
        val rightPath = Path().apply {
            moveTo(w / 2f + gap, boxTop)
            lineTo(w - radius - stroke / 2f, boxTop)
            quadraticTo(w - stroke / 2f, boxTop, w - stroke / 2f, boxTop + radius)
            lineTo(w - stroke / 2f, boxBottom - radius)
            quadraticTo(w - stroke / 2f, boxBottom, w - radius - stroke / 2f, boxBottom)
            lineTo(w / 2f + gap, boxBottom)
        }
        drawPath(
            path = rightPath,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Center dashed cut line
        drawLine(
            color = color,
            start = Offset(w / 2f, h * 0.06f),
            end = Offset(w / 2f, h * 0.94f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(stroke * 1.4f, stroke * 1.4f), 0f)
        )
    }
}

@Composable
private fun KeyframePlusGlyph(
    color: Color,
    isRemoveMode: Boolean = false,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f

        if (isRemoveMode) {
            // Active Remove State: slightly wider vivid Red vertical diamond (same height)
            // with crisp white border and wide horizontal white Minus (-) bar across full middle width.
            val rx = w * 0.40f
            val ry = h * 0.45f
            val diamond = Path().apply {
                moveTo(cx, cy - ry)
                lineTo(cx + rx, cy)
                lineTo(cx, cy + ry)
                lineTo(cx - rx, cy)
                close()
            }
            drawPath(
                path = diamond,
                color = S5KeyframeRed
            )
            drawPath(
                path = diamond,
                color = Color.White,
                style = Stroke(width = 1.9.dp.toPx(), join = StrokeJoin.Miter)
            )
            drawLine(
                color = Color.White,
                start = Offset(0f, cy),
                end = Offset(w, cy),
                strokeWidth = 3.8.dp.toPx(),
                cap = StrokeCap.Butt
            )
        } else {
            // Normal Add State: slightly wider vertical diamond outline (same height) with '+' inside.
            val rx = w * 0.43f
            val ry = h * 0.45f
            val diamond = Path().apply {
                moveTo(cx, cy - ry)
                lineTo(cx + rx, cy)
                lineTo(cx, cy + ry)
                lineTo(cx - rx, cy)
                close()
            }
            val strokeW = 2.1.dp.toPx()
            val symbolLen = rx * 0.48f
            drawPath(
                path = diamond,
                color = color,
                style = Stroke(width = strokeW, join = StrokeJoin.Round)
            )
            drawLine(
                color = color,
                start = Offset(cx - symbolLen, cy),
                end = Offset(cx + symbolLen, cy),
                strokeWidth = strokeW,
                cap = StrokeCap.Round
            )
            drawLine(
                color = color,
                start = Offset(cx, cy - symbolLen),
                end = Offset(cx, cy + symbolLen),
                strokeWidth = strokeW,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun CurveGraphGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = 2.2.dp.toPx()
        val pad = stroke

        // L-shaped axes
        val axisPath = Path().apply {
            moveTo(pad, pad)
            lineTo(pad, h - pad)
            lineTo(w - pad, h - pad)
        }
        drawPath(
            path = axisPath,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Smooth easing curve
        val curvePath = Path().apply {
            moveTo(pad + w * 0.14f, h - pad - h * 0.14f)
            cubicTo(
                w * 0.56f, h - pad - h * 0.16f,
                w * 0.64f, h * 0.36f,
                w - pad - w * 0.04f, pad + h * 0.08f
            )
        }
        drawPath(
            path = curvePath,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
    }
}

@Composable
private fun FullscreenPlayerOverlay(
    project: EditorProject,
    currentTimeUs: Long,
    isPlaying: Boolean,
    onBack: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPause: () -> Unit,
    onScrubTo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
    val context = LocalContext.current
    val endingUs = project.endingPointUs.coerceAtLeast(1_000_000L)
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    val activeFraction = if (isScrubbing) {
        scrubFraction
    } else {
        (currentTimeUs.toFloat() / endingUs.toFloat()).coerceIn(0f, 1f)
    }
    val displayTimeUs = if (isScrubbing) {
        (scrubFraction * endingUs).toLong().coerceIn(0L, endingUs)
    } else {
        currentTimeUs.coerceIn(0L, endingUs)
    }
    val previewLayer = remember(project.layers, displayTimeUs) {
        project.layers
            .filter {
                !it.isHidden &&
                    displayTimeUs in it.startTimeUs..it.endTimeUs &&
                    (it.type == LayerType.VIDEO || it.type == LayerType.PHOTO || it.type == LayerType.PNG || it.type == LayerType.TEXT)
            }
            .maxByOrNull { it.trackIndex }
    }

    Box(modifier = modifier) {
        // Top-left Exit / Back arrow
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(palette.barSurface.copy(alpha = 0.82f))
                    .border(1.dp, palette.borderSubtle, CircleShape)
                    .testTag("fullscreen_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_close),
                    tint = palette.textPrimary
                )
            }
        }

        // Bottom flat charcoal playback & seek bar
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(palette.barSurface.copy(alpha = 0.90f))
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Live scrub preview thumbnail + timestamp card while dragging scrubber
            if (isScrubbing) {
                Column(
                    modifier = Modifier
                        .padding(bottom = 10.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.cardSurface)
                        .border(1.dp, palette.borderSubtle, RoundedCornerShape(10.dp))
                        .padding(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 112.dp, height = 64.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(palette.canvasBackdrop),
                        contentAlignment = Alignment.Center
                    ) {
                        val uriStr = previewLayer?.mediaUri
                        if (!uriStr.isNullOrBlank()) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(uriStr)
                                    .crossfade(false)
                                    .build(),
                                contentDescription = "Scrub frame preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else if (previewLayer?.type == LayerType.TEXT) {
                            Text(
                                text = previewLayer.textStyle?.text.orEmpty().ifBlank { previewLayer.name },
                                color = palette.textPrimary,
                                fontSize = 11.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(6.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Videocam,
                                contentDescription = null,
                                tint = palette.textSecondary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = formatShortTimeUs(displayTimeUs),
                        color = palette.textPrimary,
                        fontFamily = JetBrainsMonoFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    )
                }
            }

            Slider(
                value = activeFraction,
                onValueChange = { frac ->
                    if (!isScrubbing) {
                        isScrubbing = true
                        onPause()
                    }
                    scrubFraction = frac.coerceIn(0f, 1f)
                    onScrubTo((scrubFraction * endingUs).toLong().coerceIn(0L, endingUs))
                },
                onValueChangeFinished = {
                    isScrubbing = false
                },
                colors = SliderDefaults.colors(
                    thumbColor = palette.textPrimary,
                    activeTrackColor = palette.textPrimary,
                    inactiveTrackColor = palette.borderSubtle
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("fullscreen_seek_slider")
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = formatShortTimeUs(displayTimeUs),
                    color = palette.textPrimary,
                    fontFamily = JetBrainsMonoFont,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = formatShortTimeUs(endingUs),
                    color = palette.textSecondary,
                    fontFamily = JetBrainsMonoFont,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(Modifier.height(10.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        onScrubTo((currentTimeUs - 10_000_000L).coerceAtLeast(0L))
                    },
                    modifier = Modifier.testTag("fullscreen_replay_10s")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Replay10,
                        contentDescription = "Back 10 seconds",
                        tint = palette.textPrimary,
                        modifier = Modifier.size(32.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clip(CircleShape)
                        .background(palette.textPrimary)
                        .clickable { onTogglePlayPause() }
                        .testTag("fullscreen_play_pause"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(R.string.cd_play_pause),
                        tint = palette.onPrimaryAction,
                        modifier = Modifier.size(36.dp)
                    )
                }

                IconButton(
                    onClick = {
                        onScrubTo((currentTimeUs + 10_000_000L).coerceAtMost(endingUs))
                    },
                    modifier = Modifier.testTag("fullscreen_forward_10s")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Forward10,
                        contentDescription = "Forward 10 seconds",
                        tint = palette.textPrimary,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomToolItem(
    icon: ImageVector,
    label: String,
    tag: String,
    onClick: () -> Unit
) {
    val palette = LocalS5Palette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .testTag(tag)
    ) {
        PuffyIconBadge(icon = icon, contentDescription = label, size = 38.dp, iconSize = 22.dp)
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            color = palette.textPrimary,
            fontFamily = InterFont,
            fontWeight = FontWeight.Medium,
            fontSize = 11.5.sp
        )
    }
}

@Composable
private fun ExportPopupOverlay(
    selectedResolution: ExportResolution,
    canvasBackground: CanvasBackgroundSettings,
    onSelectResolution: (ExportResolution) -> Unit,
    isExporting: Boolean,
    progress: Float,
    message: String?,
    onRunExport: (String, Int, String, Float) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalS5Palette.current
    var fpsIdx by remember { mutableIntStateOf(1) } // 50fps
    var quality by remember { mutableFloatStateOf(0.55f) }
    var exportMode by remember { mutableStateOf("Video") }

    val resolutions = ExportResolution.entries
    val fpsList = listOf(60, 50, 30)
    val bitrateMbps = (4f + quality * 24f) * selectedResolution.bitrateScale
    val estMb = bitrateMbps * 0.52f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.scrim)
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(palette.cardSurface)
                .border(1.dp, palette.borderSubtle, RoundedCornerShape(20.dp))
                .clickable(enabled = false) {}
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Save",
                color = palette.textPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Resolution", color = palette.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    resolutions.forEach { res ->
                        val sel = res == selectedResolution
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) palette.textPrimary else palette.cardElevated)
                                .clickable { onSelectResolution(res) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = res.label,
                                color = if (sel) palette.onPrimaryAction else palette.textPrimary,
                                fontFamily = JetBrainsMonoFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Frame Rate", color = palette.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    fpsList.forEachIndexed { i, fps ->
                        val sel = fpsIdx == i
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) palette.textPrimary else palette.cardElevated)
                                .clickable { fpsIdx = i }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("$fps", color = if (sel) palette.onPrimaryAction else palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }

            Column {
                Slider(
                    value = quality,
                    onValueChange = { quality = it },
                    colors = SliderDefaults.colors(
                        thumbColor = palette.textPrimary,
                        activeTrackColor = palette.textPrimary,
                        inactiveTrackColor = palette.borderSubtle
                    )
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Low", color = palette.textMuted, fontSize = 12.sp)
                    Text("High", color = palette.textMuted, fontSize = 12.sp)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Bitrate: ${"%.2f".format(bitrateMbps)}Mbps",
                    color = palette.textPrimary,
                    fontFamily = JetBrainsMonoFont,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "about ${"%.1f".format(estMb)} MB",
                    color = palette.textMuted,
                    fontSize = 11.sp
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Video", "Audio MP3", "Frame PNG").forEach { mode ->
                    val sel = exportMode == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sel) palette.textPrimary else palette.cardElevated)
                            .clickable { exportMode = mode }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            mode,
                            color = if (sel) palette.onPrimaryAction else palette.textPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (isExporting || message != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    color = palette.effectAccent,
                    trackColor = palette.cardElevated,
                    modifier = Modifier.fillMaxWidth()
                )
                message?.let {
                    Text(it, color = palette.effectAccent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }

            if (canvasBackground.mode == CanvasBackgroundMode.CHECKERBOARD && exportMode != "Audio MP3") {
                val bgNote = if (exportMode == "Frame PNG") {
                    "Checkerboard exports as Transparent (Alpha) in PNG"
                } else {
                    "Checkerboard exports as Black background in MP4"
                }
                Text(
                    text = bgNote,
                    color = palette.textSecondary,
                    fontFamily = InterFont,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .testTag("export_bg_note")
                )
            }

            Button(
                onClick = { onRunExport(selectedResolution.label, fpsList[fpsIdx], exportMode, estMb) },
                enabled = !isExporting,
                colors = ButtonDefaults.buttonColors(containerColor = palette.textPrimary, contentColor = palette.onPrimaryAction),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text(if (isExporting) "Saving..." else "Save as $exportMode", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
    }
}
