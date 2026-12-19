package com.example.features.panels

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette
import com.example.ui.theme.S5Red
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ceil

val CanvasBackgroundBlurSteps: List<Dp> = listOf(6.dp, 12.dp, 20.dp, 30.dp, 44.dp)

private val CanvasPresetColors: List<Long> = listOf(
    0xFFFFFFFF, // White
    0xFFD1D5DB, // Light Grey
    0xFF9CA3AF, // Silver Grey
    0xFF6B7280, // Slate Grey
    0xFF000000, // Black
    0xFFF8BBD0, // Soft Pink
    0xFFF48FB1, // Rose
    0xFFF26D6D, // Coral Red
    0xFFE53935, // Red
    0xFFB71C1C, // Deep Red
    0xFFFDE68A, // Cream Yellow
    0xFFFBBF24, // Amber
    0xFFF97316, // Orange
    0xFF10B981, // Green
    0xFF06B6D4, // Cyan
    0xFF2563EB, // Blue
    0xFF4F46E5, // Indigo
    0xFF9333EA  // Purple
)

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
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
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
            val blurRadius = CanvasBackgroundBlurSteps[
                background.blurLevel.coerceIn(0, CanvasBackgroundBlurSteps.lastIndex)
            ]
            val blurSourceUri = background.imageUri ?: referenceLayer?.mediaUri
            if (!blurSourceUri.isNullOrBlank()) {
                AsyncImage(
                    model = blurSourceUri,
                    contentDescription = "Blurred canvas background",
                    contentScale = ContentScale.Crop,
                    modifier = modifier.blur(blurRadius)
                )
            } else if (referenceLayer?.useDemoArt == true || referenceLayer == null) {
                Image(
                    painter = painterResource(R.drawable.img_demo_scene),
                    contentDescription = "Blurred canvas background",
                    contentScale = ContentScale.Crop,
                    modifier = modifier.blur(blurRadius)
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
    onUpdate: (CanvasBackgroundSettings) -> Unit
) {
    val palette = LocalS5Palette.current
    var showColorWheelDialog by remember { mutableStateOf(false) }
    var showEyedropperDialog by remember { mutableStateOf(false) }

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
                            color = if (isCheckerSelected) Color.White else palette.borderSubtle,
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
                            color = if (isImageSelected) Color.White else palette.borderSubtle,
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
                                color = if (isBlurSelected) Color.White else palette.borderSubtle,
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
                .background(palette.borderSubtle.copy(alpha = 0.45f))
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

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Eyedropper / Pen Drop button (samples real pixel color from image)
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.cardElevated)
                        .border(1.dp, palette.borderSubtle, RoundedCornerShape(6.dp))
                        .clickable { showEyedropperDialog = true }
                        .testTag("canvas_bg_eyedropper"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Colorize,
                        contentDescription = "Pick color from image",
                        tint = palette.textPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Spacer(Modifier.width(8.dp))

                // Rainbow Custom Color Picker square
                val rainbowBrush = remember {
                    Brush.sweepGradient(
                        listOf(
                            Color.Red,
                            Color.Yellow,
                            Color.Green,
                            Color.Cyan,
                            Color.Blue,
                            Color.Magenta,
                            Color.Red
                        )
                    )
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(rainbowBrush)
                        .border(1.dp, palette.borderSubtle, RoundedCornerShape(6.dp))
                        .clickable { showColorWheelDialog = true }
                        .testTag("canvas_bg_custom_picker")
                )

                Spacer(Modifier.width(10.dp))

                // Touching swatch strip starting with the default Dark Checkerboard swatch
                Row(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .border(1.dp, palette.borderSubtle.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                ) {
                    val isCheckerSwatchSelected = background.mode == CanvasBackgroundMode.CHECKERBOARD
                    Box(
                        modifier = Modifier
                            .width(40.dp)
                            .fillMaxHeight()
                            .clickable {
                                onUpdate(background.copy(mode = CanvasBackgroundMode.CHECKERBOARD))
                            }
                            .testTag("canvas_bg_swatch_checker")
                    ) {
                        DarkCheckerboardBackground(
                            darkColor = palette.canvasCheckerDark,
                            lightColor = palette.canvasCheckerLight,
                            tileSizeDp = 6.dp,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (isCheckerSwatchSelected) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .border(2.5.dp, Color.White)
                            )
                        }
                    }

                    CanvasPresetColors.forEachIndexed { index, colorArgb ->
                        val isSelected = background.mode == CanvasBackgroundMode.SOLID_COLOR &&
                            background.colorArgb == colorArgb
                        Box(
                            modifier = Modifier
                                .width(36.dp)
                                .fillMaxHeight()
                                .background(Color(colorArgb))
                                .then(
                                    if (isSelected) Modifier.border(2.5.dp, Color.White)
                                    else Modifier
                                )
                                .clickable {
                                    onUpdate(
                                        background.copy(
                                            mode = CanvasBackgroundMode.SOLID_COLOR,
                                            colorArgb = colorArgb
                                        )
                                    )
                                }
                                .testTag("canvas_bg_swatch_$index")
                        )
                    }
                }
            }
        }
    }

    if (showColorWheelDialog) {
        CustomColorPickerDialog(
            initialColor = Color(background.colorArgb),
            onDismiss = { showColorWheelDialog = false },
            onSelectColor = { chosen ->
                showColorWheelDialog = false
                onUpdate(
                    background.copy(
                        mode = CanvasBackgroundMode.SOLID_COLOR,
                        colorArgb = chosen.toArgb().toLong() and 0xFFFFFFFFL
                    )
                )
            }
        )
    }

    if (showEyedropperDialog) {
        ImageEyedropperDialog(
            sourceUri = blurSourceUri,
            fallbackColor = Color(background.colorArgb),
            onDismiss = { showEyedropperDialog = false },
            onPickColor = { picked ->
                showEyedropperDialog = false
                onUpdate(
                    background.copy(
                        mode = CanvasBackgroundMode.SOLID_COLOR,
                        colorArgb = picked.toArgb().toLong() and 0xFFFFFFFFL
                    )
                )
            }
        )
    }
}

@Composable
private fun CustomColorPickerDialog(
    initialColor: Color,
    onDismiss: () -> Unit,
    onSelectColor: (Color) -> Unit
) {
    val palette = LocalS5Palette.current
    val initialHsv = remember(initialColor) {
        FloatArray(3).also { AndroidColor.colorToHSV(initialColor.toArgb(), it) }
    }
    var hue by remember { mutableFloatStateOf(initialHsv[0]) }
    var sat by remember { mutableFloatStateOf(initialHsv[1]) }
    var value by remember { mutableFloatStateOf(initialHsv[2]) }
    val previewColor = Color(AndroidColor.HSVToColor(floatArrayOf(hue, sat, value)))
    val hexText = "#%06X".format(previewColor.toArgb() and 0xFFFFFF)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.cardElevated,
        title = {
            Text(
                text = "Custom Color",
                color = palette.textPrimary,
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(previewColor)
                            .border(1.dp, palette.borderSubtle, RoundedCornerShape(8.dp))
                    )
                    Text(
                        text = hexText,
                        color = palette.textPrimary,
                        fontFamily = JetBrainsMonoFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }

                Column {
                    Text("Hue", color = palette.textSecondary, fontSize = 12.sp)
                    Slider(
                        value = hue,
                        onValueChange = { hue = it },
                        valueRange = 0f..360f,
                        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = previewColor)
                    )
                }
                Column {
                    Text("Saturation", color = palette.textSecondary, fontSize = 12.sp)
                    Slider(
                        value = sat,
                        onValueChange = { sat = it },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = S5Red)
                    )
                }
                Column {
                    Text("Brightness", color = palette.textSecondary, fontSize = 12.sp)
                    Slider(
                        value = value,
                        onValueChange = { value = it },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = S5Red)
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = palette.textSecondary)
            }
        },
        confirmButton = {
            TextButton(onClick = { onSelectColor(previewColor) }) {
                Text("Apply", color = S5Red, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun ImageEyedropperDialog(
    sourceUri: String?,
    fallbackColor: Color,
    onDismiss: () -> Unit,
    onPickColor: (Color) -> Unit
) {
    val context = LocalContext.current
    val palette = LocalS5Palette.current
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var sampledColor by remember { mutableStateOf(fallbackColor) }

    LaunchedEffect(sourceUri) {
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                if (!sourceUri.isNullOrBlank()) {
                    context.contentResolver.openInputStream(Uri.parse(sourceUri))?.use { stream ->
                        BitmapFactory.decodeStream(stream)
                    }
                } else {
                    BitmapFactory.decodeResource(context.resources, R.drawable.img_demo_scene)
                }
            }.getOrNull()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.cardElevated,
        title = {
            Text(
                text = "Pick Color from Image",
                color = palette.textPrimary,
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val bmp = bitmap
                if (bmp != null) {
                    val imgBitmap = remember(bmp) { bmp.asImageBitmap() }
                    val ratio = (bmp.width.toFloat() / bmp.height.coerceAtLeast(1)).coerceIn(0.6f, 1.8f)
                    Image(
                        bitmap = imgBitmap,
                        contentDescription = "Tap to sample color",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(ratio)
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, palette.borderSubtle, RoundedCornerShape(8.dp))
                            .pointerInput(bmp) {
                                detectTapGestures { offset ->
                                    val px = ((offset.x / size.width.coerceAtLeast(1)) * bmp.width)
                                        .toInt()
                                        .coerceIn(0, bmp.width - 1)
                                    val py = ((offset.y / size.height.coerceAtLeast(1)) * bmp.height)
                                        .toInt()
                                        .coerceIn(0, bmp.height - 1)
                                    sampledColor = Color(bmp.getPixel(px, py))
                                }
                            }
                            .pointerInput(bmp) {
                                detectDragGestures { change, _ ->
                                    change.consume()
                                    val px = ((change.position.x / size.width.coerceAtLeast(1)) * bmp.width)
                                        .toInt()
                                        .coerceIn(0, bmp.width - 1)
                                    val py = ((change.position.y / size.height.coerceAtLeast(1)) * bmp.height)
                                        .toInt()
                                        .coerceIn(0, bmp.height - 1)
                                    sampledColor = Color(bmp.getPixel(px, py))
                                }
                            }
                    )
                } else {
                    Text(
                        text = "Loading image…",
                        color = palette.textSecondary,
                        fontSize = 13.sp
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(sampledColor)
                            .border(1.5.dp, Color.White, CircleShape)
                    )
                    Text(
                        text = "#%06X".format(sampledColor.toArgb() and 0xFFFFFF),
                        color = palette.textPrimary,
                        fontFamily = JetBrainsMonoFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = palette.textSecondary)
            }
        },
        confirmButton = {
            TextButton(onClick = { onPickColor(sampledColor) }) {
                Text("Apply", color = S5Red, fontWeight = FontWeight.Bold)
            }
        }
    )
}
