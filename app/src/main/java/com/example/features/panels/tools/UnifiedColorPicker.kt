package com.example.features.panels.tools

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

private val PickerBg = Color(0xFF141820)
private val PickerBadgeBg = Color(0xFF232730)
private val PickerSurface = Color(0xFF2A2F3A)
private val PickerBorder = Color(0xFF3A4150)
private val PickerTextPrimary = Color(0xFFF3F5F8)
private val PickerTextMuted = Color(0xFFB4BCC8)
private val PickerCheckerLight = Color(0xFFFFFFFF)
private val PickerCheckerDark = Color(0xFFC8CED8)

/**
 * Host callback provided by EditorScreen so the Eyedropper (+) tool INSIDE
 * [UnifiedColorPickerDialog] can temporarily reveal the live canvas, let the user
 * drag & sample any pixel directly from the screen, and automatically re-open the
 * picker with the sampled color applied.
 */
val LocalColorPickerEyedropper = compositionLocalOf<((onColorPicked: (Long) -> Unit) -> Unit)?> { null }

/**
 * Single compact color button used everywhere in the app where a color can be chosen.
 * Shows ONLY the small swatch icon of the currently selected color (with checkerboard
 * when semi-transparent), the label text, and its HEX code. Tapping opens the complete
 * self-contained [UnifiedColorPickerDialog] (Wheel, Triangle, Eyedropper +, Preview,
 * Editable HEX, and Vertical Checkerboard Opacity Slider).
 */
@Composable
fun UnifiedColorButton(
    colorArgb: Long,
    onColorChange: (Long) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "Color",
    onClickOverride: (() -> Unit)? = null,
    testTag: String = "unified_color_button"
) {
    val latestOnColorChange by rememberUpdatedState(onColorChange)
    val eyedropperHost = LocalColorPickerEyedropper.current

    var showPicker by remember { mutableStateOf(false) }
    var activeColorArgb by remember { mutableStateOf(colorArgb) }
    if (!showPicker) {
        activeColorArgb = colorArgb
    }

    val safeColorInt = colorArgb.toInt()
    val alphaInt = AndroidColor.alpha(safeColorInt)
    val alphaPct = ((alphaInt / 255f) * 100f).roundToInt().coerceIn(0, 100)
    val hexText = "#%06X".format(safeColorInt and 0xFFFFFF)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .height(46.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(PickerSurface)
            .border(1.dp, PickerBorder, RoundedCornerShape(10.dp))
            .clickable(role = Role.Button) {
                if (onClickOverride != null) {
                    onClickOverride()
                } else {
                    activeColorArgb = colorArgb
                    showPicker = true
                }
            }
            .padding(horizontal = 12.dp)
            .semantics {
                contentDescription = "$label $hexText, $alphaPct percent opacity, tap to edit"
            }
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Small color swatch icon with subtle checkerboard behind transparent colors
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .border(1.8.dp, Color.White, RoundedCornerShape(6.dp))
            ) {
                if (alphaInt < 255) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cell = 6.dp.toPx()
                        val cols = (size.width / cell).toInt() + 1
                        val rows = (size.height / cell).toInt() + 1
                        for (r in 0..rows) {
                            for (c in 0..cols) {
                                drawRect(
                                    color = if ((r + c) % 2 == 0) PickerCheckerLight else PickerCheckerDark,
                                    topLeft = Offset(c * cell, r * cell),
                                    size = Size(cell, cell)
                                )
                            }
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(safeColorInt))
                )
            }
            Text(
                text = label,
                color = PickerTextPrimary,
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                maxLines = 1
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = hexText,
                color = PickerTextPrimary,
                fontFamily = JetBrainsMonoFont,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                maxLines = 1
            )
            if (alphaInt < 255) {
                Text(
                    text = "$alphaPct%",
                    color = PickerTextMuted,
                    fontFamily = JetBrainsMonoFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 10.sp,
                    maxLines = 1
                )
            }
        }
    }

    if (showPicker) {
        UnifiedColorPickerDialog(
            initialColorArgb = activeColorArgb,
            onColorChange = { updated ->
                activeColorArgb = updated
                latestOnColorChange(updated)
            },
            onRequestEyedropper = if (eyedropperHost != null) {
                {
                    val currentAlphaByte = activeColorArgb and 0xFF000000L
                    showPicker = false
                    eyedropperHost { pickedRgb ->
                        val merged = (currentAlphaByte) or (pickedRgb and 0x00FFFFFFL)
                        activeColorArgb = merged
                        latestOnColorChange(merged)
                        showPicker = true
                    }
                }
            } else null,
            onDismiss = { showPicker = false }
        )
    }
}

/**
 * Complete self-contained Color Picker Interface matching the user's reference image:
 * 1. Circular Rainbow Hue Wheel with draggable white-ringed handle
 * 2. Equilateral White/Black/Hue Color Triangle with draggable white-ringed handle
 * 3. Floating Eyedropper Tool (+) on the top-left of the wheel for live screen sampling
 * 4. Selected Color Preview (top half of split badge with checkerboard alpha support)
 * 5. Editable HEX Color Code (bottom half of split badge — tap to type/edit)
 * 6. Vertical Pill-Shaped Checkerboard Opacity Slider (0%–100%) on the right side
 * All controls stay strictly inside this panel and synchronize in real time.
 */
@Composable
fun UnifiedColorPickerDialog(
    initialColorArgb: Long,
    onColorChange: (Long) -> Unit,
    onDismiss: () -> Unit,
    onRequestEyedropper: (() -> Unit)? = null
) {
    val latestOnColorChange by rememberUpdatedState(onColorChange)
    val latestOnDismiss by rememberUpdatedState(onDismiss)

    val initInt = initialColorArgb.toInt()
    val initHsv = remember(initialColorArgb) {
        FloatArray(3).also { AndroidColor.colorToHSV(initInt, it) }
    }
    var hue by remember(initialColorArgb) { mutableFloatStateOf(initHsv[0].coerceIn(0f, 359.99f)) }
    var sat by remember(initialColorArgb) { mutableFloatStateOf(initHsv[1].coerceIn(0f, 1f)) }
    var value by remember(initialColorArgb) { mutableFloatStateOf(initHsv[2].coerceIn(0f, 1f)) }
    var alpha by remember(initialColorArgb) { mutableFloatStateOf(AndroidColor.alpha(initInt) / 255f) }

    var isEditingHex by remember { mutableStateOf(false) }
    var hexDraft by remember { mutableStateOf("") }
    var hexError by remember { mutableStateOf(false) }
    val hexFocusRequester = remember { FocusRequester() }

    val alphaInt = (alpha * 255f).roundToInt().coerceIn(0, 255)
    val alphaPct = (alpha * 100f).roundToInt().coerceIn(0, 100)
    val pureHueColor = Color.hsv(hue, 1f, 1f)
    val opaqueColorInt = AndroidColor.HSVToColor(255, floatArrayOf(hue, sat, value))
    val currentColorInt = AndroidColor.HSVToColor(alphaInt, floatArrayOf(hue, sat, value))
    val opaqueColor = Color(opaqueColorInt)
    val currentColor = Color(currentColorInt)
    val hexText = "#%06X".format(opaqueColorInt and 0xFFFFFF)

    fun emitColor() {
        val a = (alpha * 255f).roundToInt().coerceIn(0, 255)
        val argb = AndroidColor.HSVToColor(a, floatArrayOf(hue, sat, value)).toLong() and 0xFFFFFFFFL
        latestOnColorChange(argb)
    }

    fun applyHexInput(raw: String, closeEditor: Boolean) {
        val cleaned = raw.trim().removePrefix("#").uppercase()
        val parsedRgb: Int? = when (cleaned.length) {
            3 -> runCatching {
                val r = cleaned[0].toString().repeat(2)
                val g = cleaned[1].toString().repeat(2)
                val b = cleaned[2].toString().repeat(2)
                AndroidColor.parseColor("#$r$g$b")
            }.getOrNull()
            6 -> runCatching { AndroidColor.parseColor("#$cleaned") }.getOrNull()
            8 -> runCatching {
                val full = AndroidColor.parseColor("#$cleaned")
                alpha = AndroidColor.alpha(full) / 255f
                full
            }.getOrNull()
            else -> null
        }

        if (parsedRgb != null) {
            val hsv = FloatArray(3)
            AndroidColor.colorToHSV(parsedRgb, hsv)
            hue = hsv[0].coerceIn(0f, 359.99f)
            sat = hsv[1].coerceIn(0f, 1f)
            value = hsv[2].coerceIn(0f, 1f)
            hexError = false
            emitColor()
            if (closeEditor) isEditingHex = false
        } else {
            hexError = true
        }
    }

    LaunchedEffect(isEditingHex) {
        if (isEditingHex) {
            runCatching { hexFocusRequester.requestFocus() }
        }
    }

    Dialog(
        onDismissRequest = { latestOnDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BackHandler {
            if (isEditingHex) {
                isEditingHex = false
                hexError = false
            } else {
                latestOnDismiss()
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x99000000))
                .clickable { latestOnDismiss() }
                .padding(horizontal = 16.dp, vertical = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 368.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(PickerBg)
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(26.dp))
                    .clickable(enabled = false) {}
                    .padding(horizontal = 14.dp, vertical = 14.dp)
                    .testTag("unified_color_picker_dialog"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Header Row: Back Arrow + Split Color Preview / Editable HEX Badge
                Box(modifier = Modifier.fillMaxWidth()) {
                    IconButton(
                        onClick = { latestOnDismiss() },
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .testTag("color_picker_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Apply color and go back",
                            tint = PickerTextPrimary
                        )
                    }

                    // Split circular preview badge matching reference image
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .width(96.dp)
                            .shadow(8.dp, RoundedCornerShape(48.dp))
                            .clip(RoundedCornerShape(48.dp))
                            .background(PickerBadgeBg)
                            .border(
                                width = if (hexError && isEditingHex) 1.6.dp else 1.2.dp,
                                color = if (hexError && isEditingHex) Color(0xFFFF4D4F) else Color.White.copy(alpha = 0.18f),
                                shape = RoundedCornerShape(48.dp)
                            )
                            .clickable(role = Role.Button) {
                                if (!isEditingHex) {
                                    hexDraft = hexText
                                    hexError = false
                                    isEditingHex = true
                                }
                            }
                            .testTag("color_picker_preview_badge"),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Top half: Selected Color Preview with checkerboard underneath
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(36.dp)
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val cell = 6.dp.toPx()
                                val cols = (size.width / cell).toInt() + 1
                                val rows = (size.height / cell).toInt() + 1
                                for (r in 0..rows) {
                                    for (c in 0..cols) {
                                        drawRect(
                                            color = if ((r + c) % 2 == 0) PickerCheckerLight else PickerCheckerDark,
                                            topLeft = Offset(c * cell, r * cell),
                                            size = Size(cell, cell)
                                        )
                                    }
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(currentColor)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(Color.Black.copy(alpha = 0.5f))
                        )

                        // Bottom half: HEX Code (tap to edit directly)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(30.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = hexText,
                                color = PickerTextPrimary,
                                fontFamily = JetBrainsMonoFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp,
                                maxLines = 1,
                                modifier = Modifier.testTag("color_picker_hex_label")
                            )
                        }
                    }
                }

                // Inline editable HEX input strip when the user taps the HEX badge
                if (isEditingHex) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth(0.82f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(PickerSurface)
                            .border(
                                width = 1.dp,
                                color = if (hexError) Color(0xFFFF4D4F) else PickerBorder,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        BasicTextField(
                            value = hexDraft,
                            onValueChange = { input ->
                                val filtered = input.filter { it == '#' || it.isLetterOrDigit() }.take(9).uppercase()
                                hexDraft = filtered
                                val raw = filtered.removePrefix("#")
                                if (raw.length == 6 || raw.length == 8) {
                                    applyHexInput(filtered, closeEditor = false)
                                } else {
                                    hexError = false
                                }
                            },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = PickerTextPrimary,
                                fontFamily = JetBrainsMonoFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            ),
                            cursorBrush = SolidColor(PickerTextPrimary),
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Characters,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = { applyHexInput(hexDraft, closeEditor = true) }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 8.dp)
                                .focusRequester(hexFocusRequester)
                                .testTag("color_picker_hex_input")
                        )
                        IconButton(
                            onClick = { applyHexInput(hexDraft, closeEditor = true) },
                            modifier = Modifier.testTag("color_picker_hex_apply")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Apply HEX code",
                                tint = if (hexError) Color(0xFFFF4D4F) else Color(0xFF4ADE80),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // Main Picker Row: [Wheel + Triangle + Eyedropper (+)]  |  [Vertical Opacity Slider]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Left/Center: Hue Ring + Inner SV Triangle + Floating Eyedropper (+) Tool
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                    ) {
                        WheelAndTriangleColorCanvas(
                            hue = hue,
                            sat = sat,
                            value = value,
                            pureHueColor = pureHueColor,
                            opaqueColor = opaqueColor,
                            onHueChange = { newHue ->
                                hue = newHue
                                emitColor()
                            },
                            onSvChange = { newSat, newVal ->
                                sat = newSat
                                value = newVal
                                emitColor()
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(4.dp)
                                .testTag("color_wheel_triangle_canvas")
                        )

                        // Floating Eyedropper (+) Tool on top-left matching reference image
                        if (onRequestEyedropper != null) {
                            EyedropperPlusButton(
                                accentColor = opaqueColor,
                                onClick = onRequestEyedropper,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .offset(x = (-6).dp, y = (-8).dp)
                            )
                        }
                    }

                    // Right Side: Vertical Pill-Shaped Checkerboard Opacity Slider (0%–100%)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        VerticalOpacitySlider(
                            rgbColor = opaqueColor,
                            alpha = alpha,
                            onAlphaChange = { newAlpha ->
                                alpha = newAlpha
                                emitColor()
                            },
                            modifier = Modifier
                                .width(48.dp)
                                .height(228.dp)
                                .testTag("color_picker_opacity_slider")
                        )
                        Text(
                            text = "$alphaPct%",
                            color = PickerTextMuted,
                            fontFamily = JetBrainsMonoFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            modifier = Modifier.testTag("color_picker_opacity_label")
                        )
                    }
                }
            }
        }
    }
}

/**
 * Styled Eyedropper (+) button matching the attached reference image:
 * Tilted pipette glass dropper with liquid tip + raised circular "+" badge.
 */
@Composable
private fun EyedropperPlusButton(
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val badgeColor = if (accentColor.red + accentColor.green + accentColor.blue < 0.2f) {
        Color(0xFF2563EB)
    } else {
        accentColor
    }

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(56.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Pick color from screen" }
            .testTag("color_picker_eyedropper_button"),
        contentAlignment = Alignment.Center
    ) {
        // Tilted pipette body drawn cleanly with Canvas
        Canvas(
            modifier = Modifier
                .size(44.dp)
                .offset(x = (-3).dp, y = 4.dp)
        ) {
            rotate(degrees = -42f, pivot = Offset(size.width * 0.5f, size.height * 0.5f)) {
                val cx = size.width * 0.5f
                val bodyW = 10.dp.toPx()
                val bodyTop = size.height * 0.34f
                val bodyBottom = size.height * 0.88f

                // Glass pipette barrel
                drawRoundRect(
                    color = Color(0xFF323946),
                    topLeft = Offset(cx - bodyW * 0.5f, bodyTop),
                    size = Size(bodyW, bodyBottom - bodyTop),
                    cornerRadius = CornerRadius(bodyW * 0.5f, bodyW * 0.5f)
                )
                // Liquid inside tip
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(badgeColor, Color(0xFF38BDF8))),
                    topLeft = Offset(cx - bodyW * 0.34f, bodyTop + (bodyBottom - bodyTop) * 0.42f),
                    size = Size(bodyW * 0.68f, (bodyBottom - bodyTop) * 0.52f),
                    cornerRadius = CornerRadius(bodyW * 0.34f, bodyW * 0.34f)
                )
                // Crisp glass outline
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.88f),
                    topLeft = Offset(cx - bodyW * 0.5f, bodyTop),
                    size = Size(bodyW, bodyBottom - bodyTop),
                    cornerRadius = CornerRadius(bodyW * 0.5f, bodyW * 0.5f),
                    style = Stroke(width = 1.4.dp.toPx())
                )
                // Rubber collar ring
                drawRoundRect(
                    color = Color(0xFF3F4756),
                    topLeft = Offset(cx - bodyW * 0.86f, bodyTop - 3.dp.toPx()),
                    size = Size(bodyW * 1.72f, 7.dp.toPx()),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                )
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.5f),
                    topLeft = Offset(cx - bodyW * 0.86f, bodyTop - 3.dp.toPx()),
                    size = Size(bodyW * 1.72f, 7.dp.toPx()),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                    style = Stroke(width = 0.9.dp.toPx())
                )
            }
        }

        // Raised circular "+" badge overlapping the pipette bulb
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = (-2).dp, y = 2.dp)
                .size(28.dp)
                .shadow(5.dp, CircleShape)
                .clip(CircleShape)
                .background(badgeColor)
                .border(1.5.dp, Color.White.copy(alpha = 0.9f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * Vertical pill-shaped Opacity slider with light checkerboard background matching the reference image.
 * Top = 100% opaque, Bottom = 0% transparent.
 */
@Composable
private fun VerticalOpacitySlider(
    rgbColor: Color,
    alpha: Float,
    onAlphaChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestOnAlpha by rememberUpdatedState(onAlphaChange)

    Box(
        modifier = modifier
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()

                    fun emitAt(y: Float) {
                        val capR = 14.dp.toPx()
                        val usable = (size.height - capR * 2f).coerceAtLeast(1f)
                        val newAlpha = (1f - (y - capR) / usable).coerceIn(0f, 1f)
                        latestOnAlpha(newAlpha)
                    }

                    emitAt(down.position.y)
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                        if (change == null || !change.pressed) break
                        change.consume()
                        emitAt(change.position.y)
                    }
                }
            }
            .semantics { contentDescription = "Color opacity slider" },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val barW = 28.dp.toPx().coerceAtMost(size.width)
            val barLeft = (size.width - barW) * 0.5f
            val barCorner = barW * 0.5f

            val pillPath = Path().apply {
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        left = barLeft,
                        top = 0f,
                        right = barLeft + barW,
                        bottom = size.height,
                        radiusX = barCorner,
                        radiusY = barCorner
                    )
                )
            }

            clipPath(pillPath) {
                // Checkerboard background
                val cell = barW / 4f
                val rows = (size.height / cell).toInt() + 1
                for (r in 0..rows) {
                    for (c in 0..3) {
                        drawRect(
                            color = if ((r + c) % 2 == 0) PickerCheckerLight else PickerCheckerDark,
                            topLeft = Offset(barLeft + c * cell, r * cell),
                            size = Size(cell, cell)
                        )
                    }
                }
                // Vertical color-to-transparent gradient overlay
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(rgbColor.copy(alpha = 1f), rgbColor.copy(alpha = 0f)),
                        startY = 0f,
                        endY = size.height
                    ),
                    topLeft = Offset(barLeft, 0f),
                    size = Size(barW, size.height)
                )
            }

            // Crisp pill outline
            drawRoundRect(
                color = Color.White.copy(alpha = 0.5f),
                topLeft = Offset(barLeft, 0f),
                size = Size(barW, size.height),
                cornerRadius = CornerRadius(barCorner, barCorner),
                style = Stroke(width = 1.2.dp.toPx())
            )

            // Circular white-ringed thumb handle
            val capR = barW * 0.5f
            val usable = (size.height - capR * 2f).coerceAtLeast(1f)
            val thumbY = capR + (1f - alpha.coerceIn(0f, 1f)) * usable
            val thumbX = size.width * 0.5f
            val thumbR = barW * 0.44f

            drawCircle(Color.Black.copy(alpha = 0.35f), radius = thumbR + 2.dp.toPx(), center = Offset(thumbX, thumbY))
            drawCircle(PickerCheckerLight, radius = thumbR, center = Offset(thumbX, thumbY))
            drawCircle(rgbColor.copy(alpha = alpha.coerceIn(0f, 1f)), radius = thumbR, center = Offset(thumbX, thumbY))
            drawCircle(Color.White, radius = thumbR, center = Offset(thumbX, thumbY), style = Stroke(width = 2.6.dp.toPx()))
        }
    }
}

@Composable
private fun WheelAndTriangleColorCanvas(
    hue: Float,
    sat: Float,
    value: Float,
    pureHueColor: Color,
    opaqueColor: Color,
    onHueChange: (Float) -> Unit,
    onSvChange: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestOnHue by rememberUpdatedState(onHueChange)
    val latestOnSv by rememberUpdatedState(onSvChange)
    val latestHue by rememberUpdatedState(hue)

    // 0 = none, 1 = hue ring, 2 = inner SV triangle
    var dragTarget by remember { mutableIntStateOf(0) }

    val hueKey = hue.roundToInt() % 360
    val triImageBitmap = remember(hueKey) {
        buildSvTriangleBitmap(hueKey.toFloat(), sizePx = 180).asImageBitmap()
    }

    val ringColors = remember {
        listOf(
            Color(0xFFFF0000), // 0°   Red
            Color(0xFFFFFF00), // 60°  Yellow
            Color(0xFF00FF00), // 120° Green
            Color(0xFF00FFFF), // 180° Cyan
            Color(0xFF0000FF), // 240° Blue
            Color(0xFFFF00FF), // 300° Magenta
            Color(0xFFFF0000)  // 360° Red
        )
    }

    fun triangleVertices(cx: Float, cy: Float, innerR: Float): Triple<Offset, Offset, Offset> {
        val triR = innerR * 0.90f
        val topAngle = -PI / 2.0        // Top apex = White
        val leftAngle = 5.0 * PI / 6.0  // Bottom-left apex = Black
        val rightAngle = PI / 6.0       // Bottom-right apex = Pure Hue
        val vWhite = Offset(cx + (triR * cos(topAngle)).toFloat(), cy + (triR * sin(topAngle)).toFloat())
        val vBlack = Offset(cx + (triR * cos(leftAngle)).toFloat(), cy + (triR * sin(leftAngle)).toFloat())
        val vHue = Offset(cx + (triR * cos(rightAngle)).toFloat(), cy + (triR * sin(rightAngle)).toFloat())
        return Triple(vWhite, vBlack, vHue)
    }

    fun pointToSv(pos: Offset, vWhite: Offset, vBlack: Offset, vHue: Offset): Pair<Float, Float> {
        val denom = (vBlack.y - vHue.y) * (vWhite.x - vHue.x) + (vHue.x - vBlack.x) * (vWhite.y - vHue.y)
        if (abs(denom) < 1e-4f) return 1f to 1f
        var wWhite = ((vBlack.y - vHue.y) * (pos.x - vHue.x) + (vHue.x - vBlack.x) * (pos.y - vHue.y)) / denom
        var wBlack = ((vHue.y - vWhite.y) * (pos.x - vHue.x) + (vWhite.x - vHue.x) * (pos.y - vHue.y)) / denom
        var wHue = 1f - wWhite - wBlack

        wWhite = wWhite.coerceAtLeast(0f)
        wBlack = wBlack.coerceAtLeast(0f)
        wHue = wHue.coerceAtLeast(0f)
        val sum = (wWhite + wBlack + wHue).coerceAtLeast(1e-5f)
        wWhite /= sum
        wBlack /= sum
        wHue /= sum

        val newVal = (wWhite + wHue).coerceIn(0f, 1f)
        val newSat = if (newVal > 0.0005f) (wHue / newVal).coerceIn(0f, 1f) else 0f
        return newSat to newVal
    }

    Box(
        modifier = modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                val outerR = minOf(size.width, size.height) * 0.46f
                val ringWidth = outerR * 0.22f
                val innerR = outerR - ringWidth
                val dist = hypot(down.position.x - cx, down.position.y - cy)

                dragTarget = if (dist >= innerR - ringWidth * 0.25f) 1 else 2
                down.consume()

                fun updateAt(pos: Offset) {
                    if (dragTarget == 1) {
                        val deg = Math.toDegrees(atan2((pos.y - cy).toDouble(), (pos.x - cx).toDouble())).toFloat()
                        val normalizedHue = ((deg % 360f) + 360f) % 360f
                        latestOnHue(normalizedHue)
                    } else if (dragTarget == 2) {
                        val (vW, vB, vH) = triangleVertices(cx, cy, innerR)
                        val (ns, nv) = pointToSv(pos, vW, vB, vH)
                        latestOnSv(ns, nv)
                    }
                }

                updateAt(down.position)
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                    if (change == null || !change.pressed) {
                        dragTarget = 0
                        break
                    }
                    change.consume()
                    updateAt(change.position)
                }
            }
        }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val outerR = minOf(size.width, size.height) * 0.46f
            val ringWidth = outerR * 0.22f
            val innerR = outerR - ringWidth
            val ringMidR = innerR + ringWidth * 0.5f

            // 1. Rainbow circular hue ring
            drawCircle(
                brush = Brush.sweepGradient(colors = ringColors, center = Offset(cx, cy)),
                radius = ringMidR,
                center = Offset(cx, cy),
                style = Stroke(width = ringWidth)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.22f),
                radius = outerR,
                center = Offset(cx, cy),
                style = Stroke(width = 1.dp.toPx())
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.22f),
                radius = innerR,
                center = Offset(cx, cy),
                style = Stroke(width = 1.dp.toPx())
            )

            // 2. Inner equilateral HSV triangle (top = White, bottom-left = Black, bottom-right = Pure Hue)
            val (vWhite, vBlack, vHue) = triangleVertices(cx, cy, innerR)
            val triPath = Path().apply {
                moveTo(vWhite.x, vWhite.y)
                lineTo(vBlack.x, vBlack.y)
                lineTo(vHue.x, vHue.y)
                close()
            }

            clipPath(triPath) {
                val left = vBlack.x.toInt()
                val top = vWhite.y.toInt()
                val widthPx = (vHue.x - vBlack.x).roundToInt().coerceAtLeast(1)
                val heightPx = (vBlack.y - vWhite.y).roundToInt().coerceAtLeast(1)
                drawImage(
                    image = triImageBitmap,
                    dstOffset = IntOffset(left, top),
                    dstSize = IntSize(widthPx, heightPx)
                )
            }

            drawPath(
                path = triPath,
                color = Color.White.copy(alpha = 0.72f),
                style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // 3. Hue ring draggable handle (bold white ring filled with pure hue)
            val hueRad = Math.toRadians(latestHue.toDouble())
            val hueHandlePos = Offset(
                cx + (ringMidR * cos(hueRad)).toFloat(),
                cy + (ringMidR * sin(hueRad)).toFloat()
            )
            drawCircle(Color.Black.copy(alpha = 0.45f), radius = 14.5.dp.toPx(), center = hueHandlePos)
            drawCircle(pureHueColor, radius = 11.5.dp.toPx(), center = hueHandlePos)
            drawCircle(Color.White, radius = 11.5.dp.toPx(), center = hueHandlePos, style = Stroke(width = 2.8.dp.toPx()))

            // 4. Inner triangle draggable handle
            val wHue = sat * value
            val wWhite = value * (1f - sat)
            val wBlack = 1f - value
            val svHandlePos = Offset(
                vWhite.x * wWhite + vBlack.x * wBlack + vHue.x * wHue,
                vWhite.y * wWhite + vBlack.y * wBlack + vHue.y * wHue
            )
            drawCircle(Color.Black.copy(alpha = 0.45f), radius = 13.5.dp.toPx(), center = svHandlePos)
            drawCircle(opaqueColor, radius = 10.5.dp.toPx(), center = svHandlePos)
            drawCircle(Color.White, radius = 10.5.dp.toPx(), center = svHandlePos, style = Stroke(width = 2.8.dp.toPx()))
        }
    }
}

private fun buildSvTriangleBitmap(hueDeg: Float, sizePx: Int): Bitmap {
    val w = sizePx
    val h = sizePx
    val pureInt = AndroidColor.HSVToColor(floatArrayOf(hueDeg, 1f, 1f))
    val hR = AndroidColor.red(pureInt).toFloat()
    val hG = AndroidColor.green(pureInt).toFloat()
    val hB = AndroidColor.blue(pureInt).toFloat()

    val vWx = (w - 1) * 0.5f
    val vWy = 0f
    val vBx = 0f
    val vBy = (h - 1).toFloat()
    val vHx = (w - 1).toFloat()
    val vHy = (h - 1).toFloat()

    val denom = (vBy - vHy) * (vWx - vHx) + (vHx - vBx) * (vWy - vHy)
    val pixels = IntArray(w * h)

    for (y in 0 until h) {
        val rowOff = y * w
        val py = y.toFloat()
        for (x in 0 until w) {
            val px = x.toFloat()
            var wW = ((vBy - vHy) * (px - vHx) + (vHx - vBx) * (py - vHy)) / denom
            var wB = ((vHy - vWy) * (px - vHx) + (vWx - vHx) * (py - vHy)) / denom
            var wH = 1f - wW - wB

            wW = wW.coerceAtLeast(0f)
            wB = wB.coerceAtLeast(0f)
            wH = wH.coerceAtLeast(0f)
            val sum = (wW + wB + wH).coerceAtLeast(1e-5f)
            wW /= sum
            wH /= sum

            val r = (wW * 255f + wH * hR).roundToInt().coerceIn(0, 255)
            val g = (wW * 255f + wH * hG).roundToInt().coerceIn(0, 255)
            val b = (wW * 255f + wH * hB).roundToInt().coerceIn(0, 255)
            pixels[rowOff + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }

    return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
}
