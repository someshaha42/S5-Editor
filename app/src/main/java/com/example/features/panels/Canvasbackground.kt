package com.example.features.panels

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.model.CanvasBackgroundMode
import com.example.core.model.CanvasBackgroundSettings
import com.example.core.model.EditorLayer
import com.example.core.model.LayerType
import com.example.features.panels.tools.UnifiedColorButton
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalS5Palette
import kotlin.math.ceil

val CanvasBackgroundBlurSteps: List<Dp> = listOf(6.dp, 12.dp, 20.dp, 30.dp, 44.dp)

/**
 * Shared crisp Black + Dark Grey/Charcoal checkerboard background used by the
 * canvas preview frame, the Top Toolbar swatch, and the Background Option Panel.
 */
@Composable
fun DarkCheckerboardBackground(
    darkColor: Color,
    lightColor: Color,
    tileSizeDp: Dp = 12.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        drawRect(color = darkColor)
        val tilePx = tileSizeDp.toPx()
        if (tilePx <= 0f) return@Canvas
        val cols = ceil(size.width / tilePx).toInt()
        val rows = ceil(size.height / tilePx).toInt()
        val tileSize = Size(tilePx, tilePx)
        for (row in 0 until rows) {
            val startCol = if (row % 2 == 0) 0 else 1
            val y = row * tilePx
            var col = startCol
            while (col < cols) {
                drawRect(
                    color = lightColor,
                    topLeft = Offset(col * tilePx, y),
                    size = tileSize
                )
                col += 2
            }
        }
    }
}

/**
 * Renders the currently configured [CanvasBackgroundSettings] inside any clipped container
 * (used identically by the main preview frame and the small Top Toolbar swatch preview).
 */
@Composable
fun CanvasBackgroundSurface(
    background: CanvasBackgroundSettings,
    referenceLayer: EditorLayer?,
    tileSizeDp: Dp = 12.dp,
    isExporting: Boolean = false,
    exportFormat: String? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
    if (isExporting && background.mode == CanvasBackgroundMode.CHECKERBOARD && exportFormat != null) {
        when (background.resolveForExport(exportFormat)) {
            com.example.core.model.CanvasExportBackground.TRANSPARENT -> {
                Box(modifier = modifier.background(Color.Transparent))
            }
            else -> {
                Box(modifier = modifier.background(Color.Black))
            }
        }
        return
    }
    when (background.mode) {
        CanvasBackgroundMode.CHECKERBOARD -> {
            DarkCheckerboardBackground(
                darkColor = palette.canvasCheckerDark,
                lightColor = palette.canvasCheckerLight,
                tileSizeDp = tileSizeDp,
                modifier = modifier
            )
        }
        CanvasBackgroundMode.SOLID_COLOR -> {
            Box(
                modifier = modifier.background(Color(background.colorArgb))
            )
        }
        CanvasBackgroundMode.IMAGE -> {
            val uri = background.imageUri
            if (!uri.isNullOrBlank()) {
                AsyncImage(
                    model = uri,
                    contentDescription = "Canvas background image",
                    contentScale = ContentScale.Crop,
                    modifier = modifier
                )
            } else {
                DarkCheckerboardBackground(
                    darkColor = palette.canvasCheckerDark,
                    lightColor = palette.canvasCheckerLight,
                    tileSizeDp = tileSizeDp,
                    modifier = modifier
                )
            }
        }
        CanvasBackgroundMode.BLUR -> {
            val intensity = background.blurIntensity.coerceIn(0f, 1f)
            val blurRadius = if (intensity <= 0.005f) {
                0.dp
            } else {
                (intensity * 44f).dp
            }
            val blurModifier = if (blurRadius > 0.dp) modifier.blur(blurRadius) else modifier
            val blurSourceUri = background.imageUri ?: referenceLayer?.mediaUri
            if (!blurSourceUri.isNullOrBlank()) {
                AsyncImage(
                    model = blurSourceUri,
                    contentDescription = "Blurred canvas background",
                    contentScale = ContentScale.Crop,
                    modifier = blurModifier
                )
            } else if (referenceLayer?.useDemoArt == true || referenceLayer == null) {
                Image(
                    painter = painterResource(R.drawable.img_demo_scene),
                    contentDescription = "Blurred canvas background",
                    contentScale = ContentScale.Crop,
                    modifier = blurModifier
                )
            } else {
                Box(
                    modifier = modifier.background(Color(referenceLayer.accentColorHex))
                )
            }
        }
    }
}

/**
 * Resolves the primary visual layer used as the source for blur background & eyedropper sampling.
 */
fun findCanvasReferenceLayer(layers: List<EditorLayer>): EditorLayer? {
    return layers.firstOrNull { it.type != LayerType.AUDIO && it.type != LayerType.TEXT && (it.mediaUri != null || it.useDemoArt) }
        ?: layers.firstOrNull { it.type == LayerType.PHOTO || it.type == LayerType.VIDEO }
}

/**
 * Option Panel Body for Canvas Background selection.
 * Follows the exact visual structure:
 * - Row 1: Checkerboard (default) | Image Picker | 5 Blur Level circle previews
 * - Row 2: COLOR label + Eyedropper | Rainbow Custom Picker | Checkerboard swatch | Color strip
 */
@Composable
fun CanvasBackgroundPanelBody(
    background: CanvasBackgroundSettings,
    referenceLayer: EditorLayer?,
    isEyedropperActive: Boolean,
    onToggleEyedropper: () -> Unit,
    onUpdate: (CanvasBackgroundSettings) -> Unit,
    emptyTargetHint: String? = null
) {
    val palette = LocalS5Palette.current
    @Suppress("UNUSED_VARIABLE") val unusedEyedropper = isEyedropperActive to onToggleEyedropper

    if (emptyTargetHint != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("canvas_background_panel"),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = emptyTargetHint,
                color = palette.textSecondary,
                fontFamily = InterFont,
                fontSize = 13.sp
            )
        }
        return
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            onUpdate(
                background.copy(
                    mode = CanvasBackgroundMode.IMAGE,
                    imageUri = uri.toString()
                )
            )
        }
    }

    val blurSourceUri = background.imageUri ?: referenceLayer?.mediaUri

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("canvas_background_panel"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Row 1: Checkerboard (default) | Image | 5 Blur circles
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 1. Default Dark Checkerboard Circle
            val isCheckerSelected = background.mode == CanvasBackgroundMode.CHECKERBOARD
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .clickable {
                        onUpdate(background.copy(mode = CanvasBackgroundMode.CHECKERBOARD))
                    }
                    .testTag("canvas_bg_checker_circle"),
                contentAlignment = Alignment.Center
            ) {
                DarkCheckerboardBackground(
                    darkColor = palette.canvasCheckerDark,
                    lightColor = palette.canvasCheckerLight,
                    tileSizeDp = 7.dp,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .border(
                            width = if (isCheckerSelected) 2.5.dp else 1.dp,
                            color = if (isCheckerSelected) palette.selectionBorder else palette.borderSubtle,
                            shape = CircleShape
                        )
                )
            }

            // 2. Custom Image Picker Circle (Zero-permission Photo Picker)
            val isImageSelected = background.mode == CanvasBackgroundMode.IMAGE
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .clickable {
                        imagePickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                    .testTag("canvas_bg_image_picker"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(palette.cardElevated)
                        .border(
                            width = if (isImageSelected) 2.5.dp else 1.dp,
                            color = if (isImageSelected) palette.selectionBorder else palette.borderSubtle,
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Image,
                        contentDescription = "Choose background image",
                        tint = palette.textPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // 3. Five progressive Blur Preset circles
            CanvasBackgroundBlurSteps.forEachIndexed { index, blurStep ->
                val isBlurSelected = background.mode == CanvasBackgroundMode.BLUR && background.blurLevel == index
                val previewBlur = (blurStep * 0.45f).coerceAtLeast(1.dp)
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .clickable {
                            onUpdate(
                                background.copy(
                                    mode = CanvasBackgroundMode.BLUR,
                                    blurLevel = index
                                )
                            )
                        }
                        .testTag("canvas_bg_blur_$index"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .border(
                                width = if (isBlurSelected) 2.5.dp else 1.dp,
                                color = if (isBlurSelected) palette.selectionBorder else palette.borderSubtle,
                                shape = CircleShape
                            )
                    ) {
                        if (!blurSourceUri.isNullOrBlank()) {
                            AsyncImage(
                                model = blurSourceUri,
                                contentDescription = "Blur level ${index + 1}",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .blur(previewBlur)
                            )
                        } else {
                            Image(
                                painter = painterResource(R.drawable.img_demo_scene),
                                contentDescription = "Blur level ${index + 1}",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .blur(previewBlur)
                            )
                        }
                    }
                }
            }
        }

        // Subtle divider matching the screenshot's mode indicator line
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(palette.divider)
        )

        // Row 2: COLOR section
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "COLOR",
                color = palette.textSecondary,
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                letterSpacing = 0.8.sp
            )

            UnifiedColorButton(
                label = "Color",
                colorArgb = background.colorArgb,
                onColorChange = { chosenArgb ->
                    onUpdate(
                        background.copy(
                            mode = CanvasBackgroundMode.SOLID_COLOR,
                            colorArgb = chosenArgb
                        )
                    )
                },
                testTag = "canvas_bg_color_button"
            )
        }
    }
}
