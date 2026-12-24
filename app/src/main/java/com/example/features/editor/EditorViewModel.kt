package com.example.features.editor

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.export.ExportState
import com.example.core.export.ProjectMediaExporter
import com.example.core.export.intelligence.DeviceHardwareProfile
import com.example.core.export.intelligence.HardwareInitCoordinator
import com.example.core.export.intelligence.InitializationState
import com.example.core.depth.DepthEffectData
import com.example.core.depth.DepthEffectType
import com.example.core.effects.UnifiedEffectData
import com.example.core.effects.UnifiedEffectType
import com.example.core.emboss.EmbossEffectData
import com.example.core.emboss.EmbossStyle
import com.example.core.model.AspectRatioPreset
import com.example.core.model.BezierControlPoint
import com.example.core.model.BezierCurveData
import com.example.core.model.BorderEffectData
import com.example.core.model.BounceCurveData
import com.example.core.model.CanvasBackgroundMode
import com.example.core.model.CanvasBackgroundSettings
import com.example.core.model.CanvasBackgroundTarget
import com.example.core.model.CanvasExportBackground
import com.example.core.model.ChangedProperty
import com.example.core.model.ClipSpeedPreset
import com.example.core.model.CropSettings
import com.example.core.model.CurvePreset
import com.example.core.model.DrawingEditorState
import com.example.core.model.DrawingLayerData
import com.example.core.model.DrawingRulerState
import com.example.core.model.DrawingStroke
import com.example.core.model.EditorLayer
import com.example.core.model.EditorMode
import com.example.core.model.EditorProject
import com.example.core.model.EditorSettings
import com.example.core.model.EraserMaskData
import com.example.core.model.LayerMaskData
import com.example.core.model.LayerMaskShape
import com.example.core.model.MaskStroke
import com.example.core.model.ExportFormatOption
import com.example.core.model.ExportHistoryEntry
import com.example.core.model.ExportResolution
import com.example.core.model.ProjectExportConfig
import com.example.core.model.FilterSettings
import com.example.core.model.GraphEditorState
import com.example.core.model.GraphKeyframePoint
import com.example.core.model.InterpolationMode
import com.example.core.model.InterpolationSettings
import com.example.core.model.KeyframeData
import com.example.core.model.KeyframeGraphTab
import com.example.core.model.LayerShadowBundle
import com.example.core.model.LayerType
import com.example.core.model.LineCurveData
import com.example.core.model.OptionPanelType
import com.example.core.model.OverlayScreen
import com.example.core.model.PlaybackState
import com.example.core.model.PresetStyleCurveData
import com.example.core.model.SegmentInterpolationData
import com.example.core.model.ShadowEffectData
import com.example.core.model.ShadowToolTab
import com.example.core.model.SpeedGraphData
import com.example.core.model.SpeedGraphEditorState
import com.example.core.model.SpeedGraphPoint
import com.example.core.model.SpeedGraphPreset
import com.example.core.model.StepCurveData
import com.example.core.model.StrokeEffectData
import com.example.core.model.TextStyleSettings
import com.example.core.model.ThemeMode
import com.example.core.model.TransformMoveAxis
import com.example.core.model.TransformRotationAxis
import com.example.core.model.TransformSource
import com.example.core.model.TransformState
import com.example.core.model.TransformToolTab
import com.example.core.model.ClipSpeedCurveData
import com.example.core.model.ClipSpeedMode
import com.example.core.model.SpeedCurveCategory
import com.example.core.service.AutomaticKeyframeService
import com.example.core.service.BezierCurveService
import com.example.core.service.ClipSpeedCurveService
import com.example.core.service.GraphHistoryService
import com.example.core.service.KeyframeGraphService
import com.example.core.service.KeyframeHistoryService
import com.example.core.service.KeyframeInterpolationService
import com.example.core.service.KeyframeSelectionService
import com.example.core.service.KeyframeTimelineService
import com.example.core.service.MaskAutoFitService
import com.example.core.service.OneFingerPositionService
import com.example.core.service.PlaybackClockService
import com.example.core.service.SelectionService
import com.example.core.service.SpeedCurveHistoryService
import com.example.core.service.SpeedGraphCalculationService
import com.example.core.service.TimelineTrackingService
import com.example.core.service.TransformStateService
import com.example.core.service.TwoFingerGestureService
import com.example.core.storage.ProjectRepository
import com.example.features.drawing.DrawingCanvasEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

enum class AppRoute { HOME, EDITOR, SETTINGS }
enum class SortOrder(val label: String) {
    DATE_MODIFIED("Date Modified"),
    NAME_AZ("Name (A-Z)"),
    DURATION("Duration")
}

data class S5UiState(
    val route: AppRoute = AppRoute.HOME,
    val projects: List<EditorProject> = emptyList(),
    val activeProjectId: String? = null,
    val selectedLayerId: String? = null,
    val activeKeyframeId: String? = null,
    val editorMode: EditorMode = EditorMode.NORMAL,
    val activeOptionPanel: OptionPanelType? = null,
    val activeOverlay: OverlayScreen = OverlayScreen.NONE,
    val isFullscreenPreview: Boolean = false,
    val isLayoutAdjustMode: Boolean = false,
    val splitterFraction: Float = 0.62f,
    val timelineZoomPxPerSec: Float = 68f,
    val playback: PlaybackState = PlaybackState(),
    val settings: EditorSettings = EditorSettings(),
    val exportHistory: List<ExportHistoryEntry> = emptyList(),
    val sortOrder: SortOrder = SortOrder.DATE_MODIFIED,
    val isSelectionModeHome: Boolean = false,
    val selectedHomeProjectIds: Set<String> = emptySet(),
    val showCreateProjectSheet: Boolean = false,
    val createProjectConfig: ProjectExportConfig = ProjectExportConfig(),
    val createProjectAspectRatio: AspectRatioPreset = AspectRatioPreset.RATIO_9_16,
    val createProjectCustomWidth: Int = 1080,
    val createProjectCustomHeight: Int = 1920,
    val createProjectBackground: CanvasBackgroundSettings = CanvasBackgroundSettings.defaultLightGrey(),
    val showExportSheet: Boolean = false,
    val selectedExportFormat: ExportFormatOption = ExportFormatOption.MP4,
    val exportState: ExportState = ExportState.Idle,
    val hardwareProfile: DeviceHardwareProfile? = null,
    val hardwareInitState: InitializationState = InitializationState.NotStarted,
    val showHardwareInitDialog: Boolean = false,
    val exportResolution: ExportResolution = ExportResolution.RES_1080P,
    val isExporting: Boolean = false,
    val activeExportFormat: String? = null,
    val exportProgress: Float = 0f,
    val exportMessage: String? = null,
    val statusToast: String? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    // Draft states for cancellable Option Panels
    val draftShadow: LayerShadowBundle = LayerShadowBundle(),
    val shadowTab: ShadowToolTab = ShadowToolTab.SHADOW,
    val draftFilter: FilterSettings = FilterSettings(),
    val draftCrop: CropSettings = CropSettings(),
    val draftText: TextStyleSettings = TextStyleSettings(),
    val focusTextInputTrigger: Int = 0,
    val draftVolume: Float = 1f,
    val draftFadeIn: Float = 0f,
    val draftFadeOut: Float = 0f,
    val draftSpeed: Float = 1f,
    val draftKeepPitch: Boolean = true,
    val draftPitch: Float = 0f,
    val draftSpeedMode: ClipSpeedMode = ClipSpeedMode.SPEED,
    val draftAppliedSpeedMode: ClipSpeedMode = ClipSpeedMode.SPEED,
    val draftSpeedCurveCategory: SpeedCurveCategory = SpeedCurveCategory.SPEED,
    val draftSpeedCurve: ClipSpeedCurveData = ClipSpeedCurveData(),
    val draftSpeedActivePreset: ClipSpeedPreset = ClipSpeedPreset.NONE,
    val draftSpeedRatePreset: ClipSpeedPreset = ClipSpeedPreset.NONE,
    val draftSpeedRateCurve: ClipSpeedCurveData = ClipSpeedCurveData(),
    val draftTimeRemapPreset: ClipSpeedPreset = ClipSpeedPreset.DIRECT,
    val draftTimeRemapCurve: ClipSpeedCurveData = ClipSpeedCurveService.presetCurve(ClipSpeedPreset.DIRECT),
    val draftSavedSpeedCurves: Map<ClipSpeedPreset, ClipSpeedCurveData> = emptyMap(),
    val draftSpeedTargetLayerId: String? = null,
    val draftSpeedBaseDurationUs: Long = 2_060_000L,
    val draftCanvasBackground: CanvasBackgroundSettings = CanvasBackgroundSettings(),
    val canvasBackgroundTarget: CanvasBackgroundTarget = CanvasBackgroundTarget.BACKGROUND,
    val draftLayerBackground: CanvasBackgroundSettings = CanvasBackgroundSettings(),
    val draftBackgroundTargetLayerId: String? = null,
    val isEyedropperActive: Boolean = false,
    val graphEditor: GraphEditorState = GraphEditorState(),
    val speedGraphEditor: SpeedGraphEditorState = SpeedGraphEditorState(),
    val draftEraserMask: EraserMaskData = EraserMaskData(),
    // Mask Option Panel state
    val draftMask: LayerMaskData = LayerMaskData(),
    val isMaskAutoFitting: Boolean = false,
    val maskAutoFitMessage: String? = null,
    // Transform Option Panel state
    val draftTransform: TransformState = TransformState(),
    val transformTab: TransformToolTab = TransformToolTab.MOVE,
    val transformMoveAxis: TransformMoveAxis = TransformMoveAxis.XY,
    val transformRotationAxis: TransformRotationAxis = TransformRotationAxis.Z,
    val isTransformScaleLinked: Boolean = true,
    // Drawing Option Panel state
    val drawingEditor: DrawingEditorState = DrawingEditorState(),
    // Emboss & Deboss + 3D Depth + Unified 12 CPU Effects Option Panel state
    val draftEffect: EmbossEffectData = EmbossEffectData(),
    val draftDepthEffect: DepthEffectData = DepthEffectData(),
    val draftUnifiedEffect: UnifiedEffectData = UnifiedEffectData(),
    val isEffectSettingsOpen: Boolean = false,
    val draftEffectTargetLayerId: String? = null
) {
    val activeProject: EditorProject?
        get() = projects.firstOrNull { it.id == activeProjectId }

    val selectedLayer: EditorLayer?
        get() = activeProject?.layers?.firstOrNull { it.id == selectedLayerId }
}

class EditorViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = ProjectRepository(application)
    private val historyService = KeyframeHistoryService(maxSteps = 50)
    private val graphHistoryService = GraphHistoryService()
    private val speedCurveHistoryService = SpeedCurveHistoryService()
    val transformStateService = TransformStateService()

    private val _uiState = MutableStateFlow(S5UiState())
    val uiState: StateFlow<S5UiState> = _uiState.asStateFlow()

    private var playbackStartTimelineUs: Long = 0L
    private var playbackStartFrameNanos: Long = 0L
    private var lastPlaybackFrameNanos: Long = 0L
    private var snapshotBeforeGesture: EditorProject? = null
    private var snapshotBeforeTimelineDrag: EditorProject? = null
    private var snapshotBeforeKeyframeDrag: EditorProject? = null
    private var snapshotBeforeCurveGraph: EditorProject? = null
    private var snapshotBeforeTransformPanel: EditorProject? = null
    private var originalTransformForPanel: TransformState? = null
    private var keyframeDragDirty: Boolean = false
    private var activeGestureObjectId: String? = null
    private var activeGestureSource: TransformSource = TransformSource.TWO_FINGER_PINCH_ROTATE
    private var activeGestureDirty: Boolean = false
    private var activeExportJob: Job? = null

    init {
        val bootInit = HardwareInitCoordinator.bootstrapFromDisk(application)
        val initialProfile = (bootInit as? InitializationState.Completed)?.profile
        val shouldPrompt = bootInit is InitializationState.NotStarted || bootInit is InitializationState.NeedsRefresh
        _uiState.update {
            it.copy(
                hardwareProfile = initialProfile,
                hardwareInitState = bootInit,
                showHardwareInitDialog = shouldPrompt
            )
        }
        viewModelScope.launch {
            HardwareInitCoordinator.state.collect { initSt ->
                _uiState.update { cur ->
                    val nextProfile = (initSt as? InitializationState.Completed)?.profile ?: cur.hardwareProfile
                    cur.copy(
                        hardwareInitState = initSt,
                        hardwareProfile = nextProfile,
                        showHardwareInitDialog = if (initSt is InitializationState.Completed || initSt is InitializationState.Running) {
                            false
                        } else {
                            cur.showHardwareInitDialog
                        }
                    )
                }
            }
        }
        viewModelScope.launch {
            val loadedProjects = repository.loadProjects()
            val loadedSettings = repository.loadSettings()
            val loadedExports = repository.loadExports()
            _uiState.update {
                it.copy(
                    projects = loadedProjects,
                    settings = loadedSettings,
                    exportHistory = loadedExports
                )
            }
        }
    }

    fun startHardwareInitialization() {
        _uiState.update { it.copy(showHardwareInitDialog = false) }
        HardwareInitCoordinator.enqueueInitialization(getApplication())
    }

    fun dismissHardwareInitDialog() {
        _uiState.update { it.copy(showHardwareInitDialog = false) }
    }

    // ---- Navigation & Projects ----

    fun openProject(projectId: String) {
        val rawProject = _uiState.value.projects.firstOrNull { it.id == projectId } ?: return
        val normalizedLayers = ensureUniqueTrackRows(rawProject.layers)
        val project = if (normalizedLayers != rawProject.layers) {
            rawProject.copy(layers = normalizedLayers)
        } else {
            rawProject
        }
        if (project !== rawProject) {
            _uiState.update { st ->
                st.copy(projects = st.projects.map { if (it.id == project.id) project else it })
            }
        }
        historyService.clear()
        val firstLayer = project.layers.lastOrNull()
        _uiState.update {
            it.copy(
                route = AppRoute.EDITOR,
                activeProjectId = project.id,
                selectedLayerId = firstLayer?.id,
                editorMode = EditorMode.NORMAL,
                activeOptionPanel = null,
                activeOverlay = OverlayScreen.NONE,
                isFullscreenPreview = false,
                isLayoutAdjustMode = false,
                playback = PlaybackState(
                    isPlaying = false,
                    currentTimeUs = 0L,
                    durationUs = project.endingPointUs
                ),
                canUndo = false,
                canRedo = false
            )
        }
        syncLiveTransformsAt(project, 0L)
    }

    fun openCreateProjectPanel() {
        _uiState.update {
            it.copy(
                showCreateProjectSheet = true,
                createProjectConfig = ProjectExportConfig(),
                createProjectAspectRatio = AspectRatioPreset.RATIO_9_16,
                createProjectCustomWidth = 1080,
                createProjectCustomHeight = 1920,
                createProjectBackground = CanvasBackgroundSettings.defaultLightGrey()
            )
        }
    }

    fun dismissCreateProjectPanel() {
        _uiState.update { it.copy(showCreateProjectSheet = false) }
    }

    fun updateCreateProjectConfig(config: ProjectExportConfig) {
        _uiState.update { it.copy(createProjectConfig = config) }
    }

    fun setCreateProjectAspectRatio(preset: AspectRatioPreset) {
        _uiState.update { it.copy(createProjectAspectRatio = preset) }
    }

    fun setCreateProjectCustomAspectRatio(width: Int, height: Int) {
        _uiState.update {
            it.copy(
                createProjectAspectRatio = AspectRatioPreset.CUSTOM,
                createProjectCustomWidth = width.coerceIn(100, 7680),
                createProjectCustomHeight = height.coerceIn(100, 7680)
            )
        }
    }

    fun updateCreateProjectBackground(background: CanvasBackgroundSettings) {
        _uiState.update { it.copy(createProjectBackground = background) }
    }

    fun confirmCreateProject(includeDemoClip: Boolean = true) {
        val st = _uiState.value
        val project = repository.createNewProject(
            includeDemoClip = includeDemoClip,
            aspectRatio = st.createProjectAspectRatio,
            customAspectWidth = st.createProjectCustomWidth,
            customAspectHeight = st.createProjectCustomHeight,
            canvasBackground = st.createProjectBackground,
            exportConfig = st.createProjectConfig
        )
        val updated = listOf(project) + st.projects
        _uiState.update {
            it.copy(
                projects = updated,
                showCreateProjectSheet = false
            )
        }
        persistProjects()
        openProject(project.id)
    }

    fun createAndOpenProject(includeDemoClip: Boolean = true) {
        val project = repository.createNewProject(includeDemoClip = includeDemoClip)
        val updated = listOf(project) + _uiState.value.projects
        _uiState.update { it.copy(projects = updated) }
        persistProjects()
        openProject(project.id)
    }

    fun goHome() {
        stopPlayback()
        _uiState.update {
            it.copy(
                route = AppRoute.HOME,
                editorMode = EditorMode.NORMAL,
                activeOptionPanel = null,
                activeOverlay = OverlayScreen.NONE,
                showExportSheet = false
            )
        }
    }

    fun openSettings() {
        _uiState.update { it.copy(route = AppRoute.SETTINGS) }
    }

    fun closeSettings() {
        val target = if (_uiState.value.activeProjectId != null) AppRoute.EDITOR else AppRoute.HOME
        _uiState.update { it.copy(route = target) }
    }

    fun renameProject(projectId: String, newName: String) {
        val trimmed = newName.trim().ifEmpty { return }
        _uiState.update { state ->
            state.copy(
                projects = state.projects.map {
                    if (it.id == projectId) it.copy(name = trimmed, modifiedAtMillis = System.currentTimeMillis()) else it
                }
            )
        }
        persistProjects()
    }

    fun duplicateProject(projectId: String) {
        val src = _uiState.value.projects.firstOrNull { it.id == projectId } ?: return
        val copy = src.copy(
            id = UUID.randomUUID().toString(),
            name = "${src.name} Copy",
            modifiedAtMillis = System.currentTimeMillis()
        )
        _uiState.update { it.copy(projects = listOf(copy) + it.projects) }
        persistProjects()
    }

    fun deleteProject(projectId: String) {
        _uiState.update { state ->
            val remaining = state.projects.filterNot { it.id == projectId }
            state.copy(
                projects = remaining,
                activeProjectId = if (state.activeProjectId == projectId) null else state.activeProjectId,
                route = if (state.activeProjectId == projectId) AppRoute.HOME else state.route,
                selectedHomeProjectIds = state.selectedHomeProjectIds - projectId
            )
        }
        persistProjects()
    }

    fun toggleHomeSelectionMode() {
        _uiState.update {
            it.copy(
                isSelectionModeHome = !it.isSelectionModeHome,
                selectedHomeProjectIds = emptySet()
            )
        }
    }

    fun toggleHomeProjectSelection(id: String) {
        _uiState.update { state ->
            val next = if (id in state.selectedHomeProjectIds) {
                state.selectedHomeProjectIds - id
            } else {
                state.selectedHomeProjectIds + id
            }
            state.copy(selectedHomeProjectIds = next)
        }
    }

    fun deleteSelectedHomeProjects() {
        val ids = _uiState.value.selectedHomeProjectIds
        _uiState.update { state ->
            state.copy(
                projects = state.projects.filterNot { it.id in ids },
                isSelectionModeHome = false,
                selectedHomeProjectIds = emptySet()
            )
        }
        persistProjects()
    }

    fun setSortOrder(order: SortOrder) {
        _uiState.update { it.copy(sortOrder = order) }
    }

    // ---- Aspect Ratio & Layout ----

    fun setAspectRatio(preset: AspectRatioPreset) {
        updateActiveProject(pushUndo = true) { it.copy(aspectRatio = preset) }
    }

    fun setCustomAspectRatio(width: Int, height: Int) {
        val safeW = width.coerceIn(100, 7680)
        val safeH = height.coerceIn(100, 7680)
        updateActiveProject(pushUndo = true) {
            it.copy(
                aspectRatio = AspectRatioPreset.CUSTOM,
                customAspectWidth = safeW,
                customAspectHeight = safeH
            )
        }
    }

    fun updateProjectExportConfig(config: ProjectExportConfig) {
        updateActiveProject(pushUndo = false) { it.copy(exportConfig = config) }
    }

    fun updateProjectCanvasBackground(background: CanvasBackgroundSettings) {
        updateActiveProject(pushUndo = false) { it.copy(canvasBackground = background) }
        _uiState.update { it.copy(draftCanvasBackground = background) }
    }

    fun selectExportFormat(format: ExportFormatOption) {
        _uiState.update { it.copy(selectedExportFormat = format) }
    }

    fun toggleFullscreenPreview() {
        _uiState.update { it.copy(isFullscreenPreview = !it.isFullscreenPreview) }
    }

    fun toggleLayoutAdjustMode() {
        _uiState.update { it.copy(isLayoutAdjustMode = !it.isLayoutAdjustMode) }
    }

    fun confirmLayoutAdjust() {
        _uiState.update { it.copy(isLayoutAdjustMode = false) }
        showToast("Layout saved")
    }

    fun dragSplitterBy(deltaFraction: Float) {
        _uiState.update { state ->
            if (state.editorMode == EditorMode.OPTION_PANEL) state
            else state.copy(splitterFraction = (state.splitterFraction + deltaFraction).coerceIn(0.28f, 0.78f))
        }
    }

    fun zoomTimeline(scaleFactor: Float) {
        _uiState.update { state ->
            val nextZoom = (state.timelineZoomPxPerSec * scaleFactor).coerceIn(3f, 400f)
            val touchToleranceUs = TimelineTrackingService.playheadTouchToleranceUs(nextZoom)
            val selectedTrack = state.activeProject?.keyframeTracks?.get(state.selectedLayerId)
            val activeKf = TimelineTrackingService.findKeyframeAt(
                selectedTrack,
                state.playback.currentTimeUs,
                touchToleranceUs
            )
            state.copy(
                timelineZoomPxPerSec = nextZoom,
                activeKeyframeId = activeKf?.id
            )
        }
    }

    // ---- Settings ----

    fun updateSettings(transform: (EditorSettings) -> EditorSettings) {
        _uiState.update { it.copy(settings = transform(it.settings)) }
        viewModelScope.launch { repository.saveSettings(_uiState.value.settings) }
    }

    fun resetSettings() {
        updateSettings { EditorSettings() }
        showToast("Settings reset")
    }

    fun setThemeMode(mode: ThemeMode) {
        updateSettings { it.copy(themeMode = mode) }
    }

    // ---- Layers & Timeline ----

    fun setExportResolution(resolution: ExportResolution) {
        _uiState.update { it.copy(exportResolution = resolution) }
    }

    fun selectLayer(layerId: String?, toggleIfSame: Boolean = false) {
        if (_uiState.value.playback.isPlaying) stopPlayback()
        val currentSelected = _uiState.value.selectedLayerId
        val nextId = if (toggleIfSame && layerId != null && layerId == currentSelected) {
            null
        } else {
            layerId
        }
        val project = _uiState.value.activeProject
        val touchToleranceUs = TimelineTrackingService.playheadTouchToleranceUs(_uiState.value.timelineZoomPxPerSec)
        val activeKf = if (project != null && nextId != null) {
            KeyframeSelectionService.selectActiveAt(
                project.keyframeTracks[nextId],
                _uiState.value.playback.currentTimeUs,
                touchToleranceUs
            )
        } else null
        _uiState.update {
            it.copy(
                selectedLayerId = nextId,
                activeKeyframeId = activeKf?.id
            )
        }
    }

    fun addMediaLayer(uri: Uri?, isVideo: Boolean, name: String, useDemoArt: Boolean = false) {
        val state = _uiState.value
        val project = state.activeProject ?: return
        val isFirstVisual = project.layers.none { it.type != LayerType.AUDIO }
        val defaultPhotoUs = (state.settings.defaultPhotoDurationSec * 1_000_000L).toLong()
        val startUs = if (isFirstVisual) 0L else state.playback.currentTimeUs
        val newTrackIndex = (project.layers.maxOfOrNull { it.trackIndex } ?: -1) + 1
        val layerId = UUID.randomUUID().toString()
        val layer = EditorLayer(
            id = layerId,
            name = name,
            type = if (isVideo) LayerType.VIDEO else LayerType.PHOTO,
            mediaUri = uri?.toString(),
            useDemoArt = useDemoArt,
            startTimeUs = startUs,
            durationUs = if (isVideo) 6_000_000L else defaultPhotoUs,
            trackIndex = newTrackIndex,
            isBaseLayer = isFirstVisual,
            accentColorHex = if (isVideo) 0xFF7C8594 else 0xFFB0B3B8
        )
        updateActiveProject(pushUndo = true) { p ->
            p.copy(layers = p.layers + layer)
        }
        selectLayer(layer.id)
        closeOptionPanel(applyChanges = false)
        showToast("Added ${layer.name}")

        // Read actual video duration asynchronously so timeline bar matches real clip length
        if (isVideo && uri != null) {
            val uriStr = uri.toString()
            viewModelScope.launch {
                val realDurationUs = VideoThumbnailCache.readDurationUs(getApplication(), uriStr)
                if (realDurationUs != null && realDurationUs > 200_000L) {
                    updateActiveProject(pushUndo = false) { p ->
                        p.copy(
                            layers = p.layers.map { l ->
                                if (l.id == layerId) l.copy(durationUs = realDurationUs, baseDurationUs = realDurationUs) else l
                            }
                        )
                    }
                    _uiState.update { st ->
                        val endUs = st.activeProject?.endingPointUs ?: st.playback.durationUs
                        st.copy(playback = st.playback.copy(durationUs = endUs))
                    }
                }
            }
        }
    }

    fun addTextLayer(style: TextStyleSettings) {
        val state = _uiState.value
        val project = state.activeProject ?: return
        val trackIdx = (project.layers.maxOfOrNull { it.trackIndex } ?: -1) + 1
        val layer = EditorLayer(
            id = UUID.randomUUID().toString(),
            name = style.text.take(18).ifBlank { "Text" },
            type = LayerType.TEXT,
            startTimeUs = state.playback.currentTimeUs,
            durationUs = 3_500_000L,
            trackIndex = trackIdx,
            textStyle = style,
            accentColorHex = 0xFF8B5CF6
        )
        updateActiveProject(pushUndo = true) { it.copy(layers = it.layers + layer) }
        selectLayer(layer.id)
    }

    fun deleteSelectedLayer() {
        val layerId = _uiState.value.selectedLayerId ?: return
        updateActiveProject(pushUndo = true) { project ->
            val remaining = project.layers.filterNot { it.id == layerId }
            project.copy(
                layers = remaining,
                keyframeTracks = project.keyframeTracks - layerId
            )
        }
        transformStateService.remove(layerId)
        val nextSel = _uiState.value.activeProject?.layers?.lastOrNull()?.id
        selectLayer(nextSel)
    }

    fun duplicateSelectedLayer() {
        val state = _uiState.value
        val project = state.activeProject ?: return
        val layer = state.selectedLayer ?: return
        val newId = UUID.randomUUID().toString()
        val liveTransform = transformStateService.get(layer.id, layer.baseTransform)
        val copy = layer.copy(
            id = newId,
            name = "${layer.name} copy",
            baseTransform = liveTransform,
            isBaseLayer = false,
            trackIndex = (project.layers.maxOfOrNull { it.trackIndex } ?: 0) + 1
        )
        val clonedTrack = project.keyframeTracks[layer.id]?.let { originalTrack ->
            originalTrack.copy(
                objectId = newId,
                keyframes = originalTrack.keyframes.map { kf ->
                    kf.copy(id = UUID.randomUUID().toString(), objectId = newId)
                }
            )
        }
        transformStateService.set(newId, liveTransform)
        updateActiveProject(pushUndo = true) { p ->
            val updatedTracks = if (clonedTrack != null) p.keyframeTracks + (newId to clonedTrack) else p.keyframeTracks
            p.copy(
                layers = p.layers + copy,
                keyframeTracks = updatedTracks
            )
        }
        selectLayer(newId)
    }

    fun toggleLayerLock(layerId: String) {
        updateActiveProject(pushUndo = true) { p ->
            p.copy(layers = p.layers.map { if (it.id == layerId) it.copy(isLocked = !it.isLocked) else it })
        }
    }

    fun toggleLayerHide(layerId: String) {
        updateActiveProject(pushUndo = true) { p ->
            p.copy(layers = p.layers.map { if (it.id == layerId) it.copy(isHidden = !it.isHidden) else it })
        }
    }

    fun toggleTrackRowHidden(trackIndex: Int) {
        var shouldClearSelection = false
        val currentSelectedId = _uiState.value.selectedLayerId
        updateActiveProject(pushUndo = true) { p ->
            val rowLayers = p.layers.filter { it.trackIndex == trackIndex }
            if (rowLayers.isEmpty()) return@updateActiveProject p
            val nextHidden = !rowLayers.all { it.isHidden }
            if (nextHidden && rowLayers.any { it.id == currentSelectedId }) {
                shouldClearSelection = true
            }
            p.copy(layers = p.layers.map { if (it.trackIndex == trackIndex) it.copy(isHidden = nextHidden) else it })
        }
        if (shouldClearSelection) {
            _uiState.update { it.copy(selectedLayerId = null) }
        }
    }

    fun toggleTrackRowLocked(trackIndex: Int) {
        updateActiveProject(pushUndo = true) { p ->
            val rowLayers = p.layers.filter { it.trackIndex == trackIndex }
            if (rowLayers.isEmpty()) return@updateActiveProject p
            val nextLocked = !rowLayers.all { it.isLocked }
            p.copy(layers = p.layers.map { if (it.trackIndex == trackIndex) it.copy(isLocked = nextLocked) else it })
        }
    }

    fun toggleTrackRowMuted(trackIndex: Int) {
        updateActiveProject(pushUndo = true) { p ->
            val rowLayers = p.layers.filter { it.trackIndex == trackIndex }
            if (rowLayers.isEmpty()) return@updateActiveProject p
            val nextMuted = !rowLayers.all { it.audio.isMuted }
            p.copy(
                layers = p.layers.map {
                    if (it.trackIndex == trackIndex) it.copy(audio = it.audio.copy(isMuted = nextMuted)) else it
                }
            )
        }
    }

    fun moveLayerOrder(layerId: String, bringToFront: Boolean) {
        updateActiveProject(pushUndo = true) { p ->
            val target = p.layers.firstOrNull { it.id == layerId } ?: return@updateActiveProject p
            val others = p.layers.filterNot { it.id == layerId }
            val reordered = if (bringToFront) others + target else listOf(target) + others
            p.copy(layers = reordered.mapIndexed { idx, l -> l.copy(trackIndex = idx) })
        }
    }

    fun splitSelectedLayerAtPlayhead() {
        val state = _uiState.value
        val layer = state.selectedLayer ?: return
        val cutUs = state.playback.currentTimeUs
        if (cutUs <= layer.startTimeUs + 150_000L || cutUs >= layer.endTimeUs - 150_000L) {
            showToast("Move playhead inside the clip to split")
            return
        }
        val leftDuration = cutUs - layer.startTimeUs
        val rightDuration = layer.endTimeUs - cutUs
        val left = layer.copy(durationUs = leftDuration)
        val right = layer.copy(
            id = UUID.randomUUID().toString(),
            name = "${layer.name} (2)",
            startTimeUs = cutUs,
            durationUs = rightDuration,
            isBaseLayer = false
        )
        updateActiveProject(pushUndo = true) { p ->
            val nextTrackIdx = (p.layers.maxOfOrNull { it.trackIndex } ?: -1) + 1
            val independentRight = right.copy(trackIndex = nextTrackIdx)
            val nextLayers = p.layers.flatMap {
                if (it.id == layer.id) listOf(left, independentRight) else listOf(it)
            }
            p.copy(layers = ensureUniqueTrackRows(nextLayers))
        }
        selectLayer(right.id)
        showToast("Layer split")
    }

    private fun ensureUniqueTrackRows(layers: List<EditorLayer>): List<EditorLayer> {
        if (layers.isEmpty()) return layers
        val distinctTrackIds = layers.map { it.trackIndex }.distinct()
        if (distinctTrackIds.size == layers.size) return layers
        val sortedAsc = layers.sortedWith(compareBy<EditorLayer> { it.trackIndex }.thenBy { it.startTimeUs })
        return sortedAsc.mapIndexed { idx, layer -> layer.copy(trackIndex = idx) }
    }

    fun beginTimelineLayerDrag() {
        snapshotBeforeTimelineDrag = _uiState.value.activeProject
    }

    fun endTimelineLayerDrag() {
        val before = snapshotBeforeTimelineDrag
        snapshotBeforeTimelineDrag = null
        val after = _uiState.value.activeProject
        if (before != null && after != null && before.layers != after.layers) {
            historyService.pushSnapshot(before)
            refreshHistoryFlags()
            persistProjects()
        }
    }

    fun setLayerStartTime(layerId: String, newStartTimeUs: Long) {
        val current = _uiState.value.activeProject ?: return
        val clamped = newStartTimeUs.coerceAtLeast(0L)
        val updated = current.copy(
            layers = current.layers.map { l ->
                if (l.id == layerId && !l.isLocked) {
                    l.copy(startTimeUs = clamped)
                } else l
            },
            modifiedAtMillis = System.currentTimeMillis()
        )
        replaceProject(updated)
    }

    fun setLayerRange(layerId: String, newStartTimeUs: Long, newDurationUs: Long) {
        val current = _uiState.value.activeProject ?: return
        val safeDur = newDurationUs.coerceAtLeast(250_000L)
        val minStartUs = -(safeDur - 250_000L).coerceAtLeast(0L)
        val safeStart = newStartTimeUs.coerceAtLeast(minStartUs)
        val updated = current.copy(
            layers = current.layers.map { l ->
                if (l.id == layerId && !l.isLocked) {
                    l.copy(startTimeUs = safeStart, durationUs = safeDur)
                } else l
            },
            modifiedAtMillis = System.currentTimeMillis()
        )
        replaceProject(updated)
    }

    fun moveLayerTrackStep(layerId: String, moveUpVisually: Boolean) {
        val current = _uiState.value.activeProject ?: return
        val ordered = current.layers.sortedByDescending { it.trackIndex }.toMutableList()
        val idx = ordered.indexOfFirst { it.id == layerId }
        if (idx == -1) return
        val targetIdx = if (moveUpVisually) idx - 1 else idx + 1
        if (targetIdx !in ordered.indices) return
        val moved = ordered.removeAt(idx)
        ordered.add(targetIdx, moved)
        val reindexed = ordered.mapIndexed { pos, layer ->
            layer.copy(trackIndex = ordered.lastIndex - pos)
        }
        replaceProject(
            current.copy(
                layers = reindexed,
                modifiedAtMillis = System.currentTimeMillis()
            )
        )
    }

    fun dropLayerAt(layerId: String, targetListIndex: Int, newStartTimeUs: Long) {
        val current = _uiState.value.activeProject ?: return
        val clampedStart = newStartTimeUs.coerceAtLeast(0L)
        val ordered = current.layers.sortedByDescending { it.trackIndex }.toMutableList()
        val idx = ordered.indexOfFirst { it.id == layerId }
        if (idx == -1) return
        val safeTarget = targetListIndex.coerceIn(0, ordered.lastIndex)
        val moved = ordered.removeAt(idx).copy(startTimeUs = clampedStart)
        ordered.add(safeTarget, moved)
        val reindexed = ordered.mapIndexed { pos, layer ->
            layer.copy(trackIndex = ordered.lastIndex - pos)
        }
        replaceProject(
            current.copy(
                layers = reindexed,
                modifiedAtMillis = System.currentTimeMillis()
            )
        )
    }

    /**
     * Moves [layerId] to [newStartTimeUs]:
     * - When [insertAsNewRow] is false, places it inside existing visual row [targetVisualRow]
     *   (joining side-by-side wall-to-wall with other non-overlapping clips on that same track).
     * - When [insertAsNewRow] is true, creates a new track row at gap index [targetVisualRow]
     *   (0 = above top row, size = below bottom row, k = between row k-1 and row k).
     * Empty tracks are automatically compacted to sequential trackIndex values.
     */
    fun dropLayerOnTrackOrGap(
        layerId: String,
        targetVisualRow: Int,
        insertAsNewRow: Boolean,
        newStartTimeUs: Long,
        ripplePushFromTimeUs: Long? = null
    ) {
        val current = _uiState.value.activeProject ?: return
        val targetLayer = current.layers.firstOrNull { it.id == layerId } ?: return
        val minVisibleUs = 250_000L.coerceAtMost(targetLayer.durationUs)
        val minStartUs = -(targetLayer.durationUs - minVisibleUs).coerceAtLeast(0L)
        val movedLayer = targetLayer.copy(startTimeUs = newStartTimeUs.coerceAtLeast(minStartUs))

        fun applyRippleInsert(existingOthers: List<EditorLayer>, inserted: EditorLayer): List<EditorLayer> {
            val pivotUs = ripplePushFromTimeUs ?: return (existingOthers + inserted).sortedBy { it.startTimeUs }
            val sortedOthers = existingOthers.sortedBy { it.startTimeUs }
            var cursorEndUs = inserted.endTimeUs
            val result = ArrayList<EditorLayer>(sortedOthers.size + 1)
            result.add(inserted)
            for (other in sortedOthers) {
                if (other.startTimeUs >= pivotUs - 50_000L) {
                    val placed = if (other.startTimeUs < cursorEndUs) {
                        other.copy(startTimeUs = cursorEndUs)
                    } else {
                        other
                    }
                    cursorEndUs = maxOf(cursorEndUs, placed.endTimeUs)
                    result.add(placed)
                } else {
                    result.add(other)
                }
            }
            return result.sortedBy { it.startTimeUs }
        }

        val ordered = current.layers
            .sortedByDescending { it.trackIndex }
            .toMutableList()
        val origRowIdx = ordered.indexOfFirst { it.id == layerId }
        if (origRowIdx < 0) return

        val updatedLayers = if (origRowIdx == targetVisualRow && !insertAsNewRow) {
            ordered.map { if (it.id == layerId) movedLayer else it }
        } else {
            ordered.removeAt(origRowIdx)
            val adjustedIdx = if (origRowIdx < targetVisualRow) {
                targetVisualRow - 1
            } else {
                targetVisualRow
            }.coerceIn(0, ordered.size)
            ordered.add(adjustedIdx, movedLayer)
            ordered.mapIndexed { visualIdx, item ->
                item.copy(trackIndex = ordered.lastIndex - visualIdx)
            }
        }

        replaceProject(
            current.copy(
                layers = updatedLayers,
                modifiedAtMillis = System.currentTimeMillis()
            )
        )
    }

    fun moveLayerStart(layerId: String, deltaUs: Long) {
        updateActiveProject(pushUndo = false) { p ->
            p.copy(
                layers = p.layers.map { l ->
                    if (l.id == layerId && !l.isLocked) {
                        l.copy(startTimeUs = (l.startTimeUs + deltaUs).coerceAtLeast(0L))
                    } else l
                }
            )
        }
    }

    fun trimLayerEdge(layerId: String, isStartEdge: Boolean, deltaUs: Long) {
        updateActiveProject(pushUndo = false) { p ->
            p.copy(
                layers = p.layers.map { l ->
                    if (l.id != layerId || l.isLocked) l
                    else if (isStartEdge) {
                        val nextStart = (l.startTimeUs + deltaUs).coerceIn(0L, l.endTimeUs - 250_000L)
                        val nextDur = l.endTimeUs - nextStart
                        val newBase = (nextDur.toDouble() * l.speedMultiplier.coerceIn(0.1f, 10f).toDouble()).toLong().coerceAtLeast(50_000L)
                        l.copy(startTimeUs = nextStart, durationUs = nextDur, baseDurationUs = newBase)
                    } else {
                        val nextDur = (l.durationUs + deltaUs).coerceAtLeast(250_000L)
                        val newBase = (nextDur.toDouble() * l.speedMultiplier.coerceIn(0.1f, 10f).toDouble()).toLong().coerceAtLeast(50_000L)
                        l.copy(durationUs = nextDur, baseDurationUs = newBase)
                    }
                }
            )
        }
    }

    // ---- Gesture & Automatic Keyframe System ----

    fun beginGestureSession(
        objectId: String? = _uiState.value.selectedLayerId,
        source: TransformSource = TransformSource.TWO_FINGER_PINCH_ROTATE
    ) {
        snapshotBeforeGesture = _uiState.value.activeProject
        activeGestureObjectId = objectId
        activeGestureSource = source
        activeGestureDirty = false
    }

    /**
     * Updates ONLY the live TransformState during active touch frames.
     * Avoids mutating EditorProject / recomposing the entire Editor tree per pointer frame,
     * eliminating duplicate/ghost rendering and frame-to-frame recomposition races.
     */
    fun updateGestureTransformLive(
        objectId: String,
        transform: TransformState,
        source: TransformSource = TransformSource.TWO_FINGER_PINCH_ROTATE
    ) {
        val layer = _uiState.value.activeProject?.layers?.firstOrNull { it.id == objectId } ?: return
        if (layer.isLocked) return
        val sanitized = SelectionService.sanitizeTransform(transform)
        if (activeGestureObjectId == null) {
            beginGestureSession(objectId, source)
        }
        activeGestureObjectId = objectId
        activeGestureSource = source
        activeGestureDirty = true
        transformStateService.set(objectId, sanitized)
    }

    fun endGestureSession() {
        val objectId = activeGestureObjectId
        val wasDirty = activeGestureDirty
        val source = activeGestureSource
        val beforeSnapshot = snapshotBeforeGesture

        snapshotBeforeGesture = null
        activeGestureObjectId = null
        activeGestureDirty = false

        if (wasDirty && objectId != null) {
            val layer = _uiState.value.activeProject?.layers?.firstOrNull { it.id == objectId }
            if (layer != null) {
                val finalTransform = SelectionService.sanitizeTransform(
                    transformStateService.get(objectId, layer.baseTransform)
                )
                applyTransformAndAutoKeyframe(objectId, finalTransform, source)
            }
            beforeSnapshot?.let { historyService.pushSnapshot(it) }
            refreshHistoryFlags()
            persistProjects()
        }
    }

    /**
     * One-Finger Position Only — never alters scale or rotation!
     * Automatically creates or updates a full-state keyframe at the playhead.
     */
    fun onOneFingerPositionDrag(objectId: String, deltaX: Float, deltaY: Float) {
        val state = _uiState.value
        val layer = state.activeProject?.layers?.firstOrNull { it.id == objectId } ?: return
        if (layer.isLocked) return
        val currentTransform = transformStateService.get(objectId, layer.baseTransform)
        val updatedTransform = OneFingerPositionService.applyDragDelta(currentTransform, deltaX, deltaY)
        applyTransformAndAutoKeyframe(objectId, updatedTransform, TransformSource.ONE_FINGER_DRAG)
    }

    /**
     * Two-Finger Zoom + Rotation Only — NEVER alters positionX/positionY!
     * Automatically creates or updates ONE unified keyframe at the playhead.
     */
    fun onTwoFingerZoomRotate(
        objectId: String,
        baseline: TwoFingerGestureService.TwoFingerMetrics,
        latest: TwoFingerGestureService.TwoFingerMetrics
    ) {
        val state = _uiState.value
        val layer = state.activeProject?.layers?.firstOrNull { it.id == objectId } ?: return
        if (layer.isLocked) return
        val currentTransform = transformStateService.get(objectId, layer.baseTransform)
        val (updatedTransform, changed) = TwoFingerGestureService.applyZoomAndRotation(
            currentTransform, baseline, latest
        )
        if (changed.isNotEmpty()) {
            applyTransformAndAutoKeyframe(
                objectId,
                updatedTransform,
                TransformSource.TWO_FINGER_PINCH_ROTATE
            )
        }
    }

    fun flipLayerHorizontal(objectId: String) {
        val state = _uiState.value
        val layer = state.activeProject?.layers?.firstOrNull { it.id == objectId } ?: return
        if (layer.isLocked) return
        val current = transformStateService.get(objectId, layer.baseTransform)
        val next = current.copy(flipX = !current.flipX)
        applyTransformAndAutoKeyframe(objectId, next, TransformSource.FLIP_CONTROL)
    }

    private fun applyTransformAndAutoKeyframe(
        objectId: String,
        updatedTransform: TransformState,
        source: TransformSource
    ) {
        val state = _uiState.value
        val project = state.activeProject ?: return
        transformStateService.set(objectId, updatedTransform)

        // Automatic recording activates strictly AFTER the first manual keyframe exists for this clip.
        val existingTrack = project.keyframeTracks[objectId]
        val hasInitialKeyframe = existingTrack != null && existingTrack.keyframes.isNotEmpty()
        val shouldRecordAuto = !state.playback.isPlaying && hasInitialKeyframe

        val (nextTracks, savedKf) = if (shouldRecordAuto) {
            AutomaticKeyframeService.recordIfEligible(
                isPlaying = state.playback.isPlaying,
                tracks = project.keyframeTracks,
                objectId = objectId,
                timestampUs = state.playback.currentTimeUs,
                fullTransform = updatedTransform,
                source = source
            )
        } else {
            project.keyframeTracks to null
        }

        val updatedProject = project.copy(
            layers = project.layers.map {
                if (it.id == objectId) it.copy(baseTransform = updatedTransform) else it
            },
            keyframeTracks = nextTracks,
            modifiedAtMillis = System.currentTimeMillis()
        )
        replaceProject(updatedProject)
        if (savedKf != null) {
            _uiState.update { it.copy(activeKeyframeId = savedKf.id) }
        }
    }

    // ---- Manual Keyframe Operations (Dynamic Add / Remove Toggle) ----

    fun addOrUpdateKeyframeAtPlayhead() {
        val state = _uiState.value
        val layer = state.selectedLayer ?: run {
            showToast("Select a layer first")
            return
        }
        val project = state.activeProject ?: return
        val currentTimeUs = state.playback.currentTimeUs
        val touchToleranceUs = TimelineTrackingService.playheadTouchToleranceUs(state.timelineZoomPxPerSec)
        val existingAtPlayhead = TimelineTrackingService.findKeyframeAt(
            project.keyframeTracks[layer.id],
            currentTimeUs,
            touchToleranceUs
        )

        if (existingAtPlayhead != null) {
            // Dynamic Remove State: delete ONLY the keyframe at the current playhead timestamp.
            val currentVisualTransform = transformStateService.get(layer.id, layer.baseTransform)
            val nextTracks = KeyframeTimelineService.deleteKeyframe(
                project.keyframeTracks,
                layer.id,
                existingAtPlayhead.id
            )
            val trackNowEmpty = nextTracks[layer.id].let { it == null || it.keyframes.isEmpty() }
            updateActiveProject(pushUndo = true) { p ->
                p.copy(
                    layers = if (trackNowEmpty) {
                        p.layers.map { if (it.id == layer.id) it.copy(baseTransform = currentVisualTransform) else it }
                    } else {
                        p.layers
                    },
                    keyframeTracks = nextTracks
                )
            }
            _uiState.value.activeProject?.let { updatedProject ->
                syncLiveTransformsAt(updatedProject, currentTimeUs)
            }
            _uiState.update { it.copy(activeKeyframeId = null) }
            showToast("Keyframe removed")
        } else {
            // Normal Add State: create keyframe at the current playhead position & activate auto-recording.
            val evaluated = transformStateService.get(layer.id, layer.baseTransform)
            val (nextTracks, kf) = KeyframeTimelineService.upsertKeyframe(
                tracks = project.keyframeTracks,
                objectId = layer.id,
                timestampUs = currentTimeUs,
                fullTransform = evaluated,
                isAutomatic = false
            )
            updateActiveProject(pushUndo = true) { it.copy(keyframeTracks = nextTracks) }
            _uiState.update { it.copy(activeKeyframeId = kf.id) }
            showToast("Keyframe saved at ${com.example.core.model.formatTimeUs(kf.timestampUs)}")
        }
    }

    fun deleteActiveKeyframe() {
        val state = _uiState.value
        val layerId = state.selectedLayerId ?: return
        val project = state.activeProject ?: return
        val layer = project.layers.firstOrNull { it.id == layerId } ?: return
        val touchToleranceUs = TimelineTrackingService.playheadTouchToleranceUs(state.timelineZoomPxPerSec)
        val kfId = state.activeKeyframeId
            ?: TimelineTrackingService.findKeyframeAt(
                project.keyframeTracks[layerId],
                state.playback.currentTimeUs,
                touchToleranceUs
            )?.id
            ?: return
        val currentVisualTransform = transformStateService.get(layerId, layer.baseTransform)
        val nextTracks = KeyframeTimelineService.deleteKeyframe(project.keyframeTracks, layerId, kfId)
        val trackNowEmpty = nextTracks[layerId].let { it == null || it.keyframes.isEmpty() }
        updateActiveProject(pushUndo = true) { p ->
            p.copy(
                layers = if (trackNowEmpty) {
                    p.layers.map { if (it.id == layerId) it.copy(baseTransform = currentVisualTransform) else it }
                } else {
                    p.layers
                },
                keyframeTracks = nextTracks
            )
        }
        _uiState.value.activeProject?.let { updatedProject ->
            syncLiveTransformsAt(updatedProject, state.playback.currentTimeUs)
        }
        _uiState.update { it.copy(activeKeyframeId = null) }
    }

    // ---- Horizontal Keyframe Dragging ----

    fun beginKeyframeDrag() {
        if (_uiState.value.playback.isPlaying) stopPlayback()
        snapshotBeforeKeyframeDrag = _uiState.value.activeProject
        keyframeDragDirty = false
    }

    fun moveKeyframeTimestamp(layerId: String, keyframeId: String, newTimestampUs: Long) {
        val state = _uiState.value
        val project = state.activeProject ?: return
        val layer = project.layers.firstOrNull { it.id == layerId } ?: return
        if (layer.isLocked) return

        val (nextTracks, movedTimestampUs) = KeyframeTimelineService.moveKeyframe(
            tracks = project.keyframeTracks,
            objectId = layerId,
            keyframeId = keyframeId,
            newTimestampUs = newTimestampUs,
            minTimestampUs = layer.startTimeUs,
            maxTimestampUs = layer.endTimeUs
        )
        if (movedTimestampUs == null || nextTracks == project.keyframeTracks) return

        keyframeDragDirty = true
        val updatedProject = project.copy(
            keyframeTracks = nextTracks,
            modifiedAtMillis = System.currentTimeMillis()
        )
        replaceProject(updatedProject)
        syncLiveTransformsAt(updatedProject, state.playback.currentTimeUs)

        val touchToleranceUs = TimelineTrackingService.playheadTouchToleranceUs(state.timelineZoomPxPerSec)
        val selectedTrack = updatedProject.keyframeTracks[state.selectedLayerId]
        val activeKf = TimelineTrackingService.findKeyframeAt(
            selectedTrack,
            state.playback.currentTimeUs,
            touchToleranceUs
        )
        _uiState.update { it.copy(activeKeyframeId = activeKf?.id) }
    }

    fun endKeyframeDrag() {
        val before = snapshotBeforeKeyframeDrag
        val wasDirty = keyframeDragDirty
        snapshotBeforeKeyframeDrag = null
        keyframeDragDirty = false
        if (wasDirty) {
            before?.let { historyService.pushSnapshot(it) }
            refreshHistoryFlags()
            persistProjects()
        }
    }

    fun jumpToPreviousKeyframe() {
        val state = _uiState.value
        val track = state.activeProject?.keyframeTracks?.get(state.selectedLayerId) ?: return
        val prev = KeyframeSelectionService.navigatePrevious(track, state.playback.currentTimeUs) ?: return
        scrubTo(prev.timestampUs)
    }

    fun jumpToNextKeyframe() {
        val state = _uiState.value
        val track = state.activeProject?.keyframeTracks?.get(state.selectedLayerId) ?: return
        val next = KeyframeSelectionService.navigateNext(track, state.playback.currentTimeUs) ?: return
        scrubTo(next.timestampUs)
    }

    // ---- Playback & Scrubbing ----

    fun scrubTo(timeUs: Long) {
        val state = _uiState.value
        val project = state.activeProject ?: return
        val maxDurUs = effectivePlaybackDurationUs(state, project)
        val clamped = timeUs.coerceIn(0L, maxDurUs)
        val touchToleranceUs = TimelineTrackingService.playheadTouchToleranceUs(state.timelineZoomPxPerSec)
        val selectedTrack = project.keyframeTracks[state.selectedLayerId]
        val activeKf = TimelineTrackingService.findKeyframeAt(selectedTrack, clamped, touchToleranceUs)
        _uiState.update {
            it.copy(
                playback = it.playback.copy(
                    currentTimeUs = clamped,
                    durationUs = maxDurUs
                ),
                activeKeyframeId = activeKf?.id
            )
        }
        syncLiveTransformsAt(project, clamped)
    }

    fun togglePlayPause() {
        if (_uiState.value.playback.isPlaying) {
            stopPlayback()
        } else {
            startPlayback()
        }
    }

    private fun effectivePlaybackDurationUs(state: S5UiState, project: EditorProject): Long {
        if (state.activeOptionPanel != OptionPanelType.SPEED || state.draftSpeedTargetLayerId == null) {
            return project.endingPointUs
        }
        val target = project.layers.firstOrNull { it.id == state.draftSpeedTargetLayerId }
            ?: return project.endingPointUs
        val baseDurUs = target.resolveBaseDurationUs()
        val previewDurUs = if (state.draftAppliedSpeedMode == ClipSpeedMode.GRAPH) {
            ClipSpeedCurveService.computeEffectiveDurationUs(baseDurUs, state.draftSpeedCurve)
        } else {
            val mult = state.draftSpeed.coerceIn(0.1f, 10f).toDouble()
            (baseDurUs.toDouble() / mult).toLong().coerceAtLeast(50_000L)
        }
        val previewEndUs = target.startTimeUs + previewDurUs
        val otherMaxEndUs = project.layers
            .filter { it.id != target.id }
            .maxOfOrNull { it.endTimeUs } ?: 0L
        return maxOf(previewEndUs, otherMaxEndUs).coerceAtLeast(1_000_000L)
    }

    private fun startPlayback() {
        val curState = _uiState.value
        val project = curState.activeProject ?: return
        val duration = effectivePlaybackDurationUs(curState, project)
        val currentTime = curState.playback.currentTimeUs
        if (currentTime >= duration) {
            // Stay paused right at the ending point instead of jumping back to 00:00
            scrubTo(duration)
            stopPlayback()
            return
        }
        playbackStartTimelineUs = currentTime.coerceIn(0L, duration)
        playbackStartFrameNanos = 0L
        lastPlaybackFrameNanos = 0L
        _uiState.update { it.copy(playback = it.playback.copy(isPlaying = true, durationUs = duration)) }
    }

    /**
     * Driven directly by Compose/Choreographer `withFrameNanos` so every preview tick
     * aligns precisely with the display refresh cycle (60/90/120 Hz) and evaluates
     * transforms from an absolute timeline timestamp with zero cumulative drift.
     */
    fun onPlaybackFrameNanos(frameNanos: Long) {
        val curState = _uiState.value
        if (!curState.playback.isPlaying) return
        val currentProject = curState.activeProject ?: run {
            stopPlayback()
            return
        }
        if (playbackStartFrameNanos == 0L) {
            playbackStartFrameNanos = frameNanos
            lastPlaybackFrameNanos = frameNanos
            syncLiveTransformsAt(currentProject, playbackStartTimelineUs)
            return
        }
        if (frameNanos <= lastPlaybackFrameNanos) return
        lastPlaybackFrameNanos = frameNanos

        val endUs = effectivePlaybackDurationUs(curState, currentProject)
        val exactTimeUs = PlaybackClockService.computeAbsoluteTimeUs(
            startTimelineUs = playbackStartTimelineUs,
            startFrameNanos = playbackStartFrameNanos,
            currentFrameNanos = frameNanos,
            durationUs = endUs
        )

        if (exactTimeUs >= endUs) {
            scrubTo(endUs)
            stopPlayback()
            return
        }

        // Evaluate transforms first so the GPU graphicsLayer reflects the exact frame timestamp
        syncLiveTransformsAt(currentProject, exactTimeUs)

        val touchToleranceUs = TimelineTrackingService.playheadTouchToleranceUs(curState.timelineZoomPxPerSec)
        val selectedTrack = currentProject.keyframeTracks[curState.selectedLayerId]
        val activeKfId = TimelineTrackingService.findKeyframeAt(selectedTrack, exactTimeUs, touchToleranceUs)?.id
        _uiState.update { state ->
            val nextPlayback = if (state.playback.currentTimeUs == exactTimeUs && state.playback.durationUs == endUs) {
                state.playback
            } else {
                state.playback.copy(currentTimeUs = exactTimeUs, durationUs = endUs)
            }
            if (nextPlayback === state.playback && state.activeKeyframeId == activeKfId) {
                state
            } else {
                state.copy(
                    playback = nextPlayback,
                    activeKeyframeId = activeKfId
                )
            }
        }
    }

    fun stopPlayback() {
        playbackStartFrameNanos = 0L
        lastPlaybackFrameNanos = 0L
        _uiState.update { state ->
            if (!state.playback.isPlaying) state
            else state.copy(playback = state.playback.copy(isPlaying = false))
        }
    }

    private fun syncLiveTransformsAt(project: EditorProject, timeUs: Long) {
        val state = _uiState.value
        val isSpeedPanelLive = state.activeOptionPanel == OptionPanelType.SPEED &&
            state.draftSpeedTargetLayerId != null
        val layers = project.layers
        val map = HashMap<String, TransformState>(layers.size)
        for (i in layers.indices) {
            val layer = layers[i]
            val track = project.keyframeTracks[layer.id]
            val remappedTimeUs = if (track != null && track.keyframes.isNotEmpty()) {
                val trackSpanDurUs = layer.durationUs.coerceAtLeast(50_000L)
                if (isSpeedPanelLive && layer.id == state.draftSpeedTargetLayerId) {
                    val liveMode = state.draftAppliedSpeedMode.takeIf { it != ClipSpeedMode.PINCH }
                        ?: ClipSpeedMode.SPEED
                    val baseDurUs = layer.resolveBaseDurationUs()
                    val previewOutputDurUs = if (liveMode == ClipSpeedMode.GRAPH) {
                        ClipSpeedCurveService.computeEffectiveDurationUs(baseDurUs, state.draftSpeedCurve)
                    } else {
                        val mult = state.draftSpeed.coerceIn(0.1f, 10f).toDouble()
                        (baseDurUs.toDouble() / mult).toLong().coerceAtLeast(50_000L)
                    }
                    ClipSpeedCurveService.remapLayerTimestampUs(
                        startTimeUs = layer.startTimeUs,
                        timelineTimeUs = timeUs,
                        speedMode = liveMode,
                        speedCurve = state.draftSpeedCurve,
                        effectiveOutputDurationUs = previewOutputDurUs,
                        trackSpanDurationUs = trackSpanDurUs
                    )
                } else {
                    ClipSpeedCurveService.remapLayerTimestampUs(
                        startTimeUs = layer.startTimeUs,
                        timelineTimeUs = timeUs,
                        speedMode = layer.speedMode,
                        speedCurve = layer.speedCurve,
                        effectiveOutputDurationUs = trackSpanDurUs,
                        trackSpanDurationUs = trackSpanDurUs
                    )
                }
            } else {
                timeUs
            }
            map[layer.id] = KeyframeInterpolationService.evaluateTrackAt(
                track = track,
                timestampUs = remappedTimeUs,
                fallbackTransform = layer.baseTransform
            )
        }
        transformStateService.replaceAll(map)
    }

    private fun refreshLiveSpeedPreviewTransforms() {
        val state = _uiState.value
        val project = state.activeProject ?: return
        syncLiveTransformsAt(project, state.playback.currentTimeUs)
    }

    // ---- Undo / Redo ----

    fun undo() {
        val state = _uiState.value
        if (state.editorMode == EditorMode.OPTION_PANEL) {
            when (state.activeOptionPanel) {
                OptionPanelType.CURVE_GRAPH -> {
                    val restored = graphHistoryService.undo(state.graphEditor) ?: return
                    _uiState.update { it.copy(graphEditor = restored) }
                    applyGraphDraftLive()
                    refreshHistoryFlags()
                }
                OptionPanelType.DRAWING -> {
                    undoDrawingStroke()
                    refreshHistoryFlags()
                }
                OptionPanelType.SPEED -> {
                    if (state.draftSpeedMode != ClipSpeedMode.GRAPH) return
                    val category = state.draftSpeedCurveCategory
                    val restored = speedCurveHistoryService.undo(
                        category = category,
                        currentPreset = state.draftSpeedActivePreset,
                        currentCurve = state.draftSpeedCurve,
                        currentSavedCurves = state.draftSavedSpeedCurves
                    ) ?: return
                    applySpeedCurveSnapshot(category, restored)
                    refreshHistoryFlags()
                }
                else -> Unit
            }
            return
        }
        val current = state.activeProject ?: return
        val restored = historyService.undo(current) ?: return
        replaceProject(restored)
        syncLiveTransformsAt(restored, state.playback.currentTimeUs)
        refreshHistoryFlags()
        persistProjects()
    }

    fun redo() {
        val state = _uiState.value
        if (state.editorMode == EditorMode.OPTION_PANEL) {
            when (state.activeOptionPanel) {
                OptionPanelType.CURVE_GRAPH -> {
                    val restored = graphHistoryService.redo(state.graphEditor) ?: return
                    _uiState.update { it.copy(graphEditor = restored) }
                    applyGraphDraftLive()
                    refreshHistoryFlags()
                }
                OptionPanelType.DRAWING -> {
                    redoDrawingStroke()
                    refreshHistoryFlags()
                }
                OptionPanelType.SPEED -> {
                    if (state.draftSpeedMode != ClipSpeedMode.GRAPH) return
                    val category = state.draftSpeedCurveCategory
                    val restored = speedCurveHistoryService.redo(
                        category = category,
                        currentPreset = state.draftSpeedActivePreset,
                        currentCurve = state.draftSpeedCurve,
                        currentSavedCurves = state.draftSavedSpeedCurves
                    ) ?: return
                    applySpeedCurveSnapshot(category, restored)
                    refreshHistoryFlags()
                }
                else -> Unit
            }
            return
        }
        val current = state.activeProject ?: return
        val restored = historyService.redo(current) ?: return
        replaceProject(restored)
        syncLiveTransformsAt(restored, state.playback.currentTimeUs)
        refreshHistoryFlags()
        persistProjects()
    }

    private fun refreshHistoryFlags() {
        _uiState.update { state ->
            val (u, r) = if (state.editorMode == EditorMode.OPTION_PANEL) {
                when (state.activeOptionPanel) {
                    OptionPanelType.CURVE_GRAPH ->
                        graphHistoryService.canUndo to graphHistoryService.canRedo
                    OptionPanelType.DRAWING ->
                        state.drawingEditor.undoStack.isNotEmpty() to state.drawingEditor.redoStack.isNotEmpty()
                    OptionPanelType.SPEED ->
                        if (state.draftSpeedMode == ClipSpeedMode.GRAPH) {
                            speedCurveHistoryService.canUndo(state.draftSpeedCurveCategory) to
                                speedCurveHistoryService.canRedo(state.draftSpeedCurveCategory)
                        } else {
                            false to false
                        }
                    else -> false to false
                }
            } else {
                historyService.canUndo to historyService.canRedo
            }
            state.copy(canUndo = u, canRedo = r)
        }
    }

    // ---- Option Panel Mode ----

    fun openOptionPanel(panel: OptionPanelType) {
        if (_uiState.value.playback.isPlaying) stopPlayback()
        if (panel == OptionPanelType.CURVE_GRAPH) {
            openCurveGraphEditor()
            return
        }
        val layer = _uiState.value.selectedLayer
        if (panel in listOf(
                OptionPanelType.SHADOW,
                OptionPanelType.FILTER,
                OptionPanelType.VOLUME,
                OptionPanelType.TRANSFORM
            ) && layer == null
        ) {
            showToast("Select a layer first")
            return
        }
        val currentState = _uiState.value
        val activeProject = currentState.activeProject
        val currentLiveTransform = layer?.let { transformStateService.get(it.id, it.baseTransform) } ?: TransformState()
        if (panel == OptionPanelType.TRANSFORM) {
            snapshotBeforeTransformPanel = activeProject
            originalTransformForPanel = currentLiveTransform
        }
        val targetBgLayer = activeProject?.let { p ->
            val t = currentState.playback.currentTimeUs
            val visibleNonAudio = p.layers.filter {
                !it.isHidden && it.type != LayerType.AUDIO && t in it.startTimeUs..it.endTimeUs
            }
            visibleNonAudio.firstOrNull { it.id == currentState.selectedLayerId }
                ?: visibleNonAudio.maxByOrNull { it.trackIndex }
        }
        if (panel == OptionPanelType.SPEED) {
            speedCurveHistoryService.clear()
        }
        val speedTarget = layer ?: activeProject?.layers?.firstOrNull { it.type != LayerType.AUDIO }
        val initSpeedCategory = when {
            speedTarget == null -> SpeedCurveCategory.SPEED
            speedTarget.speedMode == ClipSpeedMode.GRAPH && speedTarget.speedCurve.isTimeRemap -> SpeedCurveCategory.TIME_REMAP
            else -> speedTarget.speedCurveCategory
        }
        val initSavedSpeedCurves = speedTarget?.savedSpeedCurves
            ?.mapValues { (_, c) -> ClipSpeedCurveService.normalize(c) }
            .orEmpty()
        val initSpeedRatePreset = ClipSpeedCurveService.sanitizePresetForCategory(
            preset = when {
                speedTarget == null -> ClipSpeedPreset.NONE
                !speedTarget.speedCurve.isTimeRemap && speedTarget.activeSpeedPreset in ClipSpeedCurveService.speedRatePresets ->
                    speedTarget.activeSpeedPreset
                else -> speedTarget.speedRateActivePreset
            },
            category = SpeedCurveCategory.SPEED
        )
        val initSpeedRateCurve = run {
            val raw = when {
                speedTarget == null -> ClipSpeedCurveData()
                !speedTarget.speedCurve.isTimeRemap && speedTarget.speedMode == ClipSpeedMode.GRAPH -> speedTarget.speedCurve
                else -> initSavedSpeedCurves[initSpeedRatePreset] ?: speedTarget.speedRateCurve
            }
            val norm = ClipSpeedCurveService.normalize(raw)
            if (!norm.isTimeRemap) norm else ClipSpeedCurveService.presetCurve(initSpeedRatePreset)
        }
        val initTimeRemapPreset = ClipSpeedCurveService.sanitizePresetForCategory(
            preset = when {
                speedTarget == null -> ClipSpeedPreset.DIRECT
                speedTarget.speedCurve.isTimeRemap && speedTarget.activeSpeedPreset in ClipSpeedCurveService.timeRemapPresets ->
                    speedTarget.activeSpeedPreset
                else -> speedTarget.timeRemapActivePreset
            },
            category = SpeedCurveCategory.TIME_REMAP
        )
        val initTimeRemapCurve = run {
            val raw = when {
                speedTarget == null -> ClipSpeedCurveService.presetCurve(initTimeRemapPreset)
                speedTarget.speedCurve.isTimeRemap -> speedTarget.speedCurve
                else -> initSavedSpeedCurves[initTimeRemapPreset]
                    ?: speedTarget.timeRemapCurve
                    ?: ClipSpeedCurveService.presetCurve(initTimeRemapPreset)
            }
            val norm = ClipSpeedCurveService.normalize(raw)
            if (norm.isTimeRemap) norm else ClipSpeedCurveService.presetCurve(initTimeRemapPreset)
        }
        val initActiveSpeedPreset = if (initSpeedCategory == SpeedCurveCategory.TIME_REMAP) {
            initTimeRemapPreset
        } else {
            initSpeedRatePreset
        }
        val initActiveSpeedCurve = if (initSpeedCategory == SpeedCurveCategory.TIME_REMAP) {
            initTimeRemapCurve
        } else {
            initSpeedRateCurve
        }
        _uiState.update {
            it.copy(
                editorMode = EditorMode.OPTION_PANEL,
                activeOptionPanel = panel,
                isLayoutAdjustMode = false,
                draftShadow = layer?.shadowEffects ?: LayerShadowBundle(),
                shadowTab = ShadowToolTab.SHADOW,
                draftTransform = currentLiveTransform,
                transformTab = TransformToolTab.MOVE,
                transformMoveAxis = TransformMoveAxis.XY,
                transformRotationAxis = TransformRotationAxis.Z,
                isTransformScaleLinked = true,
                draftFadeIn = layer?.fadeInSec ?: 0f,
                draftFadeOut = layer?.fadeOutSec ?: 0f,
                draftFilter = layer?.filter ?: FilterSettings(),
                draftCrop = layer?.crop ?: CropSettings(),
                draftText = if (panel == OptionPanelType.TEXT) {
                    if (layer?.type == LayerType.TEXT) layer.textStyle ?: TextStyleSettings() else TextStyleSettings(text = "")
                } else {
                    layer?.textStyle ?: TextStyleSettings()
                },
                focusTextInputTrigger = if (panel == OptionPanelType.TEXT) it.focusTextInputTrigger + 1 else it.focusTextInputTrigger,
                draftVolume = layer?.audio?.volume ?: 1f,
                draftSpeed = speedTarget?.speedMultiplier ?: 1f,
                draftKeepPitch = speedTarget?.audio?.keepPitch ?: true,
                draftPitch = speedTarget?.audio?.pitchSemitones ?: 0f,
                draftSpeedMode = speedTarget?.speedMode?.takeIf { m -> m != ClipSpeedMode.PINCH } ?: ClipSpeedMode.SPEED,
                draftAppliedSpeedMode = speedTarget?.speedMode?.takeIf { m -> m != ClipSpeedMode.PINCH } ?: ClipSpeedMode.SPEED,
                draftSpeedCurveCategory = initSpeedCategory,
                draftSpeedCurve = initActiveSpeedCurve,
                draftSpeedActivePreset = initActiveSpeedPreset,
                draftSpeedRatePreset = initSpeedRatePreset,
                draftSpeedRateCurve = initSpeedRateCurve,
                draftTimeRemapPreset = initTimeRemapPreset,
                draftTimeRemapCurve = initTimeRemapCurve,
                draftSavedSpeedCurves = initSavedSpeedCurves,
                draftSpeedTargetLayerId = speedTarget?.id,
                draftSpeedBaseDurationUs = speedTarget?.resolveBaseDurationUs() ?: 2_060_000L,
                draftMask = ((layer ?: currentState.activeProject?.layers?.firstOrNull { it.type != LayerType.AUDIO })?.mask ?: LayerMaskData()).onOpenMaskPanel(),
                isMaskAutoFitting = false,
                maskAutoFitMessage = null,
                draftCanvasBackground = it.activeProject?.canvasBackground ?: CanvasBackgroundSettings(),
                canvasBackgroundTarget = CanvasBackgroundTarget.BACKGROUND,
                draftBackgroundTargetLayerId = targetBgLayer?.id,
                draftLayerBackground = targetBgLayer?.background ?: CanvasBackgroundSettings(),
                draftEffectTargetLayerId = targetBgLayer?.id,
                draftEffect = targetBgLayer?.embossEffect ?: EmbossEffectData(),
                draftDepthEffect = targetBgLayer?.depthEffect ?: DepthEffectData(),
                draftUnifiedEffect = targetBgLayer?.unifiedEffect ?: UnifiedEffectData(),
                isEffectSettingsOpen = false,
                isEyedropperActive = false,
                drawingEditor = if (panel == OptionPanelType.DRAWING) {
                    val existingDraw = if (layer?.type == LayerType.DRAWING) layer else null
                    val targetLayer = layer ?: activeProject?.layers
                        ?.filter { !it.isHidden && it.type != LayerType.AUDIO && currentState.playback.currentTimeUs in it.startTimeUs..it.endTimeUs }
                        ?.maxByOrNull { it.trackIndex }
                    DrawingEditorState(
                        activeDrawingLayerId = existingDraw?.id,
                        draftData = existingDraw?.drawingData ?: DrawingLayerData(),
                        maskTargetLayerId = targetLayer?.id,
                        draftLayerEraserMask = targetLayer?.eraserMask ?: EraserMaskData(),
                        maskBrushOn = true,
                        maskHardness = 1f,
                        maskSmoothing = 0f,
                        isMaskEyedropperActive = false
                    )
                } else {
                    it.drawingEditor
                }
            )
        }
        if (panel == OptionPanelType.SPEED) {
            refreshLiveSpeedPreviewTransforms()
        }
        refreshHistoryFlags()
    }

    fun openTextEditorForLayer(layerId: String) {
        val layer = _uiState.value.activeProject?.layers?.firstOrNull { it.id == layerId } ?: return
        if (layer.type != LayerType.TEXT) return
        selectLayer(layerId)
        openOptionPanel(OptionPanelType.TEXT)
    }

    // ---- Emboss & Deboss + 3D Depth Effect Option Panel ----

    fun selectDraftEffect(style: EmbossStyle) {
        _uiState.update { st ->
            val keepDepth = if (st.draftEffect.style == style) {
                st.draftEffect.depth
            } else {
                EmbossEffectData.DEFAULT_DEPTH
            }
            st.copy(
                draftEffect = EmbossEffectData(style = style, depth = keepDepth),
                draftDepthEffect = DepthEffectData(type = null),
                draftUnifiedEffect = UnifiedEffectData(type = null),
                isEffectSettingsOpen = true
            )
        }
    }

    fun updateDraftEffectDepth(depth: Float) {
        val clamped = depth.coerceIn(EmbossEffectData.MIN_DEPTH, EmbossEffectData.MAX_DEPTH)
        _uiState.update { st ->
            st.copy(draftEffect = st.draftEffect.copy(depth = clamped))
        }
    }

    fun selectDraftDepthEffect(type: DepthEffectType) {
        _uiState.update { st ->
            val next = if (st.draftDepthEffect.type == type) {
                st.draftDepthEffect
            } else {
                DepthEffectData(
                    type = type,
                    depth = DepthEffectData.DEFAULT_DEPTH,
                    colorBlend = DepthEffectData.DEFAULT_COLOR_BLEND,
                    solidColorArgb = st.draftDepthEffect.solidColorArgb
                )
            }
            st.copy(
                draftDepthEffect = next,
                draftEffect = EmbossEffectData(style = null),
                draftUnifiedEffect = UnifiedEffectData(type = null),
                isEffectSettingsOpen = true
            )
        }
    }

    fun updateDraftDepthValue(depth: Float) {
        val clamped = depth.coerceIn(DepthEffectData.MIN_VALUE, DepthEffectData.MAX_VALUE)
        _uiState.update { st ->
            st.copy(draftDepthEffect = st.draftDepthEffect.copy(depth = clamped))
        }
    }

    fun updateDraftExtrusionColorBlend(blend: Float) {
        val clamped = blend.coerceIn(DepthEffectData.MIN_VALUE, DepthEffectData.MAX_VALUE)
        _uiState.update { st ->
            st.copy(draftDepthEffect = st.draftDepthEffect.copy(colorBlend = clamped))
        }
    }

    fun updateDraftExtrusionColor(colorArgb: Long) {
        _uiState.update { st ->
            st.copy(draftDepthEffect = st.draftDepthEffect.copy(solidColorArgb = colorArgb))
        }
    }

    fun backToEffectGallery() {
        _uiState.update { it.copy(isEffectSettingsOpen = false) }
    }

    fun selectDraftUnifiedEffect(type: UnifiedEffectType) {
        _uiState.update { st ->
            val next = if (st.draftUnifiedEffect.type == type) {
                st.draftUnifiedEffect
            } else {
                UnifiedEffectData(
                    type = type,
                    intensity = UnifiedEffectData.DEFAULT_INTENSITY,
                    shadowColorArgb = st.draftUnifiedEffect.shadowColorArgb
                )
            }
            st.copy(
                draftUnifiedEffect = next,
                draftEffect = EmbossEffectData(style = null),
                draftDepthEffect = DepthEffectData(type = null),
                isEffectSettingsOpen = true
            )
        }
    }

    fun updateDraftUnifiedEffectIntensity(intensity: Float) {
        val clamped = intensity.coerceIn(UnifiedEffectData.MIN_INTENSITY, UnifiedEffectData.MAX_INTENSITY)
        _uiState.update { st ->
            st.copy(draftUnifiedEffect = st.draftUnifiedEffect.copy(intensity = clamped))
        }
    }

    fun updateDraftColoredShadowColor(colorArgb: Long) {
        _uiState.update { st ->
            st.copy(draftUnifiedEffect = st.draftUnifiedEffect.copy(shadowColorArgb = colorArgb))
        }
    }

    fun clearDraftEffect() {
        _uiState.update {
            it.copy(
                draftEffect = EmbossEffectData(style = null, depth = EmbossEffectData.DEFAULT_DEPTH),
                draftDepthEffect = DepthEffectData(type = null, depth = DepthEffectData.DEFAULT_DEPTH),
                draftUnifiedEffect = UnifiedEffectData(type = null, intensity = UnifiedEffectData.DEFAULT_INTENSITY),
                isEffectSettingsOpen = false
            )
        }
    }

    fun commitUnifiedEffectAndClose(finalUnifiedEffect: UnifiedEffectData) {
        val state = _uiState.value
        val targetId = state.draftEffectTargetLayerId
            ?: state.selectedLayerId
            ?: state.activeProject?.layers?.firstOrNull { !it.isHidden && it.type != LayerType.AUDIO }?.id
        if (targetId != null) {
            val normalized = finalUnifiedEffect.takeIf { it.isActive }
            updateActiveProject(pushUndo = true) { p ->
                p.copy(
                    layers = p.layers.map { l ->
                        if (l.id == targetId) {
                            l.copy(
                                unifiedEffect = normalized,
                                embossEffect = null,
                                depthEffect = null
                            )
                        } else l
                    }
                )
            }
            val label = normalized?.type?.displayName
            showToast(if (label != null) "$label applied" else "Effect removed")
        }
        _uiState.update {
            it.copy(
                editorMode = EditorMode.NORMAL,
                activeOptionPanel = null,
                isEffectSettingsOpen = false,
                draftEffectTargetLayerId = null
            )
        }
        refreshHistoryFlags()
    }

    fun commitEffectAndClose(finalEffect: EmbossEffectData) {
        val state = _uiState.value
        val targetId = state.draftEffectTargetLayerId
            ?: state.selectedLayerId
            ?: state.activeProject?.layers?.firstOrNull { !it.isHidden && it.type != LayerType.AUDIO }?.id
        if (targetId != null) {
            val normalized = finalEffect.takeIf { it.isActive }
            updateActiveProject(pushUndo = true) { p ->
                p.copy(
                    layers = p.layers.map { l ->
                        if (l.id == targetId) l.copy(embossEffect = normalized, depthEffect = null, unifiedEffect = null) else l
                    }
                )
            }
            val label = normalized?.style?.shortName
            showToast(if (label != null) "$label applied" else "Effect removed")
        }
        _uiState.update {
            it.copy(
                editorMode = EditorMode.NORMAL,
                activeOptionPanel = null,
                isEffectSettingsOpen = false,
                draftEffectTargetLayerId = null
            )
        }
        refreshHistoryFlags()
    }

    fun commitDepthEffectAndClose(finalDepthEffect: DepthEffectData) {
        val state = _uiState.value
        val targetId = state.draftEffectTargetLayerId
            ?: state.selectedLayerId
            ?: state.activeProject?.layers?.firstOrNull { !it.isHidden && it.type != LayerType.AUDIO }?.id
        if (targetId != null) {
            val normalized = finalDepthEffect.takeIf { it.isActive }
            updateActiveProject(pushUndo = true) { p ->
                p.copy(
                    layers = p.layers.map { l ->
                        if (l.id == targetId) l.copy(depthEffect = normalized, embossEffect = null, unifiedEffect = null) else l
                    }
                )
            }
            val label = normalized?.type?.shortName
            showToast(if (label != null) "$label applied" else "Effect removed")
        }
        _uiState.update {
            it.copy(
                editorMode = EditorMode.NORMAL,
                activeOptionPanel = null,
                isEffectSettingsOpen = false,
                draftEffectTargetLayerId = null
            )
        }
        refreshHistoryFlags()
    }

    fun selectShadowTab(tab: ShadowToolTab) {
        _uiState.update { it.copy(shadowTab = tab) }
    }

    fun updateDraftShadow(bundle: LayerShadowBundle) {
        _uiState.update { it.copy(draftShadow = bundle) }
    }

    fun resetActiveShadowEffect() {
        _uiState.update { state ->
            val updated = when (state.shadowTab) {
                ShadowToolTab.STROKE -> state.draftShadow.copy(stroke = StrokeEffectData())
                ShadowToolTab.BORDER -> state.draftShadow.copy(border = BorderEffectData())
                ShadowToolTab.SHADOW -> state.draftShadow.copy(shadow = ShadowEffectData())
            }
            state.copy(draftShadow = updated)
        }
    }

    // ---- Drawing Panel Live Controls ----

    fun updateDrawingEditorState(newState: DrawingEditorState) {
        _uiState.update { it.copy(drawingEditor = newState) }
    }

    fun commitDrawingStroke(stroke: DrawingStroke) {
        _uiState.update { state ->
            val de = state.drawingEditor
            state.copy(
                drawingEditor = de.copy(
                    undoStack = (de.undoStack + de.draftData).takeLast(40),
                    redoStack = emptyList(),
                    draftData = de.draftData.copy(strokes = de.draftData.strokes + stroke),
                    selectedStrokeId = if (!stroke.isEraser && stroke.brushType.isDragShape) stroke.id else null
                )
            )
        }
        refreshHistoryFlags()
    }

    fun selectDrawingStroke(strokeId: String?) {
        _uiState.update { state ->
            state.copy(drawingEditor = state.drawingEditor.copy(selectedStrokeId = strokeId))
        }
    }

    fun pushDrawingUndoSnapshot() {
        _uiState.update { state ->
            val de = state.drawingEditor
            state.copy(
                drawingEditor = de.copy(
                    undoStack = (de.undoStack + de.draftData).takeLast(40),
                    redoStack = emptyList()
                )
            )
        }
        refreshHistoryFlags()
    }

    fun updateDrawingStrokeLive(updated: DrawingStroke) {
        _uiState.update { state ->
            val de = state.drawingEditor
            val nextStrokes = de.draftData.strokes.map { if (it.id == updated.id) updated else it }
            state.copy(
                drawingEditor = de.copy(
                    draftData = de.draftData.copy(strokes = nextStrokes)
                )
            )
        }
    }

    fun deleteDrawingStroke(strokeId: String) {
        _uiState.update { state ->
            val de = state.drawingEditor
            val nextStrokes = de.draftData.strokes.filterNot { it.id == strokeId }
            if (nextStrokes.size == de.draftData.strokes.size) return@update state
            state.copy(
                drawingEditor = de.copy(
                    undoStack = (de.undoStack + de.draftData).takeLast(40),
                    redoStack = emptyList(),
                    draftData = de.draftData.copy(strokes = nextStrokes),
                    selectedStrokeId = if (de.selectedStrokeId == strokeId) null else de.selectedStrokeId
                )
            )
        }
        refreshHistoryFlags()
    }

    fun commitDrawingMaskStroke(stroke: DrawingStroke) {
        _uiState.update { state ->
            val de = state.drawingEditor
            state.copy(drawingEditor = de.copy(maskStrokes = de.maskStrokes + stroke))
        }
    }

    fun eraseWholeDrawingStrokeAt(xNorm: Float, yNorm: Float, radiusNorm: Float) {
        _uiState.update { state ->
            val de = state.drawingEditor
            val remaining = de.draftData.strokes.filterNot { stroke ->
                !stroke.isEraser && DrawingCanvasEngine.doesPointHitStroke(xNorm, yNorm, stroke, radiusNorm)
            }
            if (remaining.size == de.draftData.strokes.size) {
                state
            } else {
                state.copy(
                    drawingEditor = de.copy(
                        undoStack = (de.undoStack + de.draftData).takeLast(40),
                        redoStack = emptyList(),
                        draftData = de.draftData.copy(strokes = remaining)
                    )
                )
            }
        }
        refreshHistoryFlags()
    }

    fun fillDrawingCanvas() {
        _uiState.update { state ->
            val de = state.drawingEditor
            state.copy(
                drawingEditor = de.copy(
                    undoStack = (de.undoStack + de.draftData).takeLast(40),
                    redoStack = emptyList(),
                    draftData = de.draftData.copy(fillColorArgb = de.brushColorArgb)
                )
            )
        }
        refreshHistoryFlags()
    }

    fun undoDrawingStroke() {
        _uiState.update { state ->
            val de = state.drawingEditor
            val prev = de.undoStack.lastOrNull() ?: return@update state
            state.copy(
                drawingEditor = de.copy(
                    undoStack = de.undoStack.dropLast(1),
                    redoStack = (de.redoStack + de.draftData).takeLast(40),
                    draftData = prev
                )
            )
        }
        refreshHistoryFlags()
    }

    fun redoDrawingStroke() {
        _uiState.update { state ->
            val de = state.drawingEditor
            val next = de.redoStack.lastOrNull() ?: return@update state
            state.copy(
                drawingEditor = de.copy(
                    undoStack = (de.undoStack + de.draftData).takeLast(40),
                    redoStack = de.redoStack.dropLast(1),
                    draftData = next
                )
            )
        }
        refreshHistoryFlags()
    }

    fun commitLayerMaskEraseStroke(stroke: MaskStroke) {
        if (stroke.points.isEmpty()) return
        _uiState.update { state ->
            val de = state.drawingEditor
            val nextMask = de.draftLayerEraserMask.copy(
                enabled = true,
                strokes = de.draftLayerEraserMask.strokes + stroke
            )
            state.copy(
                drawingEditor = de.copy(
                    draftLayerEraserMask = nextMask
                )
            )
        }
    }

    fun onDrawingMaskEyedropperColorPicked(colorArgb: Long) {
        val solidArgb = (colorArgb and 0x00FFFFFFL) or 0xFF000000L
        _uiState.update { state ->
            val de = state.drawingEditor
            state.copy(
                drawingEditor = de.copy(
                    isMaskEyedropperActive = false,
                    maskBrushOn = true,
                    draftLayerEraserMask = de.draftLayerEraserMask.copy(
                        enabled = true,
                        colorEraseArgb = solidArgb
                    )
                )
            )
        }
    }

    fun clearDrawingCanvas() {
        _uiState.update { state ->
            val de = state.drawingEditor
            if (de.isMaskBrushActive) {
                return@update state.copy(
                    drawingEditor = de.copy(
                        isMaskEyedropperActive = false,
                        draftLayerEraserMask = EraserMaskData(enabled = false)
                    )
                )
            }
            val hasContent = de.draftData.strokes.isNotEmpty() || de.draftData.fillColorArgb != null
            val nextUndo = if (hasContent) (de.undoStack + de.draftData).takeLast(40) else de.undoStack
            state.copy(
                drawingEditor = DrawingEditorState(
                    activeDrawingLayerId = de.activeDrawingLayerId,
                    maskTargetLayerId = de.maskTargetLayerId,
                    draftLayerEraserMask = de.draftLayerEraserMask,
                    undoStack = nextUndo,
                    redoStack = if (hasContent) emptyList() else de.redoStack
                )
            )
        }
    }

    fun onDrawingEyedropperColorPicked(colorArgb: Long) {
        _uiState.update { state ->
            state.copy(
                drawingEditor = state.drawingEditor.copy(
                    brushColorArgb = colorArgb,
                    isEyedropperActive = false
                )
            )
        }
    }

    fun updateDrawingRuler(ruler: DrawingRulerState) {
        _uiState.update { state ->
            state.copy(drawingEditor = state.drawingEditor.copy(ruler = ruler))
        }
    }

    fun selectDrawingLayerToEdit(layerId: String) {
        val project = _uiState.value.activeProject ?: return
        val target = project.layers.firstOrNull { it.id == layerId && it.type == LayerType.DRAWING } ?: return
        _uiState.update { state ->
            state.copy(
                selectedLayerId = target.id,
                drawingEditor = state.drawingEditor.copy(
                    activeDrawingLayerId = target.id,
                    draftData = target.drawingData ?: DrawingLayerData(),
                    undoStack = emptyList(),
                    redoStack = emptyList(),
                    maskStrokes = emptyList(),
                    showScalePanel = false
                )
            )
        }
    }

    fun createNewDrawingLayerInEditor() {
        val state = _uiState.value
        val project = state.activeProject ?: return
        val nextNum = project.layers.count { it.type == LayerType.DRAWING } + 1
        val newId = java.util.UUID.randomUUID().toString()
        val maxTrack = (project.layers.maxOfOrNull { it.trackIndex } ?: -1) + 1
        val newLayer = EditorLayer(
            id = newId,
            name = "Drawing $nextNum",
            type = LayerType.DRAWING,
            startTimeUs = state.playback.currentTimeUs.coerceAtLeast(0L),
            durationUs = (project.endingPointUs - state.playback.currentTimeUs).coerceAtLeast(2_000_000L),
            trackIndex = maxTrack,
            drawingData = DrawingLayerData(),
            accentColorHex = 0xFFEF6C44L
        )
        updateActiveProject(pushUndo = true) { p -> p.copy(layers = p.layers + newLayer) }
        _uiState.update { s ->
            s.copy(
                selectedLayerId = newId,
                drawingEditor = s.drawingEditor.copy(
                    activeDrawingLayerId = newId,
                    draftData = DrawingLayerData(),
                    undoStack = emptyList(),
                    redoStack = emptyList(),
                    maskStrokes = emptyList(),
                    showScalePanel = false
                )
            )
        }
        showToast("Created Drawing $nextNum")
    }

    fun cutDrawingMaskToNewLayer() {
        val state = _uiState.value
        val project = state.activeProject ?: return
        val de = state.drawingEditor
        if (de.maskStrokes.isEmpty()) return
        val (selectedStrokes, remainingStrokes) = de.draftData.strokes.partition { stroke ->
            !stroke.isEraser && DrawingCanvasEngine.doesStrokeIntersectMask(stroke, de.maskStrokes)
        }
        if (selectedStrokes.isEmpty()) {
            _uiState.update { it.copy(drawingEditor = it.drawingEditor.copy(maskStrokes = emptyList())) }
            showToast("No strokes touched by mask")
            return
        }
        val nextNum = project.layers.count { it.type == LayerType.DRAWING } + 1
        val newId = java.util.UUID.randomUUID().toString()
        val baseName = project.layers.firstOrNull { it.id == de.activeDrawingLayerId }?.name ?: "Drawing $nextNum"
        val maxTrack = (project.layers.maxOfOrNull { it.trackIndex } ?: -1) + 1
        val copyLayer = EditorLayer(
            id = newId,
            name = "$baseName Copy",
            type = LayerType.DRAWING,
            startTimeUs = state.playback.currentTimeUs.coerceAtLeast(0L),
            durationUs = (project.endingPointUs - state.playback.currentTimeUs).coerceAtLeast(2_000_000L),
            trackIndex = maxTrack,
            drawingData = DrawingLayerData(strokes = selectedStrokes),
            accentColorHex = 0xFFEF6C44L
        )
        updateActiveProject(pushUndo = true) { p -> p.copy(layers = p.layers + copyLayer) }
        _uiState.update { s ->
            s.copy(
                drawingEditor = s.drawingEditor.copy(
                    undoStack = (de.undoStack + de.draftData).takeLast(40),
                    redoStack = emptyList(),
                    draftData = de.draftData.copy(strokes = remainingStrokes),
                    maskStrokes = emptyList(),
                    isMaskBrushActive = false
                )
            )
        }
        showToast("Cut to $baseName Copy")
    }

    // ---- Transform Panel Live Controls ----

    fun selectTransformTab(tab: TransformToolTab) {
        _uiState.update { it.copy(transformTab = tab) }
    }

    fun selectTransformMoveAxis(axis: TransformMoveAxis) {
        _uiState.update { it.copy(transformMoveAxis = axis) }
    }

    fun selectTransformRotationAxis(axis: TransformRotationAxis) {
        _uiState.update { it.copy(transformRotationAxis = axis) }
    }

    fun toggleTransformScaleLinked() {
        _uiState.update { it.copy(isTransformScaleLinked = !it.isTransformScaleLinked) }
    }

    fun updateDraftTransform(transform: TransformState) {
        val sanitized = SelectionService.sanitizeTransform(transform)
        _uiState.update { it.copy(draftTransform = sanitized) }
        val layer = _uiState.value.selectedLayer ?: return
        if (layer.isLocked) return
        transformStateService.set(layer.id, sanitized)
    }

    fun resetActiveTransformTab() {
        val state = _uiState.value
        val current = state.draftTransform
        val reset = when (state.transformTab) {
            TransformToolTab.MOVE -> when (state.transformMoveAxis) {
                TransformMoveAxis.XY -> current.copy(positionX = 0f, positionY = 0f)
                TransformMoveAxis.Z -> current.copy(positionZ = 0f)
            }
            TransformToolTab.ROTATE -> when (state.transformRotationAxis) {
                TransformRotationAxis.X -> current.copy(rotationXDeg = 0f)
                TransformRotationAxis.Y -> current.copy(rotationYDeg = 0f)
                TransformRotationAxis.Z -> current.copy(rotationDeg = 0f)
            }
            TransformToolTab.SCALE -> current.copy(scaleX = 1f, scaleY = 1f)
        }
        updateDraftTransform(reset)
    }

    fun updateDraftFade(fadeIn: Float, fadeOut: Float) {
        _uiState.update { it.copy(draftFadeIn = fadeIn, draftFadeOut = fadeOut) }
    }

    fun updateDraftFilter(filter: FilterSettings) {
        _uiState.update { it.copy(draftFilter = filter) }
    }

    fun updateDraftCrop(crop: CropSettings) {
        _uiState.update { it.copy(draftCrop = crop) }
    }

    fun updateDraftText(text: TextStyleSettings) {
        _uiState.update { it.copy(draftText = text) }
    }

    fun updateDraftVolume(volume: Float) {
        _uiState.update { it.copy(draftVolume = volume.coerceIn(0f, 2f)) }
    }

    fun updateDraftSpeed(speed: Float, keepPitch: Boolean, pitch: Float) {
        _uiState.update {
            it.copy(
                draftSpeed = speed.coerceIn(0.1f, 10f),
                draftKeepPitch = keepPitch,
                draftPitch = pitch.coerceIn(-12f, 12f)
            )
        }
        refreshLiveSpeedPreviewTransforms()
    }

    fun updateDraftSpeedMode(mode: ClipSpeedMode) {
        _uiState.update { state ->
            state.copy(
                draftSpeedMode = mode,
                draftAppliedSpeedMode = if (mode == ClipSpeedMode.PINCH) state.draftAppliedSpeedMode else mode
            )
        }
        refreshLiveSpeedPreviewTransforms()
        refreshHistoryFlags()
    }

    fun selectSpeedCurveCategory(category: SpeedCurveCategory) {
        _uiState.update { state ->
            if (state.draftSpeedCurveCategory == category) return@update state
            val prevCat = state.draftSpeedCurveCategory
            val prevNorm = ClipSpeedCurveService.normalize(state.draftSpeedCurve)
            val prevPreset = ClipSpeedCurveService.sanitizePresetForCategory(state.draftSpeedActivePreset, prevCat)
            val savedWithPrev = state.draftSavedSpeedCurves + (prevPreset to prevNorm)

            val savedRatePreset = if (prevCat == SpeedCurveCategory.SPEED) prevPreset else state.draftSpeedRatePreset
            val savedRateCurve = if (prevCat == SpeedCurveCategory.SPEED) prevNorm else state.draftSpeedRateCurve
            val savedRemapPreset = if (prevCat == SpeedCurveCategory.TIME_REMAP) prevPreset else state.draftTimeRemapPreset
            val savedRemapCurve = if (prevCat == SpeedCurveCategory.TIME_REMAP) prevNorm else state.draftTimeRemapCurve

            val nextPreset = if (category == SpeedCurveCategory.SPEED) savedRatePreset else savedRemapPreset
            val nextCurve = if (category == SpeedCurveCategory.SPEED) savedRateCurve else savedRemapCurve

            state.copy(
                draftSpeedCurveCategory = category,
                draftSpeedActivePreset = nextPreset,
                draftSpeedCurve = ClipSpeedCurveService.normalize(nextCurve),
                draftSpeedRatePreset = savedRatePreset,
                draftSpeedRateCurve = ClipSpeedCurveService.normalize(savedRateCurve),
                draftTimeRemapPreset = savedRemapPreset,
                draftTimeRemapCurve = ClipSpeedCurveService.normalize(savedRemapCurve),
                draftSavedSpeedCurves = savedWithPrev
            )
        }
        refreshLiveSpeedPreviewTransforms()
        refreshHistoryFlags()
    }

    fun beginSpeedCurveEditSnapshot() {
        val state = _uiState.value
        if (state.activeOptionPanel != OptionPanelType.SPEED || state.draftSpeedMode != ClipSpeedMode.GRAPH) return
        speedCurveHistoryService.pushSnapshot(
            category = state.draftSpeedCurveCategory,
            preset = state.draftSpeedActivePreset,
            curve = state.draftSpeedCurve,
            savedCurves = state.draftSavedSpeedCurves
        )
        refreshHistoryFlags()
    }

    fun updateDraftSpeedCurve(curve: ClipSpeedCurveData) {
        val norm = ClipSpeedCurveService.normalize(curve)
        _uiState.update { state ->
            val category = state.draftSpeedCurveCategory
            val activePreset = ClipSpeedCurveService.sanitizePresetForCategory(state.draftSpeedActivePreset, category)
            state.copy(
                draftSpeedCurve = norm,
                draftSpeedActivePreset = activePreset,
                draftSpeedRatePreset = if (category == SpeedCurveCategory.SPEED) activePreset else state.draftSpeedRatePreset,
                draftSpeedRateCurve = if (category == SpeedCurveCategory.SPEED) norm else state.draftSpeedRateCurve,
                draftTimeRemapPreset = if (category == SpeedCurveCategory.TIME_REMAP) activePreset else state.draftTimeRemapPreset,
                draftTimeRemapCurve = if (category == SpeedCurveCategory.TIME_REMAP) norm else state.draftTimeRemapCurve,
                draftSavedSpeedCurves = state.draftSavedSpeedCurves + (activePreset to norm)
            )
        }
        refreshLiveSpeedPreviewTransforms()
    }

    fun selectSpeedCurvePreset(preset: ClipSpeedPreset) {
        val stateNow = _uiState.value
        val category = stateNow.draftSpeedCurveCategory
        val targetPreset = ClipSpeedCurveService.sanitizePresetForCategory(preset, category)
        val prevPreset = ClipSpeedCurveService.sanitizePresetForCategory(stateNow.draftSpeedActivePreset, category)
        if (prevPreset == targetPreset) return
        speedCurveHistoryService.pushSnapshot(
            category = category,
            preset = prevPreset,
            curve = stateNow.draftSpeedCurve,
            savedCurves = stateNow.draftSavedSpeedCurves
        )
        _uiState.update { state ->
            val updatedSaved = state.draftSavedSpeedCurves + (
                prevPreset to ClipSpeedCurveService.normalize(state.draftSpeedCurve)
            )
            val nextCurve = updatedSaved[targetPreset]
                ?.let { ClipSpeedCurveService.normalize(it) }
                ?: ClipSpeedCurveService.presetCurve(targetPreset)
            state.copy(
                draftSpeedActivePreset = targetPreset,
                draftSpeedCurve = nextCurve,
                draftSpeedRatePreset = if (category == SpeedCurveCategory.SPEED) targetPreset else state.draftSpeedRatePreset,
                draftSpeedRateCurve = if (category == SpeedCurveCategory.SPEED) nextCurve else state.draftSpeedRateCurve,
                draftTimeRemapPreset = if (category == SpeedCurveCategory.TIME_REMAP) targetPreset else state.draftTimeRemapPreset,
                draftTimeRemapCurve = if (category == SpeedCurveCategory.TIME_REMAP) nextCurve else state.draftTimeRemapCurve,
                draftSavedSpeedCurves = updatedSaved
            )
        }
        refreshLiveSpeedPreviewTransforms()
        refreshHistoryFlags()
    }

    fun resetActiveSpeedPreset() {
        val stateNow = _uiState.value
        val category = stateNow.draftSpeedCurveCategory
        val activePreset = ClipSpeedCurveService.sanitizePresetForCategory(stateNow.draftSpeedActivePreset, category)
        val defaultCurve = ClipSpeedCurveService.presetCurve(activePreset)
        val currentNorm = ClipSpeedCurveService.normalize(stateNow.draftSpeedCurve)
        if (currentNorm.points == defaultCurve.points &&
            currentNorm.isTimeRemap == defaultCurve.isTimeRemap &&
            kotlin.math.abs(currentNorm.durationFactor - defaultCurve.durationFactor) < 1e-4f &&
            kotlin.math.abs(currentNorm.smoothness - defaultCurve.smoothness) < 1e-4f &&
            kotlin.math.abs(currentNorm.turnPoint - defaultCurve.turnPoint) < 1e-4f &&
            currentNorm.repeats == defaultCurve.repeats &&
            !stateNow.draftSavedSpeedCurves.containsKey(activePreset)
        ) {
            return
        }
        speedCurveHistoryService.pushSnapshot(
            category = category,
            preset = activePreset,
            curve = currentNorm,
            savedCurves = stateNow.draftSavedSpeedCurves
        )
        _uiState.update { state ->
            state.copy(
                draftSpeedActivePreset = activePreset,
                draftSpeedCurve = defaultCurve,
                draftSpeedRatePreset = if (category == SpeedCurveCategory.SPEED) activePreset else state.draftSpeedRatePreset,
                draftSpeedRateCurve = if (category == SpeedCurveCategory.SPEED) defaultCurve else state.draftSpeedRateCurve,
                draftTimeRemapPreset = if (category == SpeedCurveCategory.TIME_REMAP) activePreset else state.draftTimeRemapPreset,
                draftTimeRemapCurve = if (category == SpeedCurveCategory.TIME_REMAP) defaultCurve else state.draftTimeRemapCurve,
                draftSavedSpeedCurves = state.draftSavedSpeedCurves - activePreset
            )
        }
        refreshLiveSpeedPreviewTransforms()
        refreshHistoryFlags()
    }

    private fun applySpeedCurveSnapshot(
        category: SpeedCurveCategory,
        snapshot: SpeedCurveHistoryService.Snapshot
    ) {
        val allowed = ClipSpeedCurveService.presetsForCategory(category).toSet()
        val norm = ClipSpeedCurveService.normalize(snapshot.curve)
        val targetPreset = ClipSpeedCurveService.sanitizePresetForCategory(snapshot.preset, category)
        _uiState.update { state ->
            val otherCategorySaved = state.draftSavedSpeedCurves.filterKeys { it !in allowed }
            state.copy(
                draftSpeedCurveCategory = category,
                draftSpeedActivePreset = targetPreset,
                draftSpeedCurve = norm,
                draftSpeedRatePreset = if (category == SpeedCurveCategory.SPEED) targetPreset else state.draftSpeedRatePreset,
                draftSpeedRateCurve = if (category == SpeedCurveCategory.SPEED) norm else state.draftSpeedRateCurve,
                draftTimeRemapPreset = if (category == SpeedCurveCategory.TIME_REMAP) targetPreset else state.draftTimeRemapPreset,
                draftTimeRemapCurve = if (category == SpeedCurveCategory.TIME_REMAP) norm else state.draftTimeRemapCurve,
                draftSavedSpeedCurves = otherCategorySaved + snapshot.savedCategoryCurves
            )
        }
        refreshLiveSpeedPreviewTransforms()
    }

    // ---- Mask Option Panel ----

    fun updateDraftMask(mask: LayerMaskData) {
        _uiState.update { state ->
            val current = state.draftMask
            if (!current.canAdjustActiveMask()) {
                state
            } else {
                val updated = mask.copy(
                    stackedMasks = current.committedMasks(),
                    hasPendingMask = current.hasPendingMask
                ).withCommittedSynced()
                state.copy(draftMask = updated)
            }
        }
    }

    fun selectMaskShape(shape: LayerMaskShape) {
        val state = _uiState.value
        val current = state.draftMask.withCommittedSynced()
        val committed = current.committedMasks()

        if (shape == LayerMaskShape.NONE) {
            val nextMask = if (current.hasPendingMask) {
                // Cancel only the unsaved pending mask preview; keep all previously saved masks intact
                LayerMaskData(
                    autoFittedShapes = current.autoFittedShapes - current.shape,
                    stackedMasks = committed,
                    hasPendingMask = false
                ).withActiveItem(LayerMaskData.defaultItemFor(LayerMaskShape.NONE), pending = false)
            } else if (current.shape != LayerMaskShape.NONE) {
                // Remove ONLY the focused already-committed mask; leave any other committed masks intact
                val remaining = committed.filter { it.shape != current.shape }
                LayerMaskData(
                    autoFittedShapes = current.autoFittedShapes - current.shape,
                    stackedMasks = remaining,
                    hasPendingMask = false
                ).withActiveItem(LayerMaskData.defaultItemFor(LayerMaskShape.NONE), pending = false)
            } else {
                current
            }
            _uiState.update {
                it.copy(
                    draftMask = nextMask,
                    isMaskAutoFitting = false,
                    maskAutoFitMessage = null
                )
            }
            return
        }

        val existingCommitted = committed.firstOrNull { it.shape == shape }
        if (existingCommitted != null) {
            // Returning to an already-applied mask: keep it right at its saved adjustments,
            // drop any unsaved pending preview, and keep its controller active for further tweaks!
            _uiState.update {
                it.copy(
                    draftMask = current
                        .copy(stackedMasks = committed, hasPendingMask = false)
                        .withActiveItem(existingCommitted, pending = false),
                    isMaskAutoFitting = false,
                    maskAutoFitMessage = null
                )
            }
            return
        }

        // Preview an unused shape as the single pending mask on top of committed masks.
        // Switching between unused shapes replaces the pending preview without accumulating them.
        val shouldAutoFit = shape.supportsAutoFit && shape !in current.autoFittedShapes
        val newItem = LayerMaskData.defaultItemFor(shape)
        val nextBase = current
            .copy(stackedMasks = committed, hasPendingMask = true)
            .withActiveItem(newItem, pending = true)
        _uiState.update {
            it.copy(
                draftMask = nextBase,
                maskAutoFitMessage = null
            )
        }

        if (shouldAutoFit) {
            runMaskAutoFit(shape)
        }
    }

    fun triggerMaskAutoFit() {
        val current = _uiState.value.draftMask
        if (current.canAdjustActiveMask() && current.shape.supportsAutoFit) {
            runMaskAutoFit(current.shape)
        }
    }

    private fun runMaskAutoFit(targetShape: LayerMaskShape) {
        val state = _uiState.value
        val targetLayer = state.selectedLayer
            ?: state.activeProject?.layers?.firstOrNull { !it.isHidden && it.type != LayerType.AUDIO }
            ?: return
        val projectRatio = state.activeProject?.resolvedAspectRatio() ?: 1f
        val timeUs = state.playback.currentTimeUs

        _uiState.update { it.copy(isMaskAutoFitting = true, maskAutoFitMessage = null) }
        viewModelScope.launch {
            val bounds = MaskAutoFitService.detectBoundsForLayer(
                context = getApplication(),
                layer = targetLayer,
                currentTimeUs = timeUs
            )
            _uiState.update { latest ->
                if (latest.activeOptionPanel != OptionPanelType.MASK ||
                    !latest.draftMask.canAdjustActiveMask() ||
                    latest.draftMask.shape != targetShape
                ) {
                    latest.copy(isMaskAutoFitting = false)
                } else {
                    val fitted = MaskAutoFitService.applyBoundsToMask(
                        current = latest.draftMask,
                        shape = targetShape,
                        bounds = bounds,
                        aspectRatio = projectRatio
                    ).copy(
                        stackedMasks = latest.draftMask.committedMasks(),
                        hasPendingMask = latest.draftMask.hasPendingMask
                    ).withCommittedSynced()
                    latest.copy(
                        draftMask = fitted,
                        isMaskAutoFitting = false,
                        maskAutoFitMessage = if (bounds.confidence > 0.1f) {
                            "Auto-fitted to object"
                        } else {
                            null
                        }
                    )
                }
            }
        }
    }

    fun toggleDraftMaskInvert() {
        _uiState.update { state ->
            if (!state.draftMask.canAdjustActiveMask()) {
                state
            } else {
                state.copy(
                    draftMask = state.draftMask
                        .copy(inverted = !state.draftMask.inverted)
                        .withCommittedSynced()
                )
            }
        }
    }

    fun updateDraftMaskFade(fade: Float) {
        _uiState.update { state ->
            if (!state.draftMask.canAdjustActiveMask()) {
                state
            } else {
                state.copy(
                    draftMask = state.draftMask
                        .copy(feather = fade.coerceIn(0f, 1f))
                        .withCommittedSynced()
                )
            }
        }
    }

    fun updateDraftMaskBorderWidth(width: Float) {
        _uiState.update { state ->
            if (!state.draftMask.canAdjustActiveMask()) {
                state
            } else {
                state.copy(
                    draftMask = state.draftMask
                        .copy(borderWidth = width.coerceIn(0f, 100f))
                        .withCommittedSynced()
                )
            }
        }
    }

    fun updateDraftMaskBorderColor(colorArgb: Long) {
        _uiState.update { state ->
            if (!state.draftMask.canAdjustActiveMask()) {
                state
            } else {
                state.copy(
                    draftMask = state.draftMask
                        .copy(borderColorArgb = colorArgb)
                        .withCommittedSynced()
                )
            }
        }
    }

    fun setCanvasBackgroundTarget(target: CanvasBackgroundTarget) {
        _uiState.update { state ->
            val project = state.activeProject
            val resolvedLayer = if (target == CanvasBackgroundTarget.CURRENT_LAYER && project != null) {
                val t = state.playback.currentTimeUs
                val visibleNonAudio = project.layers.filter {
                    !it.isHidden && it.type != LayerType.AUDIO && t in it.startTimeUs..it.endTimeUs
                }
                visibleNonAudio.firstOrNull { it.id == state.draftBackgroundTargetLayerId }
                    ?: visibleNonAudio.firstOrNull { it.id == state.selectedLayerId }
                    ?: visibleNonAudio.maxByOrNull { it.trackIndex }
            } else {
                null
            }
            state.copy(
                canvasBackgroundTarget = target,
                isEyedropperActive = false,
                draftBackgroundTargetLayerId = if (target == CanvasBackgroundTarget.CURRENT_LAYER) {
                    resolvedLayer?.id
                } else {
                    state.draftBackgroundTargetLayerId
                },
                draftLayerBackground = if (
                    target == CanvasBackgroundTarget.CURRENT_LAYER &&
                    resolvedLayer != null &&
                    resolvedLayer.id != state.draftBackgroundTargetLayerId
                ) {
                    resolvedLayer.background ?: CanvasBackgroundSettings()
                } else {
                    state.draftLayerBackground
                }
            )
        }
    }

    fun updateDraftCanvasBackground(background: CanvasBackgroundSettings) {
        _uiState.update {
            if (it.canvasBackgroundTarget == CanvasBackgroundTarget.CURRENT_LAYER) {
                it.copy(draftLayerBackground = background, isEyedropperActive = false)
            } else {
                it.copy(draftCanvasBackground = background, isEyedropperActive = false)
            }
        }
    }

    fun toggleEyedropper() {
        _uiState.update {
            if (it.activeOptionPanel == OptionPanelType.CANVAS_BACKGROUND) {
                it.copy(isEyedropperActive = !it.isEyedropperActive)
            } else {
                it
            }
        }
    }

    fun onEyedropperColorPicked(colorArgb: Long) {
        _uiState.update {
            if (it.canvasBackgroundTarget == CanvasBackgroundTarget.CURRENT_LAYER) {
                it.copy(
                    draftLayerBackground = it.draftLayerBackground.copy(
                        mode = CanvasBackgroundMode.SOLID_COLOR,
                        colorArgb = colorArgb
                    ),
                    isEyedropperActive = false
                )
            } else {
                it.copy(
                    draftCanvasBackground = it.draftCanvasBackground.copy(
                        mode = CanvasBackgroundMode.SOLID_COLOR,
                        colorArgb = colorArgb
                    ),
                    isEyedropperActive = false
                )
            }
        }
    }

    fun closeOptionPanel(applyChanges: Boolean) {
        val state = _uiState.value
        val panel = state.activeOptionPanel
        val layer = state.selectedLayer

        if (applyChanges && panel != null) {
            when (panel) {
                OptionPanelType.SHADOW -> if (layer != null) {
                    updateActiveProject(pushUndo = true) { p ->
                        p.copy(layers = p.layers.map {
                            if (it.id == layer.id) it.copy(shadowEffects = state.draftShadow) else it
                        })
                    }
                    showToast("Shadow applied")
                }
                OptionPanelType.EFFECT -> {
                    val targetId = state.draftEffectTargetLayerId ?: layer?.id
                    if (targetId != null) {
                        val unifiedNorm = state.draftUnifiedEffect.takeIf { it.isActive }
                        val depthNorm = if (unifiedNorm == null) state.draftDepthEffect.takeIf { it.isActive } else null
                        val embossNorm = if (unifiedNorm == null && depthNorm == null) state.draftEffect.takeIf { it.isActive } else null
                        updateActiveProject(pushUndo = true) { p ->
                            p.copy(layers = p.layers.map {
                                if (it.id == targetId) it.copy(
                                    unifiedEffect = unifiedNorm,
                                    depthEffect = depthNorm,
                                    embossEffect = embossNorm
                                ) else it
                            })
                        }
                        val label = unifiedNorm?.type?.displayName
                            ?: depthNorm?.type?.shortName
                            ?: embossNorm?.style?.shortName
                        showToast(if (label != null) "$label applied" else "Effect removed")
                    }
                }
                OptionPanelType.FILTER -> if (layer != null) {
                    updateActiveProject(pushUndo = true) { p ->
                        p.copy(layers = p.layers.map { if (it.id == layer.id) it.copy(filter = state.draftFilter) else it })
                    }
                }
                OptionPanelType.DRAWING -> {
                    val de = state.drawingEditor
                    val project = state.activeProject
                    val hasContent = de.draftData.strokes.isNotEmpty() || de.draftData.fillColorArgb != null
                    if (project != null) {
                        val existingDrawId = de.activeDrawingLayerId
                        val maskTargetId = de.maskTargetLayerId
                        val maskTargetLayer = maskTargetId?.let { id -> project.layers.firstOrNull { it.id == id } }
                        val hasMaskChange = maskTargetLayer != null && maskTargetLayer.eraserMask != de.draftLayerEraserMask

                        if (existingDrawId != null && project.layers.any { it.id == existingDrawId }) {
                            updateActiveProject(pushUndo = true) { p ->
                                p.copy(layers = p.layers.map {
                                    when (it.id) {
                                        existingDrawId -> it.copy(
                                            drawingData = de.draftData,
                                            eraserMask = if (it.id == maskTargetId) de.draftLayerEraserMask else it.eraserMask
                                        )
                                        maskTargetId -> it.copy(eraserMask = de.draftLayerEraserMask)
                                        else -> it
                                    }
                                })
                            }
                            showToast(if (hasMaskChange && !hasContent) "Mask applied" else "Drawing updated")
                        } else {
                            if (hasMaskChange && maskTargetId != null) {
                                updateActiveProject(pushUndo = true) { p ->
                                    p.copy(layers = p.layers.map {
                                        if (it.id == maskTargetId) it.copy(eraserMask = de.draftLayerEraserMask) else it
                                    })
                                }
                            }
                            if (hasContent) {
                                val nextNum = project.layers.count { it.type == LayerType.DRAWING } + 1
                                val newId = java.util.UUID.randomUUID().toString()
                                val maxTrack = (project.layers.maxOfOrNull { it.trackIndex } ?: -1) + 1
                                val newLayer = EditorLayer(
                                    id = newId,
                                    name = "Drawing $nextNum",
                                    type = LayerType.DRAWING,
                                    startTimeUs = state.playback.currentTimeUs.coerceAtLeast(0L),
                                    durationUs = (project.endingPointUs - state.playback.currentTimeUs).coerceAtLeast(3_000_000L),
                                    trackIndex = maxTrack,
                                    drawingData = de.draftData,
                                    accentColorHex = 0xFFEF6C44L
                                )
                                updateActiveProject(pushUndo = !hasMaskChange) { p -> p.copy(layers = p.layers + newLayer) }
                                _uiState.update { it.copy(selectedLayerId = newId) }
                                showToast("Drawing $nextNum added")
                            } else if (hasMaskChange) {
                                showToast("Mask applied")
                            }
                        }
                    }
                }
                OptionPanelType.TEXT -> {
                    val trimmed = state.draftText.text.trim()
                    if (layer != null && layer.type == LayerType.TEXT) {
                        if (trimmed.isNotEmpty()) {
                            updateActiveProject(pushUndo = true) { p ->
                                p.copy(layers = p.layers.map {
                                    if (it.id == layer.id) it.copy(
                                        name = trimmed.take(18),
                                        textStyle = state.draftText
                                    ) else it
                                })
                            }
                        }
                    } else if (trimmed.isNotEmpty()) {
                        addTextLayer(state.draftText)
                    }
                }
                OptionPanelType.MASK -> {
                    val target = layer ?: state.activeProject?.layers?.firstOrNull { !it.isHidden && it.type != LayerType.AUDIO }
                    if (target != null) {
                        val finalMask = state.draftMask.commitPending()
                        updateActiveProject(pushUndo = true) { p ->
                            p.copy(layers = p.layers.map {
                                if (it.id == target.id) it.copy(mask = finalMask) else it
                            })
                        }
                        val count = finalMask.appliedMaskCount()
                        showToast(
                            when {
                                count == 0 -> "Mask removed"
                                count > 1 -> "$count masks applied"
                                else -> "Mask applied"
                            }
                        )
                    } else {
                        showToast("Select a layer to apply mask")
                    }
                }
                OptionPanelType.VOLUME -> if (layer != null) {
                    updateActiveProject(pushUndo = true) { p ->
                        p.copy(layers = p.layers.map {
                            if (it.id == layer.id) it.copy(audio = it.audio.copy(volume = state.draftVolume)) else it
                        })
                    }
                }
                OptionPanelType.SPEED -> {
                    val target = layer ?: state.activeProject?.layers?.firstOrNull { it.type != LayerType.AUDIO }
                    if (target != null) {
                        val appliedMode = state.draftAppliedSpeedMode.takeIf { it != ClipSpeedMode.PINCH }
                            ?: ClipSpeedMode.SPEED
                        val normalizedCurve = ClipSpeedCurveService.normalize(state.draftSpeedCurve)
                        val baseDurUs = target.resolveBaseDurationUs()
                        val oldDurUs = target.durationUs.coerceAtLeast(50_000L)
                        val newDurationUs = if (appliedMode == ClipSpeedMode.GRAPH) {
                            ClipSpeedCurveService.computeEffectiveDurationUs(baseDurUs, normalizedCurve)
                        } else {
                            val clampedSpeed = state.draftSpeed.coerceIn(0.1f, 10.0f).toDouble()
                            (baseDurUs.toDouble() / clampedSpeed).toLong().coerceAtLeast(50_000L)
                        }
                        val effectiveMultiplier = (baseDurUs.toDouble() / newDurationUs.toDouble())
                            .toFloat()
                            .coerceIn(0.1f, 10.0f)

                        updateActiveProject(pushUndo = true) { p ->
                            // Scale keyframes attached to this layer so animations stay aligned with the new duration
                            val nextTracks = if (newDurationUs != oldDurUs && p.keyframeTracks.containsKey(target.id)) {
                                val track = p.keyframeTracks.getValue(target.id)
                                val ratio = newDurationUs.toDouble() / oldDurUs.toDouble()
                                val scaledKfs = track.keyframes.map { kf ->
                                    val rel = (kf.timestampUs - target.startTimeUs).coerceAtLeast(0L)
                                    val nextTs = target.startTimeUs + (rel.toDouble() * ratio).toLong()
                                    kf.copy(timestampUs = nextTs.coerceIn(target.startTimeUs, target.startTimeUs + newDurationUs))
                                }.sortedBy { it.timestampUs }
                                p.keyframeTracks + (target.id to track.copy(keyframes = scaledKfs))
                            } else {
                                p.keyframeTracks
                            }
                            p.copy(
                                layers = p.layers.map {
                                    if (it.id == target.id) it.copy(
                                        durationUs = newDurationUs,
                                        baseDurationUs = baseDurUs,
                                        speedMultiplier = effectiveMultiplier,
                                        speedMode = appliedMode,
                                        speedCurve = normalizedCurve,
                                        activeSpeedPreset = ClipSpeedCurveService.sanitizePresetForCategory(
                                            state.draftSpeedActivePreset,
                                            state.draftSpeedCurveCategory
                                        ),
                                        speedCurveCategory = state.draftSpeedCurveCategory,
                                        speedRateActivePreset = state.draftSpeedRatePreset,
                                        speedRateCurve = ClipSpeedCurveService.normalize(state.draftSpeedRateCurve),
                                        timeRemapActivePreset = state.draftTimeRemapPreset,
                                        timeRemapCurve = ClipSpeedCurveService.normalize(state.draftTimeRemapCurve),
                                        savedSpeedCurves = state.draftSavedSpeedCurves + (
                                            ClipSpeedCurveService.sanitizePresetForCategory(
                                                state.draftSpeedActivePreset,
                                                state.draftSpeedCurveCategory
                                            ) to normalizedCurve
                                        ),
                                        audio = it.audio.copy(
                                            keepPitch = state.draftKeepPitch,
                                            pitchSemitones = if (state.draftKeepPitch) 0f else state.draftPitch
                                        )
                                    ) else it
                                },
                                keyframeTracks = nextTracks
                            )
                        }
                    } else {
                        showToast("Select a layer to apply speed")
                    }
                }
                OptionPanelType.CANVAS_BACKGROUND -> {
                    val targetLayerId = state.draftBackgroundTargetLayerId
                    val normalizedLayerBg = state.draftLayerBackground.takeIf {
                        it.mode != CanvasBackgroundMode.CHECKERBOARD
                    }
                    updateActiveProject(pushUndo = true) { p ->
                        val updatedLayers = if (targetLayerId != null) {
                            p.layers.map { l ->
                                if (l.id == targetLayerId) l.copy(background = normalizedLayerBg) else l
                            }
                        } else {
                            p.layers
                        }
                        p.copy(
                            canvasBackground = state.draftCanvasBackground,
                            layers = updatedLayers
                        )
                    }
                }
                OptionPanelType.CURVE_GRAPH -> {
                    val seg = state.graphEditor.segment
                    val before = snapshotBeforeCurveGraph
                    snapshotBeforeCurveGraph = null
                    if (layer != null && seg != null) {
                        val interp = buildInterpolationFromGraphState(state.graphEditor)
                        val currentProject = state.activeProject
                        if (currentProject != null) {
                            if (before != null) historyService.pushSnapshot(before)
                            val updated = currentProject.copy(
                                keyframeTracks = KeyframeTimelineService.updateInterpolation(
                                    currentProject.keyframeTracks, layer.id, seg.startKeyframeId, interp
                                ),
                                modifiedAtMillis = System.currentTimeMillis()
                            )
                            replaceProject(updated)
                            syncLiveTransformsAt(updated, state.playback.currentTimeUs)
                            refreshHistoryFlags()
                            persistProjects()
                        }
                        showToast("Graph applied")
                    }
                }
                OptionPanelType.TRANSFORM -> {
                    val before = snapshotBeforeTransformPanel
                    snapshotBeforeTransformPanel = null
                    originalTransformForPanel = null
                    if (layer != null) {
                        val finalTransform = SelectionService.sanitizeTransform(state.draftTransform)
                        if (before != null) historyService.pushSnapshot(before)
                        applyTransformAndAutoKeyframe(layer.id, finalTransform, TransformSource.TRANSFORM_PANEL)
                        refreshHistoryFlags()
                        persistProjects()
                        showToast("Transform applied")
                    }
                }
                else -> Unit
            }
        } else if (!applyChanges && panel == OptionPanelType.SHADOW && layer != null) {
            // Draft discarded automatically; canvas reverts to layer.shadowEffects.
            _uiState.update { it.copy(draftShadow = layer.shadowEffects) }
        } else if (!applyChanges && panel == OptionPanelType.TRANSFORM && layer != null) {
            val orig = originalTransformForPanel ?: layer.baseTransform
            snapshotBeforeTransformPanel = null
            originalTransformForPanel = null
            transformStateService.set(layer.id, orig)
        } else if (!applyChanges && panel == OptionPanelType.CURVE_GRAPH) {
            val seg = state.graphEditor.segment
            val orig = state.graphEditor.originalInterpolation
            snapshotBeforeCurveGraph = null
            if (layer != null && seg != null) {
                val currentProject = state.activeProject
                if (currentProject != null) {
                    val reverted = currentProject.copy(
                        keyframeTracks = KeyframeTimelineService.updateInterpolation(
                            currentProject.keyframeTracks, layer.id, seg.startKeyframeId, orig
                        ),
                        modifiedAtMillis = System.currentTimeMillis()
                    )
                    replaceProject(reverted)
                    syncLiveTransformsAt(reverted, state.playback.currentTimeUs)
                }
            }
        } else if (!applyChanges && panel == OptionPanelType.CANVAS_BACKGROUND) {
            val activeProject = state.activeProject
            val origLayerBg = activeProject?.layers
                ?.firstOrNull { it.id == state.draftBackgroundTargetLayerId }
                ?.background
            _uiState.update {
                it.copy(
                    draftCanvasBackground = activeProject?.canvasBackground ?: CanvasBackgroundSettings(),
                    draftLayerBackground = origLayerBg ?: CanvasBackgroundSettings()
                )
            }
        }

        if (panel == OptionPanelType.CURVE_GRAPH) {
            graphHistoryService.clear()
        }
        if (panel == OptionPanelType.SPEED) {
            speedCurveHistoryService.clear()
        }

        _uiState.update {
            it.copy(
                editorMode = EditorMode.NORMAL,
                activeOptionPanel = null,
                isEyedropperActive = false,
                canvasBackgroundTarget = CanvasBackgroundTarget.BACKGROUND,
                draftBackgroundTargetLayerId = null
            )
        }
        if (panel == OptionPanelType.SPEED) {
            refreshLiveSpeedPreviewTransforms()
        }
        refreshHistoryFlags()
    }

    // ---- Curve Graph Editor (Bottom Option Panel: Bezier / Bounce / Step with live apply) ----

    fun beginGraphEditSnapshot() {
        if (_uiState.value.activeOptionPanel != OptionPanelType.CURVE_GRAPH) return
        graphHistoryService.pushSnapshot(_uiState.value.graphEditor)
        refreshHistoryFlags()
    }

    fun openCurveGraphEditor() {
        if (_uiState.value.playback.isPlaying) stopPlayback()
        val state = _uiState.value
        val project = state.activeProject ?: return
        val layerId = state.selectedLayerId ?: run {
            showToast("Select a layer first")
            return
        }
        snapshotBeforeCurveGraph = project
        graphHistoryService.clear()
        val track = project.keyframeTracks[layerId]
        val segmentPair = KeyframeInterpolationService.findActiveSegment(track, state.playback.currentTimeUs)
        val startKf = segmentPair?.first
        val endKf = segmentPair?.second
        val origInterp = startKf?.interpolation ?: InterpolationSettings()
        val initialTab = when (origInterp.mode) {
            InterpolationMode.LINE_CURVE -> KeyframeGraphTab.LINE
            InterpolationMode.BOUNCE_CURVE -> KeyframeGraphTab.BOUNCE
            InterpolationMode.STEP_CURVE -> KeyframeGraphTab.STEP
            InterpolationMode.PRESET_STYLE_CURVE ->
                origInterp.presetCurve.style.takeIf { !it.supportsSliderAndKeypoints }
                    ?: KeyframeGraphTab.EASE_IN
            else -> KeyframeGraphTab.BEZIER
        }
        val basePresetMap = GraphEditorState.defaultPresetStyleHandlesMap()
        val persistedPresetMap = origInterp.presetStyleHandles.mapValues { (tab, handle) ->
            val sanitized = KeyframeGraphService.sanitizePresetStyleCurve(
                PresetStyleCurveData(style = tab, handleX = handle.x, handleY = handle.y)
            )
            BezierControlPoint(sanitized.handleX, sanitized.handleY)
        }
        val initialPresetMap = if (origInterp.mode == InterpolationMode.PRESET_STYLE_CURVE) {
            val sanitized = KeyframeGraphService.sanitizePresetStyleCurve(origInterp.presetCurve)
            basePresetMap + persistedPresetMap + (sanitized.style to BezierControlPoint(sanitized.handleX, sanitized.handleY))
        } else {
            basePresetMap + persistedPresetMap
        }
        val curve = origInterp.curve
        val preset = origInterp.curvePreset
        val segData = if (startKf != null && endKf != null) {
            SegmentInterpolationData(startKf.id, endKf.id, curve, preset)
        } else null
        val segProgress = if (startKf != null && endKf != null) {
            val span = (endKf.timestampUs - startKf.timestampUs).coerceAtLeast(1L)
            ((state.playback.currentTimeUs - startKf.timestampUs).toFloat() / span.toFloat()).coerceIn(0f, 1f)
        } else null

        _uiState.update {
            it.copy(
                editorMode = EditorMode.OPTION_PANEL,
                activeOptionPanel = OptionPanelType.CURVE_GRAPH,
                activeOverlay = OverlayScreen.NONE,
                isLayoutAdjustMode = false,
                graphEditor = GraphEditorState(
                    segment = segData,
                    originalInterpolation = origInterp,
                    originalCurve = curve,
                    originalPreset = preset,
                    activeTab = initialTab,
                    draftCurve = curve,
                    draftPreset = preset,
                    draftLine = KeyframeGraphService.sanitizeLine(origInterp.lineCurve),
                    draftBounce = KeyframeGraphService.sanitizeBounce(origInterp.bounceCurve),
                    draftStep = KeyframeGraphService.sanitizeStep(origInterp.stepCurve),
                    draftPresetStyleHandles = initialPresetMap,
                    linePoints = origInterp.linePoints,
                    bezierPoints = origInterp.bezierPoints,
                    bouncePoints = origInterp.bouncePoints,
                    stepPoints = origInterp.stepPoints,
                    linePlayheadX = segProgress ?: 0.25f,
                    bezierPlayheadX = segProgress ?: 0.25f,
                    bouncePlayheadX = segProgress ?: 0.25f,
                    stepPlayheadX = segProgress ?: 0.25f,
                    selectedPointIdByTab = emptyMap(),
                    segmentProgress = segProgress
                )
            )
        }
        refreshHistoryFlags()
    }

    fun selectCurveGraphTab(tab: KeyframeGraphTab) {
        val current = _uiState.value.graphEditor
        if (current.activeTab != tab) {
            graphHistoryService.pushSnapshot(current)
        }
        _uiState.update {
            it.copy(graphEditor = it.graphEditor.copy(activeTab = tab))
        }
        applyGraphDraftLive()
        refreshHistoryFlags()
    }

    fun updateLineCurve(data: LineCurveData) {
        _uiState.update {
            it.copy(
                graphEditor = it.graphEditor.copy(
                    activeTab = KeyframeGraphTab.LINE,
                    draftLine = data
                )
            )
        }
        applyGraphDraftLive()
    }

    fun updateGraphPlayheadX(x: Float) {
        val tab = _uiState.value.graphEditor.activeTab
        if (!tab.supportsSliderAndKeypoints) return
        val clamped = if (x.isFinite()) x.coerceIn(0f, 1f) else 0f
        _uiState.update {
            val g = it.graphEditor
            it.copy(graphEditor = g.withPlayheadForTab(g.activeTab, clamped))
        }
    }

    fun toggleGraphKeyframePointAtPlayhead() {
        val graph = _uiState.value.graphEditor
        val tab = graph.activeTab
        if (!tab.supportsSliderAndKeypoints) return
        graphHistoryService.pushSnapshot(graph)
        val tabPoints = graph.pointsForTab(tab)
        val tabPlayhead = graph.playheadForTab(tab)
        val existing = KeyframeGraphService.findCustomPointNear(
            points = tabPoints,
            x = tabPlayhead,
            toleranceX = 0.045f
        )
        if (existing != null) {
            val nextPoints = KeyframeGraphService.removeCustomPoint(tabPoints, existing.id)
            _uiState.update {
                val g = it.graphEditor
                it.copy(
                    graphEditor = g
                        .withPointsForTab(tab, nextPoints)
                        .withSelectedPointForTab(tab, null)
                )
            }
        } else {
            val yVal = evaluateCurrentGraphY(graph, tabPlayhead.toDouble()).toFloat()
            val (nextPoints, addedId) = KeyframeGraphService.addOrUpdateCustomPoint(
                points = tabPoints,
                x = tabPlayhead,
                y = yVal
            )
            _uiState.update {
                val g = it.graphEditor
                it.copy(
                    graphEditor = g
                        .withPointsForTab(tab, nextPoints)
                        .withSelectedPointForTab(tab, addedId)
                )
            }
        }
        applyGraphDraftLive()
        refreshHistoryFlags()
    }

    fun moveGraphCustomPoint(pointId: String, x: Float, y: Float) {
        val graph = _uiState.value.graphEditor
        val tab = graph.activeTab
        if (!tab.supportsSliderAndKeypoints) return
        val tabPoints = graph.pointsForTab(tab)
        val updatedPoints = KeyframeGraphService.moveCustomPoint(tabPoints, pointId, x, y)
        val moved = updatedPoints.firstOrNull { it.id == pointId }
        _uiState.update {
            val g = it.graphEditor
            it.copy(
                graphEditor = g
                    .withPointsForTab(tab, updatedPoints)
                    .withSelectedPointForTab(tab, pointId)
                    .withPlayheadForTab(tab, moved?.x ?: g.playheadForTab(tab))
            )
        }
        applyGraphDraftLive()
    }

    private fun evaluateCurrentGraphY(graph: GraphEditorState, x: Double): Double {
        return when (graph.activeTab) {
            KeyframeGraphTab.LINE -> {
                if (graph.linePoints.isNotEmpty()) {
                    KeyframeGraphService.evaluateCustomPointsDouble(
                        normalizedTime = x,
                        startX = graph.draftLine.point1.x.toDouble(),
                        startY = graph.draftLine.point1.y.toDouble(),
                        endX = graph.draftLine.point2.x.toDouble(),
                        endY = graph.draftLine.point2.y.toDouble(),
                        customPoints = graph.linePoints
                    )
                } else {
                    KeyframeGraphService.evaluateLineDouble(x, graph.draftLine)
                }
            }
            KeyframeGraphTab.BEZIER ->
                KeyframeGraphService.evaluateWithOffsetPointsDouble(x, graph.bezierPoints) { u ->
                    BezierCurveService.evaluateDouble(u, graph.draftCurve).progress
                }
            KeyframeGraphTab.BOUNCE ->
                KeyframeGraphService.evaluateWithOffsetPointsDouble(x, graph.bouncePoints) { u ->
                    KeyframeGraphService.evaluateBounceDouble(u, graph.draftBounce)
                }
            KeyframeGraphTab.STEP ->
                KeyframeGraphService.evaluateWithOffsetPointsDouble(x, graph.stepPoints) { u ->
                    KeyframeGraphService.evaluateStepDouble(u, graph.draftStep)
                }
            else -> {
                val handle = graph.presetHandleForTab(graph.activeTab)
                KeyframeGraphService.evaluatePresetStyleDouble(
                    x,
                    PresetStyleCurveData(graph.activeTab, handle.x, handle.y)
                )
            }
        }.coerceIn(0.0, 1.0)
    }

    fun updateCurveHandles(p1: BezierControlPoint, p2: BezierControlPoint) {
        val valid = BezierCurveService.validateCurve(BezierCurveData(p1, p2))
        _uiState.update {
            it.copy(
                graphEditor = it.graphEditor.copy(
                    activeTab = KeyframeGraphTab.BEZIER,
                    draftCurve = valid,
                    draftPreset = CurvePreset.CUSTOM
                )
            )
        }
        applyGraphDraftLive()
    }

    fun updateBounceCurve(data: BounceCurveData) {
        val valid = KeyframeGraphService.sanitizeBounce(data)
        _uiState.update {
            it.copy(
                graphEditor = it.graphEditor.copy(
                    activeTab = KeyframeGraphTab.BOUNCE,
                    draftBounce = valid
                )
            )
        }
        applyGraphDraftLive()
    }

    fun updateStepCurve(data: StepCurveData) {
        val valid = KeyframeGraphService.sanitizeStep(data)
        _uiState.update {
            it.copy(
                graphEditor = it.graphEditor.copy(
                    activeTab = KeyframeGraphTab.STEP,
                    draftStep = valid
                )
            )
        }
        applyGraphDraftLive()
    }

    fun updatePresetStyleCurve(tab: KeyframeGraphTab, handle: BezierControlPoint) {
        if (tab.supportsSliderAndKeypoints) return
        val sanitized = KeyframeGraphService.sanitizePresetStyleCurve(
            PresetStyleCurveData(style = tab, handleX = handle.x, handleY = handle.y)
        )
        _uiState.update {
            it.copy(
                graphEditor = it.graphEditor
                    .copy(activeTab = tab)
                    .withPresetHandleForTab(tab, BezierControlPoint(sanitized.handleX, sanitized.handleY))
            )
        }
        applyGraphDraftLive()
    }

    fun selectCurvePreset(preset: CurvePreset) {
        graphHistoryService.pushSnapshot(_uiState.value.graphEditor)
        applyCurvePresetInternal(preset)
        refreshHistoryFlags()
    }

    private fun applyCurvePresetInternal(preset: CurvePreset) {
        val curve = BezierCurveService.presetCurve(preset)
        _uiState.update {
            it.copy(
                graphEditor = it.graphEditor.copy(
                    activeTab = KeyframeGraphTab.BEZIER,
                    draftCurve = curve,
                    draftPreset = preset,
                    showPresetMenu = false
                )
            )
        }
        applyGraphDraftLive()
    }

    fun resetCurveGraph() {
        val current = _uiState.value.graphEditor
        val tab = current.activeTab
        graphHistoryService.pushSnapshot(current)
        when (tab) {
            KeyframeGraphTab.LINE -> {
                _uiState.update {
                    it.copy(
                        graphEditor = it.graphEditor
                            .copy(draftLine = LineCurveData())
                            .withPointsForTab(KeyframeGraphTab.LINE, emptyList())
                            .withSelectedPointForTab(KeyframeGraphTab.LINE, null)
                    )
                }
                applyGraphDraftLive()
            }
            KeyframeGraphTab.BEZIER -> {
                _uiState.update {
                    it.copy(
                        graphEditor = it.graphEditor
                            .withPointsForTab(KeyframeGraphTab.BEZIER, emptyList())
                            .withSelectedPointForTab(KeyframeGraphTab.BEZIER, null)
                    )
                }
                applyCurvePresetInternal(CurvePreset.LINEAR)
            }
            KeyframeGraphTab.BOUNCE -> {
                _uiState.update {
                    it.copy(
                        graphEditor = it.graphEditor
                            .withPointsForTab(KeyframeGraphTab.BOUNCE, emptyList())
                            .withSelectedPointForTab(KeyframeGraphTab.BOUNCE, null)
                    )
                }
                updateBounceCurve(BounceCurveData())
            }
            KeyframeGraphTab.STEP -> {
                _uiState.update {
                    it.copy(
                        graphEditor = it.graphEditor
                            .withPointsForTab(KeyframeGraphTab.STEP, emptyList())
                            .withSelectedPointForTab(KeyframeGraphTab.STEP, null)
                    )
                }
                updateStepCurve(StepCurveData())
            }
            else -> {
                updatePresetStyleCurve(tab, KeyframeGraphService.defaultPresetHandle(tab))
            }
        }
        refreshHistoryFlags()
    }

    fun confirmCurveGraph() {
        closeOptionPanel(applyChanges = true)
    }

    private fun buildInterpolationFromGraphState(graph: GraphEditorState): InterpolationSettings {
        val mode = when (graph.activeTab) {
            KeyframeGraphTab.LINE -> InterpolationMode.LINE_CURVE
            KeyframeGraphTab.BEZIER -> InterpolationMode.BEZIER_CURVE
            KeyframeGraphTab.BOUNCE -> InterpolationMode.BOUNCE_CURVE
            KeyframeGraphTab.STEP -> InterpolationMode.STEP_CURVE
            else -> InterpolationMode.PRESET_STYLE_CURVE
        }
        val activePresetCurve = if (!graph.activeTab.supportsSliderAndKeypoints) {
            val h = graph.presetHandleForTab(graph.activeTab)
            KeyframeGraphService.sanitizePresetStyleCurve(
                PresetStyleCurveData(style = graph.activeTab, handleX = h.x, handleY = h.y)
            )
        } else {
            graph.originalInterpolation.presetCurve
        }
        return InterpolationSettings(
            mode = mode,
            curvePreset = graph.draftPreset,
            curve = graph.draftCurve,
            lineCurve = graph.draftLine,
            bounceCurve = graph.draftBounce,
            stepCurve = graph.draftStep,
            presetCurve = activePresetCurve,
            presetStyleHandles = graph.draftPresetStyleHandles,
            linePoints = graph.linePoints,
            bezierPoints = graph.bezierPoints,
            bouncePoints = graph.bouncePoints,
            stepPoints = graph.stepPoints,
            customPoints = emptyList(),
            speedGraph = graph.originalInterpolation.speedGraph
        )
    }

    private fun applyGraphDraftLive() {
        val state = _uiState.value
        val project = state.activeProject ?: return
        val layerId = state.selectedLayerId ?: return
        val seg = state.graphEditor.segment ?: return
        val interp = buildInterpolationFromGraphState(state.graphEditor)
        val updated = project.copy(
            keyframeTracks = KeyframeTimelineService.updateInterpolation(
                project.keyframeTracks, layerId, seg.startKeyframeId, interp
            ),
            modifiedAtMillis = System.currentTimeMillis()
        )
        replaceProject(updated)
        syncLiveTransformsAt(updated, state.playback.currentTimeUs)
    }

    // ---- Speed Graph Editor (Point-Based) ----

    fun openSpeedGraphEditor() {
        val state = _uiState.value
        val project = state.activeProject ?: return
        val layerId = state.selectedLayerId
        val track = if (layerId != null) project.keyframeTracks[layerId] else null
        val segmentPair = KeyframeInterpolationService.findActiveSegment(track, state.playback.currentTimeUs)
        val existingGraph = segmentPair?.first?.interpolation?.speedGraph ?: SpeedGraphData()
        _uiState.update {
            it.copy(
                activeOverlay = OverlayScreen.SPEED_GRAPH,
                speedGraphEditor = SpeedGraphEditorState(
                    segmentId = segmentPair?.first?.id ?: "",
                    originalGraph = existingGraph,
                    draftGraph = existingGraph,
                    selectedPointId = existingGraph.points.firstOrNull()?.id,
                    isAddPointMode = false
                )
            )
        }
    }

    fun toggleSpeedAddPointMode() {
        _uiState.update {
            it.copy(speedGraphEditor = it.speedGraphEditor.copy(isAddPointMode = !it.speedGraphEditor.isAddPointMode))
        }
    }

    fun addSpeedPoint(normalizedX: Float, speed: Float = 1.0f) {
        val editor = _uiState.value.speedGraphEditor
        val clampedX = normalizedX.coerceIn(0.03f, 0.97f)
        if (!SpeedGraphCalculationService.canInsertAt(clampedX, editor.draftGraph.points)) return
        val newPt = SpeedGraphPoint(
            id = UUID.randomUUID().toString(),
            x = clampedX,
            speed = speed.coerceIn(0f, editor.draftGraph.maxSpeed)
        )
        val sorted = (editor.draftGraph.points + newPt).sortedBy { it.x }
        _uiState.update {
            it.copy(
                speedGraphEditor = editor.copy(
                    draftGraph = editor.draftGraph.copy(points = sorted, preset = SpeedGraphPreset.CUSTOM),
                    selectedPointId = newPt.id,
                    isAddPointMode = false
                )
            )
        }
    }

    fun moveSpeedPoint(pointId: String, normalizedX: Float, speed: Float) {
        val editor = _uiState.value.speedGraphEditor
        val updated = editor.draftGraph.points.map { p ->
            if (p.id == pointId) p.copy(
                x = normalizedX.coerceIn(0.03f, 0.97f),
                speed = speed.coerceIn(0f, editor.draftGraph.maxSpeed)
            ) else p
        }.sortedBy { it.x }
        _uiState.update {
            it.copy(
                speedGraphEditor = editor.copy(
                    draftGraph = editor.draftGraph.copy(points = updated, preset = SpeedGraphPreset.CUSTOM),
                    selectedPointId = pointId
                )
            )
        }
    }

    fun selectSpeedPoint(pointId: String?) {
        _uiState.update { it.copy(speedGraphEditor = it.speedGraphEditor.copy(selectedPointId = pointId)) }
    }

    fun deleteSelectedSpeedPoint() {
        val editor = _uiState.value.speedGraphEditor
        val targetId = editor.selectedPointId ?: return
        val remaining = editor.draftGraph.points.filterNot { it.id == targetId }
        _uiState.update {
            it.copy(
                speedGraphEditor = editor.copy(
                    draftGraph = editor.draftGraph.copy(points = remaining),
                    selectedPointId = remaining.firstOrNull()?.id
                )
            )
        }
    }

    fun applySpeedPreset(preset: SpeedGraphPreset) {
        val pts = SpeedGraphCalculationService.presetPoints(preset)
        _uiState.update {
            it.copy(
                speedGraphEditor = it.speedGraphEditor.copy(
                    draftGraph = it.speedGraphEditor.draftGraph.copy(points = pts, preset = preset),
                    selectedPointId = pts.firstOrNull()?.id
                )
            )
        }
    }

    fun resetSpeedGraph() {
        applySpeedPreset(SpeedGraphPreset.CONSTANT)
    }

    fun confirmSpeedGraph() {
        val state = _uiState.value
        val layerId = state.selectedLayerId
        val segId = state.speedGraphEditor.segmentId
        if (layerId != null && segId.isNotEmpty()) {
            val interp = InterpolationSettings(
                mode = InterpolationMode.SPEED_GRAPH,
                speedGraph = state.speedGraphEditor.draftGraph
            )
            updateActiveProject(pushUndo = true) { p ->
                p.copy(
                    keyframeTracks = KeyframeTimelineService.updateInterpolation(
                        p.keyframeTracks, layerId, segId, interp
                    )
                )
            }
            showToast("Speed graph applied")
        }
        _uiState.update { it.copy(activeOverlay = OverlayScreen.NONE) }
    }

    // ---- Eraser / Mask, Audio FX & EQ ----

    fun openEraserTool() {
        val layer = _uiState.value.selectedLayer ?: run {
            showToast("Select a layer first")
            return
        }
        _uiState.update {
            it.copy(activeOverlay = OverlayScreen.ERASER, draftEraserMask = layer.eraserMask)
        }
    }

    fun updateDraftEraser(mask: EraserMaskData) {
        _uiState.update { it.copy(draftEraserMask = mask) }
    }

    fun confirmEraserMask() {
        val layerId = _uiState.value.selectedLayerId ?: return
        val mask = _uiState.value.draftEraserMask
        updateActiveProject(pushUndo = true) { p ->
            p.copy(layers = p.layers.map { if (it.id == layerId) it.copy(eraserMask = mask) else it })
        }
        _uiState.update { it.copy(activeOverlay = OverlayScreen.NONE) }
        showToast("Mask applied")
    }

    fun closeOverlay() {
        _uiState.update { it.copy(activeOverlay = OverlayScreen.NONE) }
    }

    // ---- Export Flow ----

    fun showExportSheet(show: Boolean) {
        if (!show && _uiState.value.exportState is ExportState.Running) {
            return
        }
        _uiState.update {
            it.copy(
                showExportSheet = show,
                exportMessage = null,
                exportState = if (!show) ExportState.Idle else it.exportState
            )
        }
    }

    fun resetExportState() {
        if (_uiState.value.exportState is ExportState.Running) return
        _uiState.update { it.copy(exportState = ExportState.Idle, exportMessage = null) }
    }

    fun cancelExport() {
        activeExportJob?.cancel()
        activeExportJob = null
        _uiState.update {
            it.copy(
                isExporting = false,
                activeExportFormat = null,
                exportProgress = 0f,
                exportMessage = null,
                exportState = ExportState.Idle
            )
        }
        showToast("Export cancelled")
    }

    fun runUnifiedExport(
        capturePreview: (suspend () -> Bitmap?)? = null,
        previewFrameSize: IntSize = IntSize.Zero
    ) {
        val st = _uiState.value
        if (st.exportState is ExportState.Running) return
        val project = st.activeProject ?: return
        val cfg = project.exportConfig
        val fmt = st.selectedExportFormat
        val context = getApplication<Application>()
        val startedAt = System.currentTimeMillis()
        stopPlayback()

        activeExportJob?.cancel()
        activeExportJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isExporting = true,
                    activeExportFormat = fmt.historyFormat,
                    exportProgress = 0f,
                    exportMessage = null,
                    exportState = ExportState.Running(
                        format = fmt,
                        progress = 0.02f,
                        stageLabel = when (fmt) {
                            ExportFormatOption.PNG -> "Capturing current preview..."
                            ExportFormatOption.MP4 -> "Preparing video export..."
                            ExportFormatOption.AUDIO_ONLY -> "Scanning audio tracks..."
                        },
                        detailLabel = "${project.name} · ${fmt.label}",
                        startedAtMillis = startedAt
                    )
                )
            }

            try {
                val result = when (fmt) {
                    ExportFormatOption.PNG -> {
                        val captured = capturePreview?.invoke()
                            ?: throw IllegalStateException("Could not capture the current preview frame. Please try again.")
                        ProjectMediaExporter.exportCurrentFrameAsPng(
                            context = context,
                            project = project,
                            capturedPreview = captured,
                            onProgress = { upd ->
                                _uiState.update { cur ->
                                    cur.copy(
                                        exportProgress = upd.progress,
                                        exportState = ExportState.Running(
                                            format = fmt,
                                            progress = upd.progress,
                                            stageLabel = upd.stageLabel,
                                            detailLabel = upd.detailLabel,
                                            currentFrame = upd.currentFrame,
                                            totalFrames = upd.totalFrames,
                                            startedAtMillis = startedAt
                                        )
                                    )
                                }
                            }
                        )
                    }
                    ExportFormatOption.MP4 -> {
                        val fallbackBmp = runCatching { capturePreview?.invoke() }.getOrNull()
                        val frameW = if (previewFrameSize.width > 0) previewFrameSize.width else (fallbackBmp?.width ?: 720)
                        val frameH = if (previewFrameSize.height > 0) previewFrameSize.height else (fallbackBmp?.height ?: 1280)
                        ProjectMediaExporter.exportMp4Video(
                            context = context,
                            project = project,
                            previewFrameWidthPx = frameW,
                            previewFrameHeightPx = frameH,
                            fallbackPreviewBitmap = fallbackBmp,
                            hardwareProfile = st.hardwareProfile,
                            onProgress = { upd ->
                                _uiState.update { cur ->
                                    cur.copy(
                                        exportProgress = upd.progress,
                                        exportState = ExportState.Running(
                                            format = fmt,
                                            progress = upd.progress,
                                            stageLabel = upd.stageLabel,
                                            detailLabel = upd.detailLabel,
                                            currentFrame = upd.currentFrame,
                                            totalFrames = upd.totalFrames,
                                            startedAtMillis = startedAt
                                        )
                                    )
                                }
                            }
                        )
                    }
                    ExportFormatOption.AUDIO_ONLY -> {
                        ProjectMediaExporter.exportAudioOnly(
                            context = context,
                            project = project,
                            hardwareProfile = st.hardwareProfile,
                            onProgress = { upd ->
                                _uiState.update { cur ->
                                    cur.copy(
                                        exportProgress = upd.progress,
                                        exportState = ExportState.Running(
                                            format = fmt,
                                            progress = upd.progress,
                                            stageLabel = upd.stageLabel,
                                            detailLabel = upd.detailLabel,
                                            currentFrame = upd.currentFrame,
                                            totalFrames = upd.totalFrames,
                                            startedAtMillis = startedAt
                                        )
                                    )
                                }
                            }
                        )
                    }
                }

                val bgLabel = if (fmt == ExportFormatOption.AUDIO_ONLY) {
                    "Audio"
                } else {
                    when (project.canvasBackground.resolveForExport(fmt.historyFormat)) {
                        CanvasExportBackground.TRANSPARENT -> "Transparent"
                        CanvasExportBackground.SOLID_BLACK -> "Black"
                        CanvasExportBackground.SOLID_COLOR -> "Solid Color"
                        CanvasExportBackground.BLUR -> "Blur"
                        CanvasExportBackground.IMAGE -> "Image"
                    }
                }
                val entry = ExportHistoryEntry(
                    id = UUID.randomUUID().toString(),
                    projectName = project.name,
                    resolution = if (fmt == ExportFormatOption.AUDIO_ONLY) cfg.sampleRateLabel else cfg.resolutionLabel,
                    fps = if (fmt == ExportFormatOption.AUDIO_ONLY) 0 else cfg.frameRate,
                    format = fmt.historyFormat,
                    exportedAtMillis = System.currentTimeMillis(),
                    sizeMb = result.sizeMb,
                    backgroundMode = bgLabel
                )
                val nextExports = listOf(entry) + _uiState.value.exportHistory
                repository.saveExports(nextExports)

                _uiState.update {
                    it.copy(
                        isExporting = false,
                        activeExportFormat = null,
                        exportProgress = 1f,
                        exportHistory = nextExports,
                        exportMessage = "Saved to ${result.galleryFolder}",
                        exportState = ExportState.Success(
                            format = fmt,
                            uri = result.uri,
                            displayName = result.displayName,
                            galleryFolder = result.galleryFolder,
                            specSummary = result.specSummary,
                            fileSizeLabel = result.fileSizeLabel,
                            durationLabel = result.durationLabel,
                            mimeType = result.mimeType,
                            previewBitmap = result.previewBitmap
                        )
                    )
                }
                showToast("Saved to ${result.galleryFolder}")
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        activeExportFormat = null,
                        exportProgress = 0f,
                        exportMessage = e.message ?: "Export failed",
                        exportState = ExportState.Error(
                            format = fmt,
                            message = e.message ?: "Export failed. Please try again."
                        )
                    )
                }
            } finally {
                activeExportJob = null
            }
        }
    }

    fun runExport(resolution: String, fps: Int, format: String, estimatedMb: Float) {
        val mapped = when {
            format.contains("Audio", ignoreCase = true) -> ExportFormatOption.AUDIO_ONLY
            format.contains("PNG", ignoreCase = true) -> ExportFormatOption.PNG
            else -> ExportFormatOption.MP4
        }
        _uiState.update { it.copy(selectedExportFormat = mapped) }
        runUnifiedExport()
    }

    // ---- Helpers ----

    fun showToast(message: String) {
        _uiState.update { it.copy(statusToast = message) }
        viewModelScope.launch {
            delay(2200L)
            if (_uiState.value.statusToast == message) {
                _uiState.update { it.copy(statusToast = null) }
            }
        }
    }

    private fun updateActiveProject(pushUndo: Boolean, transform: (EditorProject) -> EditorProject) {
        val current = _uiState.value.activeProject ?: return
        if (pushUndo) historyService.pushSnapshot(current)
        val updated = transform(current).copy(modifiedAtMillis = System.currentTimeMillis())
        replaceProject(updated)
        refreshHistoryFlags()
        persistProjects()
    }

    private fun replaceProject(project: EditorProject) {
        _uiState.update { state ->
            state.copy(
                projects = state.projects.map { if (it.id == project.id) project else it },
                playback = state.playback.copy(durationUs = project.endingPointUs)
            )
        }
    }

    private fun persistProjects() {
        val snapshot = _uiState.value.projects
        viewModelScope.launch { repository.saveProjects(snapshot) }
    }
}
