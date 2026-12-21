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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import kotlin.math.PI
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

/**
 * Compact color button displaying the label, hex code (#RRGGBB), and color swatch box.
 * Tapping opens the unified Color Wheel + Triangle picker dialog.
 * Every color change applies immediately and stays applied when backing out.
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
    var showPicker by remember { mutableStateOf(false) }
    val safeArgb = colorArgb or 0xFF000000L
    val hexText = "#%06X".format((safeArgb and 0xFFFFFFL).toInt())

    Row(
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(PickerSurface)
            .border(1.dp, PickerBorder, RoundedCornerShape(10.dp))
            .clickable(role = Role.Button) {
                if (onClickOverride != null) {
                    onClickOverride()
                } else {
                    showPicker = true
                }
            }
            .padding(horizontal = 12.dp)
            .semantics {
                contentDescription = "$label $hexText, tap to change"
            }
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            color = PickerTextPrimary,
            fontFamily = InterFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            maxLines = 1
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(PickerBadgeBg)
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = hexText,
                    color = PickerTextPrimary,
                    fontFamily = JetBrainsMonoFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    maxLines = 1
                )
            }
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(safeArgb))
                    .border(2.dp, Color.White, RoundedCornerShape(6.dp))
            )
        }
    }

    if (showPicker) {
        UnifiedColorPickerDialog(
            initialColorArgb = safeArgb,
            onColorChange = onColorChange,
            onDismiss = { showPicker = false }
        )
    }
}

/**
 * Full unified Color Picker dialog matching the user's reference image:
 * - Top back arrow (returns with selected color automatically applied)
 * - Top split preview circle with live color and #RRGGBB hex code pill
 * - Circular rainbow hue ring with draggable white-ringed handle
 * - Inner equilateral White-Black-Hue HSV triangle with draggable white-ringed handle
 * - Intentionally contains NO eyedropper and NO preset color palette.
 */
@Composable
fun UnifiedColorPickerDialog(
    initialColorArgb: Long,
    onColorChange: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val latestOnColorChange by rememberUpdatedState(onColorChange)
    val latestOnDismiss by rememberUpdatedState(onDismiss)

    val initHsv = remember(initialColorArgb) {
        FloatArray(3).also { AndroidColor.colorToHSV(initialColorArgb.toInt(), it) }
    }
    var hue by remember { mutableFloatStateOf(initHsv[0].coerceIn(0f, 359.99f)) }
    var sat by remember { mutableFloatStateOf(initHsv[1].coerceIn(0f, 1f)) }
    var value by remember { mutableFloatStateOf(initHsv[2].coerceIn(0f, 1f)) }

    val currentColorInt = AndroidColor.HSVToColor(255, floatArrayOf(hue, sat, value))
    val currentColor = Color(currentColorInt)
    val pureHueColor = Color.hsv(hue, 1f, 1f)
    val hexText = "#%06X".format(currentColorInt and 0xFFFFFF)

    fun emitColor() {
        val argb = AndroidColor.HSVToColor(255, floatArrayOf(hue, sat, value)).toLong() and 0xFFFFFFFFL
        latestOnColorChange(argb)
    }

    Dialog(
        onDismissRequest = { latestOnDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BackHandler { latestOnDismiss() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x99000000))
                .clickable { latestOnDismiss() }
                .padding(horizontal = 24.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 320.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(PickerBg)
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(24.dp))
                    .clickable(enabled = false) {}
                    .padding(horizontal = 18.dp, vertical = 14.dp)
                    .testTag("unified_color_picker_dialog"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header: Back arrow + Centered split color/hex badge matching reference image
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

                    // Split circular preview badge: top = selected color, bottom = #RRGGBB
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .width(86.dp)
                            .shadow(6.dp, RoundedCornerShape(43.dp))
                            .clip(RoundedCornerShape(43.dp))
                            .background(PickerBadgeBg)
                            .border(1.2.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(43.dp)),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(34.dp)
                                .background(currentColor)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(Color.Black.copy(alpha = 0.45f))
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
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

                // Hue Wheel + Inner Equilateral SV Triangle
                WheelAndTriangleColorCanvas(
                    hue = hue,
                    sat = sat,
                    value = value,
                    pureHueColor = pureHueColor,
                    currentColor = currentColor,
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
                        .fillMaxWidth(0.94f)
                        .aspectRatio(1f)
                        .testTag("color_wheel_triangle_canvas")
                )

                Spacer(modifier = Modifier.height(2.dp))
            }
        }
    }
}

@Composable
private fun WheelAndTriangleColorCanvas(
    hue: Float,
    sat: Float,
    value: Float,
    pureHueColor: Color,
    currentColor: Color,
    onHueChange: (Float) -> Unit,
    onSvChange: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestOnHue by rememberUpdatedState(onHueChange)
    val latestOnSv by rememberUpdatedState(onSvChange)
    val latestHue by rememberUpdatedState(hue)

    // 0 = none, 1 = hue ring, 2 = inner SV triangle
    var dragTarget by remember { mutableIntStateOf(0) }

    // Precompute smooth barycentric HSV triangle bitmap whenever hue changes (rounded integer degree)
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
        if (kotlin.math.abs(denom) < 1e-4f) return 1f to 1f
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
            // Subtle crisp inner & outer borders on the ring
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
            drawCircle(
                color = Color.Black.copy(alpha = 0.45f),
                radius = 15.dp.toPx(),
                center = hueHandlePos
            )
            drawCircle(
                color = pureHueColor,
                radius = 12.dp.toPx(),
                center = hueHandlePos
            )
            drawCircle(
                color = Color.White,
                radius = 12.dp.toPx(),
                center = hueHandlePos,
                style = Stroke(width = 3.dp.toPx())
            )

            // 4. Inner triangle draggable handle (exact bijection with HSV)
            val wHue = sat * value
            val wWhite = value * (1f - sat)
            val wBlack = 1f - value
            val svHandlePos = Offset(
                vWhite.x * wWhite + vBlack.x * wBlack + vHue.x * wHue,
                vWhite.y * wWhite + vBlack.y * wBlack + vHue.y * wHue
            )
            drawCircle(
                color = Color.Black.copy(alpha = 0.45f),
                radius = 14.dp.toPx(),
                center = svHandlePos
            )
            drawCircle(
                color = currentColor,
                radius = 11.dp.toPx(),
                center = svHandlePos
            )
            drawCircle(
                color = Color.White,
                radius = 11.dp.toPx(),
                center = svHandlePos,
                style = Stroke(width = 3.dp.toPx())
            )
        }
    }
}

/**
 * Generates an exact barycentric HSV color triangle bitmap matching the reference image:
 * Top center = White (1,1,1), Bottom-left = Black (0,0,0), Bottom-right = Pure Hue.
 */
private fun buildSvTriangleBitmap(hueDeg: Float, sizePx: Int): Bitmap {
    val w = sizePx
    val h = sizePx
    val pureInt = AndroidColor.HSVToColor(floatArrayOf(hueDeg, 1f, 1f))
    val hR = AndroidColor.red(pureInt).toFloat()
    val hG = AndroidColor.green(pureInt).toFloat()
    val hB = AndroidColor.blue(pureInt).toFloat()

    // Triangle vertices in bitmap normalized coordinates matching drawImage dst bounds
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

            // Clamp smoothly so edges behind the anti-aliased clipPath never bleed black/transparent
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
