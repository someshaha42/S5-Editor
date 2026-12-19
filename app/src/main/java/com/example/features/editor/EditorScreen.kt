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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FilterVintage
import androidx.compose.material.icons.rounded.Gradient
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.model.CanvasBackgroundMode
import com.example.core.model.CanvasBackgroundSettings
import com.example.core.model.EditorMode
import com.example.core.model.ExportResolution
import com.example.core.model.LayerType
import com.example.core.model.OptionPanelType
import com.example.core.model.OverlayScreen
import com.example.features.audiofx.AudioFxScreen
import com.example.features.audiofx.EqualizerScreen
import com.example.features.audiofx.EraserMaskScreen
import com.example.features.graphs.CurveGraphEditorOverlay
import com.example.features.graphs.SpeedGraphEditorScreen
import com.example.features.panels.CanvasBackgroundSurface
import com.example.features.panels.OptionPanelSection
import com.example.features.panels.findCanvasReferenceLayer
import com.example.ui.components.GlossyRedPillButton
import com.example.ui.components.PuffyIconBadge
import com.example.ui.components.PuffyPlayButton
import com.example.ui.components.RedBeadedSplitterBar
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette
import com.example.ui.theme.S5Green
import com.example.ui.theme.S5Red
import kotlinx.coroutines.launch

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
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var showResolutionMenu by remember { mutableStateOf(false) }
    var workspaceHeightPx by remember { mutableFloatStateOf(1f) }

    BackHandler {
        when {
            state.activeOverlay != OverlayScreen.NONE -> viewModel.closeOverlay()
            state.showExportSheet -> viewModel.showExportSheet(false)
            state.editorMode == EditorMode.OPTION_PANEL -> viewModel.closeOptionPanel(false)
            state.isFullscreenPreview -> viewModel.toggleFullscreenPreview()
            else -> viewModel.goHome()
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(drawerContainerColor = palette.cardSurface) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("S5 Editor", color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                    HorizontalDivider(color = palette.borderSubtle)
                    NavigationDrawerItem(
                        label = { Text("Projects", color = palette.textPrimary) },
                        icon = { Icon(Icons.Rounded.Home, null, tint = palette.textPrimary) },
                        selected = false,
                        onClick = { scope.launch { drawerState.close() }; viewModel.goHome() }
                    )
                    NavigationDrawerItem(
                        label = { Text("Curve Graph", color = palette.textPrimary) },
                        icon = { Icon(Icons.Rounded.AutoGraph, null, tint = S5Green) },
                        selected = false,
                        onClick = { scope.launch { drawerState.close() }; viewModel.openCurveGraphEditor() }
                    )
                    NavigationDrawerItem(
                        label = { Text("Speed Graph", color = palette.textPrimary) },
                        icon = { Icon(Icons.Rounded.AutoGraph, null, tint = S5Red) },
                        selected = false,
                        onClick = { scope.launch { drawerState.close() }; viewModel.openSpeedGraphEditor() }
                    )
                    NavigationDrawerItem(
                        label = { Text("Settings", color = palette.textPrimary) },
                        icon = { Icon(Icons.Rounded.Settings, null, tint = palette.textPrimary) },
                        selected = false,
                        onClick = { scope.launch { drawerState.close() }; viewModel.openSettings() }
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("Export History (${state.exportHistory.size})", color = palette.textMuted, fontSize = 12.sp)
                    state.exportHistory.take(5).forEach { entry ->
                        val suffix = if (entry.format.contains("Audio", ignoreCase = true)) {
                            entry.format
                        } else {
                            "${entry.format} · ${entry.backgroundMode} BG"
                        }
                        Text(
                            text = "${entry.projectName} · ${entry.resolution} @ ${entry.fps}fps · $suffix",
                            color = palette.textSecondary,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }
            }
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.backgroundBrush)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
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
                // BAR 1 — TOP BAR (Strict Order: EXIT → PROJECT NAME → RESOLUTION ▼ → EXPORT)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .background(palette.barSurface)
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                                        Color.White
                                    } else {
                                        palette.borderSubtle.copy(alpha = 0.6f)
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

                    // Position 3: Resolution Selector (720p, 1080p, 1440p, 2160p — synced with Export Panel)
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
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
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

                    // Position 4: Export Button (Export icon + "Export" label)
                    GlossyRedPillButton(
                        text = "Export",
                        icon = Icons.Rounded.Upload,
                        height = 34.dp,
                        fontSize = 12f,
                        onClick = { viewModel.showExportSheet(true) },
                        modifier = Modifier.testTag("editor_export_button")
                    )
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
                        else -> state.splitterFraction.coerceIn(0.32f, 0.76f)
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
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(canvasWeight)
                    )

                    if (!state.isFullscreenPreview) {
                        // BAR 5 — RED BEADED SPLITTER BAR (Locked in Option Panel Mode; toggleable in Normal Mode)
                        RedBeadedSplitterBar(
                            isAdjustMode = state.isLayoutAdjustMode,
                            isLocked = isOptionMode,
                            onDragDeltaPx = { deltaPx -> viewModel.dragSplitterBy(deltaPx / workspaceHeightPx) },
                            onConfirmAdjust = { viewModel.confirmLayoutAdjust() },
                            onToggleAdjustMode = { viewModel.toggleLayoutAdjustMode() }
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
                                // BAR 3 — CONTROL BAR (Play button locked dead-center directly above the fixed red playhead)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(52.dp)
                                        .background(palette.barSurface)
                                ) {
                                    // Left controls (occupy exact left half minus Play button radius)
                                    Row(
                                        modifier = Modifier
                                            .align(Alignment.CenterStart)
                                            .fillMaxWidth(0.5f)
                                            .padding(end = 24.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        // Dedicated Split-Resize Toggle Button (↑↓) per Splitter.txt
                                        IconButton(
                                            onClick = { viewModel.toggleLayoutAdjustMode() },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("control_splitter_toggle")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.UnfoldMore,
                                                contentDescription = stringResource(R.string.cd_splitter_toggle),
                                                tint = if (state.isLayoutAdjustMode) S5Green else palette.textPrimary,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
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
                                                tint = if (state.canUndo) palette.textPrimary else palette.textMuted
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
                                                tint = if (state.canRedo) palette.textPrimary else palette.textMuted
                                            )
                                        }
                                        IconButton(
                                            onClick = { viewModel.deleteSelectedLayer() },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Rounded.Delete, stringResource(R.string.cd_delete_layer), tint = palette.textPrimary)
                                        }
                                    }

                                    // Center large glossy Play/Pause circle — strictly aligned with Fixed Center Playhead
                                    PuffyPlayButton(
                                        icon = if (state.playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = stringResource(R.string.cd_play_pause),
                                        onClick = { viewModel.togglePlayPause() },
                                        modifier = Modifier
                                            .align(Alignment.Center)
                                            .testTag("control_play_button")
                                    )

                                    // Right controls (occupy exact right half minus Play button radius)
                                    Row(
                                        modifier = Modifier
                                            .align(Alignment.CenterEnd)
                                            .fillMaxWidth(0.5f)
                                            .padding(start = 24.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconButton(
                                            onClick = { viewModel.splitSelectedLayerAtPlayhead() },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Rounded.CallSplit, stringResource(R.string.cd_split_layer), tint = palette.textPrimary)
                                        }
                                        IconButton(
                                            onClick = { viewModel.openOptionPanel(OptionPanelType.FILTER) },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Rounded.FilterVintage, stringResource(R.string.cd_filter), tint = palette.textPrimary)
                                        }
                                        // Keyframe (+) button & tap to add
                                        IconButton(
                                            onClick = { viewModel.addOrUpdateKeyframeAtPlayhead() },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("control_keyframe_button")
                                        ) {
                                            Icon(
                                                Icons.Rounded.AutoGraph,
                                                stringResource(R.string.cd_keyframe),
                                                tint = if (state.activeKeyframeId != null) S5Red else palette.textPrimary
                                            )
                                        }
                                    }
                                }

                                // BAR 4 — TIMELINE BAR (Fixed center playhead below Play button)
                                TimelineBarSection(
                                    project = project,
                                    selectedLayerId = state.selectedLayerId,
                                    currentTimeUs = state.playback.currentTimeUs,
                                    pxPerSec = state.timelineZoomPxPerSec,
                                    isPlaying = state.playback.isPlaying,
                                    showAudioQuickPopup = state.showAudioQuickPopup,
                                    onScrubTo = { viewModel.scrubTo(it) },
                                    onZoomTimeline = { viewModel.zoomTimeline(it) },
                                    onToggleSelectLayer = { viewModel.selectLayer(it, toggleIfSame = true) },
                                    onDeselectAll = { viewModel.selectLayer(null) },
                                    onMoveLayerStart = { id, d -> viewModel.moveLayerStart(id, d) },
                                    onTrimLayerEdge = { id, isStart, d -> viewModel.trimLayerEdge(id, isStart, d) },
                                    onThumbnailClick = { viewModel.openOptionPanel(OptionPanelType.MEDIA) },
                                    onDuplicateLayer = { viewModel.duplicateSelectedLayer() },
                                    onDeleteLayer = { viewModel.deleteSelectedLayer() },
                                    onToggleLock = { viewModel.toggleLayerLock(it) },
                                    onToggleHide = { viewModel.toggleLayerHide(it) },
                                    onBringToFront = { viewModel.moveLayerOrder(it, true) },
                                    onSendToBack = { viewModel.moveLayerOrder(it, false) },
                                    onOpenEraser = { viewModel.openEraserTool() },
                                    onOpenVolume = { viewModel.openOptionPanel(OptionPanelType.VOLUME) },
                                    onExtractAudio = { viewModel.extractAudioFromSelectedVideo() },
                                    onOpenEq = { viewModel.openEqTool() },
                                    onOpenAudioFx = { viewModel.openAudioFxTool() },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                )
                            }
                        }
                    }
                }

                // BAR 6 — BOTTOM TOOLBAR (Visible ONLY in Normal Mode, Hidden in Option Panel Mode)
                if (!state.isFullscreenPreview && state.editorMode == EditorMode.NORMAL) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(68.dp)
                            .background(palette.barSurface)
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
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.Black.copy(alpha = 0.85f))
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(msg, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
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
        PuffyIconBadge(icon = icon, contentDescription = label, size = 34.dp, iconSize = 20.dp)
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            color = palette.textPrimary,
            fontFamily = InterFont,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp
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
            .background(Color.Black.copy(alpha = 0.65f))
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
                                .background(if (sel) Color.White else palette.cardElevated)
                                .clickable { onSelectResolution(res) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = res.label,
                                color = if (sel) Color(0xFF1A1A1E) else palette.textPrimary,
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
                                .background(if (sel) Color.White else palette.cardElevated)
                                .clickable { fpsIdx = i }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("$fps", color = if (sel) Color(0xFF1A1A1E) else palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }

            Column {
                Slider(
                    value = quality,
                    onValueChange = { quality = it },
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White)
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
                            .background(if (sel) S5Red else palette.cardElevated)
                            .clickable { exportMode = mode }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(mode, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (isExporting || message != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    color = S5Green,
                    trackColor = palette.cardElevated,
                    modifier = Modifier.fillMaxWidth()
                )
                message?.let {
                    Text(it, color = S5Green, fontSize = 12.sp, fontWeight = FontWeight.Medium)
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
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF1A1A1E)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text(if (isExporting) "Saving..." else "Save as $exportMode", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
    }
}
