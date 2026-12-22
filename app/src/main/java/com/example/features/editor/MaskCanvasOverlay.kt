package com.example.features.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.model.LayerMaskData
import com.example.core.model.LayerMaskShape
import com.example.core.model.TransformState
import com.example.core.service.MaskGestureService
import com.example.core.service.MaskGestureService.PointF
import com.example.core.service.SelectionService
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

private val MaskGuideGreen = Color(0xFF47E3B5)
private val MaskHandleRed = Color(0xFFFF3B30)
private val MaskIconInk = Color(0xFF1A1D24)
private val FadeIconRadiusDp = 11.5.dp
private val CircleChevronOffsetDp = 16.dp

enum class MaskActiveHandle {
    NONE,
    POSITION_ONE_FINGER,
    RECT_WIDTH_RED,
    RECT_HEIGHT_RED,
    CIRCLE_SQUASH_HORIZONTAL,
    CIRCLE_SQUASH_VERTICAL,
    FADE_ATTACHED,
    TWO_FINGER_ACTIVE
}

private data class MaskHandleGeometry(
    val layerW: Float,
    val layerH: Float,
    val minDim: Float,
    val frameLeft: Float,
    val frameTop: Float,
    val safeTr: TransformState,
    val mirrorHalfBand: Float,
    val rectHalfW: Float,
    val rectHalfH: Float,
    val circleBaseRadius: Float,
    val circleRx: Float,
    val circleRy: Float
) {
    fun maskLocalToRoot(mx: Float, my: Float, mask: LayerMaskData): Offset {
        val rotRad = Math.toRadians(mask.rotationDeg.toDouble())
        val cosR = cos(rotRad).toFloat()
        val sinR = sin(rotRad).toFloat()
        val lx = mask.centerX * layerW + mx * cosR - my * sinR
        val ly = mask.centerY * layerH + mx * sinR + my * cosR
        return layerLocalToRoot(Offset(lx, ly), frameLeft, frameTop, layerW, layerH, safeTr)
    }

    fun bottomBoundaryLocalY(shape: LayerMaskShape): Float = when (shape) {
        LayerMaskShape.SPLIT -> 0f
        LayerMaskShape.MIRROR -> mirrorHalfBand
        LayerMaskShape.ROUND_SQUARE -> rectHalfH
        LayerMaskShape.CIRCLE -> circleRy
        LayerMaskShape.NONE -> 0f
    }

    fun outwardUnitInRoot(mask: LayerMaskData, dirLocalX: Float, dirLocalY: Float): Offset {
        val p0 = maskLocalToRoot(0f, 0f, mask)
        val p1 = maskLocalToRoot(dirLocalX * 16f, dirLocalY * 16f, mask)
        val dx = p1.x - p0.x
        val dy = p1.y - p0.y
        val len = hypot(dx, dy)
        return if (len > 1e-4f) Offset(dx / len, dy / len) else Offset(dirLocalX, dirLocalY)
    }

    fun attachedFadeCenterInRoot(mask: LayerMaskData, iconRadiusPx: Float): Offset {
        val bottomPoint = maskLocalToRoot(0f, bottomBoundaryLocalY(mask.shape), mask)
        val outDir = outwardUnitInRoot(mask, 0f, 1f)
        return Offset(
            bottomPoint.x + outDir.x * iconRadiusPx,
            bottomPoint.y + outDir.y * iconRadiusPx
        )
    }

    fun circleRightHandleInRoot(mask: LayerMaskData, offsetPx: Float): Offset {
        val edge = maskLocalToRoot(circleRx, 0f, mask)
        val outDir = outwardUnitInRoot(mask, 1f, 0f)
        return Offset(edge.x + outDir.x * offsetPx, edge.y + outDir.y * offsetPx)
    }

    fun circleTopHandleInRoot(mask: LayerMaskData, offsetPx: Float): Offset {
        val edge = maskLocalToRoot(0f, -circleRy, mask)
        val outDir = outwardUnitInRoot(mask, 0f, -1f)
        return Offset(edge.x + outDir.x * offsetPx, edge.y + outDir.y * offsetPx)
    }

    fun rootToLayerLocal(rootPos: Offset): PointF {
        val inFrame = Offset(rootPos.x - frameLeft, rootPos.y - frameTop)
        val local = canvasToLayerLocal(inFrame, layerW, layerH, safeTr)
        return PointF(local.x, local.y)
    }
}

private fun computeMaskGeometry(
    mask: LayerMaskData,
    layerTransform: TransformState,
    frameBoundsInRoot: Rect,
    rootOriginInRoot: Offset
): MaskHandleGeometry {
    val w = frameBoundsInRoot.width.coerceAtLeast(1f)
    val h = frameBoundsInRoot.height.coerceAtLeast(1f)
    val minDim = min(w, h)
    val baseRadius = mask.widthFrac.coerceIn(0.06f, 2.4f) * minDim * 0.5f
    val sx = mask.circleSquashX.coerceIn(MaskGestureService.MIN_CIRCLE_SQUASH, MaskGestureService.MAX_CIRCLE_SQUASH)
    val sy = mask.circleSquashY.coerceIn(MaskGestureService.MIN_CIRCLE_SQUASH, MaskGestureService.MAX_CIRCLE_SQUASH)
    return MaskHandleGeometry(
        layerW = w,
        layerH = h,
        minDim = minDim,
        frameLeft = frameBoundsInRoot.left - rootOriginInRoot.x,
        frameTop = frameBoundsInRoot.top - rootOriginInRoot.y,
        safeTr = SelectionService.sanitizeTransform(layerTransform),
        mirrorHalfBand = mask.heightFrac.coerceIn(0f, 1.8f) * h * 0.5f,
        rectHalfW = mask.widthFrac.coerceIn(0.06f, 2.4f) * w * 0.5f,
        rectHalfH = mask.heightFrac.coerceIn(0.06f, 2.4f) * h * 0.5f,
        circleBaseRadius = baseRadius,
        circleRx = baseRadius * sx,
        circleRy = baseRadius * sy
    )
}

/**
 * Pure visual Floating Mask Overlay rendered at root EditorScreen level (zIndex 10f),
 * strictly above normal editor UI layers and below the active Mask Option Panel (zIndex 20f).
 *
 *  - SPLIT:        green line + hollow center anchor + attached bottom Fade button
 *  - MIRROR:       two parallel green lines + hollow center anchor + attached bottom Fade button
 *  - ROUND_SQUARE: green rounded rect + center anchor + Red width/height handles + attached bottom Fade button
 *  - CIRCLE:       green circle (supports inward squish 0.04..1.0 ONLY, locked against stretching > 1.0)
 *                  + center anchor + restored Horizontal (`>`) & Vertical (`^`) chevron handles
 *                  + attached bottom Fade button
 */
@Composable
fun FloatingMaskOverlay(
    mask: LayerMaskData,
    layerTransform: TransformState,
    frameBoundsInRoot: Rect,
    rootOriginInRoot: Offset,
    activeHandle: MaskActiveHandle,
    modifier: Modifier = Modifier
) {
    if (mask.shape == LayerMaskShape.NONE || frameBoundsInRoot.width <= 1f || frameBoundsInRoot.height <= 1f) {
        return
    }

    val density = LocalDensity.current
    val iconRadiusPx = with(density) { FadeIconRadiusDp.toPx() }
    val circleChevronOffsetPx = with(density) { CircleChevronOffsetDp.toPx() }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag("floating_mask_overlay")
    ) {
        val geom = computeMaskGeometry(mask, layerTransform, frameBoundsInRoot, rootOriginInRoot)
        val w = geom.layerW
        val h = geom.layerH
        val safeTr = geom.safeTr
        val zScale = (1f + safeTr.positionZ / 1000f).coerceIn(0.15f, 4.0f)
        val diag = hypot(size.width, size.height) + hypot(w, h)
        val featherPx = LayerMaskRenderer.computeFadeParams(mask.feather, w, h).featherPx
        val showFadeGuide = activeHandle == MaskActiveHandle.FADE_ATTACHED && featherPx > 2f

        withTransform({
            translate(left = geom.frameLeft + safeTr.positionX, top = geom.frameTop + safeTr.positionY)
            rotate(degrees = safeTr.rotationDeg, pivot = Offset(w * 0.5f, h * 0.5f))
            scale(
                scaleX = safeTr.scaleX * zScale * (if (safeTr.flipX) -1f else 1f),
                scaleY = safeTr.scaleY * zScale * (if (safeTr.flipY) -1f else 1f),
                pivot = Offset(w * 0.5f, h * 0.5f)
            )
            translate(left = mask.centerX * w, top = mask.centerY * h)
            rotate(degrees = mask.rotationDeg, pivot = Offset.Zero)
        }) {
            val invScale = (1f / ((abs(safeTr.scaleX) + abs(safeTr.scaleY)) * 0.5f * zScale).coerceAtLeast(0.2f))
                .coerceIn(0.25f, 4f)
            val outlineWidth = 2.dp.toPx() * invScale
            val dashEffect = PathEffect.dashPathEffect(
                floatArrayOf(5.dp.toPx() * invScale, 4.dp.toPx() * invScale),
                0f
            )

            when (mask.shape) {
                LayerMaskShape.SPLIT -> {
                    if (showFadeGuide) {
                        drawLine(
                            color = MaskGuideGreen.copy(alpha = 0.5f),
                            start = Offset(-diag, -featherPx),
                            end = Offset(diag, -featherPx),
                            strokeWidth = 1.2.dp.toPx() * invScale,
                            pathEffect = dashEffect
                        )
                        drawLine(
                            color = MaskGuideGreen.copy(alpha = 0.5f),
                            start = Offset(-diag, featherPx),
                            end = Offset(diag, featherPx),
                            strokeWidth = 1.2.dp.toPx() * invScale,
                            pathEffect = dashEffect
                        )
                    }
                    drawLine(
                        color = MaskGuideGreen,
                        start = Offset(-diag, 0f),
                        end = Offset(diag, 0f),
                        strokeWidth = outlineWidth
                    )
                    drawCenterAnchor(invScale)
                }

                LayerMaskShape.MIRROR -> {
                    val halfBand = geom.mirrorHalfBand
                    if (showFadeGuide) {
                        drawLine(
                            color = MaskGuideGreen.copy(alpha = 0.5f),
                            start = Offset(-diag, -halfBand - featherPx),
                            end = Offset(diag, -halfBand - featherPx),
                            strokeWidth = 1.2.dp.toPx() * invScale,
                            pathEffect = dashEffect
                        )
                        drawLine(
                            color = MaskGuideGreen.copy(alpha = 0.5f),
                            start = Offset(-diag, halfBand + featherPx),
                            end = Offset(diag, halfBand + featherPx),
                            strokeWidth = 1.2.dp.toPx() * invScale,
                            pathEffect = dashEffect
                        )
                    }
                    drawLine(
                        color = MaskGuideGreen,
                        start = Offset(-diag, -halfBand),
                        end = Offset(diag, -halfBand),
                        strokeWidth = outlineWidth
                    )
                    drawLine(
                        color = MaskGuideGreen,
                        start = Offset(-diag, halfBand),
                        end = Offset(diag, halfBand),
                        strokeWidth = outlineWidth
                    )
                    drawCenterAnchor(invScale)
                }

                LayerMaskShape.ROUND_SQUARE -> {
                    if (showFadeGuide) {
                        val expandedMask = mask.copy(
                            widthFrac = mask.widthFrac + (featherPx * 2f / w),
                            heightFrac = mask.heightFrac + (featherPx * 2f / h)
                        )
                        drawPath(
                            path = LayerMaskRenderer.buildShapePath(w, h, expandedMask).asComposePath(),
                            color = MaskGuideGreen.copy(alpha = 0.5f),
                            style = Stroke(width = 1.2.dp.toPx() * invScale, pathEffect = dashEffect)
                        )
                    }
                    val shapePath = LayerMaskRenderer.buildShapePath(w, h, mask).asComposePath()
                    drawPath(
                        path = shapePath,
                        color = MaskGuideGreen,
                        style = Stroke(width = outlineWidth)
                    )
                    drawCenterAnchor(invScale)
                }

                LayerMaskShape.CIRCLE -> {
                    val rx = geom.circleRx
                    val ry = geom.circleRy
                    val sx = mask.circleSquashX.coerceIn(MaskGestureService.MIN_CIRCLE_SQUASH, MaskGestureService.MAX_CIRCLE_SQUASH)
                    val sy = mask.circleSquashY.coerceIn(MaskGestureService.MIN_CIRCLE_SQUASH, MaskGestureService.MAX_CIRCLE_SQUASH)
                    if (showFadeGuide) {
                        val exRx = rx + featherPx * sx
                        val exRy = ry + featherPx * sy
                        drawOval(
                            color = MaskGuideGreen.copy(alpha = 0.5f),
                            topLeft = Offset(-exRx, -exRy),
                            size = Size(exRx * 2f, exRy * 2f),
                            style = Stroke(width = 1.2.dp.toPx() * invScale, pathEffect = dashEffect)
                        )
                    }
                    drawOval(
                        color = MaskGuideGreen,
                        topLeft = Offset(-rx, -ry),
                        size = Size(rx * 2f, ry * 2f),
                        style = Stroke(width = outlineWidth)
                    )
                    drawCenterAnchor(invScale)
                }

                LayerMaskShape.NONE -> Unit
            }
        }

        // Dedicated Red Width/Height handles for Rectangle
        if (mask.shape == LayerMaskShape.ROUND_SQUARE) {
            val widthHandlePos = geom.maskLocalToRoot(geom.rectHalfW, 0f, mask)
            val heightHandlePos = geom.maskLocalToRoot(0f, -geom.rectHalfH, mask)
            drawRedDimensionHandle(
                center = widthHandlePos,
                isHorizontal = true,
                rotationDeg = mask.rotationDeg + safeTr.rotationDeg,
                isActive = activeHandle == MaskActiveHandle.RECT_WIDTH_RED
            )
            drawRedDimensionHandle(
                center = heightHandlePos,
                isHorizontal = false,
                rotationDeg = mask.rotationDeg + safeTr.rotationDeg,
                isActive = activeHandle == MaskActiveHandle.RECT_HEIGHT_RED
            )
        }

        // Restored Horizontal (`>`) & Vertical (`^`) Squish Handles for Circle — strictly compresses
        // inward and restores back to full circle (never stretches bigger than original circle size!)
        if (mask.shape == LayerMaskShape.CIRCLE) {
            val rightPos = geom.circleRightHandleInRoot(mask, circleChevronOffsetPx)
            val topPos = geom.circleTopHandleInRoot(mask, circleChevronOffsetPx)
            drawCircleChevronHandle(
                center = rightPos,
                isRight = true,
                rotationDeg = mask.rotationDeg + safeTr.rotationDeg,
                isActive = activeHandle == MaskActiveHandle.CIRCLE_SQUASH_HORIZONTAL
            )
            drawCircleChevronHandle(
                center = topPos,
                isRight = false,
                rotationDeg = mask.rotationDeg + safeTr.rotationDeg,
                isActive = activeHandle == MaskActiveHandle.CIRCLE_SQUASH_VERTICAL
            )
        }

        // Attached Bottom Fade Handle flush against the bottom green outline on ALL 4 active tools
        val fadePos = geom.attachedFadeCenterInRoot(mask, iconRadiusPx)
        drawAttachedFadeHandle(
            center = fadePos,
            feather = mask.feather,
            rotationDeg = mask.rotationDeg + safeTr.rotationDeg,
            isActive = activeHandle == MaskActiveHandle.FADE_ATTACHED
        )
    }
}

/**
 * Root-level continuous gesture tracker for Masking Mode powered directly by [SelectionService]
 * (the exact same gesture service used for photo, video, and text layers):
 *  - 1-Finger: Position ONLY via [SelectionService.computeSingleFingerTransform].
 *  - 2-Finger: Continuous 360°+ Rotation via [SelectionService.computeTwoFingerAnchoredTransform]
 *              + [SelectionService.advanceTwoFingerBaseline].
 *              Zoom is enabled ONLY for CIRCLE & ROUND_SQUARE; disabled for SPLIT & MIRROR.
 *  - Dedicated single-finger handles:
 *      * Attached Bottom Fade Icon (all 4 tools)
 *      * Red Width/Height Handles (ROUND_SQUARE)
 *      * Chevron Squish Handles (CIRCLE — strictly locked <= original circle size!)
 */
@Composable
fun Modifier.continuousMaskGestureTracking(
    enabled: Boolean,
    mask: LayerMaskData,
    layerTransform: TransformState,
    frameBoundsInRoot: Rect,
    previewBoundsInRoot: Rect,
    optionPanelBoundsInRoot: Rect,
    rootCoordinatesProvider: () -> LayoutCoordinates?,
    onActiveHandleChange: (MaskActiveHandle) -> Unit,
    onUpdateMask: (LayerMaskData) -> Unit
): Modifier {
    val latestMask by rememberUpdatedState(mask)
    val latestTransform by rememberUpdatedState(layerTransform)
    val latestFrameBounds by rememberUpdatedState(frameBoundsInRoot)
    val latestPreviewBounds by rememberUpdatedState(previewBoundsInRoot)
    val latestOptionBounds by rememberUpdatedState(optionPanelBoundsInRoot)
    val latestRootCoords by rememberUpdatedState(rootCoordinatesProvider)
    val latestOnHandleChange by rememberUpdatedState(onActiveHandleChange)
    val latestOnUpdate by rememberUpdatedState(onUpdateMask)
    val density = LocalDensity.current
    val iconRadiusPx = with(density) { FadeIconRadiusDp.toPx() }
    val circleChevronOffsetPx = with(density) { CircleChevronOffsetDp.toPx() }

    if (!enabled || mask.shape == LayerMaskShape.NONE) return this

    return this.pointerInput(enabled, mask.shape) {
        val handleHitRadiusPx = 30.dp.toPx()
        val fadeFullSwipeRangePx = 105.dp.toPx()

        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val rootCoords = latestRootCoords()
            val rootOrigin = rootCoords?.positionInRoot() ?: Offset.Zero
            val downInRoot = Offset(down.position.x + rootOrigin.x, down.position.y + rootOrigin.y)

            val optBounds = latestOptionBounds
            if (optBounds.width > 0f && optBounds.height > 0f && optBounds.contains(downInRoot)) {
                return@awaitEachGesture
            }

            val curMask = latestMask
            val frameBounds = latestFrameBounds
            if (curMask.shape == LayerMaskShape.NONE || frameBounds.width <= 1f || frameBounds.height <= 1f) {
                return@awaitEachGesture
            }

            val geom0 = computeMaskGeometry(curMask, latestTransform, frameBounds, rootOrigin)

            val claimedHandle = hitTestMaskHandle(
                downRootLocal = down.position,
                mask = curMask,
                geom = geom0,
                iconRadiusPx = iconRadiusPx,
                circleChevronOffsetPx = circleChevronOffsetPx,
                hitRadiusPx = handleHitRadiusPx
            )

            val previewBounds = latestPreviewBounds
            val insidePreview = previewBounds.width > 0f && previewBounds.height > 0f && previewBounds.contains(downInRoot)
            if (claimedHandle == MaskActiveHandle.NONE && !insidePreview) {
                return@awaitEachGesture
            }

            var mode = if (claimedHandle != MaskActiveHandle.NONE) {
                claimedHandle
            } else {
                MaskActiveHandle.POSITION_ONE_FINGER
            }
            val isDedicatedHandleSession = claimedHandle != MaskActiveHandle.NONE

            latestOnHandleChange(mode)
            down.consume()

            var singleId: PointerId = down.id
            var startMask = curMask
            val startRootPos = down.position
            val startFadeOutDir = geom0.outwardUnitInRoot(curMask, 0f, 1f)
            val downLocal0 = geom0.rootToLayerLocal(down.position)

            var singleSession: MaskGestureService.MaskSingleFingerSession? = if (!isDedicatedHandleSession) {
                MaskGestureService.beginSingleFingerSession(
                    mask = curMask,
                    pointerId = down.id.value,
                    startFingerX = downLocal0.x,
                    startFingerY = downLocal0.y,
                    layerWidth = geom0.layerW,
                    layerHeight = geom0.layerH
                )
            } else null
            var twoSession: MaskGestureService.MaskTwoFingerSession? = null
            var activePair: Pair<PointerId, PointerId>? = null
            var enteredMultiTouch = false

            try {
                while (true) {
                    val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                    val pressed = event.changes.filter { it.pressed }
                    if (pressed.isEmpty()) {
                        break
                    }

                    val rOriginNow = latestRootCoords()?.positionInRoot() ?: Offset.Zero
                    val geomNow = computeMaskGeometry(latestMask, latestTransform, latestFrameBounds, rOriginNow)

                    pressed.forEach { it.consume() }

                    // Dedicated single-finger handle session (Fade, Rectangle Red handles, Circle Squish handles)
                    if (isDedicatedHandleSession) {
                        val c = pressed.firstOrNull { it.id == singleId } ?: pressed[0]
                        singleId = c.id

                        val nextMask = when (mode) {
                            MaskActiveHandle.FADE_ATTACHED -> {
                                val dx = c.position.x - startRootPos.x
                                val dy = c.position.y - startRootPos.y
                                val outwardDelta = dx * startFadeOutDir.x + dy * startFadeOutDir.y
                                MaskGestureService.applyAttachedFadeSwipe(
                                    startMask = startMask,
                                    outwardDeltaPx = outwardDelta,
                                    fullRangePx = fadeFullSwipeRangePx
                                )
                            }

                            MaskActiveHandle.RECT_WIDTH_RED -> {
                                val curLocal = geomNow.rootToLayerLocal(c.position)
                                val curInStartMask = MaskGestureService.toMaskLocal(
                                    curLocal.x, curLocal.y,
                                    startMask.centerX * geomNow.layerW,
                                    startMask.centerY * geomNow.layerH,
                                    startMask.rotationDeg
                                )
                                MaskGestureService.applyRectangleDimensionHandle(
                                    startMask = startMask,
                                    maskLocalX = curInStartMask.x,
                                    maskLocalY = curInStartMask.y,
                                    layerWidth = geomNow.layerW,
                                    layerHeight = geomNow.layerH,
                                    isHorizontalWidth = true
                                )
                            }

                            MaskActiveHandle.RECT_HEIGHT_RED -> {
                                val curLocal = geomNow.rootToLayerLocal(c.position)
                                val curInStartMask = MaskGestureService.toMaskLocal(
                                    curLocal.x, curLocal.y,
                                    startMask.centerX * geomNow.layerW,
                                    startMask.centerY * geomNow.layerH,
                                    startMask.rotationDeg
                                )
                                MaskGestureService.applyRectangleDimensionHandle(
                                    startMask = startMask,
                                    maskLocalX = curInStartMask.x,
                                    maskLocalY = curInStartMask.y,
                                    layerWidth = geomNow.layerW,
                                    layerHeight = geomNow.layerH,
                                    isHorizontalWidth = false
                                )
                            }

                            MaskActiveHandle.CIRCLE_SQUASH_HORIZONTAL -> {
                                val curLocal = geomNow.rootToLayerLocal(c.position)
                                val curInStartMask = MaskGestureService.toMaskLocal(
                                    curLocal.x, curLocal.y,
                                    startMask.centerX * geomNow.layerW,
                                    startMask.centerY * geomNow.layerH,
                                    startMask.rotationDeg
                                )
                                MaskGestureService.applyCircleSquashHandle(
                                    startMask = startMask,
                                    maskLocalX = curInStartMask.x,
                                    maskLocalY = curInStartMask.y,
                                    layerWidth = geomNow.layerW,
                                    layerHeight = geomNow.layerH,
                                    isHorizontal = true
                                )
                            }

                            MaskActiveHandle.CIRCLE_SQUASH_VERTICAL -> {
                                val curLocal = geomNow.rootToLayerLocal(c.position)
                                val curInStartMask = MaskGestureService.toMaskLocal(
                                    curLocal.x, curLocal.y,
                                    startMask.centerX * geomNow.layerW,
                                    startMask.centerY * geomNow.layerH,
                                    startMask.rotationDeg
                                )
                                MaskGestureService.applyCircleSquashHandle(
                                    startMask = startMask,
                                    maskLocalX = curInStartMask.x,
                                    maskLocalY = curInStartMask.y,
                                    layerWidth = geomNow.layerW,
                                    layerHeight = geomNow.layerH,
                                    isHorizontal = false
                                )
                            }

                            else -> startMask
                        }

                        if (nextMask != latestMask) {
                            latestOnUpdate(nextMask)
                        }
                        continue
                    }

                    // Canvas-level gestures powered directly by SelectionService (identical to photo/video/text!)
                    when {
                        pressed.size == 1 -> {
                            twoSession = null
                            activePair = null
                            if (enteredMultiTouch) {
                                // Match CanvasGestureController: lifting one finger slightly early after a
                                // 2-finger zoom/rotate MUST NOT unexpectedly jump/translate position X/Y.
                                singleSession = null
                            } else {
                                val p = pressed[0]
                                val curLocal = geomNow.rootToLayerLocal(p.position)
                                val activeSingle = singleSession
                                if (activeSingle == null || activeSingle.selectionBaseline.pointerId != p.id.value) {
                                    singleSession = MaskGestureService.beginSingleFingerSession(
                                        mask = latestMask,
                                        pointerId = p.id.value,
                                        startFingerX = curLocal.x,
                                        startFingerY = curLocal.y,
                                        layerWidth = geomNow.layerW,
                                        layerHeight = geomNow.layerH
                                    )
                                } else {
                                    val nextMask = MaskGestureService.applySingleFingerSession(
                                        session = activeSingle,
                                        currFingerX = curLocal.x,
                                        currFingerY = curLocal.y,
                                        layerWidth = geomNow.layerW,
                                        layerHeight = geomNow.layerH
                                    )
                                    if (nextMask != latestMask) {
                                        latestOnUpdate(nextMask)
                                    }
                                }
                            }
                        }

                        pressed.size == 2 -> {
                            enteredMultiTouch = true
                            singleSession = null
                            val p0 = pressed[0]
                            val p1 = pressed[1]
                            val f0 = geomNow.rootToLayerLocal(p0.position)
                            val f1 = geomNow.rootToLayerLocal(p1.position)
                            val pair = p0.id to p1.id
                            val samePair = activePair == pair ||
                                (activePair?.first == pair.second && activePair?.second == pair.first)

                            val currentTwo = twoSession
                            if (currentTwo == null || !samePair) {
                                mode = MaskActiveHandle.TWO_FINGER_ACTIVE
                                activePair = pair
                                twoSession = MaskGestureService.beginTwoFingerSession(
                                    mask = latestMask,
                                    pointerId1 = p0.id.value,
                                    pointerId2 = p1.id.value,
                                    p1X = f0.x,
                                    p1Y = f0.y,
                                    p2X = f1.x,
                                    p2Y = f1.y,
                                    layerWidth = geomNow.layerW,
                                    layerHeight = geomNow.layerH
                                )
                                latestOnHandleChange(mode)
                            } else {
                                val orderedFirst = pressed.firstOrNull { it.id.value == currentTwo.selectionBaseline.pointerId1 } ?: p0
                                val orderedSecond = pressed.firstOrNull { it.id.value == currentTwo.selectionBaseline.pointerId2 } ?: p1
                                val lp1 = geomNow.rootToLayerLocal(orderedFirst.position)
                                val lp2 = geomNow.rootToLayerLocal(orderedSecond.position)
                                val (nextTwo, nextMask) = MaskGestureService.applyTwoFingerSession(
                                    session = currentTwo,
                                    currP1X = lp1.x,
                                    currP1Y = lp1.y,
                                    currP2X = lp2.x,
                                    currP2Y = lp2.y,
                                    layerWidth = geomNow.layerW,
                                    layerHeight = geomNow.layerH
                                )
                                twoSession = nextTwo
                                if (nextMask != latestMask) {
                                    latestOnUpdate(nextMask)
                                }
                            }
                        }

                        else -> {
                            singleSession = null
                            twoSession = null
                            activePair = null
                        }
                    }
                }
            } finally {
                latestOnHandleChange(MaskActiveHandle.NONE)
            }
        }
    }
}

private fun hitTestMaskHandle(
    downRootLocal: Offset,
    mask: LayerMaskData,
    geom: MaskHandleGeometry,
    iconRadiusPx: Float,
    circleChevronOffsetPx: Float,
    hitRadiusPx: Float
): MaskActiveHandle {
    fun dist(target: Offset): Float = hypot(downRootLocal.x - target.x, downRootLocal.y - target.y)

    val candidates = mutableListOf<Pair<MaskActiveHandle, Float>>()
    val fadePos = geom.attachedFadeCenterInRoot(mask, iconRadiusPx)
    candidates += MaskActiveHandle.FADE_ATTACHED to dist(fadePos)

    when (mask.shape) {
        LayerMaskShape.ROUND_SQUARE -> {
            candidates += MaskActiveHandle.RECT_WIDTH_RED to dist(geom.maskLocalToRoot(geom.rectHalfW, 0f, mask))
            candidates += MaskActiveHandle.RECT_HEIGHT_RED to dist(geom.maskLocalToRoot(0f, -geom.rectHalfH, mask))
        }
        LayerMaskShape.CIRCLE -> {
            candidates += MaskActiveHandle.CIRCLE_SQUASH_HORIZONTAL to dist(geom.circleRightHandleInRoot(mask, circleChevronOffsetPx))
            candidates += MaskActiveHandle.CIRCLE_SQUASH_VERTICAL to dist(geom.circleTopHandleInRoot(mask, circleChevronOffsetPx))
        }
        else -> Unit
    }

    val best = candidates.minByOrNull { it.second } ?: return MaskActiveHandle.NONE
    return if (best.second <= hitRadiusPx) best.first else MaskActiveHandle.NONE
}

private fun DrawScope.drawCenterAnchor(invScale: Float) {
    drawCircle(
        color = Color.Black.copy(alpha = 0.45f),
        radius = 7.dp.toPx() * invScale,
        center = Offset.Zero
    )
    drawCircle(
        color = MaskGuideGreen,
        radius = 5.8.dp.toPx() * invScale,
        center = Offset.Zero,
        style = Stroke(width = 2.dp.toPx() * invScale)
    )
}

private fun DrawScope.drawCircleChevronHandle(
    center: Offset,
    isRight: Boolean,
    rotationDeg: Float,
    isActive: Boolean
) {
    val r = if (isActive) 13.dp.toPx() else 11.dp.toPx()
    withTransform({
        translate(center.x, center.y)
        rotate(rotationDeg, Offset.Zero)
    }) {
        if (isActive) {
            drawCircle(
                color = MaskGuideGreen.copy(alpha = 0.42f),
                radius = r + 4.5.dp.toPx(),
                center = Offset.Zero
            )
        }
        drawCircle(color = Color.Black.copy(alpha = 0.28f), radius = r + 1.5.dp.toPx(), center = Offset(0f, 1.dp.toPx()))
        drawCircle(color = Color.White, radius = r, center = Offset.Zero)
        val s = 4.dp.toPx()
        val p = Path().apply {
            if (isRight) {
                moveTo(-s * 0.45f, -s)
                lineTo(s * 0.55f, 0f)
                lineTo(-s * 0.45f, s)
            } else {
                moveTo(-s, s * 0.45f)
                lineTo(0f, -s * 0.55f)
                lineTo(s, s * 0.45f)
            }
        }
        drawPath(
            path = p,
            color = MaskIconInk,
            style = Stroke(width = 2.1.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

private fun DrawScope.drawAttachedFadeHandle(
    center: Offset,
    feather: Float,
    rotationDeg: Float,
    isActive: Boolean
) {
    val baseR = FadeIconRadiusDp.toPx()
    val r = if (isActive) baseR + 1.5.dp.toPx() else baseR
    withTransform({
        translate(center.x, center.y)
        rotate(rotationDeg, Offset.Zero)
    }) {
        if (isActive) {
            drawCircle(
                color = MaskGuideGreen.copy(alpha = 0.42f),
                radius = r + 5.dp.toPx(),
                center = Offset.Zero
            )
        }
        drawCircle(
            color = Color.Black.copy(alpha = 0.30f),
            radius = r + 1.6.dp.toPx(),
            center = Offset(0f, 1.dp.toPx())
        )
        drawCircle(
            color = Color.White,
            radius = r,
            center = Offset.Zero
        )
        val sqHalf = 4.9.dp.toPx()
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF1A1D24),
                    Color(0xFF4B515C),
                    Color(0xFFDCE0E6).copy(alpha = 0.35f + (1f - feather.coerceIn(0f, 1f)) * 0.25f)
                ),
                startY = -sqHalf,
                endY = sqHalf
            ),
            topLeft = Offset(-sqHalf, -sqHalf),
            size = Size(sqHalf * 2f, sqHalf * 2f),
            cornerRadius = CornerRadius(1.4.dp.toPx(), 1.4.dp.toPx())
        )
    }
}

private fun DrawScope.drawRedDimensionHandle(
    center: Offset,
    isHorizontal: Boolean,
    rotationDeg: Float,
    isActive: Boolean
) {
    val r = if (isActive) 13.dp.toPx() else 11.dp.toPx()
    withTransform({
        translate(center.x, center.y)
        rotate(rotationDeg, Offset.Zero)
    }) {
        drawCircle(color = Color.Black.copy(alpha = 0.35f), radius = r + 2.dp.toPx(), center = Offset.Zero)
        drawCircle(color = MaskHandleRed, radius = r, center = Offset.Zero)
        drawCircle(color = Color.White, radius = r, center = Offset.Zero, style = Stroke(width = 1.8.dp.toPx()))
        val d = 4.6.dp.toPx()
        val p = Path().apply {
            if (isHorizontal) {
                moveTo(-d * 0.55f, 0f); lineTo(d * 0.55f, 0f)
                moveTo(-d * 0.25f, -d * 0.55f); lineTo(-d * 0.72f, 0f); lineTo(-d * 0.25f, d * 0.55f)
                moveTo(d * 0.25f, -d * 0.55f); lineTo(d * 0.72f, 0f); lineTo(d * 0.25f, d * 0.55f)
            } else {
                moveTo(0f, -d * 0.55f); lineTo(0f, d * 0.55f)
                moveTo(-d * 0.55f, -d * 0.25f); lineTo(0f, -d * 0.72f); lineTo(d * 0.55f, -d * 0.25f)
                moveTo(-d * 0.55f, d * 0.25f); lineTo(0f, d * 0.72f); lineTo(d * 0.55f, d * 0.25f)
            }
        }
        drawPath(
            path = p,
            color = Color.White,
            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

private fun layerLocalToRoot(
    point: Offset,
    frameLeft: Float,
    frameTop: Float,
    canvasW: Float,
    canvasH: Float,
    tr: TransformState
): Offset {
    val zScale = (1f + tr.positionZ / 1000f).coerceIn(0.15f, 4.0f)
    val sx = tr.scaleX * zScale * (if (tr.flipX) -1f else 1f)
    val sy = tr.scaleY * zScale * (if (tr.flipY) -1f else 1f)
    val pivotX = canvasW * 0.5f
    val pivotY = canvasH * 0.5f

    val lx = (point.x - pivotX) * sx
    val ly = (point.y - pivotY) * sy
    val rad = tr.rotationDeg * (PI / 180.0)
    val cosR = cos(rad).toFloat()
    val sinR = sin(rad).toFloat()
    val rx = lx * cosR - ly * sinR
    val ry = lx * sinR + ly * cosR

    return Offset(
        frameLeft + tr.positionX + pivotX + rx,
        frameTop + tr.positionY + pivotY + ry
    )
}

private fun canvasToLayerLocal(
    point: Offset,
    canvasW: Float,
    canvasH: Float,
    tr: TransformState
): Offset {
    val zScale = (1f + tr.positionZ / 1000f).coerceIn(0.15f, 4.0f)
    val sx = (tr.scaleX * zScale * (if (tr.flipX) -1f else 1f)).takeIf { abs(it) > 1e-4f } ?: 1f
    val sy = (tr.scaleY * zScale * (if (tr.flipY) -1f else 1f)).takeIf { abs(it) > 1e-4f } ?: 1f
    val pivotX = canvasW * 0.5f
    val pivotY = canvasH * 0.5f

    val dx = point.x - tr.positionX - pivotX
    val dy = point.y - tr.positionY - pivotY
    val rad = -tr.rotationDeg * (PI / 180.0)
    val cosR = cos(rad).toFloat()
    val sinR = sin(rad).toFloat()
    val rx = dx * cosR - dy * sinR
    val ry = dx * sinR + dy * cosR

    return Offset(
        pivotX + rx / sx,
        pivotY + ry / sy
    )
}
