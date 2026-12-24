package com.example.features.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size as CoilSize
import com.example.R
import com.example.core.model.CanvasBackgroundMode
import com.example.core.model.CanvasBackgroundSettings
import com.example.core.model.CanvasExportBackground
import com.example.core.model.ClipSpeedCurveData
import com.example.core.model.ClipSpeedMode
import com.example.core.model.DrawingEditorState
import com.example.core.model.DrawingLayerData
import com.example.core.model.DrawingRulerState
import com.example.core.model.DrawingStroke
import com.example.core.model.EditorLayer
import com.example.core.model.EditorProject
import com.example.core.model.EffectPlacement
import com.example.core.model.FilterSettings
import com.example.core.model.LayerMaskData
import com.example.core.model.LayerMaskShape
import com.example.core.model.LayerShadowBundle
import com.example.core.model.LayerType
import com.example.core.model.OptionPanelType
import com.example.core.model.StrokeCornerStyle
import com.example.core.model.TextAlignMode
import com.example.core.model.TextCaseMode
import com.example.core.model.TextStyleSettings
import com.example.core.model.TransformSource
import com.example.core.model.TransformState
import com.example.core.service.ClipSpeedCurveService
import com.example.core.service.SelectionService
import com.example.core.service.TransformStateService
import com.example.features.drawing.DrawingCanvasEngine
import com.example.features.drawing.DrawingCanvasOverlay
import com.example.features.panels.CanvasBackgroundSurface
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import com.example.core.depth.processing.RenderedEffectFrame
import com.example.core.model.EraserMaskData
import com.example.core.model.MaskStroke
import com.example.features.panels.findCanvasReferenceLayer
import com.example.features.panels.tools.EmbossLayerSourceLoader
import com.example.ui.theme.BebasNeueFont
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette
import com.example.ui.theme.PermanentMarkerFont
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Responsive aspect-ratio Canvas preview backed by [SelectionService].
 *
 * Separation of layers prevents jitter, jumps, duplicate renders, and touch conflicts:
 * 1. Object Rendering Layer: One single hardware-accelerated instance per visible layer.
 *    Never holds pointerInput, never shrinks on selection, never duplicates selection UI.
 * 2. Fixed Gesture Input Layer: Lives in un-transformed Canvas coordinates.
 *    - Single-finger tap: Exact inverse-transform hit test to toggle select / deselect.
 *    - Single-finger drag: Position translation (X, Y) only — never alters scale or rotation.
 *    - Two-finger gesture: Scale (zoom) + Z-axis rotation only around the fixed center anchor point.
 * 3. Separate Selection Overlay Layer: Draws the clean outline + existing corner controls
 *    in Canvas space from the exact same final TransformState.
 */
@Composable
fun CanvasPreviewSection(
    project: EditorProject,
    selectedLayerId: String?,
    currentTimeUs: Long,
    isFullscreen: Boolean,
    activeOptionPanel: OptionPanelType?,
    canvasBackground: CanvasBackgroundSettings,
    backgroundTargetLayerId: String?,
    draftLayerBackground: CanvasBackgroundSettings?,
    isEyedropperActive: Boolean,
    draftFilter: FilterSettings,
    transformStateService: TransformStateService,
    onSelectLayer: (String?) -> Unit,
    onBeginGesture: (String?, TransformSource) -> Unit,
    onUpdateGestureTransform: (String, TransformState, TransformSource) -> Unit,
    onEndGesture: () -> Unit,
    onEyedropperColorPicked: (Long) -> Unit,
    onToggleFullscreen: () -> Unit,
    onOpenMedia: () -> Unit,
    isExporting: Boolean = false,
    activeExportFormat: String? = null,
    isPlaying: Boolean = false,
    draftText: TextStyleSettings? = null,
    draftMask: LayerMaskData? = null,
    onUpdateDraftMask: (LayerMaskData) -> Unit = {},
    draftShadowEffects: LayerShadowBundle? = null,
    draftEffectTargetLayerId: String? = null,
    draftEffectPreviewFrame: RenderedEffectFrame? = null,
    isDraftEffectCleared: Boolean = false,
    draftSpeedTargetLayerId: String? = null,
    draftSpeedMode: ClipSpeedMode? = null,
    draftSpeedMultiplier: Float? = null,
    draftSpeedCurve: ClipSpeedCurveData? = null,
    draftKeepPitch: Boolean? = null,
    draftPitchSemitones: Float? = null,
    drawingState: DrawingEditorState? = null,
    onDrawingCommitStroke: (DrawingStroke) -> Unit = {},
    onDrawingCommitMaskStroke: (DrawingStroke) -> Unit = {},
    onDrawingCommitLayerEraseStroke: (MaskStroke) -> Unit = {},
    onDrawingEraseWholeStroke: (Float, Float, Float) -> Unit = { _, _, _ -> },
    onDrawingFillCanvas: () -> Unit = {},
    onDrawingEyedropperColor: (Long) -> Unit = {},
    onDrawingMaskEyedropperColor: (Long) -> Unit = {},
    onDrawingUpdateRuler: (DrawingRulerState) -> Unit = {},
    onDrawingSelectStroke: (String?) -> Unit = {},
    onDrawingPushUndoBeforeTransform: () -> Unit = {},
    onDrawingUpdateStrokeLive: (DrawingStroke) -> Unit = {},
    onDrawingDeleteStroke: (String) -> Unit = {},
    onDoubleTapTextLayer: (String) -> Unit = {},
    gestureBridge: CanvasGestureBridge = rememberCanvasGestureBridge(),
    onPreviewBoundsChanged: (Rect) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
    val density = LocalDensity.current
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val liveTransformsState = transformStateService.liveTransforms.collectAsStateWithLifecycle()

    val previewSpeedDurationUs: Long? = remember(
        activeOptionPanel,
        draftSpeedTargetLayerId,
        draftSpeedMode,
        draftSpeedMultiplier,
        draftSpeedCurve,
        project.layers
    ) {
        if (activeOptionPanel != OptionPanelType.SPEED || draftSpeedTargetLayerId == null || draftSpeedMode == null) {
            null
        } else {
            val target = project.layers.firstOrNull { it.id == draftSpeedTargetLayerId } ?: return@remember null
            val baseDurUs = target.resolveBaseDurationUs()
            if (draftSpeedMode == ClipSpeedMode.GRAPH && draftSpeedCurve != null) {
                ClipSpeedCurveService.computeEffectiveDurationUs(baseDurUs, draftSpeedCurve)
            } else {
                val mult = (draftSpeedMultiplier ?: target.speedMultiplier).coerceIn(0.1f, 10f).toDouble()
                (baseDurUs.toDouble() / mult).toLong().coerceAtLeast(50_000L)
            }
        }
    }

    val visibleLayers = remember(project.layers, currentTimeUs, draftSpeedTargetLayerId, previewSpeedDurationUs) {
        project.layers
            .filter { layer ->
                val endUs = if (layer.id == draftSpeedTargetLayerId && previewSpeedDurationUs != null) {
                    layer.startTimeUs + previewSpeedDurationUs
                } else {
                    layer.endTimeUs
                }
                !layer.isHidden && layer.type != LayerType.AUDIO && currentTimeUs in layer.startTimeUs..endUs
            }
            .sortedBy { it.trackIndex }
    }

    var canvasIntSize by remember { mutableStateOf(IntSize.Zero) }
    val canvasCaptureLayer = rememberGraphicsLayer()
    val backdropCaptureLayer = rememberGraphicsLayer()
    var sampledPixelMap by remember { mutableStateOf<PixelMap?>(null) }
    var effectBackdropBitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var mediaLoadVersion by remember { mutableStateOf(0) }
    var activeMaskEraseStroke by remember { mutableStateOf<MaskStroke?>(null) }

    androidx.compose.runtime.DisposableEffect(gestureBridge, canvasCaptureLayer) {
        gestureBridge.capturePreviewBitmap = {
            if (canvasIntSize.width <= 0 || canvasIntSize.height <= 0) {
                null
            } else {
                withFrameNanos { }
                runCatching {
                    val raw = canvasCaptureLayer.toImageBitmap().asAndroidBitmap()
                    if (raw.config == android.graphics.Bitmap.Config.HARDWARE || !raw.isMutable) {
                        raw.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
                    } else {
                        raw.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
                    }
                }.getOrNull()
            }
        }
        onDispose {
            gestureBridge.capturePreviewBitmap = null
        }
    }

    val isMaskEyedropperOn = activeOptionPanel == OptionPanelType.DRAWING && drawingState?.isMaskEyedropperActive == true
    val needsEyedropperSample = isEyedropperActive ||
        isMaskEyedropperOn ||
        (activeOptionPanel == OptionPanelType.DRAWING && drawingState?.isEyedropperActive == true)
    LaunchedEffect(needsEyedropperSample, canvasIntSize) {
        if (needsEyedropperSample && canvasIntSize.width > 0 && canvasIntSize.height > 0) {
            withFrameNanos { }
            sampledPixelMap = runCatching {
                canvasCaptureLayer.toImageBitmap().toPixelMap()
            }.getOrNull()
        } else {
            sampledPixelMap = null
        }
    }

    val drawingNeedsBackdrop = activeOptionPanel == OptionPanelType.DRAWING && drawingState != null && (
        drawingState.brushType.isImageEffectBrush ||
            drawingState.draftData.strokes.any { !it.isEraser && it.brushType.isImageEffectBrush }
        )
    val layersNeedBackdrop = visibleLayers.any { layer ->
        layer.type == LayerType.DRAWING &&
            (layer.drawingData?.strokes?.any { !it.isEraser && it.brushType.isImageEffectBrush } == true)
    }
    val needsBackdropSample = drawingNeedsBackdrop || layersNeedBackdrop

    val effectDrawingTrack = remember(activeOptionPanel, drawingState?.activeDrawingLayerId, visibleLayers, needsBackdropSample) {
        if (!needsBackdropSample) {
            Int.MAX_VALUE
        } else if (activeOptionPanel == OptionPanelType.DRAWING && drawingState != null) {
            val activeLayer = visibleLayers.firstOrNull { it.id == drawingState.activeDrawingLayerId }
            activeLayer?.trackIndex ?: Int.MAX_VALUE
        } else {
            visibleLayers.firstOrNull {
                it.type == LayerType.DRAWING &&
                    (it.drawingData?.strokes?.any { s -> !s.isEraser && s.brushType.isImageEffectBrush } == true)
            }?.trackIndex ?: Int.MAX_VALUE
        }
    }

    val backdropLayers = remember(visibleLayers, effectDrawingTrack) {
        visibleLayers.filter { it.trackIndex < effectDrawingTrack }
    }
    val foregroundLayers = remember(visibleLayers, effectDrawingTrack) {
        visibleLayers.filter { it.trackIndex >= effectDrawingTrack }
    }
    val hasVideoBackdrop = remember(backdropLayers) {
        backdropLayers.any { it.type == LayerType.VIDEO }
    }
    val videoFrameBucket = if (hasVideoBackdrop) currentTimeUs / 33_000L else 0L
    val backdropContentKey = remember(backdropLayers, liveTransformsState.value) {
        backdropLayers.joinToString("|") { l ->
            val t = liveTransformsState.value[l.id] ?: l.baseTransform
            "${l.id}:${l.mediaUri}:${l.filter.hashCode()}:${l.shadowEffects.hashCode()}:${l.textStyle.hashCode()}:${t.positionX},${t.positionY},${t.scaleX},${t.scaleY},${t.rotationDeg},${t.opacity}"
        }
    }

    LaunchedEffect(
        needsBackdropSample,
        canvasIntSize,
        canvasBackground,
        draftFilter,
        draftLayerBackground,
        draftText,
        draftShadowEffects,
        activeOptionPanel,
        selectedLayerId,
        effectDrawingTrack,
        mediaLoadVersion,
        backdropContentKey,
        videoFrameBucket
    ) {
        if (needsBackdropSample && canvasIntSize.width > 0 && canvasIntSize.height > 0) {
            withFrameNanos { }
            withFrameNanos { }
            effectBackdropBitmap = runCatching {
                val raw = backdropCaptureLayer.toImageBitmap().asAndroidBitmap()
                raw.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
            }.getOrNull()
        } else if (!needsBackdropSample) {
            effectBackdropBitmap = null
        }
    }

    val latestOnSelectLayer by rememberUpdatedState(onSelectLayer)

    val resolveBaseSize: (EditorLayer, SelectionService.Size2D) -> SelectionService.Size2D = { layer, canvasSize ->
        gestureBridge.resolveBaseSize(layer, canvasSize)
    }

    Box(
        modifier = modifier
            .background(palette.canvasBackdrop)
            .clipToBounds()
            .onGloballyPositioned { coords ->
                onPreviewBoundsChanged(coords.boundsInRoot())
            }
            .pointerInput(Unit) {
                detectTapGestures(onTap = { latestOnSelectLayer(null) })
            },
        contentAlignment = Alignment.Center
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            val targetRatio = project.resolvedAspectRatio().coerceIn(0.3f, 3.0f)
            val containerRatio = if (maxHeight > 0.dp) maxWidth / maxHeight else 1f
            val canvasModifier = if (containerRatio > targetRatio) {
                Modifier.fillMaxHeight().aspectRatio(targetRatio)
            } else {
                Modifier.fillMaxSize().aspectRatio(targetRatio, matchHeightConstraintsFirst = false)
            }

            val canvasWidthPx = canvasIntSize.width.toFloat()
            val canvasHeightPx = canvasIntSize.height.toFloat()

            val isTransparentExportPreview = isExporting &&
                activeExportFormat != null &&
                canvasBackground.resolveForExport(activeExportFormat) == CanvasExportBackground.TRANSPARENT

            // Aspect-ratio locked preview frame (fixed, un-transformed Canvas coordinate root)
            Box(
                modifier = canvasModifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (isTransparentExportPreview) Color.Transparent else palette.canvasCheckerDark)
                    .border(1.dp, palette.borderSubtle, RoundedCornerShape(4.dp))
                    .onGloballyPositioned { coords ->
                        gestureBridge.canvasFrameBoundsInRoot = coords.boundsInRoot()
                    }
                    .onSizeChanged {
                        canvasIntSize = it
                        gestureBridge.canvasFrameSize = it
                    }
                    .testTag("canvas_preview_frame"),
                contentAlignment = Alignment.Center
            ) {
                // Captured content box (background + visible layers ONLY — excludes reticle & outline)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithContent {
                            canvasCaptureLayer.record {
                                this@drawWithContent.drawContent()
                            }
                            drawLayer(canvasCaptureLayer)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    // Helper content renderer for a single layer (preserves exact z-order & state)
                    @Composable
                    fun RenderVisibleLayer(layer: EditorLayer) {
                        key(layer.id) {
                            val isSelected = layer.id == selectedLayerId
                            val effectiveFilter = if (isSelected && activeOptionPanel == OptionPanelType.FILTER) {
                                draftFilter
                            } else {
                                layer.filter
                            }
                            val effectiveLayerBg = if (
                                activeOptionPanel == OptionPanelType.CANVAS_BACKGROUND &&
                                layer.id == backgroundTargetLayerId &&
                                draftLayerBackground != null
                            ) {
                                draftLayerBackground
                            } else {
                                layer.background
                            }

                            if (effectiveLayerBg != null && effectiveLayerBg.mode != CanvasBackgroundMode.CHECKERBOARD) {
                                CanvasBackgroundSurface(
                                    background = effectiveLayerBg,
                                    referenceLayer = layer,
                                    tileSizeDp = 12.dp,
                                    isExporting = isExporting,
                                    exportFormat = activeExportFormat,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            val liveTextOverride = if (
                                isSelected &&
                                layer.type == LayerType.TEXT &&
                                activeOptionPanel == OptionPanelType.TEXT &&
                                draftText != null
                            ) {
                                draftText
                            } else {
                                null
                            }
                            val baseLayerWithText = if (liveTextOverride != null) {
                                layer.copy(textStyle = liveTextOverride)
                            } else {
                                layer
                            }
                            val displayLayer = if (
                                activeOptionPanel == OptionPanelType.SPEED &&
                                layer.id == draftSpeedTargetLayerId &&
                                draftSpeedCurve != null &&
                                draftSpeedMode != null
                            ) {
                                val nextDurUs = previewSpeedDurationUs ?: baseLayerWithText.durationUs
                                val baseDurUs = baseLayerWithText.resolveBaseDurationUs()
                                val nextMult = (baseDurUs.toDouble() / nextDurUs.toDouble())
                                    .toFloat()
                                    .coerceIn(0.1f, 10f)
                                baseLayerWithText.copy(
                                    durationUs = nextDurUs,
                                    speedMode = draftSpeedMode,
                                    speedMultiplier = if (draftSpeedMode == ClipSpeedMode.GRAPH) nextMult else (draftSpeedMultiplier ?: nextMult),
                                    speedCurve = draftSpeedCurve,
                                    audio = baseLayerWithText.audio.copy(
                                        keepPitch = draftKeepPitch ?: baseLayerWithText.audio.keepPitch,
                                        pitchSemitones = draftPitchSemitones ?: baseLayerWithText.audio.pitchSemitones
                                    )
                                )
                            } else {
                                baseLayerWithText
                            }

                            val effectiveShadow = if (
                                isSelected &&
                                activeOptionPanel == OptionPanelType.SHADOW &&
                                draftShadowEffects != null
                            ) {
                                draftShadowEffects
                            } else {
                                layer.shadowEffects
                            }

                            val effectiveMask = if (
                                (isSelected || selectedLayerId == null) &&
                                activeOptionPanel == OptionPanelType.MASK &&
                                draftMask != null &&
                                (isSelected || visibleLayers.firstOrNull()?.id == layer.id)
                            ) {
                                draftMask
                            } else {
                                layer.mask
                            }

                            val effectiveEraserMask = if (
                                activeOptionPanel == OptionPanelType.DRAWING &&
                                drawingState != null &&
                                drawingState.maskTargetLayerId == layer.id
                            ) {
                                drawingState.draftLayerEraserMask
                            } else {
                                layer.eraserMask
                            }
                            val liveEraseForThisLayer = if (
                                activeOptionPanel == OptionPanelType.DRAWING &&
                                drawingState?.maskTargetLayerId == layer.id
                            ) {
                                activeMaskEraseStroke
                            } else {
                                null
                            }

                            val skipForLiveDrawing = activeOptionPanel == OptionPanelType.DRAWING &&
                                drawingState?.activeDrawingLayerId == layer.id

                            val isEffectPreviewTarget = activeOptionPanel == OptionPanelType.EFFECT &&
                                layer.id == (draftEffectTargetLayerId ?: selectedLayerId)
                            val liveEffectOverride = when {
                                isEffectPreviewTarget && isDraftEffectCleared -> null
                                isEffectPreviewTarget && draftEffectPreviewFrame != null -> draftEffectPreviewFrame
                                else -> null
                            }
                            val bypassSavedEmboss = isEffectPreviewTarget && isDraftEffectCleared

                            if (!skipForLiveDrawing) {
                                LayerObjectNode(
                                    layer = displayLayer,
                                    projectAspectRatio = project.resolvedAspectRatio(),
                                    liveTransformsState = liveTransformsState,
                                    filter = effectiveFilter,
                                    shadowEffects = effectiveShadow,
                                    mask = effectiveMask,
                                    eraserMask = effectiveEraserMask,
                                    activeEraseStroke = liveEraseForThisLayer,
                                    embossPreviewFrame = liveEffectOverride,
                                    bypassSavedEmboss = bypassSavedEmboss,
                                    currentTimeUs = currentTimeUs,
                                    isPlaying = isPlaying,
                                    isCropMode = false,
                                    backdropBitmap = if (displayLayer.type == LayerType.DRAWING) effectBackdropBitmap else null,
                                    onMediaLoaded = { mediaLoadVersion++ },
                                    onTextMeasured = { size ->
                                        if (size.width > 0 && size.height > 0 && gestureBridge.measuredTextSizes[layer.id] != size) {
                                            gestureBridge.measuredTextSizes[layer.id] = size
                                        }
                                    }
                                )
                            }
                        }
                    }

                    // Active Canvas Background + Backdrop Layers (clean snapshot for real Blur & Mosaic effects)
                    val referenceLayer = remember(visibleLayers, project.layers) {
                        findCanvasReferenceLayer(visibleLayers) ?: findCanvasReferenceLayer(project.layers)
                    }
                    val selectedIsTextLayer = visibleLayers.any { it.id == selectedLayerId && it.type == LayerType.TEXT }
                    val showNewDraftText = activeOptionPanel == OptionPanelType.TEXT &&
                        draftText != null &&
                        !selectedIsTextLayer

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .drawWithContent {
                                if (needsBackdropSample) {
                                    backdropCaptureLayer.record {
                                        this@drawWithContent.drawContent()
                                    }
                                    drawLayer(backdropCaptureLayer)
                                } else {
                                    drawContent()
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        CanvasBackgroundSurface(
                            background = canvasBackground,
                            referenceLayer = referenceLayer,
                            tileSizeDp = 12.dp,
                            isExporting = isExporting,
                            exportFormat = activeExportFormat,
                            modifier = Modifier.fillMaxSize()
                        )

                        if (visibleLayers.isEmpty() && !showNewDraftText && activeOptionPanel != OptionPanelType.DRAWING) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.canvasCheckerDark.copy(alpha = 0.65f))
                                    .clickable(onClick = onOpenMedia)
                                    .padding(horizontal = 20.dp, vertical = 16.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PhotoLibrary,
                                    contentDescription = "Add media",
                                    tint = Color.White.copy(alpha = 0.72f),
                                    modifier = Modifier.size(44.dp)
                                )
                                Text(
                                    text = "Tap Media to add clip",
                                    color = Color.White.copy(alpha = 0.85f),
                                    fontFamily = InterFont,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(top = 8.dp)
                                )
                            }
                        } else {
                            backdropLayers.forEach { layer -> RenderVisibleLayer(layer) }
                        }
                    }

                    if (visibleLayers.isNotEmpty() || showNewDraftText || activeOptionPanel == OptionPanelType.DRAWING) {
                        foregroundLayers.forEach { layer -> RenderVisibleLayer(layer) }

                        // Live preview right on Canvas when creating a new text layer (no waiting for Apply!)
                        if (showNewDraftText && draftText != null) {
                            CanvasTextDisplay(
                                style = if (draftText.text.isEmpty()) draftText.copy(text = "Type text...") else draftText,
                                isPlaceholder = draftText.text.isEmpty(),
                                onTextMeasured = {}
                            )
                        }
                    }
                }

                // Full-workspace gesture ownership lives on the Editor root via continuousCanvasGestureTracking.
                // This ensures gestures starting inside this frame keep tracking smoothly outside canvas bounds.
            }

            // 3. BASIC MINIMAL SELECTION BOUNDARY (hidden during Drawing, Mask, or eyedropper picking)
            val canvasSize = SelectionService.Size2D(canvasWidthPx, canvasHeightPx)
            val selectedLayer = visibleLayers.firstOrNull { it.id == selectedLayerId }
            val maskTargetLayer = selectedLayer ?: visibleLayers.firstOrNull()
            if (selectedLayer != null && activeOptionPanel != OptionPanelType.DRAWING && activeOptionPanel != OptionPanelType.MASK && !isEyedropperActive && canvasSize.isValid) {
                val selectedBaseSize = resolveBaseSize(selectedLayer, canvasSize)
                Box(modifier = canvasModifier) {
                    SelectionOverlay(
                        layerId = selectedLayer.id,
                        isFullFrameLayer = selectedLayer.type != LayerType.TEXT,
                        baseSize = selectedBaseSize,
                        liveTransformsState = liveTransformsState,
                        fallbackTransform = selectedLayer.baseTransform
                    )
                }
            }

            // Masking overlay now renders floating at root EditorScreen level (zIndex 10f)
            // so it floats unclipped above normal editor UI layers and below the Mask Option Panel.

            // 3b. LIVE INTERACTIVE DRAWING OVERLAY
            if (activeOptionPanel == OptionPanelType.DRAWING && drawingState != null) {
                val targetTransform = drawingState.maskTargetLayerId?.let { tid ->
                    liveTransformsState.value[tid] ?: visibleLayers.firstOrNull { it.id == tid }?.baseTransform
                } ?: TransformState()
                val liveDrawingColorEraseEffect = if (
                    drawingState.activeDrawingLayerId != null &&
                    drawingState.activeDrawingLayerId == drawingState.maskTargetLayerId &&
                    drawingState.draftLayerEraserMask.enabled &&
                    drawingState.draftLayerEraserMask.colorEraseArgb != null
                ) {
                    LayerEraserMaskRenderer.createColorEraseRenderEffect(
                        drawingState.draftLayerEraserMask.colorEraseArgb,
                        drawingState.draftLayerEraserMask.colorEraseTolerance
                    )?.asComposeRenderEffect()
                } else {
                    null
                }
                Box(
                    modifier = canvasModifier.graphicsLayer {
                        if (liveDrawingColorEraseEffect != null) {
                            renderEffect = liveDrawingColorEraseEffect
                        }
                    }
                ) {
                    DrawingCanvasOverlay(
                        drawingState = drawingState,
                        pixelMap = sampledPixelMap,
                        onCommitStroke = onDrawingCommitStroke,
                        onCommitMaskStroke = onDrawingCommitMaskStroke,
                        onCommitLayerEraseStroke = onDrawingCommitLayerEraseStroke,
                        onActiveLayerEraseStrokeChange = { activeMaskEraseStroke = it },
                        maskTargetTransform = targetTransform,
                        onEraseWholeStrokeAt = onDrawingEraseWholeStroke,
                        onFillCanvas = onDrawingFillCanvas,
                        onPickEyedropperColor = onDrawingEyedropperColor,
                        onUpdateRuler = onDrawingUpdateRuler,
                        onSelectStroke = onDrawingSelectStroke,
                        onPushUndoBeforeTransform = onDrawingPushUndoBeforeTransform,
                        onUpdateStrokeLive = onDrawingUpdateStrokeLive,
                        onDeleteStroke = onDrawingDeleteStroke,
                        backdropBitmap = effectBackdropBitmap,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // 4. FLOATING DRAGGABLE EYEDROPPER CIRCLE (centered by default, auto-picks on release)
            if ((isEyedropperActive || isMaskEyedropperOn) && canvasSize.isValid) {
                Box(modifier = canvasModifier) {
                    CanvasEyedropperOverlay(
                        pixelMap = sampledPixelMap,
                        initialColor = if (isMaskEyedropperOn) {
                            drawingState?.draftLayerEraserMask?.colorEraseArgb?.let { Color(it.toInt()) } ?: Color.Transparent
                        } else {
                            Color(canvasBackground.colorArgb)
                        },
                        onColorPicked = { picked ->
                            val pickedArgb = picked.toArgb().toLong() and 0xFFFFFFFFL
                            if (isMaskEyedropperOn) {
                                onDrawingMaskEyedropperColor(pickedArgb)
                            } else {
                                onEyedropperColorPicked(pickedArgb)
                            }
                        }
                    )
                }
            }
        }
    }
}

/**
 * Floating draggable circular color-picker reticle rendered directly over the live Canvas.
 * Spawns centered, previews the exact pixel color underneath while dragging, and
 * automatically selects that color the instant the user lifts their finger.
 */
@Composable
private fun CanvasEyedropperOverlay(
    pixelMap: PixelMap?,
    initialColor: Color,
    onColorPicked: (Color) -> Unit
) {
    val latestPixelMap by rememberUpdatedState(pixelMap)
    val latestOnColorPicked by rememberUpdatedState(onColorPicked)
    var reticlePos by remember { mutableStateOf<Offset?>(null) }
    var sampledColor by remember { mutableStateOf(initialColor) }

    fun sampleAt(pos: Offset, width: Float, height: Float): Color {
        val map = latestPixelMap ?: return sampledColor
        if (map.width <= 0 || map.height <= 0 || width <= 0f || height <= 0f) return sampledColor
        val px = ((pos.x / width) * map.width).toInt().coerceIn(0, map.width - 1)
        val py = ((pos.y / height) * map.height).toInt().coerceIn(0, map.height - 1)
        return map[px, py]
    }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { size ->
                if (reticlePos == null && size.width > 0 && size.height > 0) {
                    val center = Offset(size.width * 0.5f, size.height * 0.5f)
                    reticlePos = center
                    sampledColor = sampleAt(center, size.width.toFloat(), size.height.toFloat())
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val w = size.width.toFloat()
                    val h = size.height.toFloat()
                    if (w <= 0f || h <= 0f) return@awaitEachGesture

                    val downPos = Offset(down.position.x.coerceIn(0f, w), down.position.y.coerceIn(0f, h))
                    reticlePos = downPos
                    sampledColor = sampleAt(downPos, w, h)

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                        if (change == null || !change.pressed) {
                            // Released finger -> automatically select the color underneath!
                            latestOnColorPicked(sampledColor)
                            break
                        }
                        change.consume()
                        val nextPos = Offset(
                            change.position.x.coerceIn(0f, w),
                            change.position.y.coerceIn(0f, h)
                        )
                        reticlePos = nextPos
                        sampledColor = sampleAt(nextPos, w, h)
                    }
                }
            }
            .testTag("canvas_eyedropper_reticle")
    ) {
        val center = reticlePos ?: Offset(size.width * 0.5f, size.height * 0.5f)
        val activeColor = latestPixelMap?.let { map ->
            if (map.width > 0 && map.height > 0 && size.width > 0f && size.height > 0f) {
                val px = ((center.x / size.width) * map.width).toInt().coerceIn(0, map.width - 1)
                val py = ((center.y / size.height) * map.height).toInt().coerceIn(0, map.height - 1)
                map[px, py]
            } else sampledColor
        } ?: sampledColor

        val ringRadius = 25.dp.toPx()
        val ringStroke = 8.dp.toPx()

        // Soft outer shadow ring for contrast on any scene
        drawCircle(
            color = Color.Black.copy(alpha = 0.45f),
            radius = ringRadius + ringStroke * 0.5f + 2.dp.toPx(),
            center = center,
            style = Stroke(width = 3.dp.toPx())
        )
        // Main color preview ring showing live sampled pixel color
        drawCircle(
            color = activeColor,
            radius = ringRadius,
            center = center,
            style = Stroke(width = ringStroke)
        )
        // Crisp white outer border
        drawCircle(
            color = Color.White,
            radius = ringRadius + ringStroke * 0.5f,
            center = center,
            style = Stroke(width = 2.dp.toPx())
        )
        // Subtle dark inner border defining the transparent sampling window
        drawCircle(
            color = Color.Black.copy(alpha = 0.65f),
            radius = ringRadius - ringStroke * 0.5f,
            center = center,
            style = Stroke(width = 1.dp.toPx())
        )
        // Exact center crosshair dot
        drawCircle(
            color = Color.Black.copy(alpha = 0.75f),
            radius = 3.dp.toPx(),
            center = center
        )
        drawCircle(
            color = Color.White,
            radius = 2.dp.toPx(),
            center = center
        )
    }
}

/**
 * Single-instance hardware-accelerated layer object.
 * Does NOT hold pointerInput, does NOT render selection outlines, and NEVER resizes on selection.
 */
@Composable
private fun LayerObjectNode(
    layer: EditorLayer,
    projectAspectRatio: Float,
    liveTransformsState: State<Map<String, TransformState>>,
    filter: FilterSettings,
    shadowEffects: LayerShadowBundle,
    mask: LayerMaskData = LayerMaskData(),
    eraserMask: EraserMaskData = EraserMaskData(),
    activeEraseStroke: MaskStroke? = null,
    embossPreviewFrame: RenderedEffectFrame? = null,
    bypassSavedEmboss: Boolean = false,
    currentTimeUs: Long,
    isPlaying: Boolean,
    isCropMode: Boolean,
    backdropBitmap: android.graphics.Bitmap? = null,
    onMediaLoaded: () -> Unit = {},
    onTextMeasured: (IntSize) -> Unit
) {
    val context = LocalContext.current
    val savedUnified = layer.unifiedEffect?.takeIf { it.isActive && !bypassSavedEmboss }
    val savedEmboss = layer.embossEffect?.takeIf { it.isActive && !bypassSavedEmboss }
    val savedDepth = layer.depthEffect?.takeIf { it.isActive && !bypassSavedEmboss }

    val (finalKey, previewKey) = remember(
        layer.id,
        projectAspectRatio,
        savedUnified,
        savedDepth,
        savedEmboss,
        layer.mediaUri,
        layer.useDemoArt,
        layer.textStyle,
        layer.drawingData
    ) {
        when {
            savedUnified != null && savedUnified.type != null ->
                EmbossLayerSourceLoader.buildUnifiedEffectRenderKey(layer, savedUnified, "FINAL", projectAspectRatio) to
                    EmbossLayerSourceLoader.buildUnifiedEffectRenderKey(layer, savedUnified, "PREVIEW", projectAspectRatio)
            savedDepth != null && savedDepth.type != null ->
                EmbossLayerSourceLoader.buildDepthRenderKey(layer, savedDepth, "FINAL", projectAspectRatio) to
                    EmbossLayerSourceLoader.buildDepthRenderKey(layer, savedDepth, "PREVIEW", projectAspectRatio)
            savedEmboss != null && savedEmboss.style != null ->
                EmbossLayerSourceLoader.buildRenderKey(layer, savedEmboss, "FINAL", projectAspectRatio) to
                    EmbossLayerSourceLoader.buildRenderKey(layer, savedEmboss, "PREVIEW", projectAspectRatio)
            else -> null to null
        }
    }

    val cacheVer = EmbossLayerSourceLoader.cacheVersion
    val syncCached = remember(finalKey, previewKey, cacheVer) {
        if (finalKey != null && previewKey != null) {
            EmbossLayerSourceLoader.getBestCachedRender(finalKey, previewKey)
        } else {
            null
        }
    }
    var upgradedFinalFrame by remember(finalKey) { mutableStateOf<RenderedEffectFrame?>(null) }

    LaunchedEffect(finalKey, embossPreviewFrame != null) {
        if (embossPreviewFrame != null || finalKey == null) return@LaunchedEffect
        if (syncCached?.second == true) {
            upgradedFinalFrame = syncCached.first
            return@LaunchedEffect
        }
        EmbossLayerSourceLoader.getCachedRender(finalKey)?.let { cachedFinal ->
            upgradedFinalFrame = cachedFinal
            return@LaunchedEffect
        }
        val rendered = EmbossLayerSourceLoader.renderSavedEffectWithFallback(
            context = context,
            layer = layer,
            savedUnified = savedUnified,
            savedDepth = savedDepth,
            savedEmboss = savedEmboss,
            finalKey = finalKey,
            targetAspectRatio = projectAspectRatio
        )
        if (rendered != null) {
            upgradedFinalFrame = rendered
        }
    }

    val activeEffectFrame = (embossPreviewFrame ?: upgradedFinalFrame ?: syncCached?.first)
        ?.takeIf { !it.bitmap.isRecycled }
    val colorFilter = remember(filter) { buildColorMatrixFilter(filter) }
    val colorEraseEffect = remember(eraserMask.enabled, eraserMask.colorEraseArgb, eraserMask.colorEraseTolerance) {
        if (eraserMask.enabled && eraserMask.colorEraseArgb != null) {
            LayerEraserMaskRenderer.createColorEraseRenderEffect(
                eraserMask.colorEraseArgb,
                eraserMask.colorEraseTolerance
            )?.asComposeRenderEffect()
        } else {
            null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val safe = SelectionService.sanitizeTransform(
                    liveTransformsState.value[layer.id] ?: layer.baseTransform
                )
                val zScale = (1f + safe.positionZ / 1000f).coerceIn(0.15f, 4.0f)
                transformOrigin = TransformOrigin.Center
                translationX = safe.positionX
                translationY = safe.positionY
                scaleX = safe.scaleX * zScale * (if (safe.flipX) -1f else 1f)
                scaleY = safe.scaleY * zScale * (if (safe.flipY) -1f else 1f)
                rotationX = safe.rotationXDeg
                rotationY = safe.rotationYDeg
                rotationZ = safe.rotationDeg
                cameraDistance = 14f * density
                alpha = safe.opacity
            }
            .drawWithContent {
                val pxUnit = 0.45f * density
                val sh = shadowEffects.shadow
                val bd = shadowEffects.border
                val st = shadowEffects.stroke

                // 1. Outside / Center Shadow drawn behind layer content
                if (sh.enabled && sh.alpha > 0.005f && sh.placement != EffectPlacement.INSIDE) {
                    drawIntoCanvas { canvas ->
                        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            val baseColor = sh.colorArgb.toInt()
                            val a = ((sh.alpha.coerceIn(0f, 1f)) * 255f).toInt().coerceIn(0, 255)
                            color = android.graphics.Color.argb(
                                a,
                                android.graphics.Color.red(baseColor),
                                android.graphics.Color.green(baseColor),
                                android.graphics.Color.blue(baseColor)
                            )
                            style = android.graphics.Paint.Style.FILL
                            val blurPx = (sh.size * 0.55f * density).coerceAtLeast(0f)
                            if (blurPx > 0.5f) {
                                runCatching {
                                    maskFilter = android.graphics.BlurMaskFilter(blurPx, android.graphics.BlurMaskFilter.Blur.NORMAL)
                                }
                            }
                        }
                        val dx = if (sh.placement == EffectPlacement.OUTSIDE) sh.offsetX * pxUnit else sh.offsetX * pxUnit * 0.35f
                        val dy = if (sh.placement == EffectPlacement.OUTSIDE) sh.offsetY * pxUnit else sh.offsetY * pxUnit * 0.35f
                        val expand = if (sh.placement == EffectPlacement.CENTER) (sh.size * 0.12f * density) else 0f
                        canvas.nativeCanvas.drawRect(
                            -expand + dx,
                            -expand + dy,
                            size.width + expand + dx,
                            size.height + expand + dy,
                            paint
                        )
                    }
                }

                // 2. Main layer content (shape mask + Drawing Mask brush erase cutouts!)
                val hasShapeMask = mask.hasActiveMasks()
                val hasBrushErase = LayerEraserMaskRenderer.hasBrushStrokes(eraserMask, activeEraseStroke)
                if (hasShapeMask || hasBrushErase) {
                    drawIntoCanvas { canvas ->
                        val drawInner: () -> Unit = {
                            if (hasBrushErase) {
                                LayerEraserMaskRenderer.drawErasedContent(
                                    canvas = canvas.nativeCanvas,
                                    width = size.width,
                                    height = size.height,
                                    eraserMask = eraserMask,
                                    activeStroke = activeEraseStroke,
                                    density = density,
                                    drawLayerContent = { drawContent() }
                                )
                            } else {
                                drawContent()
                            }
                        }
                        if (hasShapeMask) {
                            LayerMaskRenderer.drawMaskedContent(
                                canvas = canvas.nativeCanvas,
                                width = size.width,
                                height = size.height,
                                mask = mask,
                                density = density,
                                drawLayerContent = drawInner
                            )
                        } else {
                            drawInner()
                        }
                    }
                } else {
                    drawContent()
                }

                // 3. Inside Shadow drawn clipped inside layer bounds
                if (sh.enabled && sh.alpha > 0.005f && sh.placement == EffectPlacement.INSIDE) {
                    drawIntoCanvas { canvas ->
                        val nc = canvas.nativeCanvas
                        nc.save()
                        nc.clipRect(0f, 0f, size.width, size.height)
                        val spread = (sh.size * 0.35f * density).coerceAtLeast(4f)
                        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            val baseColor = sh.colorArgb.toInt()
                            val a = ((sh.alpha.coerceIn(0f, 1f)) * 255f).toInt().coerceIn(0, 255)
                            color = android.graphics.Color.argb(
                                a,
                                android.graphics.Color.red(baseColor),
                                android.graphics.Color.green(baseColor),
                                android.graphics.Color.blue(baseColor)
                            )
                            style = android.graphics.Paint.Style.STROKE
                            strokeWidth = spread
                            val blurPx = (sh.size * 0.3f * density).coerceAtLeast(0f)
                            if (blurPx > 0.5f) {
                                runCatching {
                                    maskFilter = android.graphics.BlurMaskFilter(blurPx, android.graphics.BlurMaskFilter.Blur.NORMAL)
                                }
                            }
                        }
                        val dx = sh.offsetX * pxUnit
                        val dy = sh.offsetY * pxUnit
                        nc.drawRect(
                            -spread * 0.5f + dx,
                            -spread * 0.5f + dy,
                            size.width + spread * 0.5f + dx,
                            size.height + spread * 0.5f + dy,
                            paint
                        )
                        nc.restore()
                    }
                }

                // 4. Border effect
                if (bd.enabled && bd.size > 0.05f) {
                    drawIntoCanvas { canvas ->
                        val strokePx = bd.size * pxUnit
                        val half = strokePx / 2f
                        val inset = when (bd.placement) {
                            EffectPlacement.INSIDE -> half
                            EffectPlacement.CENTER -> 0f
                            EffectPlacement.OUTSIDE -> -half
                        }
                        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            color = bd.colorArgb.toInt()
                            style = android.graphics.Paint.Style.STROKE
                            strokeWidth = strokePx
                            strokeJoin = android.graphics.Paint.Join.MITER
                        }
                        canvas.nativeCanvas.drawRect(
                            inset,
                            inset,
                            size.width - inset,
                            size.height - inset,
                            paint
                        )
                    }
                }

                // 5. Stroke effect with corner join (Miter / Round / Bevel)
                if (st.enabled && st.size > 0.05f) {
                    drawIntoCanvas { canvas ->
                        val strokePx = st.size * pxUnit
                        val half = strokePx / 2f
                        val inset = when (st.placement) {
                            EffectPlacement.INSIDE -> half
                            EffectPlacement.CENTER -> 0f
                            EffectPlacement.OUTSIDE -> -half
                        }
                        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            color = st.colorArgb.toInt()
                            style = android.graphics.Paint.Style.STROKE
                            strokeWidth = strokePx
                            strokeJoin = when (st.cornerStyle) {
                                StrokeCornerStyle.MITER -> android.graphics.Paint.Join.MITER
                                StrokeCornerStyle.ROUND -> android.graphics.Paint.Join.ROUND
                                StrokeCornerStyle.BEVEL -> android.graphics.Paint.Join.BEVEL
                            }
                            strokeCap = when (st.cornerStyle) {
                                StrokeCornerStyle.ROUND -> android.graphics.Paint.Cap.ROUND
                                else -> android.graphics.Paint.Cap.SQUARE
                            }
                        }
                        canvas.nativeCanvas.drawRect(
                            inset,
                            inset,
                            size.width - inset,
                            size.height - inset,
                            paint
                        )
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (colorEraseEffect != null) {
                        renderEffect = colorEraseEffect
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            if (activeEffectFrame != null) {
                val imageBitmap = remember(activeEffectFrame.bitmap) { activeEffectFrame.bitmap.asImageBitmap() }
                if (activeEffectFrame.hasOutwardPadding) {
                    val padX = activeEffectFrame.padFracX
                    val padY = activeEffectFrame.padFracY
                    Image(
                        bitmap = imageBitmap,
                        contentDescription = layer.name,
                        contentScale = ContentScale.FillBounds,
                        colorFilter = colorFilter,
                        modifier = Modifier
                            .fillMaxSize()
                            .layout { measurable, constraints ->
                                val baseW = constraints.maxWidth.coerceAtLeast(1)
                                val baseH = constraints.maxHeight.coerceAtLeast(1)
                                val expW = (baseW * (1f + 2f * padX)).roundToInt().coerceAtLeast(baseW)
                                val expH = (baseH * (1f + 2f * padY)).roundToInt().coerceAtLeast(baseH)
                                val placeable = measurable.measure(Constraints.fixed(expW, expH))
                                layout(baseW, baseH) {
                                    placeable.placeRelative(
                                        x = -((expW - baseW) / 2f).roundToInt(),
                                        y = -((expH - baseH) / 2f).roundToInt()
                                    )
                                }
                            }
                    )
                } else {
                    val useFitScale = layer.type == LayerType.TEXT || layer.type == LayerType.DRAWING
                    Image(
                        bitmap = imageBitmap,
                        contentDescription = layer.name,
                        contentScale = if (useFitScale) ContentScale.Fit else ContentScale.Crop,
                        colorFilter = colorFilter,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            } else when (layer.type) {
                LayerType.TEXT -> {
                    val ts = layer.textStyle
                    if (ts != null) {
                        CanvasTextDisplay(
                            style = ts,
                            isPlaceholder = false,
                            onTextMeasured = onTextMeasured
                        )
                    }
                }
                LayerType.DRAWING -> {
                    val dd = layer.drawingData ?: DrawingLayerData()
                    val localDensity = LocalDensity.current.density
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawIntoCanvas { canvas ->
                            DrawingCanvasEngine.drawDrawingLayer(
                                canvas = canvas.nativeCanvas,
                                width = size.width,
                                height = size.height,
                                data = dd,
                                density = localDensity,
                                backdropBitmap = backdropBitmap
                            )
                        }
                    }
                }
                LayerType.VIDEO -> {
                    VideoLayerSurface(
                        layer = layer,
                        currentTimeUs = currentTimeUs,
                        isPlaying = isPlaying,
                        colorFilter = colorFilter,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                else -> {
                    when {
                        layer.mediaUri != null -> AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current)
                                .data(layer.mediaUri)
                                .size(CoilSize.ORIGINAL)
                                .crossfade(false)
                                .build(),
                            contentDescription = layer.name,
                            contentScale = ContentScale.Crop,
                            colorFilter = colorFilter,
                            onSuccess = { onMediaLoaded() },
                            modifier = Modifier.fillMaxSize()
                        )
                        layer.useDemoArt -> Image(
                            painter = painterResource(R.drawable.img_demo_scene),
                            contentDescription = layer.name,
                            contentScale = ContentScale.Crop,
                            colorFilter = colorFilter,
                            modifier = Modifier.fillMaxSize()
                        )
                        else -> Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(layer.accentColorHex))
                        )
                    }
                }
            }
        }

        // Optional crop rule-of-thirds grid overlay
        if (isCropMode) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 1.5.dp.toPx()
                drawLine(Color.White.copy(alpha = 0.75f), Offset(size.width / 3f, 0f), Offset(size.width / 3f, size.height), stroke)
                drawLine(Color.White.copy(alpha = 0.75f), Offset(size.width * 2f / 3f, 0f), Offset(size.width * 2f / 3f, size.height), stroke)
                drawLine(Color.White.copy(alpha = 0.75f), Offset(0f, size.height / 3f), Offset(size.width, size.height / 3f), stroke)
                drawLine(Color.White.copy(alpha = 0.75f), Offset(0f, size.height * 2f / 3f), Offset(size.width, size.height * 2f / 3f), stroke)
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(2.5.dp, Color.White, RoundedCornerShape(4.dp))
            )
        }
    }
}

@Composable
private fun CanvasTextDisplay(
    style: TextStyleSettings,
    isPlaceholder: Boolean,
    onTextMeasured: (IntSize) -> Unit
) {
    val font = when (style.fontName) {
        "Bebas Neue" -> BebasNeueFont
        "Permanent Marker" -> PermanentMarkerFont
        "JetBrains Mono" -> JetBrainsMonoFont
        else -> InterFont
    }
    val display = if (isPlaceholder) {
        style.text
    } else {
        when (style.caseMode) {
            TextCaseMode.UPPER -> style.text.uppercase()
            TextCaseMode.LOWER -> style.text.lowercase()
            TextCaseMode.TITLE -> style.text.replaceFirstChar { it.uppercase() }
        }
    }
    val baseColor = Color(style.colorArgb)
    Text(
        text = display,
        style = TextStyle(
            color = if (isPlaceholder) baseColor.copy(alpha = 0.45f) else baseColor,
            fontFamily = font,
            fontSize = style.fontSizeSp.sp,
            fontWeight = if (style.isBold) FontWeight.Bold else FontWeight.Normal,
            fontStyle = if (style.isItalic) FontStyle.Italic else FontStyle.Normal,
            textDecoration = if (style.isUnderline) TextDecoration.Underline else TextDecoration.None,
            letterSpacing = style.letterSpacing.sp,
            lineHeight = (style.fontSizeSp + style.lineSpacing + 4f).sp,
            textAlign = when (style.alignMode) {
                TextAlignMode.START -> TextAlign.Start
                TextAlignMode.CENTER -> TextAlign.Center
                TextAlignMode.END -> TextAlign.End
            },
            shadow = if (style.hasShadow && !isPlaceholder) Shadow(
                color = Color.Black.copy(alpha = 0.75f),
                offset = Offset(2f, 3f),
                blurRadius = 6f
            ) else null
        ),
        modifier = Modifier
            .onSizeChanged(onTextMeasured)
            .padding(12.dp)
    )
}

private fun buildColorMatrixFilter(filter: FilterSettings): ColorFilter? {
    val isIdentity = filter.brightness == 0f && filter.contrast == 1f &&
        filter.saturation == 1f && filter.warmth == 0f && filter.coolness == 0f &&
        !filter.blackAndWhite
    if (isIdentity) return null

    val cm = ColorMatrix()
    if (filter.blackAndWhite) {
        cm.setToSaturation(0f)
    } else {
        cm.setToSaturation(filter.saturation.coerceIn(0f, 2f))
    }

    val c = filter.contrast.coerceIn(0.5f, 2f)
    val b = filter.brightness * 120f
    val warm = filter.warmth * 30f - filter.coolness * 25f
    val cool = filter.coolness * 30f - filter.warmth * 15f
    val translate = (1f - c) * 128f + b

    val contrastMatrix = ColorMatrix(
        floatArrayOf(
            c, 0f, 0f, 0f, translate + warm,
            0f, c, 0f, 0f, translate,
            0f, 0f, c, 0f, translate + cool,
            0f, 0f, 0f, 1f, 0f
        )
    )
    cm.timesAssign(contrastMatrix)
    return ColorFilter.colorMatrix(cm)
}
