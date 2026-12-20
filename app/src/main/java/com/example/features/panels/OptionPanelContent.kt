package com.example.features.panels

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.FormatAlignLeft
import androidx.compose.material.icons.rounded.FormatAlignRight
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatItalic
import androidx.compose.material.icons.rounded.FormatUnderlined
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Rotate90DegreesCw
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.core.model.CanvasBackgroundSettings
import com.example.core.model.CanvasBackgroundTarget
import com.example.core.model.CropSettings
import com.example.core.model.FilterSettings
import com.example.core.model.OptionPanelType
import com.example.core.model.TextAlignMode
import com.example.core.model.TextAnimationType
import com.example.core.model.TextCaseMode
import com.example.core.model.TextStyleSettings
import com.example.features.editor.S5UiState
import com.example.ui.components.GlossyRedPillButton
import com.example.ui.components.TickRulerSlider
import com.example.ui.theme.BebasNeueFont
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette
import com.example.ui.theme.PermanentMarkerFont
import com.example.ui.theme.S5Green
import com.example.ui.theme.S5Red
import kotlin.math.roundToInt

/**
 * Option Panel Mode bottom 40% panel with strict header row:
 * Left [X] Cancel, Center Tool Name, Right [✓] Apply.
 */
@Composable
fun OptionPanelSection(
    panel: OptionPanelType,
    state: S5UiState,
    onCancel: () -> Unit,
    onApply: () -> Unit,
    onUpdateOpacity: (Float) -> Unit,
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
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.backgroundBrush)
    ) {
        // Strict Header Row: [ X ]  Tool Name  [ ✓ ]
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .background(palette.barSurface)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = onCancel,
                modifier = Modifier.testTag("option_panel_cancel")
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
                    fontSize = 18.sp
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

        // Body
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            when (panel) {
                OptionPanelType.OPACITY -> OpacityPanelBody(
                    opacity = state.draftOpacity,
                    fadeIn = state.draftFadeIn,
                    fadeOut = state.draftFadeOut,
                    onOpacityChange = onUpdateOpacity,
                    onFadeChange = onUpdateFade
                )
                OptionPanelType.MEDIA -> MediaPanelBody(onAddMediaUri = onAddMediaUri)
                OptionPanelType.AUDIO -> AudioPanelBody(
                    onAddAudio = onAddAudio,
                    onExtractAudio = onExtractAudio,
                    onOpenEq = onOpenEq,
                    onOpenAudioFx = onOpenAudioFx
                )
                OptionPanelType.REC -> RecPanelBody(onRecordedAudio = { name -> onAddAudio(name, null) })
                OptionPanelType.TEXT -> TextPanelBody(
                    style = state.draftText,
                    focusTrigger = state.focusTextInputTrigger,
                    onUpdate = onUpdateText
                )
                OptionPanelType.CROP -> CropPanelBody(
                    crop = state.draftCrop,
                    onUpdate = onUpdateCrop,
                    onFlip = onFlipSelected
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
            }
        }
    }
}

@Composable
private fun OpacityPanelBody(
    opacity: Float,
    fadeIn: Float,
    fadeOut: Float,
    onOpacityChange: (Float) -> Unit,
    onFadeChange: (Float, Float) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Exact tick-mark ruler matching IMG-20261219-WA5465.jpg
        TickRulerSlider(
            value = opacity * 100f,
            minValue = 0f,
            maxValue = 100f,
            labelFormatter = { "${it.roundToInt()}%" },
            onValueChange = { onOpacityChange(it / 100f) },
            tickLabels = listOf(0, 20, 40, 60, 80, 100)
        )
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CompactLabeledSlider("Fade In", fadeIn, 0f..3f, "${"%.1f".format(fadeIn)}s", Modifier.weight(1f)) {
                onFadeChange(it, fadeOut)
            }
            CompactLabeledSlider("Fade Out", fadeOut, 0f..3f, "${"%.1f".format(fadeOut)}s", Modifier.weight(1f)) {
                onFadeChange(fadeIn, it)
            }
        }
    }
}

@Composable
private fun MediaPanelBody(
    onAddMediaUri: (Uri?, Boolean, String, Boolean) -> Unit
) {
    val context = LocalContext.current
    val palette = LocalS5Palette.current
    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        uris.forEachIndexed { idx, uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
            val pathLower = uri.toString().lowercase()
            val isVideo = mime.startsWith("video/") ||
                pathLower.contains("/video/") ||
                pathLower.endsWith(".mp4") ||
                pathLower.endsWith(".mov") ||
                pathLower.endsWith(".mkv") ||
                pathLower.endsWith(".webm") ||
                pathLower.endsWith(".3gp")
            val name = if (isVideo) "Video_${idx + 1}.mp4" else "Photo_${idx + 1}.jpg"
            onAddMediaUri(uri, isVideo, name, false)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Rounded.PhotoLibrary,
            contentDescription = null,
            tint = palette.textPrimary,
            modifier = Modifier.size(44.dp)
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Import photos or videos from Gallery",
            color = palette.textSecondary,
            fontSize = 14.sp
        )
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlossyRedPillButton(
                text = "Open Gallery",
                icon = Icons.Rounded.PhotoLibrary,
                height = 44.dp,
                onClick = {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                },
                modifier = Modifier.testTag("media_open_gallery_button")
            )
            OutlinedButton(
                onClick = { onAddMediaUri(null, false, "GoldenValley.jpg", true) }
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = palette.textPrimary)
                Spacer(Modifier.width(4.dp))
                Text("Sample Clip", color = palette.textPrimary)
            }
        }
    }
}

@Composable
private fun AudioPanelBody(
    onAddAudio: (String, String?) -> Unit,
    onExtractAudio: () -> Unit,
    onOpenEq: () -> Unit,
    onOpenAudioFx: () -> Unit
) {
    val palette = LocalS5Palette.current
    val context = LocalContext.current
    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val name = uri.lastPathSegment?.substringAfterLast('/') ?: "ImportedAudio.mp3"
            onAddAudio(name, uri.toString())
        }
    }
    var search by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            singleLine = true,
            placeholder = { Text("Search audio...") },
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = false,
                onClick = { filePicker.launch(arrayOf("audio/*")) },
                label = { Text("+ From File") },
                leadingIcon = { Icon(Icons.Rounded.MusicNote, null, Modifier.size(16.dp)) }
            )
            FilterChip(
                selected = false,
                onClick = onExtractAudio,
                label = { Text("Extract") },
                leadingIcon = { Icon(Icons.Rounded.Videocam, null, Modifier.size(16.dp)) }
            )
            FilterChip(
                selected = false,
                onClick = onOpenEq,
                label = { Text("EQ") },
                leadingIcon = { Icon(Icons.Rounded.Equalizer, null, Modifier.size(16.dp)) }
            )
            FilterChip(
                selected = false,
                onClick = onOpenAudioFx,
                label = { Text("Fx") },
                leadingIcon = { Icon(Icons.Rounded.GraphicEq, null, Modifier.size(16.dp)) }
            )
        }
        val builtInSfx = listOf(
            "Whoosh Transition SFX",
            "Cinematic Riser Hit",
            "Soft Click UI",
            "Ambient Warm Pad"
        ).filter { it.contains(search, ignoreCase = true) }

        builtInSfx.forEach { title ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.cardSurface)
                    .clickable { onAddAudio("$title.wav", null) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.MusicNote, null, tint = S5Red)
                    Text(title, color = palette.textPrimary, fontWeight = FontWeight.Medium)
                }
                Text("Add", color = S5Red, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun RecPanelBody(
    onRecordedAudio: (String) -> Unit
) {
    val context = LocalContext.current
    val palette = LocalS5Palette.current
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var isRecording by remember { mutableStateOf(false) }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) isRecording = true
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(if (isRecording) palette.effectAccent else palette.cardElevated)
                .border(2.dp, if (isRecording) palette.effectAccent else palette.textPrimary, CircleShape)
                .clickable {
                    if (!hasMicPermission) {
                        micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    } else if (isRecording) {
                        isRecording = false
                        onRecordedAudio("Voiceover_${System.currentTimeMillis() % 10000}.m4a")
                    } else {
                        isRecording = true
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Mic,
                contentDescription = "Record voiceover",
                tint = if (isRecording) palette.onPrimaryAction else palette.textPrimary,
                modifier = Modifier.size(34.dp)
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = when {
                isRecording -> "Recording... tap to stop & add layer"
                !hasMicPermission -> "Tap mic to grant audio permission"
                else -> "Tap mic to record voiceover"
            },
            color = palette.textSecondary,
            fontSize = 13.sp
        )
    }
}

@Composable
private fun TextPanelBody(
    style: TextStyleSettings,
    focusTrigger: Int,
    onUpdate: (TextStyleSettings) -> Unit
) {
    val palette = LocalS5Palette.current
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val fonts = listOf("Bebas Neue", "Permanent Marker", "Inter", "JetBrains Mono")
    val colors = listOf(0xFFFFFFFF, 0xFF000000, 0xFFE51E2A, 0xFFFFD54F, 0xFF22C55E, 0xFF38BDF8, 0xFFE879F9)

    LaunchedEffect(focusTrigger) {
        if (focusTrigger > 0) {
            runCatching {
                focusRequester.requestFocus()
                keyboardController?.show()
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Pinned compact typing box right above the keyboard — full cursor/selection editing
        // while the live styled text renders instantaneously on the Canvas above!
        OutlinedTextField(
            value = style.text,
            onValueChange = { onUpdate(style.copy(text = it)) },
            maxLines = 2,
            placeholder = { Text("Type text...", color = palette.textMuted) },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .testTag("text_editor_input")
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
        // Style toggles row matching Screenshot_20261219_184803.jpg
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row {
                IconButton(onClick = { onUpdate(style.copy(isBold = !style.isBold)) }) {
                    Icon(Icons.Rounded.FormatBold, "Bold", tint = if (style.isBold) S5Red else palette.textPrimary)
                }
                IconButton(onClick = { onUpdate(style.copy(isItalic = !style.isItalic)) }) {
                    Icon(Icons.Rounded.FormatItalic, "Italic", tint = if (style.isItalic) S5Red else palette.textPrimary)
                }
                IconButton(onClick = { onUpdate(style.copy(isUnderline = !style.isUnderline)) }) {
                    Icon(Icons.Rounded.FormatUnderlined, "Underline", tint = if (style.isUnderline) S5Red else palette.textPrimary)
                }
            }
            Row {
                IconButton(onClick = { onUpdate(style.copy(alignMode = TextAlignMode.START)) }) {
                    Icon(Icons.Rounded.FormatAlignLeft, "Align Left", tint = if (style.alignMode == TextAlignMode.START) S5Red else palette.textMuted)
                }
                IconButton(onClick = { onUpdate(style.copy(alignMode = TextAlignMode.CENTER)) }) {
                    Icon(Icons.Rounded.FormatAlignCenter, "Align Center", tint = if (style.alignMode == TextAlignMode.CENTER) S5Red else palette.textMuted)
                }
                IconButton(onClick = { onUpdate(style.copy(alignMode = TextAlignMode.END)) }) {
                    Icon(Icons.Rounded.FormatAlignRight, "Align Right", tint = if (style.alignMode == TextAlignMode.END) S5Red else palette.textMuted)
                }
            }
        }
        // Font picker row
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            fonts.forEach { fontName ->
                val selected = style.fontName == fontName
                val ff = when (fontName) {
                    "Bebas Neue" -> BebasNeueFont
                    "Permanent Marker" -> PermanentMarkerFont
                    "JetBrains Mono" -> JetBrainsMonoFont
                    else -> InterFont
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) palette.textPrimary else palette.cardSurface)
                        .border(1.dp, if (selected) palette.textPrimary else palette.borderSubtle, RoundedCornerShape(10.dp))
                        .clickable { onUpdate(style.copy(fontName = fontName)) }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(fontName, color = if (selected) palette.onPrimaryAction else palette.textPrimary, fontFamily = ff, fontSize = 14.sp)
                }
            }
        }
        // Color swatches
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            colors.forEach { c ->
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(c))
                        .border(
                            width = if (style.colorArgb == c) 2.5.dp else 1.dp,
                            color = if (style.colorArgb == c) S5Red else Color.Gray,
                            shape = CircleShape
                        )
                        .clickable { onUpdate(style.copy(colorArgb = c)) }
                )
            }
        }
        // Size, Case & Animation
        CompactLabeledSlider("Size", style.fontSizeSp, 14f..96f, "${style.fontSizeSp.roundToInt()}", Modifier.fillMaxWidth()) {
            onUpdate(style.copy(fontSizeSp = it))
        }
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TextAnimationType.entries.forEach { anim ->
                FilterChip(
                    selected = style.animation == anim,
                    onClick = { onUpdate(style.copy(animation = anim)) },
                    label = { Text(anim.label) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = palette.textPrimary, selectedLabelColor = palette.onPrimaryAction)
                )
            }
            TextCaseMode.entries.forEach { cm ->
                FilterChip(
                    selected = style.caseMode == cm,
                    onClick = { onUpdate(style.copy(caseMode = cm)) },
                    label = { Text(when (cm) { TextCaseMode.UPPER -> "AA"; TextCaseMode.TITLE -> "Aa"; TextCaseMode.LOWER -> "aa" }) }
                )
            }
        }
        }
    }
}

@Composable
private fun CropPanelBody(
    crop: CropSettings,
    onUpdate: (CropSettings) -> Unit,
    onFlip: () -> Unit
) {
    val palette = LocalS5Palette.current
    val presets = listOf("Free", "9:16", "16:9", "1:1", "4:5", "2:3")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            IconButton(onClick = onFlip) {
                Icon(Icons.Rounded.SwapHoriz, "Flip Horizontal", tint = palette.textPrimary)
            }
            IconButton(onClick = { onUpdate(crop.copy(quarterTurns = (crop.quarterTurns + 1) % 4)) }) {
                Icon(Icons.Rounded.Rotate90DegreesCw, "Rotate 90", tint = palette.textPrimary)
            }
            IconButton(onClick = { onUpdate(crop.copy(hideOuterMask = !crop.hideOuterMask)) }) {
                Icon(Icons.Rounded.SwapVert, "Toggle Outer Mask", tint = if (crop.hideOuterMask) S5Red else palette.textPrimary)
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            presets.forEach { preset ->
                val selected = crop.preset == preset
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) palette.textPrimary else palette.cardSurface)
                        .border(1.dp, if (selected) palette.textPrimary else palette.borderSubtle, RoundedCornerShape(12.dp))
                        .clickable { onUpdate(crop.copy(preset = preset)) }
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = preset,
                        color = if (selected) palette.onPrimaryAction else palette.textPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        CompactLabeledSlider("Feather", crop.feather, -20f..20f, "${crop.feather.roundToInt()}", Modifier.fillMaxWidth()) {
            onUpdate(crop.copy(feather = it))
        }
    }
}

@Composable
private fun FilterPanelBody(
    filter: FilterSettings,
    onUpdate: (FilterSettings) -> Unit
) {
    val palette = LocalS5Palette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CompactLabeledSlider("Brightness", filter.brightness, -1f..1f, "${(filter.brightness * 100).roundToInt()}", Modifier.fillMaxWidth()) {
            onUpdate(filter.copy(brightness = it))
        }
        CompactLabeledSlider("Contrast", filter.contrast, 0.5f..2f, "${(filter.contrast * 100).roundToInt()}%", Modifier.fillMaxWidth()) {
            onUpdate(filter.copy(contrast = it))
        }
        CompactLabeledSlider("Saturation", filter.saturation, 0f..2f, "${(filter.saturation * 100).roundToInt()}%", Modifier.fillMaxWidth()) {
            onUpdate(filter.copy(saturation = it))
        }
        CompactLabeledSlider("Warm", filter.warmth, 0f..1f, "${(filter.warmth * 100).roundToInt()}", Modifier.fillMaxWidth()) {
            onUpdate(filter.copy(warmth = it))
        }
        CompactLabeledSlider("Cool", filter.coolness, 0f..1f, "${(filter.coolness * 100).roundToInt()}", Modifier.fillMaxWidth()) {
            onUpdate(filter.copy(coolness = it))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Black & White", color = palette.textPrimary, fontWeight = FontWeight.Medium)
            Switch(
                checked = filter.blackAndWhite,
                onCheckedChange = { onUpdate(filter.copy(blackAndWhite = it)) },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = palette.onPrimaryAction,
                    checkedTrackColor = palette.textPrimary,
                    uncheckedThumbColor = palette.textSecondary,
                    uncheckedTrackColor = palette.cardElevated,
                    uncheckedBorderColor = palette.borderSubtle
                )
            )
        }
    }
}

@Composable
private fun SpeedPanelBody(
    speed: Float,
    keepPitch: Boolean,
    pitch: Float,
    onUpdate: (Float, Boolean, Float) -> Unit,
    onOpenSpeedGraph: () -> Unit,
    onOpenCurveGraph: () -> Unit
) {
    val palette = LocalS5Palette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // KeepPitch toggle matching Screenshot_20261219_184721.jpg
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("KeepPitch", color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Switch(
                checked = keepPitch,
                onCheckedChange = { onUpdate(speed, it, pitch) },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = palette.onPrimaryAction,
                    checkedTrackColor = palette.textPrimary,
                    uncheckedThumbColor = palette.textSecondary,
                    uncheckedTrackColor = palette.cardElevated,
                    uncheckedBorderColor = palette.borderSubtle
                )
            )
        }
        if (!keepPitch) {
            CompactLabeledSlider("Pitch", pitch, -12f..12f, "${pitch.roundToInt()} st", Modifier.fillMaxWidth()) {
                onUpdate(speed, keepPitch, it)
            }
        }
        CompactLabeledSlider("Speed", speed, 0.5f..5f, "${"%.2f".format(speed)}x", Modifier.fillMaxWidth()) {
            onUpdate(it, keepPitch, pitch)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onOpenSpeedGraph,
                modifier = Modifier.weight(1f).testTag("open_speed_graph_button")
            ) {
                Icon(Icons.Rounded.Speed, null, tint = palette.textPrimary)
                Spacer(Modifier.width(6.dp))
                Text("Speed Graph", color = palette.textPrimary)
            }
            OutlinedButton(
                onClick = onOpenCurveGraph,
                modifier = Modifier.weight(1f).testTag("open_curve_graph_button")
            ) {
                Text("Curve Graph", color = palette.textPrimary)
            }
        }
    }
}

@Composable
private fun VolumePanelBody(
    volume: Float,
    fadeIn: Float,
    fadeOut: Float,
    onVolumeChange: (Float) -> Unit,
    onFadeChange: (Float, Float) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        TickRulerSlider(
            value = volume * 100f,
            minValue = 0f,
            maxValue = 200f,
            labelFormatter = { "${it.roundToInt()}%" },
            onValueChange = { onVolumeChange(it / 100f) },
            tickLabels = listOf(0, 50, 100, 150, 200),
            accentColor = S5Green
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CompactLabeledSlider("Fade In", fadeIn, 0f..5f, "${"%.1f".format(fadeIn)}s", Modifier.weight(1f)) {
                onFadeChange(it, fadeOut)
            }
            CompactLabeledSlider("Fade Out", fadeOut, 0f..5f, "${"%.1f".format(fadeOut)}s", Modifier.weight(1f)) {
                onFadeChange(fadeIn, it)
            }
        }
    }
}

@Composable
private fun CompactLabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    formatted: String,
    modifier: Modifier = Modifier,
    onChange: (Float) -> Unit
) {
    val palette = LocalS5Palette.current
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = palette.textSecondary, fontSize = 12.sp)
            Text(formatted, color = palette.textPrimary, fontFamily = JetBrainsMonoFont, fontSize = 12.sp)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = palette.textPrimary,
                activeTrackColor = palette.textPrimary,
                inactiveTrackColor = palette.borderSubtle
            )
        )
    }
}
