package com.example.features.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.core.model.EditorLayer
import com.example.core.model.EditorProject
import com.example.core.model.FilterSettings
import com.example.core.model.LayerType
import com.example.core.model.OptionPanelType
import com.example.core.model.TextAlignMode
import com.example.core.model.TextCaseMode
import com.example.core.model.TransformState
import com.example.core.service.TransformStateService
import com.example.core.service.TwoFingerGestureService
import com.example.ui.theme.BebasNeueFont
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette
import com.example.ui.theme.PermanentMarkerFont
import com.example.ui.theme.S5Red
import kotlin.math.abs

/**
 * Responsive aspect-ratio Canvas preview.
 * Strictly implements:
 * - ONE FINGER = Position X/Y only (never zoom/rotation)
 * - TWO FINGERS = Zoom + Rotation around center only (never position!)
 * - THREE+ FINGERS = Ignored (no transformation!)
 * - Selection Area with visible gap (NO corner points) + 4 circular controls
 */
@Composable
fun CanvasPreviewSection(
    project: EditorProject,
    selectedLayerId: String?,
    currentTimeUs: Long,
    isFullscreen: Boolean,
    activeOptionPanel: OptionPanelType?,
    draftFilter: FilterSettings,
    transformStateService: TransformStateService,
    onSelectLayer: (String?) -> Unit,
    onBeginGesture: () -> Unit,
    onOneFingerDrag: (String, Float, Float) -> Unit,
    onTwoFingerZoomRotate: (String, TwoFingerGestureService.TwoFingerMetrics, TwoFingerGestureService.TwoFingerMetrics) -> Unit,
    onEndGesture: () -> Unit,
    onDeleteLayer: () -> Unit,
    onEditLayer: (EditorLayer) -> Unit,
    onFlipLayer: (String) -> Unit,
    onCornerResize: (String, Float) -> Unit,
    onToggleFullscreen: () -> Unit,
    onOpenMedia: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
    val liveTransforms by transformStateService.liveTransforms.collectAsStateWithLifecycle()

    val visibleLayers = remember(project.layers, currentTimeUs) {
        project.layers
            .filter { !it.isHidden && it.type != LayerType.AUDIO && currentTimeUs in it.startTimeUs..it.endTimeUs }
            .sortedBy { it.trackIndex }
    }

    Box(
        modifier = modifier
            .background(palette.canvasBackdrop)
            .clickable { onSelectLayer(null) },
        contentAlignment = Alignment.Center
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            val targetRatio = project.aspectRatio.ratio.coerceIn(0.3f, 3.0f)
            val containerRatio = if (maxHeight > 0.dp) maxWidth / maxHeight else 1f
            val canvasModifier = if (containerRatio > targetRatio) {
                Modifier.fillMaxHeight().aspectRatio(targetRatio)
            } else {
                Modifier.fillMaxSize().aspectRatio(targetRatio, matchHeightConstraintsFirst = false)
            }

            // Aspect-ratio locked preview frame
            Box(
                modifier = canvasModifier
                    .shadow(10.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFF0A0A0C)),
                contentAlignment = Alignment.Center
            ) {
                if (visibleLayers.isEmpty()) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clickable(onClick = onOpenMedia)
                            .padding(20.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = "Add media",
                            tint = Color.White.copy(alpha = 0.4f),
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "Tap Media to add clip",
                            color = Color.White.copy(alpha = 0.55f),
                            fontFamily = InterFont,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                } else {
                    visibleLayers.forEach { layer ->
                        val transform = liveTransforms[layer.id] ?: layer.baseTransform
                        val isSelected = layer.id == selectedLayerId
                        val effectiveFilter = if (isSelected && activeOptionPanel == OptionPanelType.FILTER) {
                            draftFilter
                        } else layer.filter

                        LayerCanvasObject(
                            layer = layer,
                            transform = transform,
                            filter = effectiveFilter,
                            isSelected = isSelected,
                            isCropMode = isSelected && activeOptionPanel == OptionPanelType.CROP,
                            onSelect = { onSelectLayer(layer.id) },
                            onBeginGesture = onBeginGesture,
                            onOneFingerDrag = { dx, dy -> onOneFingerDrag(layer.id, dx, dy) },
                            onTwoFingerZoomRotate = { b, l -> onTwoFingerZoomRotate(layer.id, b, l) },
                            onEndGesture = onEndGesture,
                            onDelete = onDeleteLayer,
                            onEdit = { onEditLayer(layer) },
                            onFlip = { onFlipLayer(layer.id) },
                            onCornerResize = { factor -> onCornerResize(layer.id, factor) }
                        )
                    }
                }
            }
        }

        // Bottom-right Fullscreen Expand button matching IMG_20261219_160726.jpg
        IconButton(
            onClick = onToggleFullscreen,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 6.dp, bottom = 4.dp)
                .testTag("canvas_fullscreen_button")
        ) {
            Icon(
                imageVector = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                contentDescription = stringResource(R.string.cd_fullscreen),
                tint = Color.White,
                modifier = Modifier.size(30.dp)
            )
        }
    }
}

@Composable
private fun LayerCanvasObject(
    layer: EditorLayer,
    transform: TransformState,
    filter: FilterSettings,
    isSelected: Boolean,
    isCropMode: Boolean,
    onSelect: () -> Unit,
    onBeginGesture: () -> Unit,
    onOneFingerDrag: (Float, Float) -> Unit,
    onTwoFingerZoomRotate: (TwoFingerGestureService.TwoFingerMetrics, TwoFingerGestureService.TwoFingerMetrics) -> Unit,
    onEndGesture: () -> Unit,
    onDelete: () -> Unit,
    onEdit: () -> Unit,
    onFlip: () -> Unit,
    onCornerResize: (Float) -> Unit
) {
    val colorFilter = remember(filter) { buildColorMatrixFilter(filter) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationX = transform.positionX
                translationY = transform.positionY
                scaleX = transform.scaleX * (if (transform.flipX) -1f else 1f)
                scaleY = transform.scaleY * (if (transform.flipY) -1f else 1f)
                rotationZ = transform.rotationDeg
                alpha = transform.opacity.coerceIn(0f, 1f)
            }
            // STRICT GESTURE TRACKER: 1 pointer = position, 2 pointers = zoom+rotate around center, 3+ = ignored
            .pointerInput(layer.id, isSelected) {
                awaitEachGesture {
                    var gestureStarted = false
                    var lastPointerCount = 0
                    var lastSinglePos: Offset? = null
                    var lastTwoMetrics: TwoFingerGestureService.TwoFingerMetrics? = null
                    var moved = false

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        val count = pressed.size

                        if (count == 0) {
                            if (gestureStarted) onEndGesture()
                            else if (!moved) onSelect()
                            break
                        }

                        if (!isSelected) {
                            onSelect()
                        }

                        if (count != lastPointerCount) {
                            // Reset baseline cleanly on pointer-count changes to prevent jumps
                            lastPointerCount = count
                            lastSinglePos = if (count == 1) pressed[0].position else null
                            lastTwoMetrics = if (count == 2) {
                                TwoFingerGestureService.computeMetrics(
                                    pressed[0].position.x, pressed[0].position.y,
                                    pressed[1].position.x, pressed[1].position.y
                                )
                            } else null
                            continue
                        }

                        when (count) {
                            1 -> {
                                val curr = pressed[0].position
                                val prev = lastSinglePos
                                if (prev != null) {
                                    val dx = curr.x - prev.x
                                    val dy = curr.y - prev.y
                                    if (abs(dx) > 0.5f || abs(dy) > 0.5f) {
                                        if (!gestureStarted) {
                                            gestureStarted = true
                                            onBeginGesture()
                                        }
                                        moved = true
                                        onOneFingerDrag(dx, dy)
                                        pressed[0].consume()
                                    }
                                }
                                lastSinglePos = curr
                            }
                            2 -> {
                                val p0 = pressed[0].position
                                val p1 = pressed[1].position
                                val currentMetrics = TwoFingerGestureService.computeMetrics(
                                    p0.x, p0.y, p1.x, p1.y
                                )
                                val prevMetrics = lastTwoMetrics
                                if (prevMetrics != null) {
                                    if (!gestureStarted) {
                                        gestureStarted = true
                                        onBeginGesture()
                                    }
                                    moved = true
                                    onTwoFingerZoomRotate(prevMetrics, currentMetrics)
                                    pressed.forEach { it.consume() }
                                }
                                lastTwoMetrics = currentMetrics
                            }
                            else -> {
                                // 3+ fingers strictly ignored — no transformation
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        // Content with visible padding when selected so selection outline NEVER touches object
        val inset = if (isSelected) 16.dp else 0.dp
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(inset),
            contentAlignment = Alignment.Center
        ) {
            when (layer.type) {
                LayerType.TEXT -> {
                    val ts = layer.textStyle
                    if (ts != null) {
                        val font = when (ts.fontName) {
                            "Bebas Neue" -> BebasNeueFont
                            "Permanent Marker" -> PermanentMarkerFont
                            "JetBrains Mono" -> JetBrainsMonoFont
                            else -> InterFont
                        }
                        val display = when (ts.caseMode) {
                            TextCaseMode.UPPER -> ts.text.uppercase()
                            TextCaseMode.LOWER -> ts.text.lowercase()
                            TextCaseMode.TITLE -> ts.text.replaceFirstChar { it.uppercase() }
                        }
                        Text(
                            text = display,
                            style = TextStyle(
                                color = Color(ts.colorArgb),
                                fontFamily = font,
                                fontSize = ts.fontSizeSp.sp,
                                fontWeight = if (ts.isBold) FontWeight.Bold else FontWeight.Normal,
                                fontStyle = if (ts.isItalic) FontStyle.Italic else FontStyle.Normal,
                                textDecoration = if (ts.isUnderline) TextDecoration.Underline else TextDecoration.None,
                                letterSpacing = ts.letterSpacing.sp,
                                lineHeight = (ts.fontSizeSp + ts.lineSpacing + 4f).sp,
                                textAlign = when (ts.alignMode) {
                                    TextAlignMode.START -> TextAlign.Start
                                    TextAlignMode.CENTER -> TextAlign.Center
                                    TextAlignMode.END -> TextAlign.End
                                },
                                shadow = if (ts.hasShadow) Shadow(
                                    color = Color.Black.copy(alpha = 0.75f),
                                    offset = Offset(2f, 3f),
                                    blurRadius = 6f
                                ) else null
                            ),
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
                else -> {
                    when {
                        layer.mediaUri != null -> AsyncImage(
                            model = layer.mediaUri,
                            contentDescription = layer.name,
                            contentScale = ContentScale.Crop,
                            colorFilter = colorFilter,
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

        // CLEAN SELECTION AREA matching Picsart_26-12-19_09-52-55-785.png:
        // Thin outline with visible gap, NO corner points, 4 circular corner controls
        if (isSelected && !isCropMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(10.dp)
                    .border(1.2.dp, Color.White.copy(alpha = 0.92f))
            )

            // Top-Left: Red Close / Remove circular button
            SelectionCornerBadge(
                icon = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.cd_close),
                bgColor = S5Red,
                iconTint = Color.White,
                onClick = onDelete,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .testTag("selection_close_button")
            )
            // Top-Right: White Edit pencil circular button
            SelectionCornerBadge(
                icon = Icons.Rounded.Edit,
                contentDescription = stringResource(R.string.cd_edit_layer),
                bgColor = Color.White,
                iconTint = Color(0xFF1A1A1E),
                onClick = onEdit,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .testTag("selection_edit_button")
            )
            // Bottom-Left: White Flip horizontal circular button
            SelectionCornerBadge(
                icon = Icons.Rounded.Flip,
                contentDescription = stringResource(R.string.cd_flip_layer),
                bgColor = Color.White,
                iconTint = Color(0xFF1A1A1E),
                onClick = onFlip,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .testTag("selection_flip_button")
            )
            // Bottom-Right: White Resize / Transform circular handle
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .minimumInteractiveComponentSize()
                    .size(30.dp)
                    .shadow(4.dp, CircleShape)
                    .clip(CircleShape)
                    .background(Color.White)
                    .pointerInput(layer.id) {
                        detectDragGestures(
                            onDragStart = { onBeginGesture() },
                            onDragEnd = { onEndGesture() },
                            onDragCancel = { onEndGesture() }
                        ) { change, dragAmount ->
                            change.consume()
                            val factor = (1f + (dragAmount.x + dragAmount.y) * 0.004f).coerceIn(0.92f, 1.08f)
                            onCornerResize(factor)
                        }
                    }
                    .testTag("selection_resize_handle"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.OpenInFull,
                    contentDescription = stringResource(R.string.cd_resize_layer),
                    tint = Color(0xFF1A1A1E),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun SelectionCornerBadge(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    bgColor: Color,
    iconTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(30.dp)
            .shadow(4.dp, CircleShape)
            .clip(CircleShape)
            .background(bgColor)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(16.dp)
        )
    }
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
