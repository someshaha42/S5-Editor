package com.example.features.panels

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.export.ExportState
import com.example.core.export.ProjectMediaExporter
import com.example.core.model.AspectRatioPreset
import com.example.core.model.CanvasBackgroundMode
import com.example.core.model.CanvasBackgroundSettings
import com.example.core.model.ExportFormatOption
import com.example.core.model.ProjectExportConfig
import com.example.core.model.ProjectPanelMode
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

private val ScreenBgTop = Color(0xFF0E141F)
private val ScreenBgBottom = Color(0xFF090D15)
private val TopBarBg = Color(0xFF101724)
private val BottomBarBg = Color(0xFF111826)
private val SectionCardBg = Color(0xFF171F2E)
private val RowDivider = Color(0xFF253042)
private val InlineEditorBg = Color(0xFF121926)
private val ControlBg = Color(0xFF242F42)
private val CardBorder = Color(0xFF2E3B50)
private val AccentYellow = Color(0xFFFFD000)
private val AccentOrange = Color(0xFFFF6B00)
private val AccentGreen = Color(0xFF22C55E)
private val AccentRed = Color(0xFFEF4444)
private val TextLight = Color(0xFFF4F7FC)
private val TextDim = Color(0xFFB3C0D4)
private val TextMutedHex = Color(0xFF8392A8)
private val DarkOnYellow = Color(0xFF111827)

private enum class EditableSpecField {
    RESOLUTION,
    FRAME_RATE,
    VIDEO_BITRATE,
    AUDIO_BITRATE,
    SAMPLE_RATE
}

private data class BackgroundSwatchSpec(
    val id: String,
    val label: String,
    val hexText: String?,
    val mode: CanvasBackgroundMode,
    val colorArgb: Long?
)

private val BACKGROUND_SWATCHES = listOf(
    BackgroundSwatchSpec("black", "Pure Black", "#000000", CanvasBackgroundMode.SOLID_COLOR, CanvasBackgroundSettings.PURE_BLACK_ARGB),
    BackgroundSwatchSpec("white", "Pure White", "#FFFFFF", CanvasBackgroundMode.SOLID_COLOR, CanvasBackgroundSettings.PURE_WHITE_ARGB),
    BackgroundSwatchSpec("grey", "Light Grey", "#D9D9D9", CanvasBackgroundMode.SOLID_COLOR, CanvasBackgroundSettings.LIGHT_GREY_ARGB),
    BackgroundSwatchSpec("green", "Green", "#00B13E", CanvasBackgroundMode.SOLID_COLOR, CanvasBackgroundSettings.GREEN_ARGB),
    BackgroundSwatchSpec("blur", "Blur", null, CanvasBackgroundMode.BLUR, null)
)

/**
 * Full-screen native studio modal for Project Settings & Real Export.
 *
 * - In [ProjectPanelMode.CREATE_PROJECT]: hides export formats & Export button, shows Create Project.
 * - In [ProjectPanelMode.EDITOR_EXPORT]: live-updates canvas aspect ratio & background immediately,
 *   and transitions the ENTIRE screen into a dedicated Export Processing (0%–100%), Complete (with
 *   Gallery Open/Share actions), or Error view when Export is tapped.
 */
@Composable
fun ProjectSettingsExportPanel(
    mode: ProjectPanelMode,
    config: ProjectExportConfig,
    aspectRatio: AspectRatioPreset,
    customWidth: Int,
    customHeight: Int,
    canvasBackground: CanvasBackgroundSettings,
    selectedFormat: ExportFormatOption = ExportFormatOption.MP4,
    exportState: ExportState = ExportState.Idle,
    onUpdateConfig: (ProjectExportConfig) -> Unit,
    onSelectAspectRatio: (AspectRatioPreset) -> Unit,
    onApplyCustomAspectRatio: (Int, Int) -> Unit,
    onUpdateCanvasBackground: (CanvasBackgroundSettings) -> Unit,
    onSelectFormat: (ExportFormatOption) -> Unit = {},
    onExportClick: () -> Unit = {},
    onCancelExport: () -> Unit = {},
    onResetExportState: () -> Unit = {},
    onCreateProjectClick: () -> Unit = {},
    onExitToHome: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val activeScreenState = if (mode == ProjectPanelMode.EDITOR_EXPORT) exportState else ExportState.Idle

    val headerTitle = when (activeScreenState) {
        is ExportState.Running -> stringResource(R.string.export_processing_title)
        is ExportState.Success -> stringResource(R.string.export_complete_title)
        is ExportState.Error -> stringResource(R.string.export_error_title)
        ExportState.Idle -> {
            if (mode == ProjectPanelMode.CREATE_PROJECT) {
                stringResource(R.string.new_project)
            } else {
                stringResource(R.string.panel_settings_export_title)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(ScreenBgTop, ScreenBgBottom)))
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .imePadding()
            // Absorb taps so underlying editor canvas never receives stray events
            .clickable(enabled = true, onClick = {})
            .testTag("project_settings_export_panel")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Native Top App Bar
            Surface(
                color = TopBarBg,
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(58.dp)
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                when (activeScreenState) {
                                    is ExportState.Running -> onCancelExport()
                                    is ExportState.Success, is ExportState.Error -> onResetExportState()
                                    ExportState.Idle -> onDismiss()
                                }
                            },
                            modifier = Modifier.testTag("panel_back_button")
                        ) {
                            Icon(
                                imageVector = if (activeScreenState is ExportState.Idle) {
                                    Icons.Rounded.Close
                                } else {
                                    Icons.AutoMirrored.Rounded.ArrowBack
                                },
                                contentDescription = stringResource(R.string.cd_close),
                                tint = TextLight
                            )
                        }

                        Text(
                            text = headerTitle,
                            color = TextLight,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp)
                        )

                        if (mode == ProjectPanelMode.EDITOR_EXPORT &&
                            activeScreenState is ExportState.Idle &&
                            onExitToHome != null
                        ) {
                            Surface(
                                onClick = onExitToHome,
                                shape = RoundedCornerShape(10.dp),
                                color = ControlBg,
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .minimumInteractiveComponentSize()
                                    .testTag("panel_home_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Home,
                                        contentDescription = stringResource(R.string.panel_home),
                                        tint = TextLight,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.panel_home),
                                        color = TextLight,
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(RowDivider.copy(alpha = 0.7f))
                    )
                }
            }

            // Full-screen smooth view switching: Setup <-> Processing (0%–100%) <-> Saved <-> Error
            AnimatedContent(
                targetState = activeScreenState,
                transitionSpec = {
                    (fadeIn(tween(240)) + slideInHorizontally(tween(260)) { it / 12 }) togetherWith
                        (fadeOut(tween(180)) + slideOutHorizontally(tween(220)) { -it / 12 })
                },
                contentKey = { it::class },
                label = "export_screen_transition",
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) { currentState ->
                when (currentState) {
                    ExportState.Idle -> {
                        SettingsAndExportSetupContent(
                            mode = mode,
                            config = config,
                            aspectRatio = aspectRatio,
                            customWidth = customWidth,
                            customHeight = customHeight,
                            canvasBackground = canvasBackground,
                            selectedFormat = selectedFormat,
                            onUpdateConfig = onUpdateConfig,
                            onSelectAspectRatio = onSelectAspectRatio,
                            onApplyCustomAspectRatio = onApplyCustomAspectRatio,
                            onUpdateCanvasBackground = onUpdateCanvasBackground,
                            onSelectFormat = onSelectFormat,
                            onExportClick = onExportClick,
                            onCreateProjectClick = onCreateProjectClick
                        )
                    }
                    is ExportState.Running -> {
                        ExportProcessingScreen(
                            state = currentState,
                            onCancel = onCancelExport
                        )
                    }
                    is ExportState.Success -> {
                        ExportCompleteScreen(
                            state = currentState,
                            onOpenGallery = {
                                currentState.uri?.let { uri ->
                                    ProjectMediaExporter.openExportedMedia(context, uri, currentState.mimeType)
                                }
                            },
                            onShare = {
                                currentState.uri?.let { uri ->
                                    ProjectMediaExporter.shareExportedMedia(context, uri, currentState.mimeType)
                                }
                            },
                            onBackToSettings = onResetExportState,
                            onDone = {
                                onResetExportState()
                                onDismiss()
                            }
                        )
                    }
                    is ExportState.Error -> {
                        ExportErrorScreen(
                            state = currentState,
                            onBackToSettings = onResetExportState,
                            onRetry = onExportClick
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsAndExportSetupContent(
    mode: ProjectPanelMode,
    config: ProjectExportConfig,
    aspectRatio: AspectRatioPreset,
    customWidth: Int,
    customHeight: Int,
    canvasBackground: CanvasBackgroundSettings,
    selectedFormat: ExportFormatOption,
    onUpdateConfig: (ProjectExportConfig) -> Unit,
    onSelectAspectRatio: (AspectRatioPreset) -> Unit,
    onApplyCustomAspectRatio: (Int, Int) -> Unit,
    onUpdateCanvasBackground: (CanvasBackgroundSettings) -> Unit,
    onSelectFormat: (ExportFormatOption) -> Unit,
    onExportClick: () -> Unit,
    onCreateProjectClick: () -> Unit
) {
    var editingField by remember { mutableStateOf<EditableSpecField?>(null) }
    var customWidthText by remember(customWidth) {
        mutableStateOf(if (aspectRatio == AspectRatioPreset.CUSTOM) customWidth.toString() else "")
    }
    var customHeightText by remember(customHeight) {
        mutableStateOf(if (aspectRatio == AspectRatioPreset.CUSTOM) customHeight.toString() else "")
    }

    var resWText by remember(config.widthPx, editingField) { mutableStateOf(config.widthPx.toString()) }
    var resHText by remember(config.heightPx, editingField) { mutableStateOf(config.heightPx.toString()) }
    var fpsText by remember(config.frameRate, editingField) { mutableStateOf(config.frameRate.toString()) }
    var vBitrateText by remember(config.videoBitrateMbps, editingField) {
        mutableStateOf(
            if (config.videoBitrateMbps % 1f == 0f) config.videoBitrateMbps.toInt().toString()
            else String.format(Locale.US, "%.1f", config.videoBitrateMbps)
        )
    }
    var aBitrateText by remember(config.audioBitrateKbps, editingField) { mutableStateOf(config.audioBitrateKbps.toString()) }
    var sampleRateText by remember(config.sampleRateKhz, editingField) { mutableStateOf(config.sampleRateKhz.toString()) }

    LaunchedEffect(aspectRatio) {
        if (aspectRatio == AspectRatioPreset.CUSTOM && customWidthText.isBlank() && customHeightText.isBlank()) {
            customWidthText = customWidth.toString()
            customHeightText = customHeight.toString()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Scrollable Settings Body
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // SECTION 1: LOCKED DEFAULT TECHNICAL SPECS (8 rows)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeaderLabel("Output Specifications")
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(SectionCardBg)
                            .border(1.dp, CardBorder.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                    ) {
                        // 1. Resolution (Pencil + Reset)
                        SpecRow(
                            leadingIcon = {
                                Icon(Icons.Rounded.AspectRatio, null, tint = TextLight, modifier = Modifier.size(19.dp))
                            },
                            label = "Resolution",
                            value = config.resolutionLabel,
                            isEditable = true,
                            isModified = config.widthPx != ProjectExportConfig.DEFAULT_WIDTH_PX ||
                                config.heightPx != ProjectExportConfig.DEFAULT_HEIGHT_PX,
                            isEditing = editingField == EditableSpecField.RESOLUTION,
                            editTag = "spec_edit_resolution",
                            resetTag = "spec_reset_resolution",
                            onToggleEdit = {
                                editingField = if (editingField == EditableSpecField.RESOLUTION) null else EditableSpecField.RESOLUTION
                            },
                            onReset = {
                                onUpdateConfig(
                                    config.copy(
                                        widthPx = ProjectExportConfig.DEFAULT_WIDTH_PX,
                                        heightPx = ProjectExportConfig.DEFAULT_HEIGHT_PX
                                    )
                                )
                                if (editingField == EditableSpecField.RESOLUTION) editingField = null
                            }
                        )
                        AnimatedVisibility(
                            visible = editingField == EditableSpecField.RESOLUTION,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(InlineEditorBg)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf(
                                        Triple("720p", 1280, 720),
                                        Triple("1080p", 1920, 1080),
                                        Triple("1440p", 2560, 1440),
                                        Triple("4K", 3840, 2160)
                                    ).forEach { (label, w, h) ->
                                        val sel = config.widthPx == w && config.heightPx == h
                                        InlineOptionChip(label, sel) {
                                            onUpdateConfig(config.copy(widthPx = w, heightPx = h))
                                            editingField = null
                                        }
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CompactNumberField(
                                        value = resWText,
                                        onValueChange = { resWText = it.filter(Char::isDigit).take(4) },
                                        placeholder = "W",
                                        modifier = Modifier.weight(1f),
                                        testTag = "res_width_input"
                                    )
                                    Text("×", color = TextDim, fontSize = 14.sp)
                                    CompactNumberField(
                                        value = resHText,
                                        onValueChange = { resHText = it.filter(Char::isDigit).take(4) },
                                        placeholder = "H",
                                        modifier = Modifier.weight(1f),
                                        testTag = "res_height_input"
                                    )
                                    SmallRoundAction(
                                        icon = Icons.Rounded.Check,
                                        contentDescription = "Apply resolution",
                                        bg = AccentYellow,
                                        tint = DarkOnYellow,
                                        testTag = "res_apply_btn"
                                    ) {
                                        val w = resWText.toIntOrNull()?.coerceIn(144, 3840) ?: config.widthPx
                                        val h = resHText.toIntOrNull()?.coerceIn(144, 3840) ?: config.heightPx
                                        onUpdateConfig(config.copy(widthPx = w, heightPx = h))
                                        editingField = null
                                    }
                                }
                            }
                        }
                        HorizontalHairline()

                        // 2. Frame Rate (Pencil + Reset)
                        SpecRow(
                            leadingIcon = { FpsBadgeIcon() },
                            label = "Frame Rate",
                            value = config.frameRateLabel,
                            isEditable = true,
                            isModified = config.frameRate != ProjectExportConfig.DEFAULT_FRAME_RATE,
                            isEditing = editingField == EditableSpecField.FRAME_RATE,
                            editTag = "spec_edit_fps",
                            resetTag = "spec_reset_fps",
                            onToggleEdit = {
                                editingField = if (editingField == EditableSpecField.FRAME_RATE) null else EditableSpecField.FRAME_RATE
                            },
                            onReset = {
                                onUpdateConfig(config.copy(frameRate = ProjectExportConfig.DEFAULT_FRAME_RATE))
                                if (editingField == EditableSpecField.FRAME_RATE) editingField = null
                            }
                        )
                        AnimatedVisibility(
                            visible = editingField == EditableSpecField.FRAME_RATE,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(InlineEditorBg)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf(24, 30, 50, 60).forEach { fps ->
                                        InlineOptionChip("$fps FPS", config.frameRate == fps) {
                                            onUpdateConfig(config.copy(frameRate = fps))
                                            editingField = null
                                        }
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CompactNumberField(
                                        value = fpsText,
                                        onValueChange = { fpsText = it.filter(Char::isDigit).take(3) },
                                        placeholder = "FPS",
                                        modifier = Modifier.weight(1f),
                                        testTag = "fps_input"
                                    )
                                    SmallRoundAction(
                                        icon = Icons.Rounded.Check,
                                        contentDescription = "Apply FPS",
                                        bg = AccentYellow,
                                        tint = DarkOnYellow,
                                        testTag = "fps_apply_btn"
                                    ) {
                                        val fps = fpsText.toIntOrNull()?.coerceIn(15, 60) ?: config.frameRate
                                        onUpdateConfig(config.copy(frameRate = fps))
                                        editingField = null
                                    }
                                }
                            }
                        }
                        HorizontalHairline()

                        // 3. Video Bitrate (Pencil + Reset)
                        SpecRow(
                            leadingIcon = {
                                Icon(Icons.Outlined.PlayArrow, null, tint = TextLight, modifier = Modifier.size(20.dp))
                            },
                            label = "Video Bitrate",
                            value = config.videoBitrateLabel,
                            isEditable = true,
                            isModified = kotlin.math.abs(config.videoBitrateMbps - ProjectExportConfig.DEFAULT_VIDEO_BITRATE_MBPS) > 0.01f,
                            isEditing = editingField == EditableSpecField.VIDEO_BITRATE,
                            editTag = "spec_edit_vbitrate",
                            resetTag = "spec_reset_vbitrate",
                            onToggleEdit = {
                                editingField = if (editingField == EditableSpecField.VIDEO_BITRATE) null else EditableSpecField.VIDEO_BITRATE
                            },
                            onReset = {
                                onUpdateConfig(config.copy(videoBitrateMbps = ProjectExportConfig.DEFAULT_VIDEO_BITRATE_MBPS))
                                if (editingField == EditableSpecField.VIDEO_BITRATE) editingField = null
                            }
                        )
                        AnimatedVisibility(
                            visible = editingField == EditableSpecField.VIDEO_BITRATE,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(InlineEditorBg)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf(4f, 7.5f, 12f, 20f).forEach { mbps ->
                                        val lbl = if (mbps % 1f == 0f) "${mbps.toInt()} Mbps" else "$mbps Mbps"
                                        InlineOptionChip(lbl, kotlin.math.abs(config.videoBitrateMbps - mbps) < 0.05f) {
                                            onUpdateConfig(config.copy(videoBitrateMbps = mbps))
                                            editingField = null
                                        }
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CompactNumberField(
                                        value = vBitrateText,
                                        onValueChange = { ch -> vBitrateText = ch.filter { it.isDigit() || it == '.' }.take(5) },
                                        placeholder = "Mbps",
                                        isDecimal = true,
                                        modifier = Modifier.weight(1f),
                                        testTag = "vbitrate_input"
                                    )
                                    SmallRoundAction(
                                        icon = Icons.Rounded.Check,
                                        contentDescription = "Apply video bitrate",
                                        bg = AccentYellow,
                                        tint = DarkOnYellow,
                                        testTag = "vbitrate_apply_btn"
                                    ) {
                                        val mbps = vBitrateText.toFloatOrNull()?.coerceIn(1f, 40f) ?: config.videoBitrateMbps
                                        onUpdateConfig(config.copy(videoBitrateMbps = mbps))
                                        editingField = null
                                    }
                                }
                            }
                        }
                        HorizontalHairline()

                        // 4. Container (Locked)
                        SpecRow(
                            leadingIcon = {
                                Icon(Icons.Rounded.VideoFile, null, tint = TextLight, modifier = Modifier.size(18.dp))
                            },
                            label = "Container",
                            value = config.container,
                            isEditable = false
                        )
                        HorizontalHairline()

                        // 5. Audio Codec (Locked)
                        SpecRow(
                            leadingIcon = {
                                Icon(Icons.Rounded.VolumeUp, null, tint = TextLight, modifier = Modifier.size(19.dp))
                            },
                            label = "Audio Codec",
                            value = config.audioCodec,
                            isEditable = false
                        )
                        HorizontalHairline()

                        // 6. Audio Bitrate (Pencil + Reset)
                        SpecRow(
                            leadingIcon = {
                                Icon(Icons.Rounded.GraphicEq, null, tint = TextLight, modifier = Modifier.size(18.dp))
                            },
                            label = "Audio Bitrate",
                            value = config.audioBitrateLabel,
                            isEditable = true,
                            isModified = config.audioBitrateKbps != ProjectExportConfig.DEFAULT_AUDIO_BITRATE_KBPS,
                            isEditing = editingField == EditableSpecField.AUDIO_BITRATE,
                            editTag = "spec_edit_abitrate",
                            resetTag = "spec_reset_abitrate",
                            onToggleEdit = {
                                editingField = if (editingField == EditableSpecField.AUDIO_BITRATE) null else EditableSpecField.AUDIO_BITRATE
                            },
                            onReset = {
                                onUpdateConfig(config.copy(audioBitrateKbps = ProjectExportConfig.DEFAULT_AUDIO_BITRATE_KBPS))
                                if (editingField == EditableSpecField.AUDIO_BITRATE) editingField = null
                            }
                        )
                        AnimatedVisibility(
                            visible = editingField == EditableSpecField.AUDIO_BITRATE,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(InlineEditorBg)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf(128, 192, 256, 320).forEach { kbps ->
                                        InlineOptionChip("$kbps kbps", config.audioBitrateKbps == kbps) {
                                            onUpdateConfig(config.copy(audioBitrateKbps = kbps))
                                            editingField = null
                                        }
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CompactNumberField(
                                        value = aBitrateText,
                                        onValueChange = { aBitrateText = it.filter(Char::isDigit).take(4) },
                                        placeholder = "kbps",
                                        modifier = Modifier.weight(1f),
                                        testTag = "abitrate_input"
                                    )
                                    SmallRoundAction(
                                        icon = Icons.Rounded.Check,
                                        contentDescription = "Apply audio bitrate",
                                        bg = AccentYellow,
                                        tint = DarkOnYellow,
                                        testTag = "abitrate_apply_btn"
                                    ) {
                                        val kbps = aBitrateText.toIntOrNull()?.coerceIn(64, 320) ?: config.audioBitrateKbps
                                        onUpdateConfig(config.copy(audioBitrateKbps = kbps))
                                        editingField = null
                                    }
                                }
                            }
                        }
                        HorizontalHairline()

                        // 7. Sample Rate (Pencil + Reset)
                        SpecRow(
                            leadingIcon = {
                                Icon(Icons.Rounded.GraphicEq, null, tint = TextLight, modifier = Modifier.size(18.dp))
                            },
                            label = "Sample Rate",
                            value = config.sampleRateLabel,
                            isEditable = true,
                            isModified = config.sampleRateKhz != ProjectExportConfig.DEFAULT_SAMPLE_RATE_KHZ,
                            isEditing = editingField == EditableSpecField.SAMPLE_RATE,
                            editTag = "spec_edit_samplerate",
                            resetTag = "spec_reset_samplerate",
                            onToggleEdit = {
                                editingField = if (editingField == EditableSpecField.SAMPLE_RATE) null else EditableSpecField.SAMPLE_RATE
                            },
                            onReset = {
                                onUpdateConfig(config.copy(sampleRateKhz = ProjectExportConfig.DEFAULT_SAMPLE_RATE_KHZ))
                                if (editingField == EditableSpecField.SAMPLE_RATE) editingField = null
                            }
                        )
                        AnimatedVisibility(
                            visible = editingField == EditableSpecField.SAMPLE_RATE,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(InlineEditorBg)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(44, 48).forEach { khz ->
                                        InlineOptionChip("$khz kHz", config.sampleRateKhz == khz) {
                                            onUpdateConfig(config.copy(sampleRateKhz = khz))
                                            editingField = null
                                        }
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CompactNumberField(
                                        value = sampleRateText,
                                        onValueChange = { sampleRateText = it.filter(Char::isDigit).take(3) },
                                        placeholder = "kHz",
                                        modifier = Modifier.weight(1f),
                                        testTag = "samplerate_input"
                                    )
                                    SmallRoundAction(
                                        icon = Icons.Rounded.Check,
                                        contentDescription = "Apply sample rate",
                                        bg = AccentYellow,
                                        tint = DarkOnYellow,
                                        testTag = "samplerate_apply_btn"
                                    ) {
                                        val khz = sampleRateText.toIntOrNull()?.coerceIn(16, 48) ?: config.sampleRateKhz
                                        onUpdateConfig(config.copy(sampleRateKhz = khz))
                                        editingField = null
                                    }
                                }
                            }
                        }
                        HorizontalHairline()

                        // 8. Audio Channels (Locked)
                        SpecRow(
                            leadingIcon = {
                                Icon(Icons.Rounded.MusicNote, null, tint = TextLight, modifier = Modifier.size(18.dp))
                            },
                            label = "Audio Channels",
                            value = config.audioChannels,
                            isEditable = false
                        )
                    }
                }

                // SECTION 2: ASPECT RATIO (Default: 9:16)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(SectionCardBg)
                        .border(1.dp, CardBorder.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SectionHeaderLabel(stringResource(R.string.panel_aspect_ratio))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val presets = listOf(
                            AspectRatioPreset.ORIGINAL to "Original",
                            AspectRatioPreset.RATIO_9_16 to "9:16",
                            AspectRatioPreset.RATIO_16_9 to "16:9",
                            AspectRatioPreset.RATIO_4_5 to "4:5",
                            AspectRatioPreset.CUSTOM to "Custom"
                        )
                        presets.forEach { (preset, label) ->
                            AspectRatioCard(
                                preset = preset,
                                label = label,
                                selected = aspectRatio == preset,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    onSelectAspectRatio(preset)
                                    if (preset == AspectRatioPreset.CUSTOM &&
                                        customWidthText.isBlank() &&
                                        customHeightText.isBlank()
                                    ) {
                                        customWidthText = customWidth.toString()
                                        customHeightText = customHeight.toString()
                                    }
                                }
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = aspectRatio == AspectRatioPreset.CUSTOM,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Width", color = TextDim, fontFamily = InterFont, fontSize = 12.sp)
                            CompactNumberField(
                                value = customWidthText,
                                onValueChange = { customWidthText = it.filter(Char::isDigit).take(4) },
                                placeholder = "1080",
                                modifier = Modifier.weight(1f),
                                testTag = "custom_aspect_width_input"
                            )
                            Text("×", color = TextDim, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Text("Height", color = TextDim, fontFamily = InterFont, fontSize = 12.sp)
                            CompactNumberField(
                                value = customHeightText,
                                onValueChange = { customHeightText = it.filter(Char::isDigit).take(4) },
                                placeholder = "1920",
                                modifier = Modifier.weight(1f),
                                testTag = "custom_aspect_height_input"
                            )
                            SmallRoundAction(
                                icon = Icons.Rounded.Check,
                                contentDescription = "Apply custom aspect ratio",
                                bg = AccentYellow,
                                tint = DarkOnYellow,
                                testTag = "custom_aspect_apply_btn"
                            ) {
                                val w = customWidthText.toIntOrNull()?.coerceIn(100, 7680) ?: customWidth
                                val h = customHeightText.toIntOrNull()?.coerceIn(100, 7680) ?: customHeight
                                onApplyCustomAspectRatio(w, h)
                            }
                            SmallRoundAction(
                                icon = Icons.Rounded.Refresh,
                                contentDescription = "Reset aspect ratio",
                                bg = ControlBg,
                                tint = TextLight,
                                testTag = "custom_aspect_reset_btn"
                            ) {
                                customWidthText = "1080"
                                customHeightText = "1920"
                                onSelectAspectRatio(AspectRatioPreset.RATIO_9_16)
                            }
                        }
                    }
                }

                // SECTION 3: CANVAS BACKGROUND (Default: Light Grey #D9D9D9)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(SectionCardBg)
                        .border(1.dp, CardBorder.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SectionHeaderLabel(stringResource(R.string.panel_canvas_background))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BACKGROUND_SWATCHES.forEach { swatch ->
                            val isSelected = when (swatch.mode) {
                                CanvasBackgroundMode.BLUR -> canvasBackground.mode == CanvasBackgroundMode.BLUR
                                CanvasBackgroundMode.SOLID_COLOR ->
                                    canvasBackground.mode == CanvasBackgroundMode.SOLID_COLOR &&
                                        (canvasBackground.colorArgb and 0xFFFFFFFFL) == ((swatch.colorArgb ?: 0L) and 0xFFFFFFFFL)
                                else -> false
                            }
                            BackgroundSwatchItem(
                                swatch = swatch,
                                selected = isSelected,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (swatch.mode == CanvasBackgroundMode.BLUR) {
                                        onUpdateCanvasBackground(
                                            canvasBackground.copy(
                                                mode = CanvasBackgroundMode.BLUR,
                                                blurIntensity = canvasBackground.blurIntensity.coerceIn(0f, 1f)
                                            )
                                        )
                                    } else {
                                        onUpdateCanvasBackground(
                                            canvasBackground.copy(
                                                mode = CanvasBackgroundMode.SOLID_COLOR,
                                                colorArgb = swatch.colorArgb ?: CanvasBackgroundSettings.LIGHT_GREY_ARGB
                                            )
                                        )
                                    }
                                }
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = canvasBackground.mode == CanvasBackgroundMode.BLUR,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.panel_intensity),
                                    color = TextLight,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = "${(canvasBackground.blurIntensity.coerceIn(0f, 1f) * 100f).roundToInt()}%",
                                    color = AccentYellow,
                                    fontFamily = JetBrainsMonoFont,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                            CheckeredIntensitySlider(
                                value = canvasBackground.blurIntensity.coerceIn(0f, 1f),
                                onValueChange = { next ->
                                    val level = (next * 4f).roundToInt().coerceIn(0, 4)
                                    onUpdateCanvasBackground(
                                        canvasBackground.copy(
                                            mode = CanvasBackgroundMode.BLUR,
                                            blurIntensity = next,
                                            blurLevel = level
                                        )
                                    )
                                }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
            }
        }

        // Fixed Bottom Action Bar (clean native separation!)
        Surface(
            color = BottomBarBg,
            shadowElevation = 8.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(RowDivider)
                )
                Column(
                    modifier = Modifier
                        .widthIn(max = 560.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (mode == ProjectPanelMode.EDITOR_EXPORT) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ExportFormatPill(
                                option = ExportFormatOption.AUDIO_ONLY,
                                title = "Audio only",
                                subtitle = "(${config.audioCodec})",
                                showVideoIcon = false,
                                selected = selectedFormat == ExportFormatOption.AUDIO_ONLY,
                                modifier = Modifier.weight(1f),
                                onClick = { onSelectFormat(ExportFormatOption.AUDIO_ONLY) }
                            )
                            ExportFormatPill(
                                option = ExportFormatOption.MP4,
                                title = "MP4",
                                subtitle = null,
                                showVideoIcon = true,
                                selected = selectedFormat == ExportFormatOption.MP4,
                                modifier = Modifier.weight(1f),
                                onClick = { onSelectFormat(ExportFormatOption.MP4) }
                            )
                            ExportFormatPill(
                                option = ExportFormatOption.PNG,
                                title = "Save as Png",
                                subtitle = "(current preview)",
                                showVideoIcon = false,
                                selected = selectedFormat == ExportFormatOption.PNG,
                                modifier = Modifier.weight(1.15f),
                                onClick = { onSelectFormat(ExportFormatOption.PNG) }
                            )
                        }

                        Button(
                            onClick = onExportClick,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AccentOrange,
                                contentColor = TextLight
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("panel_export_submit_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Upload,
                                contentDescription = null,
                                tint = TextLight,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = when (selectedFormat) {
                                    ExportFormatOption.AUDIO_ONLY -> "Export Audio"
                                    ExportFormatOption.MP4 -> "Export MP4"
                                    ExportFormatOption.PNG -> "Save Current Frame PNG"
                                },
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = TextLight
                            )
                        }
                    } else {
                        // CREATE_PROJECT mode: hides format pills & Export button!
                        Button(
                            onClick = onCreateProjectClick,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AccentOrange,
                                contentColor = TextLight
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("panel_create_project_submit_button")
                        ) {
                            Text(
                                text = stringResource(R.string.panel_create_project),
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = TextLight
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExportProcessingScreen(
    state: ExportState.Running,
    onCancel: () -> Unit
) {
    val animatedProgress by animateFloatAsState(
        targetValue = state.progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
        label = "export_ring_progress"
    )
    var elapsedSeconds by remember(state.startedAtMillis) { mutableLongStateOf(0L) }
    LaunchedEffect(state.startedAtMillis) {
        while (true) {
            elapsedSeconds = ((System.currentTimeMillis() - state.startedAtMillis) / 1000L).coerceAtLeast(0L)
            delay(500L)
        }
    }
    val percentInt = (animatedProgress * 100f).roundToInt().coerceIn(0, 100)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 20.dp)
            .testTag("export_processing_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Format badge chip
        Surface(
            shape = RoundedCornerShape(50),
            color = SectionCardBg,
            modifier = Modifier.border(1.dp, CardBorder, RoundedCornerShape(50))
        ) {
            Text(
                text = when (state.format) {
                    ExportFormatOption.PNG -> "PNG · CURRENT PREVIEW"
                    ExportFormatOption.MP4 -> "MP4 · H.264 VIDEO"
                    ExportFormatOption.AUDIO_ONLY -> "AAC-LC · AUDIO ONLY"
                },
                color = AccentYellow,
                fontFamily = JetBrainsMonoFont,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
            )
        }

        // Giant circular 0% -> 100% progress ring
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            Box(
                modifier = Modifier.size(216.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeW = 14.dp.toPx()
                    val inset = strokeW * 0.5f
                    val arcSize = Size(size.width - strokeW, size.height - strokeW)
                    val topLeft = Offset(inset, inset)
                    drawArc(
                        color = ControlBg,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                    )
                    drawArc(
                        brush = Brush.sweepGradient(
                            0.0f to AccentOrange,
                            0.55f to AccentYellow,
                            1.0f to AccentOrange
                        ),
                        startAngle = -90f,
                        sweepAngle = animatedProgress * 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "$percentInt%",
                        color = TextLight,
                        fontFamily = JetBrainsMonoFont,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 44.sp,
                        modifier = Modifier.testTag("export_progress_percent")
                    )
                    Text(
                        text = String.format(Locale.US, "%02d:%02d elapsed", elapsedSeconds / 60L, elapsedSeconds % 60L),
                        color = TextMutedHex,
                        fontFamily = JetBrainsMonoFont,
                        fontSize = 12.sp
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = state.stageLabel,
                    color = TextLight,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = state.detailLabel,
                    color = TextDim,
                    fontFamily = InterFont,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
            }

            Column(
                modifier = Modifier
                    .widthIn(max = 360.dp)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    color = AccentYellow,
                    trackColor = ControlBg,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(4.dp))
                )
                if (state.totalFrames > 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Frame ${state.currentFrame} / ${state.totalFrames}",
                            color = TextMutedHex,
                            fontFamily = JetBrainsMonoFont,
                            fontSize = 11.sp
                        )
                        Text(
                            text = "$percentInt% complete",
                            color = AccentYellow,
                            fontFamily = JetBrainsMonoFont,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Saving directly to your device Gallery. Keep the app open.",
                color = TextMutedHex,
                fontFamily = InterFont,
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )
            OutlinedButton(
                onClick = onCancel,
                shape = RoundedCornerShape(14.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, CardBorder),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = TextLight),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("export_cancel_button")
            ) {
                Text(
                    text = stringResource(R.string.export_cancel),
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
            }
        }
    }
}

@Composable
private fun ExportCompleteScreen(
    state: ExportState.Success,
    onOpenGallery: () -> Unit,
    onShare: () -> Unit,
    onBackToSettings: () -> Unit,
    onDone: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp)
            .testTag("export_complete_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Preview card (real PNG/MP4 frame or rich audio icon)
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.68f)
                    .height(210.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(SectionCardBg)
                    .border(1.5.dp, AccentGreen.copy(alpha = 0.65f), RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center
            ) {
                val bmp = state.previewBitmap
                if (bmp != null && !bmp.isRecycled) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = state.displayName,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AudioFile,
                            contentDescription = null,
                            tint = AccentYellow,
                            modifier = Modifier.size(56.dp)
                        )
                        Text(
                            text = "AAC-LC Audio Ready",
                            color = TextDim,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .clip(CircleShape)
                        .background(ScreenBgTop.copy(alpha = 0.85f))
                        .padding(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Saved",
                        tint = AccentGreen,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.export_complete_title),
                    color = TextLight,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 22.sp
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = AccentGreen.copy(alpha = 0.14f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            tint = AccentGreen,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = state.galleryFolder,
                            color = AccentGreen,
                            fontFamily = JetBrainsMonoFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            // Summary table
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(SectionCardBg)
                    .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SummaryKeyValue("File", state.displayName)
                HorizontalHairline()
                SummaryKeyValue("Format", state.specSummary)
                HorizontalHairline()
                SummaryKeyValue("Size", state.fileSizeLabel)
                if (state.durationLabel != null) {
                    HorizontalHairline()
                    SummaryKeyValue("Duration", state.durationLabel)
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        Column(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (state.uri != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenGallery,
                        shape = RoundedCornerShape(14.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, CardBorder),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextLight),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("export_open_gallery_button")
                    ) {
                        Icon(Icons.Rounded.OpenInNew, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.export_open_gallery), fontFamily = InterFont, fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = onShare,
                        shape = RoundedCornerShape(14.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, CardBorder),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextLight),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("export_share_button")
                    ) {
                        Icon(Icons.Rounded.Share, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.export_share), fontFamily = InterFont, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Button(
                onClick = onDone,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentOrange,
                    contentColor = TextLight
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("export_done_button")
            ) {
                Text(
                    text = stringResource(R.string.done_action),
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onBackToSettings)
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Export another format",
                    color = TextDim,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp
                )
            }
        }
    }
}

@Composable
private fun ExportErrorScreen(
    state: ExportState.Error,
    onBackToSettings: () -> Unit,
    onRetry: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 32.dp)
            .testTag("export_error_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(84.dp)
                .clip(CircleShape)
                .background(AccentRed.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = AccentRed,
                modifier = Modifier.size(44.dp)
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = stringResource(R.string.export_error_title),
            color = TextLight,
            fontFamily = InterFont,
            fontWeight = FontWeight.Bold,
            fontSize = 21.sp
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = state.message,
            color = TextDim,
            fontFamily = InterFont,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 380.dp)
        )
        Spacer(Modifier.height(28.dp))
        Column(
            modifier = Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onRetry,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AccentOrange, contentColor = TextLight),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("export_retry_button")
            ) {
                Text(stringResource(R.string.export_retry), fontFamily = InterFont, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = onBackToSettings,
                shape = RoundedCornerShape(14.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, CardBorder),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = TextLight),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("export_back_settings_button")
            ) {
                Text(stringResource(R.string.export_back_settings), fontFamily = InterFont, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun SummaryKeyValue(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = label,
            color = TextMutedHex,
            fontFamily = InterFont,
            fontWeight = FontWeight.Medium,
            fontSize = 12.5.sp
        )
        Text(
            text = value,
            color = TextLight,
            fontFamily = JetBrainsMonoFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.5.sp,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun SectionHeaderLabel(text: String) {
    Text(
        text = text,
        color = TextLight,
        fontFamily = InterFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.5.sp
    )
}

@Composable
private fun SpecRow(
    leadingIcon: @Composable () -> Unit,
    label: String,
    value: String,
    isEditable: Boolean,
    isModified: Boolean = false,
    isEditing: Boolean = false,
    editTag: String = "",
    resetTag: String = "",
    onToggleEdit: () -> Unit = {},
    onReset: () -> Unit = {}
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .padding(start = 14.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(26.dp),
            contentAlignment = Alignment.Center
        ) {
            leadingIcon()
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            color = TextDim,
            fontFamily = InterFont,
            fontWeight = FontWeight.Medium,
            fontSize = 13.5.sp,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            color = if (isModified) AccentYellow else TextLight,
            fontFamily = InterFont,
            fontWeight = FontWeight.Bold,
            fontSize = 14.5.sp,
            maxLines = 1
        )
        if (isEditable) {
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(if (isEditing) AccentYellow else ControlBg)
                    .clickable(onClick = onToggleEdit)
                    .testTag(editTag),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = "Edit $label",
                    tint = if (isEditing) DarkOnYellow else TextLight,
                    modifier = Modifier.size(15.dp)
                )
            }
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(ControlBg)
                    .clickable(onClick = onReset)
                    .testTag(resetTag),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Reset $label to default",
                    tint = if (isModified) AccentYellow else TextLight,
                    modifier = Modifier.size(16.dp)
                )
            }
        } else {
            Spacer(Modifier.width(86.dp))
        }
    }
}

@Composable
private fun FpsBadgeIcon() {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .border(1.3.dp, TextLight, RoundedCornerShape(4.dp))
            .padding(horizontal = 3.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "FPS",
            color = TextLight,
            fontFamily = JetBrainsMonoFont,
            fontWeight = FontWeight.Bold,
            fontSize = 7.sp,
            lineHeight = 8.sp
        )
    }
}

@Composable
private fun HorizontalHairline() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(RowDivider)
    )
}

@Composable
private fun InlineOptionChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) AccentYellow else ControlBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) DarkOnYellow else TextLight,
            fontFamily = JetBrainsMonoFont,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            fontSize = 11.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun CompactNumberField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    testTag: String,
    isDecimal: Boolean = false
) {
    Box(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(SectionCardBg)
            .border(1.dp, CardBorder, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                color = TextMutedHex,
                fontFamily = JetBrainsMonoFont,
                fontSize = 12.sp
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(
                color = TextLight,
                fontFamily = JetBrainsMonoFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp
            ),
            cursorBrush = SolidColor(AccentYellow),
            keyboardOptions = KeyboardOptions(
                keyboardType = if (isDecimal) KeyboardType.Decimal else KeyboardType.Number
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag)
        )
    }
}

@Composable
private fun SmallRoundAction(
    icon: ImageVector,
    contentDescription: String,
    bg: Color,
    tint: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(32.dp)
            .clip(CircleShape)
            .background(bg)
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun AspectRatioCard(
    preset: AspectRatioPreset,
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bg = if (selected) AccentYellow else ControlBg.copy(alpha = 0.72f)
    val fg = if (selected) DarkOnYellow else TextLight
    val border = if (selected) AccentYellow else CardBorder
    Column(
        modifier = modifier
            .height(66.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.2.dp, border, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 2.dp)
            .testTag("aspect_card_${preset.name.lowercase()}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            when (preset) {
                AspectRatioPreset.ORIGINAL -> Icon(
                    imageVector = Icons.Outlined.Image,
                    contentDescription = label,
                    tint = fg,
                    modifier = Modifier.size(22.dp)
                )
                AspectRatioPreset.RATIO_9_16 -> Box(
                    modifier = Modifier
                        .size(width = 13.dp, height = 22.dp)
                        .border(1.7.dp, fg, RoundedCornerShape(2.dp))
                )
                AspectRatioPreset.RATIO_16_9 -> Box(
                    modifier = Modifier
                        .size(width = 24.dp, height = 14.dp)
                        .border(1.7.dp, fg, RoundedCornerShape(2.dp))
                )
                AspectRatioPreset.RATIO_4_5 -> Box(
                    modifier = Modifier
                        .size(width = 17.dp, height = 21.dp)
                        .border(1.7.dp, fg, RoundedCornerShape(2.dp))
                )
                AspectRatioPreset.CUSTOM -> Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = label,
                    tint = fg,
                    modifier = Modifier.size(20.dp)
                )
                else -> Unit
            }
        }
        Text(
            text = label,
            color = fg,
            fontFamily = InterFont,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            fontSize = 11.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun BackgroundSwatchItem(
    swatch: BackgroundSwatchSpec,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp)
            .testTag("bg_swatch_${swatch.id}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .then(
                    if (selected) {
                        Modifier
                            .border(2.2.dp, AccentYellow, RoundedCornerShape(12.dp))
                            .padding(3.dp)
                    } else {
                        Modifier.border(1.dp, CardBorder, RoundedCornerShape(12.dp))
                    }
                )
                .clip(RoundedCornerShape(9.dp))
        ) {
            if (swatch.mode == CanvasBackgroundMode.BLUR) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFFFFFFFF), Color(0xFF9EA6B3)),
                            center = Offset(size.width * 0.25f, size.height * 0.25f),
                            radius = size.width * 0.9f
                        )
                    )
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFF1E88E5), Color.Transparent),
                            center = Offset(size.width * 0.2f, size.height * 0.85f),
                            radius = size.width * 0.7f
                        )
                    )
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFF66BB6A), Color.Transparent),
                            center = Offset(size.width * 0.5f, size.height * 0.8f),
                            radius = size.width * 0.65f
                        )
                    )
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFFFFEE58), Color.Transparent),
                            center = Offset(size.width * 0.85f, size.height * 0.85f),
                            radius = size.width * 0.6f
                        )
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(swatch.colorArgb ?: CanvasBackgroundSettings.LIGHT_GREY_ARGB))
                )
            }
        }
        Text(
            text = swatch.label,
            color = if (selected) AccentYellow else TextLight,
            fontFamily = InterFont,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            fontSize = 10.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = swatch.hexText ?: " ",
            color = TextMutedHex,
            fontFamily = JetBrainsMonoFont,
            fontSize = 8.5.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun CheckeredIntensitySlider(
    value: Float,
    onValueChange: (Float) -> Unit
) {
    val clamped = value.coerceIn(0f, 1f)
    var widthPx by remember { mutableStateOf(1f) }
    val thumbRadiusDp = 12.dp
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                    onValueChange(frac)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val frac = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                    onValueChange(frac)
                }
            }
            .testTag("blur_intensity_slider"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
        ) {
            val trackH = 14.dp.toPx()
            val trackTop = (size.height - trackH) / 2f
            val r = trackH / 2f

            // Checkered track
            val tile = trackH / 2f
            val cols = ceil(size.width / tile).toInt()
            for (row in 0..1) {
                for (col in 0 until cols) {
                    val isDark = (row + col) % 2 == 0
                    val x = col * tile
                    val y = trackTop + row * tile
                    val w = (size.width - x).coerceAtMost(tile)
                    if (w > 0f) {
                        drawRect(
                            color = if (isDark) Color(0xFF5D6777) else Color(0xFFC8CFD8),
                            topLeft = Offset(x, y),
                            size = Size(w, tile)
                        )
                    }
                }
            }
            // Active subtle tint on left
            drawRoundRect(
                color = AccentYellow.copy(alpha = 0.25f),
                topLeft = Offset(0f, trackTop),
                size = Size((size.width * clamped).coerceAtLeast(0f), trackH),
                cornerRadius = CornerRadius(r, r)
            )
            // Outer border
            drawRoundRect(
                color = CardBorder,
                topLeft = Offset(0f, trackTop),
                size = Size(size.width, trackH),
                cornerRadius = CornerRadius(r, r),
                style = Stroke(width = 1.dp.toPx())
            )
            // White circular thumb
            val thumbR = thumbRadiusDp.toPx()
            val usableW = (size.width - thumbR * 2f).coerceAtLeast(1f)
            val cx = thumbR + clamped * usableW
            val cy = size.height / 2f
            drawCircle(
                color = Color.Black.copy(alpha = 0.35f),
                radius = thumbR + 1.5.dp.toPx(),
                center = Offset(cx, cy + 1.dp.toPx())
            )
            drawCircle(
                color = Color.White,
                radius = thumbR,
                center = Offset(cx, cy)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp)
                .align(Alignment.BottomCenter),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("0%", color = TextMutedHex, fontFamily = JetBrainsMonoFont, fontSize = 10.sp)
            Text("100%", color = TextMutedHex, fontFamily = JetBrainsMonoFont, fontSize = 10.sp)
        }
    }
}

@Composable
private fun ExportFormatPill(
    option: ExportFormatOption,
    title: String,
    subtitle: String?,
    showVideoIcon: Boolean,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bg = if (selected) AccentYellow else ControlBg.copy(alpha = 0.8f)
    val fg = if (selected) DarkOnYellow else TextLight
    val border = if (selected) AccentYellow else CardBorder
    Column(
        modifier = modifier
            .height(50.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.2.dp, border, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .testTag("export_format_${option.name.lowercase()}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (showVideoIcon) {
            Icon(
                imageVector = Icons.Rounded.Slideshow,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(16.dp)
            )
        }
        Text(
            text = title,
            color = fg,
            fontFamily = InterFont,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                color = if (selected) DarkOnYellow.copy(alpha = 0.78f) else TextDim,
                fontFamily = InterFont,
                fontSize = 9.sp,
                lineHeight = 10.sp,
                maxLines = 1
            )
        }
    }
}
