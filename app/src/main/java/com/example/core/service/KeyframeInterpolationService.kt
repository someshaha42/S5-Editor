package com.example.core.service

import com.example.core.model.InterpolationMode
import com.example.core.model.KeyframeData
import com.example.core.model.KeyframeTrack
import com.example.core.model.TransformState
import kotlin.math.abs

/**
 * Shared deterministic, graph-independent interpolation engine for ALL object types
 * and ALL transformation properties (Position X/Y/Z, Scale X/Y, Rotation, Anchor, Opacity).
 *
 * All intermediate timestamp normalization, curve evaluation, and transform interpolation
 * execute in Double precision to eliminate rounding errors, quantization jitter, and drift.
 * Float conversion occurs only when producing the final TransformState for GPU rendering.
 */
object KeyframeInterpolationService {

    private const val MIN_SAFE_SCALE = 0.05

    private fun finiteDouble(value: Float, fallback: Double): Double =
        if (value.isFinite()) value.toDouble() else fallback

    private fun finiteDouble(value: Double, fallback: Double): Double =
        if (value.isFinite()) value else fallback

    fun lerp(start: Float, end: Float, progress: Float): Float =
        lerpDouble(start.toDouble(), end.toDouble(), progress.toDouble()).toFloat()

    fun lerpDouble(start: Double, end: Double, progress: Double): Double {
        val s = finiteDouble(start, 0.0)
        val e = finiteDouble(end, 0.0)
        val p = finiteDouble(progress, 0.0)
        return s + (e - s) * p
    }

    /**
     * Shortest-angle interpolation between two angles in degrees.
     * Example: 350° -> 10° interpolates smoothly through 360° (20° delta, not -340°).
     */
    fun lerpAngleShortest(startDeg: Float, endDeg: Float, progress: Float): Float =
        lerpAngleShortestDouble(startDeg.toDouble(), endDeg.toDouble(), progress.toDouble()).toFloat()

    fun lerpAngleShortestDouble(startDeg: Double, endDeg: Double, progress: Double): Double {
        val s = finiteDouble(startDeg, 0.0)
        val e = finiteDouble(endDeg, 0.0)
        val p = finiteDouble(progress, 0.0)
        var delta = (e - s) % 360.0
        if (delta > 180.0) delta -= 360.0
        if (delta < -180.0) delta += 360.0
        return s + delta * p
    }

    private fun lerpAngleDouble(startDeg: Float, endDeg: Float, progress: Double): Float {
        val s = finiteDouble(startDeg, 0.0)
        val e = finiteDouble(endDeg, 0.0)
        val result = if (abs(e - s) > 360.0) {
            lerpDouble(s, e, progress)
        } else {
            lerpAngleShortestDouble(s, e, progress)
        }
        return if (result.isFinite()) result.toFloat() else 0f
    }

    fun interpolateTransform(
        start: TransformState,
        end: TransformState,
        progress: Float
    ): TransformState = interpolateTransformDouble(start, end, progress.toDouble())

    fun interpolateTransformDouble(
        start: TransformState,
        end: TransformState,
        progress: Double
    ): TransformState {
        val p = finiteDouble(progress, 0.0).coerceIn(0.0, 1.0)
        val posX = lerpDouble(finiteDouble(start.positionX, 0.0), finiteDouble(end.positionX, 0.0), p)
        val posY = lerpDouble(finiteDouble(start.positionY, 0.0), finiteDouble(end.positionY, 0.0), p)
        val posZ = lerpDouble(finiteDouble(start.positionZ, 0.0), finiteDouble(end.positionZ, 0.0), p)
        val scaleX = lerpDouble(finiteDouble(start.scaleX, 1.0), finiteDouble(end.scaleX, 1.0), p)
            .coerceAtLeast(MIN_SAFE_SCALE)
        val scaleY = lerpDouble(finiteDouble(start.scaleY, 1.0), finiteDouble(end.scaleY, 1.0), p)
            .coerceAtLeast(MIN_SAFE_SCALE)
        val anchorX = lerpDouble(finiteDouble(start.anchorX, 0.5), finiteDouble(end.anchorX, 0.5), p)
        val anchorY = lerpDouble(finiteDouble(start.anchorY, 0.5), finiteDouble(end.anchorY, 0.5), p)
        val opacity = lerpDouble(finiteDouble(start.opacity, 1.0), finiteDouble(end.opacity, 1.0), p)
            .coerceIn(0.0, 1.0)

        return TransformState(
            positionX = posX.toFloat(),
            positionY = posY.toFloat(),
            positionZ = posZ.toFloat(),
            scaleX = scaleX.toFloat(),
            scaleY = scaleY.toFloat(),
            rotationDeg = lerpAngleDouble(start.rotationDeg, end.rotationDeg, p),
            rotationXDeg = lerpAngleDouble(start.rotationXDeg, end.rotationXDeg, p),
            rotationYDeg = lerpAngleDouble(start.rotationYDeg, end.rotationYDeg, p),
            anchorX = anchorX.toFloat(),
            anchorY = anchorY.toFloat(),
            opacity = opacity.toFloat(),
            flipX = if (p < 0.5) start.flipX else end.flipX,
            flipY = if (p < 0.5) start.flipY else end.flipY
        )
    }

    fun evaluateSegmentProgress(
        normalizedTime: Float,
        startKeyframe: KeyframeData
    ): Float = evaluateSegmentProgressDouble(normalizedTime.toDouble(), startKeyframe).toFloat()

    fun evaluateSegmentProgressDouble(
        normalizedTime: Double,
        startKeyframe: KeyframeData
    ): Double {
        val t = finiteDouble(normalizedTime, 0.0).coerceIn(0.0, 1.0)
        if (t <= 0.0) return 0.0
        if (t >= 1.0) return 1.0

        val settings = startKeyframe.interpolation
        val raw = when (settings.mode) {
            InterpolationMode.LINE_CURVE -> {
                if (settings.customPoints.isNotEmpty()) {
                    KeyframeGraphService.evaluateCustomPointsDouble(
                        normalizedTime = t,
                        startX = settings.lineCurve.point1.x.toDouble(),
                        startY = settings.lineCurve.point1.y.toDouble(),
                        endX = settings.lineCurve.point2.x.toDouble(),
                        endY = settings.lineCurve.point2.y.toDouble(),
                        customPoints = settings.customPoints
                    )
                } else {
                    KeyframeGraphService.evaluateLineDouble(t, settings.lineCurve)
                }
            }
            InterpolationMode.BEZIER_CURVE -> {
                if (settings.customPoints.isNotEmpty()) {
                    KeyframeGraphService.evaluateCustomPointsDouble(
                        normalizedTime = t,
                        startX = 0.0,
                        startY = 0.0,
                        endX = 1.0,
                        endY = 1.0,
                        customPoints = settings.customPoints
                    )
                } else {
                    AnimationCurveEvaluationService.evaluateProgressDouble(t, settings.curve)
                }
            }
            InterpolationMode.BOUNCE_CURVE ->
                KeyframeGraphService.evaluateBounceDouble(t, settings.bounceCurve)
            InterpolationMode.STEP_CURVE ->
                KeyframeGraphService.evaluateStepDouble(t, settings.stepCurve)
            InterpolationMode.SPEED_GRAPH ->
                SpeedGraphEvaluationService.evaluateProgressDouble(t, settings.speedGraph)
        }
        return if (raw.isFinite()) raw.coerceIn(0.0, 1.0) else t
    }

    private fun ensureSorted(keyframes: List<KeyframeData>): List<KeyframeData> {
        for (i in 0 until keyframes.lastIndex) {
            if (keyframes[i].timestampUs > keyframes[i + 1].timestampUs) {
                return keyframes.sortedBy { it.timestampUs }
            }
        }
        return keyframes
    }

    /**
     * Binary search for the segment index `i` such that sorted[i].timestampUs <= timestampUs <= sorted[i + 1].timestampUs.
     * Precondition: sorted.size >= 2 and sorted.first().timestampUs < timestampUs < sorted.last().timestampUs.
     */
    private fun findSegmentIndex(sorted: List<KeyframeData>, timestampUs: Long): Int {
        var lo = 0
        var hi = sorted.lastIndex - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val aTs = sorted[mid].timestampUs
            val bTs = sorted[mid + 1].timestampUs
            when {
                timestampUs < aTs -> hi = mid - 1
                timestampUs > bTs -> lo = mid + 1
                else -> return mid
            }
        }
        return lo.coerceIn(0, sorted.lastIndex - 1)
    }

    /**
     * Deterministic evaluation at an exact absolute timeline timestamp (microseconds).
     * Calling this function with the same track and timestamp always returns the exact same
     * TransformState regardless of playback speed, frame rate, or previous frames.
     */
    fun evaluateTrackAt(
        track: KeyframeTrack?,
        timestampUs: Long,
        fallbackTransform: TransformState
    ): TransformState {
        if (track == null || track.keyframes.isEmpty()) return fallbackTransform
        val sorted = ensureSorted(track.keyframes)
        if (sorted.size == 1) return sorted[0].transform
        val first = sorted[0]
        if (timestampUs <= first.timestampUs) return first.transform
        val last = sorted[sorted.lastIndex]
        if (timestampUs >= last.timestampUs) return last.transform

        val segIdx = findSegmentIndex(sorted, timestampUs)
        val a = sorted[segIdx]
        val b = sorted[segIdx + 1]
        if (timestampUs == a.timestampUs) return a.transform
        if (timestampUs == b.timestampUs) return b.transform

        val span = (b.timestampUs - a.timestampUs).coerceAtLeast(1L)
        val normalizedTime = ((timestampUs - a.timestampUs).toDouble() / span.toDouble())
            .coerceIn(0.0, 1.0)
        val progress = evaluateSegmentProgressDouble(normalizedTime, a)
        return interpolateTransformDouble(a.transform, b.transform, progress)
    }

    /**
     * Computes the exact presentation timestamp (microseconds) for a discrete export frame index.
     * Guarantees 100% deterministic preview/export parity.
     */
    fun frameTimestampUs(frameIndex: Long, fps: Int, startOffsetUs: Long = 0L): Long {
        val safeFps = fps.coerceAtLeast(1).toLong()
        val safeFrame = frameIndex.coerceAtLeast(0L)
        return startOffsetUs + (safeFrame * 1_000_000L) / safeFps
    }

    /**
     * Evaluates a keyframe track at an exact export frame presentation timestamp using the
     * identical evaluator invoked by real-time preview playback.
     */
    fun evaluateFrameAtFps(
        track: KeyframeTrack?,
        frameIndex: Long,
        fps: Int,
        fallbackTransform: TransformState,
        startOffsetUs: Long = 0L
    ): TransformState = evaluateTrackAt(
        track = track,
        timestampUs = frameTimestampUs(frameIndex, fps, startOffsetUs),
        fallbackTransform = fallbackTransform
    )

    fun findActiveSegment(
        track: KeyframeTrack?,
        timestampUs: Long
    ): Pair<KeyframeData, KeyframeData>? {
        if (track == null || track.keyframes.size < 2) return null
        val sorted = ensureSorted(track.keyframes)
        if (timestampUs <= sorted[0].timestampUs) return sorted[0] to sorted[1]
        if (timestampUs >= sorted[sorted.lastIndex].timestampUs) {
            return sorted[sorted.lastIndex - 1] to sorted[sorted.lastIndex]
        }
        val idx = findSegmentIndex(sorted, timestampUs)
        return sorted[idx] to sorted[idx + 1]
    }
}
