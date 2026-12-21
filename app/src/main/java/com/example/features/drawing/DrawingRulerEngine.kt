package com.example.features.drawing

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.example.core.model.DrawingRulerState
import com.example.core.model.DrawingRulerType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

internal enum class RulerHandle {
    NONE,
    CENTER,
    STRAIGHT_LEFT,
    STRAIGHT_RIGHT,
    CIRCLE_RADIUS,
    ELLIPSE_RX,
    ELLIPSE_RY,
    ELLIPSE_ROTATE
}

internal data class RulerSnapSession(
    val type: DrawingRulerType,
    val straightPerpOffsetPx: Float = 0f,
    val circleRadiusPx: Float = 0f,
    val ellipseScale: Float = 1f,
    val radialAngleRad: Float = 0f
)

/**
 * Geometry, handle hit-testing, stroke-snapping, and overlay rendering for the 4 active rulers
 * demonstrated by the user: Straight (parallel), Circular, Elliptical, and Radial.
 */
internal object DrawingRulerEngine {

    private val RulerRed = Color(0xFFE53935)
    private val RulerGuideLight = Color(0x66E53935)

    fun hitTestHandle(
        pos: Offset,
        ruler: DrawingRulerState,
        width: Float,
        height: Float,
        density: Float
    ): RulerHandle {
        if (ruler.type == DrawingRulerType.OFF) return RulerHandle.NONE
        val hitRadius = 24f * density
        val minDim = min(width, height).coerceAtLeast(1f)
        val cx = ruler.centerX * width
        val cy = ruler.centerY * height

        if (hypot(pos.x - cx, pos.y - cy) <= hitRadius) {
            return RulerHandle.CENTER
        }

        val rad = Math.toRadians(ruler.angleDeg.toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()

        return when (ruler.type) {
            DrawingRulerType.STRAIGHT -> {
                val arm = minDim * 0.24f
                val leftPos = Offset(cx - cosA * arm, cy - sinA * arm)
                val rightPos = Offset(cx + cosA * arm, cy + sinA * arm)
                when {
                    hypot(pos.x - leftPos.x, pos.y - leftPos.y) <= hitRadius -> RulerHandle.STRAIGHT_LEFT
                    hypot(pos.x - rightPos.x, pos.y - rightPos.y) <= hitRadius -> RulerHandle.STRAIGHT_RIGHT
                    else -> RulerHandle.NONE
                }
            }
            DrawingRulerType.CIRCULAR -> {
                val r = ruler.radiusNorm * minDim
                val knob = Offset(cx + cos(PI / 4.0).toFloat() * r, cy + sin(PI / 4.0).toFloat() * r)
                if (hypot(pos.x - knob.x, pos.y - knob.y) <= hitRadius) {
                    RulerHandle.CIRCLE_RADIUS
                } else {
                    RulerHandle.NONE
                }
            }
            DrawingRulerType.ELLIPTICAL -> {
                val rx = ruler.ellipseRadiusX * minDim
                val ry = ruler.ellipseRadiusY * minDim
                val stem = 26f * density
                val rxKnob = localToCanvas(rx, 0f, cx, cy, cosA, sinA)
                val ryKnob = localToCanvas(0f, ry, cx, cy, cosA, sinA)
                val rotKnob = localToCanvas(0f, ry + stem, cx, cy, cosA, sinA)
                when {
                    hypot(pos.x - rotKnob.x, pos.y - rotKnob.y) <= hitRadius -> RulerHandle.ELLIPSE_ROTATE
                    hypot(pos.x - rxKnob.x, pos.y - rxKnob.y) <= hitRadius -> RulerHandle.ELLIPSE_RX
                    hypot(pos.x - ryKnob.x, pos.y - ryKnob.y) <= hitRadius -> RulerHandle.ELLIPSE_RY
                    else -> RulerHandle.NONE
                }
            }
            DrawingRulerType.RADIAL, DrawingRulerType.OFF -> RulerHandle.NONE
        }
    }

    fun updateRulerForHandleDrag(
        handle: RulerHandle,
        pos: Offset,
        ruler: DrawingRulerState,
        width: Float,
        height: Float,
        density: Float
    ): DrawingRulerState {
        val w = width.coerceAtLeast(1f)
        val h = height.coerceAtLeast(1f)
        val minDim = min(w, h)
        val cx = ruler.centerX * w
        val cy = ruler.centerY * h

        return when (handle) {
            RulerHandle.CENTER -> ruler.copy(
                centerX = (pos.x / w).coerceIn(0.02f, 0.98f),
                centerY = (pos.y / h).coerceIn(0.02f, 0.98f)
            )
            RulerHandle.STRAIGHT_RIGHT -> {
                val deg = Math.toDegrees(atan2((pos.y - cy).toDouble(), (pos.x - cx).toDouble())).toFloat()
                ruler.copy(angleDeg = deg)
            }
            RulerHandle.STRAIGHT_LEFT -> {
                val deg = Math.toDegrees(atan2((cy - pos.y).toDouble(), (cx - pos.x).toDouble())).toFloat()
                ruler.copy(angleDeg = deg)
            }
            RulerHandle.CIRCLE_RADIUS -> {
                val dist = hypot(pos.x - cx, pos.y - cy)
                ruler.copy(radiusNorm = (dist / minDim).coerceIn(0.06f, 0.65f))
            }
            RulerHandle.ELLIPSE_RX -> {
                val rad = Math.toRadians(ruler.angleDeg.toDouble())
                val lx = (pos.x - cx) * cos(rad).toFloat() + (pos.y - cy) * sin(rad).toFloat()
                ruler.copy(ellipseRadiusX = (abs(lx) / minDim).coerceIn(0.05f, 0.60f))
            }
            RulerHandle.ELLIPSE_RY -> {
                val rad = Math.toRadians(ruler.angleDeg.toDouble())
                val ly = -(pos.x - cx) * sin(rad).toFloat() + (pos.y - cy) * cos(rad).toFloat()
                ruler.copy(ellipseRadiusY = (abs(ly) / minDim).coerceIn(0.05f, 0.65f))
            }
            RulerHandle.ELLIPSE_ROTATE -> {
                val deg = Math.toDegrees(atan2((pos.y - cy).toDouble(), (pos.x - cx).toDouble())).toFloat() - 90f
                ruler.copy(angleDeg = deg)
            }
            RulerHandle.NONE -> ruler
        }
    }

    fun beginSnapSession(
        startPosPx: Offset,
        ruler: DrawingRulerState,
        width: Float,
        height: Float
    ): RulerSnapSession? {
        if (ruler.type == DrawingRulerType.OFF) return null
        val minDim = min(width, height).coerceAtLeast(1f)
        val cx = ruler.centerX * width
        val cy = ruler.centerY * height
        val dx = startPosPx.x - cx
        val dy = startPosPx.y - cy
        val rad = Math.toRadians(ruler.angleDeg.toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()

        return when (ruler.type) {
            DrawingRulerType.STRAIGHT -> {
                val perpOffset = -dx * sinA + dy * cosA
                RulerSnapSession(type = ruler.type, straightPerpOffsetPx = perpOffset)
            }
            DrawingRulerType.CIRCULAR -> {
                val r = hypot(dx, dy).coerceAtLeast(4f)
                RulerSnapSession(type = ruler.type, circleRadiusPx = r)
            }
            DrawingRulerType.ELLIPTICAL -> {
                val rx = (ruler.ellipseRadiusX * minDim).coerceAtLeast(8f)
                val ry = (ruler.ellipseRadiusY * minDim).coerceAtLeast(8f)
                val lx = dx * cosA + dy * sinA
                val ly = -dx * sinA + dy * cosA
                val scale = hypot(lx / rx, ly / ry).coerceAtLeast(0.08f)
                RulerSnapSession(type = ruler.type, ellipseScale = scale)
            }
            DrawingRulerType.RADIAL -> {
                val rayAngle = atan2(dy, dx)
                RulerSnapSession(type = ruler.type, radialAngleRad = rayAngle)
            }
            DrawingRulerType.OFF -> null
        }
    }

    fun snapPointPx(
        rawPosPx: Offset,
        session: RulerSnapSession,
        ruler: DrawingRulerState,
        width: Float,
        height: Float
    ): Offset {
        val minDim = min(width, height).coerceAtLeast(1f)
        val cx = ruler.centerX * width
        val cy = ruler.centerY * height
        val dx = rawPosPx.x - cx
        val dy = rawPosPx.y - cy
        val rad = Math.toRadians(ruler.angleDeg.toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()

        return when (session.type) {
            DrawingRulerType.STRAIGHT -> {
                val along = dx * cosA + dy * sinA
                localToCanvas(along, session.straightPerpOffsetPx, cx, cy, cosA, sinA)
            }
            DrawingRulerType.CIRCULAR -> {
                val theta = atan2(dy, dx)
                Offset(
                    x = cx + cos(theta) * session.circleRadiusPx,
                    y = cy + sin(theta) * session.circleRadiusPx
                )
            }
            DrawingRulerType.ELLIPTICAL -> {
                val rx = (ruler.ellipseRadiusX * minDim).coerceAtLeast(8f)
                val ry = (ruler.ellipseRadiusY * minDim).coerceAtLeast(8f)
                val lx = dx * cosA + dy * sinA
                val ly = -dx * sinA + dy * cosA
                val theta = atan2(ly / ry, lx / rx)
                val sx = session.ellipseScale * rx * cos(theta)
                val sy = session.ellipseScale * ry * sin(theta)
                localToCanvas(sx, sy, cx, cy, cosA, sinA)
            }
            DrawingRulerType.RADIAL -> {
                val dirX = cos(session.radialAngleRad)
                val dirY = sin(session.radialAngleRad)
                val proj = (dx * dirX + dy * dirY)
                Offset(
                    x = cx + proj * dirX,
                    y = cy + proj * dirY
                )
            }
            DrawingRulerType.OFF -> rawPosPx
        }
    }

    fun DrawScope.drawRulerOverlay(ruler: DrawingRulerState) {
        if (ruler.type == DrawingRulerType.OFF) return
        val w = size.width
        val h = size.height
        val minDim = min(w, h).coerceAtLeast(1f)
        val diag = hypot(w, h)
        val cx = ruler.centerX * w
        val cy = ruler.centerY * h
        val strokeW = 1.4.dp.toPx()
        val guideW = 1.dp.toPx()
        val rad = Math.toRadians(ruler.angleDeg.toDouble())
        val cosA = cos(rad).toFloat()
        val sinA = sin(rad).toFloat()

        when (ruler.type) {
            DrawingRulerType.STRAIGHT -> {
                val spacing = (minDim * 0.085f).coerceAtLeast(24.dp.toPx())
                val steps = ((diag / spacing).toInt() + 1).coerceAtMost(28)
                for (i in -steps..steps) {
                    val perp = i * spacing
                    val isMain = i == 0
                    val pStart = localToCanvas(-diag, perp, cx, cy, cosA, sinA)
                    val pEnd = localToCanvas(diag, perp, cx, cy, cosA, sinA)
                    drawLine(
                        color = if (isMain) RulerRed else RulerGuideLight,
                        start = pStart,
                        end = pEnd,
                        strokeWidth = if (isMain) strokeW * 1.2f else guideW
                    )
                }
                val arm = minDim * 0.24f
                val leftKnob = localToCanvas(-arm, 0f, cx, cy, cosA, sinA)
                val rightKnob = localToCanvas(arm, 0f, cx, cy, cosA, sinA)
                drawKnob(leftKnob)
                drawKnob(rightKnob)
                drawCenterCrossHandle(Offset(cx, cy))
            }

            DrawingRulerType.CIRCULAR -> {
                val r = ruler.radiusNorm * minDim
                drawCircle(
                    color = RulerRed,
                    radius = r,
                    center = Offset(cx, cy),
                    style = Stroke(width = strokeW * 1.15f)
                )
                val knob = Offset(
                    x = cx + cos(PI / 4.0).toFloat() * r,
                    y = cy + sin(PI / 4.0).toFloat() * r
                )
                drawLine(color = RulerRed, start = Offset(cx, cy), end = knob, strokeWidth = guideW)
                drawKnob(knob)
                drawCenterCrossHandle(Offset(cx, cy))
            }

            DrawingRulerType.ELLIPTICAL -> {
                val rx = ruler.ellipseRadiusX * minDim
                val ry = ruler.ellipseRadiusY * minDim
                val stem = 26.dp.toPx()
                rotate(degrees = ruler.angleDeg, pivot = Offset(cx, cy)) {
                    drawOval(
                        color = RulerRed,
                        topLeft = Offset(cx - rx, cy - ry),
                        size = Size(rx * 2f, ry * 2f),
                        style = Stroke(width = strokeW * 1.15f)
                    )
                    // Top & left tick marks matching video
                    val tick = 7.dp.toPx()
                    drawLine(RulerRed, Offset(cx, cy - ry - tick), Offset(cx, cy - ry + tick), strokeWidth = strokeW)
                    drawLine(RulerRed, Offset(cx - rx - tick, cy), Offset(cx - rx + tick, cy), strokeWidth = strokeW)
                    // Stem to rotation handle
                    drawLine(RulerRed, Offset(cx, cy + ry), Offset(cx, cy + ry + stem), strokeWidth = strokeW)
                }
                val rxKnob = localToCanvas(rx, 0f, cx, cy, cosA, sinA)
                val ryKnob = localToCanvas(0f, ry, cx, cy, cosA, sinA)
                val rotKnob = localToCanvas(0f, ry + stem, cx, cy, cosA, sinA)
                drawKnob(rxKnob)
                drawKnob(ryKnob)
                drawKnob(rotKnob)
                drawCenterCrossHandle(Offset(cx, cy))
            }

            DrawingRulerType.RADIAL -> {
                val rays = ruler.radialRayCount.coerceIn(8, 48)
                val innerGap = (minDim * 0.085f).coerceAtLeast(24.dp.toPx())
                for (i in 0 until rays) {
                    val theta = (2.0 * PI * i / rays).toFloat()
                    val dx = cos(theta)
                    val dy = sin(theta)
                    drawLine(
                        color = RulerRed,
                        start = Offset(cx + dx * innerGap, cy + dy * innerGap),
                        end = Offset(cx + dx * diag, cy + dy * diag),
                        strokeWidth = guideW * 1.1f
                    )
                }
                drawCenterCrossHandle(Offset(cx, cy))
            }

            DrawingRulerType.OFF -> Unit
        }
    }

    private fun DrawScope.drawKnob(center: Offset) {
        val r = 6.5.dp.toPx()
        drawCircle(color = Color.White.copy(alpha = 0.85f), radius = r, center = center)
        drawCircle(color = RulerRed, radius = r, center = center, style = Stroke(width = 1.6.dp.toPx()))
    }

    private fun DrawScope.drawCenterCrossHandle(center: Offset) {
        val r = 8.dp.toPx()
        val arm = 4.5.dp.toPx()
        drawCircle(color = Color.White.copy(alpha = 0.88f), radius = r, center = center)
        drawCircle(color = RulerRed, radius = r, center = center, style = Stroke(width = 1.6.dp.toPx()))
        drawLine(RulerRed, Offset(center.x - arm, center.y), Offset(center.x + arm, center.y), strokeWidth = 1.5.dp.toPx())
        drawLine(RulerRed, Offset(center.x, center.y - arm), Offset(center.x, center.y + arm), strokeWidth = 1.5.dp.toPx())
    }

    private fun localToCanvas(
        lx: Float,
        ly: Float,
        cx: Float,
        cy: Float,
        cosA: Float,
        sinA: Float
    ): Offset {
        return Offset(
            x = cx + lx * cosA - ly * sinA,
            y = cy + lx * sinA + ly * cosA
        )
    }
}
