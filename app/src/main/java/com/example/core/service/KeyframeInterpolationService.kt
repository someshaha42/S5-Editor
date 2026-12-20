package com.example.core.service

import com.example.core.model.InterpolationMode
import com.example.core.model.KeyframeData
import com.example.core.model.KeyframeTrack
import com.example.core.model.TransformState
import kotlin.math.abs

/**
 * Shared interpolation engine for ALL object types and ALL transformation properties.
 * Uses shortest-angle interpolation for rotation, and delegates normalized time progress
 * to either AnimationCurveEvaluationService (Cubic Bezier) or SpeedGraphEvaluationService (Cumulative Integral).
 */
object KeyframeInterpolationService {

    fun lerp(start: Float, end: Float, progress: Float): Float =
        start + (end - start) * progress

    /**
     * Shortest-angle interpolation between two angles in degrees.
     * Example: 350° -> 10° interpolates smoothly through 360° (20° delta, not -340°).
     */
    fun lerpAngleShortest(startDeg: Float, endDeg: Float, progress: Float): Float {
        var delta = (endDeg - startDeg) % 360f
        if (delta > 180f) delta -= 360f
        if (delta < -180f) delta += 360f
        return startDeg + delta * progress
    }

    fun interpolateTransform(
        start: TransformState,
        end: TransformState,
        progress: Float
    ): TransformState {
        val p = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f
        return TransformState(
            positionX = lerp(start.positionX, end.positionX, p),
            positionY = lerp(start.positionY, end.positionY, p),
            positionZ = lerp(start.positionZ, end.positionZ, p),
            scaleX = lerp(start.scaleX, end.scaleX, p).coerceAtLeast(0.05f),
            scaleY = lerp(start.scaleY, end.scaleY, p).coerceAtLeast(0.05f),
            rotationDeg = if (abs(end.rotationDeg - start.rotationDeg) > 360f) {
                lerp(start.rotationDeg, end.rotationDeg, p)
            } else {
                lerpAngleShortest(start.rotationDeg, end.rotationDeg, p)
            },
            rotationXDeg = if (abs(end.rotationXDeg - start.rotationXDeg) > 360f) {
                lerp(start.rotationXDeg, end.rotationXDeg, p)
            } else {
                lerpAngleShortest(start.rotationXDeg, end.rotationXDeg, p)
            },
            rotationYDeg = if (abs(end.rotationYDeg - start.rotationYDeg) > 360f) {
                lerp(start.rotationYDeg, end.rotationYDeg, p)
            } else {
                lerpAngleShortest(start.rotationYDeg, end.rotationYDeg, p)
            },
            anchorX = lerp(start.anchorX, end.anchorX, p),
            anchorY = lerp(start.anchorY, end.anchorY, p),
            opacity = lerp(start.opacity, end.opacity, p).coerceIn(0f, 1f),
            flipX = if (p < 0.5f) start.flipX else end.flipX,
            flipY = if (p < 0.5f) start.flipY else end.flipY
        )
    }

    fun evaluateSegmentProgress(
        normalizedTime: Float,
        startKeyframe: KeyframeData
    ): Float {
        val settings = startKeyframe.interpolation
        return when (settings.mode) {
            InterpolationMode.BEZIER_CURVE ->
                AnimationCurveEvaluationService.evaluateProgress(normalizedTime, settings.curve)
            InterpolationMode.BOUNCE_CURVE ->
                KeyframeGraphService.evaluateBounce(normalizedTime, settings.bounceCurve)
            InterpolationMode.STEP_CURVE ->
                KeyframeGraphService.evaluateStep(normalizedTime, settings.stepCurve)
            InterpolationMode.SPEED_GRAPH ->
                SpeedGraphEvaluationService.evaluateProgress(normalizedTime, settings.speedGraph)
        }
    }

    fun evaluateTrackAt(
        track: KeyframeTrack?,
        timestampUs: Long,
        fallbackTransform: TransformState
    ): TransformState {
        if (track == null || track.keyframes.isEmpty()) return fallbackTransform
        val sorted = track.keyframes.sortedBy { it.timestampUs }
        if (sorted.size == 1) return sorted.first().transform
        if (timestampUs <= sorted.first().timestampUs) return sorted.first().transform
        if (timestampUs >= sorted.last().timestampUs) return sorted.last().transform

        for (i in 0 until sorted.lastIndex) {
            val a = sorted[i]
            val b = sorted[i + 1]
            if (timestampUs == a.timestampUs) return a.transform
            if (timestampUs == b.timestampUs) return b.transform
            if (timestampUs in a.timestampUs..b.timestampUs) {
                val span = (b.timestampUs - a.timestampUs).coerceAtLeast(1L)
                val normalizedTime = ((timestampUs - a.timestampUs).toDouble() / span.toDouble())
                    .toFloat()
                    .coerceIn(0f, 1f)
                val progress = evaluateSegmentProgress(normalizedTime, a)
                return interpolateTransform(a.transform, b.transform, progress)
            }
        }
        return fallbackTransform
    }

    fun findActiveSegment(
        track: KeyframeTrack?,
        timestampUs: Long
    ): Pair<KeyframeData, KeyframeData>? {
        if (track == null || track.keyframes.size < 2) return null
        val sorted = track.keyframes.sortedBy { it.timestampUs }
        for (i in 0 until sorted.lastIndex) {
            val a = sorted[i]
            val b = sorted[i + 1]
            if (timestampUs in a.timestampUs..b.timestampUs) return a to b
        }
        return sorted[sorted.lastIndex - 1] to sorted.last()
    }
}
