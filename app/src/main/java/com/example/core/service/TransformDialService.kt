package com.example.core.service

import com.example.core.model.TransformRotationAxis
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Pure math & hard force-stop detent controller for the Transform Rotation circular dial.
 *
 * 1. Axis Wheel Ratio:
 *    - X & Y (3D front-to-back flip): 1 full turn of the wheel (360° dial) rotates the layer 180°
 *      (front -> back on turn 1, back -> front on turn 2), i.e., 0.5° layer per 1° wheel.
 *    - Z (2D in-plane rotation): 1 full turn of the wheel (360° dial) rotates the layer 360° (1:1).
 *
 * 2. Hard Force-Stop Detent (works at ANY drag speed — slow or fast — and in BOTH directions):
 *    - Records the dial angle where the current drag began ([startDialDeg]).
 *    - Whenever the dial reaches or crosses any stop target ([startDialDeg] + 360° * k,
 *      returning to [startDialDeg] after moving [START_RETURN_ARM_DEG] away, or home 0° when
 *      starting away from 0°), the wheel **force-stops** at that exact angle.
 *    - While force-stopped, continuous dragging (no matter how fast or far) remains clamped at the
 *      stop angle. It resumes smoothly from that exact angle once the user either lifts and drags
 *      again OR pauses their finger for at least [PAUSE_TO_UNLOCK_MS] and then pulls again.
 */
object TransformDialService {

    const val SNAP_CAPTURE_DEG = 5.0f
    const val START_RETURN_ARM_DEG = 25f
    const val COOLDOWN_CLEAR_DEG = 12f
    const val PAUSE_TO_UNLOCK_MS = 140L
    const val RESUME_MOVE_THRESHOLD_DEG = 2.5f

    fun layerDegreesPerDialDegree(axis: TransformRotationAxis): Float = when (axis) {
        TransformRotationAxis.X, TransformRotationAxis.Y -> 0.5f
        TransformRotationAxis.Z -> 1.0f
    }

    fun layerToDialDegrees(layerDeg: Float, axis: TransformRotationAxis): Float {
        val ratio = layerDegreesPerDialDegree(axis)
        return if (ratio > 0f) layerDeg / ratio else layerDeg
    }

    fun dialToLayerDegrees(dialDeg: Float, axis: TransformRotationAxis): Float =
        dialDeg * layerDegreesPerDialDegree(axis)

    data class DialStepResult(
        val dialAngleDeg: Float,
        val justLatchedDetent: Boolean
    )

    class DialDetentSession(val startDialDeg: Float) {
        private var rawDialDeg: Float = startDialDeg
        private var maxExcursionFromStart: Float = 0f

        private var detentedTargetDeg: Float? = null
        private var lastActiveMoveMs: Long = 0L
        private var stillnessAccumDeg: Float = 0f

        private var cooldownTargetDeg: Float? = null

        private val includeHomeZeroDetent: Boolean = run {
            val mod = abs(startDialDeg % 360f)
            mod > START_RETURN_ARM_DEG && (360f - mod) > START_RETURN_ARM_DEG
        }

        fun step(deltaDeg: Float, eventTimeMs: Long): DialStepResult {
            if (!deltaDeg.isFinite() || deltaDeg == 0f) {
                return DialStepResult(detentedTargetDeg ?: rawDialDeg, justLatchedDetent = false)
            }

            // Case 1: Currently force-stopped at a detent target.
            // Stay strictly locked while the finger continues dragging; unlock only after
            // an actual pause (>= PAUSE_TO_UNLOCK_MS) followed by intentional movement.
            val activeDetent = detentedTargetDeg
            if (activeDetent != null) {
                stillnessAccumDeg += deltaDeg
                if (abs(stillnessAccumDeg) >= RESUME_MOVE_THRESHOLD_DEG) {
                    val elapsedPause = eventTimeMs - lastActiveMoveMs
                    if (elapsedPause >= PAUSE_TO_UNLOCK_MS) {
                        val resumeOffset = stillnessAccumDeg
                        detentedTargetDeg = null
                        stillnessAccumDeg = 0f
                        lastActiveMoveMs = eventTimeMs
                        cooldownTargetDeg = activeDetent
                        rawDialDeg = activeDetent + resumeOffset
                        return DialStepResult(rawDialDeg, justLatchedDetent = false)
                    } else {
                        stillnessAccumDeg = 0f
                        lastActiveMoveMs = eventTimeMs
                    }
                }
                return DialStepResult(activeDetent, justLatchedDetent = false)
            }

            val prevRaw = rawDialDeg
            val armedForStartReturn = maxExcursionFromStart >= START_RETURN_ARM_DEG &&
                abs(prevRaw - startDialDeg) > SNAP_CAPTURE_DEG
            rawDialDeg += deltaDeg
            val excursion = abs(rawDialDeg - startDialDeg)
            if (excursion > maxExcursionFromStart) {
                maxExcursionFromStart = excursion
            }

            cooldownTargetDeg?.let { cd ->
                if (abs(rawDialDeg - cd) >= COOLDOWN_CLEAR_DEG) {
                    cooldownTargetDeg = null
                }
            }

            // Case 2: Check whether this step hit or crossed any stop target (either direction, any speed).
            val matchedDetent = findTriggeredDetent(prevRaw, rawDialDeg, armedForStartReturn)
            if (matchedDetent != null) {
                detentedTargetDeg = matchedDetent
                rawDialDeg = matchedDetent
                stillnessAccumDeg = 0f
                lastActiveMoveMs = eventTimeMs
                return DialStepResult(matchedDetent, justLatchedDetent = true)
            }

            return DialStepResult(rawDialDeg, justLatchedDetent = false)
        }

        private fun findTriggeredDetent(
            prevRaw: Float,
            nextRaw: Float,
            armedForStartReturn: Boolean
        ): Float? {
            val lo = minOf(prevRaw, nextRaw) - SNAP_CAPTURE_DEG
            val hi = maxOf(prevRaw, nextRaw) + SNAP_CAPTURE_DEG
            val kMin = floor(((lo - startDialDeg) / 360f).toDouble()).toInt()
            val kMax = ceil(((hi - startDialDeg) / 360f).toDouble()).toInt()

            val candidates = ArrayList<Float>((kMax - kMin + 2).coerceAtLeast(1))
            for (k in kMin..kMax) {
                if (k == 0 && !armedForStartReturn) continue
                candidates.add(startDialDeg + 360f * k)
            }
            if (includeHomeZeroDetent && 0f in lo..hi) {
                candidates.add(0f)
            }

            var bestCandidate: Float? = null
            var bestDist = Float.MAX_VALUE

            for (candidate in candidates) {
                if (cooldownTargetDeg != null && abs(candidate - cooldownTargetDeg!!) < 1f) continue

                val crossed = (prevRaw <= candidate && nextRaw >= candidate) ||
                    (prevRaw >= candidate && nextRaw <= candidate)
                val enteredSnap = abs(prevRaw - candidate) > SNAP_CAPTURE_DEG &&
                    abs(nextRaw - candidate) <= SNAP_CAPTURE_DEG

                if (crossed || enteredSnap) {
                    val dist = abs(prevRaw - candidate)
                    if (dist < bestDist) {
                        bestDist = dist
                        bestCandidate = candidate
                    }
                }
            }
            return bestCandidate
        }
    }
}
