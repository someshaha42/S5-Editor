package com.example.core.service

import com.example.core.model.BezierControlPoint
import com.example.core.model.BezierCurveData
import com.example.core.model.BounceCurveData
import com.example.core.model.InterpolationMode
import com.example.core.model.InterpolationSettings
import com.example.core.model.KeyframeData
import com.example.core.model.KeyframeTrack
import com.example.core.model.SpeedGraphData
import com.example.core.model.SpeedGraphPoint
import com.example.core.model.StepCurveData
import com.example.core.model.TransformState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class KeyframeAnimationSystemTest {

    private fun kf(
        id: String,
        timestampUs: Long,
        transform: TransformState,
        interpolation: InterpolationSettings = InterpolationSettings()
    ): KeyframeData = KeyframeData(
        id = id,
        objectId = "obj",
        timestampUs = timestampUs,
        transform = transform,
        interpolation = interpolation
    )

    @Test
    fun verySlowAndVeryFastAnimations_remainSmoothMonotonicAndExact() {
        val curve = BezierCurveData(
            BezierControlPoint(0.42f, 0.0f),
            BezierControlPoint(0.58f, 1.0f)
        )
        val start = TransformState(positionX = -500f, positionY = 120f, scaleX = 0.5f, scaleY = 0.5f, opacity = 0f)
        val end = TransformState(positionX = 950f, positionY = -340f, scaleX = 2.8f, scaleY = 2.8f, opacity = 1f)

        // Very slow: 600 seconds (10 minutes)
        val slowDurationUs = 600_000_000L
        val slowTrack = KeyframeTrack(
            objectId = "obj",
            keyframes = listOf(
                kf("s1", 0L, start, InterpolationSettings(InterpolationMode.BEZIER_CURVE, curve = curve)),
                kf("s2", slowDurationUs, end)
            )
        )

        var prevX = -Double.MAX_VALUE
        var prevOpacity = -Double.MAX_VALUE
        val slowSamples = 1_000
        for (i in 0..slowSamples) {
            val tUs = (slowDurationUs * i) / slowSamples
            val tf = KeyframeInterpolationService.evaluateTrackAt(slowTrack, tUs, start)
            assertTrue("Non-finite positionX at $tUs", tf.positionX.isFinite())
            assertTrue("Slow backward jump X at $tUs: $prevX -> ${tf.positionX}", tf.positionX.toDouble() >= prevX - 1e-4)
            assertTrue("Slow backward jump opacity at $tUs", tf.opacity.toDouble() >= prevOpacity - 1e-5)
            prevX = tf.positionX.toDouble()
            prevOpacity = tf.opacity.toDouble()
        }
        assertEquals(start.positionX, KeyframeInterpolationService.evaluateTrackAt(slowTrack, 0L, end).positionX, 1e-5f)
        assertEquals(end.positionX, KeyframeInterpolationService.evaluateTrackAt(slowTrack, slowDurationUs, start).positionX, 1e-5f)

        // Very fast: 5 milliseconds
        val fastDurationUs = 5_000L
        val fastTrack = KeyframeTrack(
            objectId = "obj",
            keyframes = listOf(
                kf("f1", 0L, start, InterpolationSettings(InterpolationMode.BEZIER_CURVE, curve = curve)),
                kf("f2", fastDurationUs, end)
            )
        )
        prevX = -Double.MAX_VALUE
        for (tUs in 0L..fastDurationUs step 50L) {
            val tf = KeyframeInterpolationService.evaluateTrackAt(fastTrack, tUs, start)
            assertTrue("Non-finite fast transform at $tUs", tf.positionX.isFinite() && tf.scaleX.isFinite())
            assertTrue("Fast backward jump at $tUs", tf.positionX.toDouble() >= prevX - 1e-4)
            prevX = tf.positionX.toDouble()
        }
        assertEquals(start.positionX, KeyframeInterpolationService.evaluateTrackAt(fastTrack, 0L, end).positionX, 1e-5f)
        assertEquals(end.positionX, KeyframeInterpolationService.evaluateTrackAt(fastTrack, fastDurationUs, start).positionX, 1e-5f)
    }

    @Test
    fun sharpAndExtremeBezierHandles_convergeAccuratelyWithoutInstability() {
        val extremeCurves = listOf(
            BezierCurveData(BezierControlPoint(0f, 0f), BezierControlPoint(0f, 1f)),
            BezierCurveData(BezierControlPoint(1f, 0f), BezierControlPoint(0f, 1f)),
            BezierCurveData(BezierControlPoint(0.99f, 0f), BezierControlPoint(0.01f, 1f)),
            BezierCurveData(BezierControlPoint(0.01f, 1f), BezierControlPoint(0.99f, 0f)),
            BezierCurveData(BezierControlPoint(0f, 1f), BezierControlPoint(1f, 0f)),
            BezierCurveData(BezierControlPoint(0.5f, 0.5f), BezierControlPoint(0.5f, 0.5f)),
            BezierCurveData(BezierControlPoint(0f, 0f), BezierControlPoint(1f, 1f)),
            BezierCurveData(BezierControlPoint(Float.NaN, Float.POSITIVE_INFINITY), BezierControlPoint(-5f, 5f))
        )

        for ((idx, curve) in extremeCurves.withIndex()) {
            val valid = BezierCurveService.validateCurve(curve)
            val p1x = valid.controlPoint1.x.toDouble()
            val p2x = valid.controlPoint2.x.toDouble()

            assertEquals("Curve $idx start", 0.0, BezierCurveService.evaluateDouble(0.0, curve).progress, 1e-9)
            assertEquals("Curve $idx end", 1.0, BezierCurveService.evaluateDouble(1.0, curve).progress, 1e-9)

            val p1y = valid.controlPoint1.y.toDouble()
            val p2y = valid.controlPoint2.y.toDouble()
            val isDiagonalLinear = abs(p1x - p1y) <= 1e-9 && abs(p2x - p2y) <= 1e-9
            val expectMonotonic = p1y <= p2y

            var prevProgress = -1e-9
            for (step in 1 until 500) {
                val t = step.toDouble() / 500.0
                val res = BezierCurveService.evaluateDouble(t, curve)
                assertTrue("Curve $idx NaN progress at t=$t", res.progress.isFinite())
                assertTrue("Curve $idx NaN velocity at t=$t", res.velocity.isFinite())
                assertTrue("Curve $idx progress out of bounds at t=$t: ${res.progress}", res.progress in 0.0..1.0)
                if (isDiagonalLinear) {
                    assertEquals("Curve $idx linear progress at t=$t", t, res.progress, 1e-12)
                    assertEquals("Curve $idx linear velocity at t=$t", 1.0, res.velocity, 1e-12)
                } else {
                    // Verify solvedU accurately reproduces X(u) == t
                    val solvedX = BezierCurveService.sampleXDouble(res.solvedU, p1x, p2x)
                    assertEquals("Curve $idx X inversion residual at t=$t", t, solvedX, 1e-7)
                }
                if (expectMonotonic) {
                    assertTrue(
                        "Curve $idx non-monotonic progress at t=$t: $prevProgress -> ${res.progress}",
                        res.progress >= prevProgress - 1e-9
                    )
                }
                prevProgress = res.progress
            }
        }
    }

    @Test
    fun multipleConsecutiveKeyframes_areContinuousAndOrderIndependent() {
        val k1 = kf(
            "k1", 0L,
            TransformState(positionX = 0f, positionY = 0f, scaleX = 1f, scaleY = 1f, rotationDeg = 0f, opacity = 1f),
            InterpolationSettings(InterpolationMode.BEZIER_CURVE, curve = BezierCurveData(BezierControlPoint(0.2f, 0.0f), BezierControlPoint(0.8f, 1.0f)))
        )
        val k2 = kf(
            "k2", 1_000_000L,
            TransformState(positionX = 200f, positionY = -80f, scaleX = 1.6f, scaleY = 1.2f, rotationDeg = 45f, opacity = 0.7f),
            InterpolationSettings(InterpolationMode.BEZIER_CURVE, curve = BezierCurveData(BezierControlPoint(0.9f, 0.0f), BezierControlPoint(0.1f, 1.0f)))
        )
        val k3 = kf(
            "k3", 2_500_000L,
            TransformState(positionX = -150f, positionY = 140f, scaleX = 0.8f, scaleY = 2.0f, rotationDeg = 180f, opacity = 0.2f),
            InterpolationSettings(InterpolationMode.BOUNCE_CURVE, bounceCurve = BounceCurveData(0.3f, 0.4f))
        )
        val k4 = kf(
            "k4", 4_000_000L,
            TransformState(positionX = 60f, positionY = 10f, scaleX = 1.0f, scaleY = 1.0f, rotationDeg = 350f, opacity = 1f)
        )

        val sortedTrack = KeyframeTrack("obj", listOf(k1, k2, k3, k4))
        val shuffledTrack = KeyframeTrack("obj", listOf(k3, k1, k4, k2))

        // Exact boundary checks
        for (k in listOf(k1, k2, k3, k4)) {
            val atSorted = KeyframeInterpolationService.evaluateTrackAt(sortedTrack, k.timestampUs, TransformState())
            val atShuffled = KeyframeInterpolationService.evaluateTrackAt(shuffledTrack, k.timestampUs, TransformState())
            assertEquals(k.transform, atSorted)
            assertEquals(k.transform, atShuffled)
        }

        // Continuity across transitions (1 us before and after boundary)
        for (boundary in listOf(k2, k3)) {
            val before = KeyframeInterpolationService.evaluateTrackAt(sortedTrack, boundary.timestampUs - 1L, TransformState())
            val exact = KeyframeInterpolationService.evaluateTrackAt(sortedTrack, boundary.timestampUs, TransformState())
            val after = KeyframeInterpolationService.evaluateTrackAt(sortedTrack, boundary.timestampUs + 1L, TransformState())
            assertTrue("Jump before ${boundary.id}", abs(before.positionX - exact.positionX) < 0.5f)
            assertTrue("Jump after ${boundary.id}", abs(after.positionX - exact.positionX) < 0.5f)
            assertTrue("Opacity jump before ${boundary.id}", abs(before.opacity - exact.opacity) < 0.01f)
            assertTrue("Opacity jump after ${boundary.id}", abs(after.opacity - exact.opacity) < 0.01f)
        }
    }

    @Test
    fun simultaneousTransformProperties_interpolateTogetherWithShortestAndMultiTurnRotation() {
        val start = TransformState(
            positionX = -100f, positionY = 50f, positionZ = -200f,
            scaleX = 0.5f, scaleY = 2.0f,
            rotationDeg = 350f, rotationXDeg = 0f, rotationYDeg = 350f,
            anchorX = 0.25f, anchorY = 0.75f,
            opacity = 0.2f
        )
        val end = TransformState(
            positionX = 300f, positionY = -150f, positionZ = 400f,
            scaleX = 2.5f, scaleY = 0.5f,
            rotationDeg = 10f, rotationXDeg = 720f, rotationYDeg = 10f,
            anchorX = 0.75f, anchorY = 0.25f,
            opacity = 0.9f
        )

        val mid = KeyframeInterpolationService.interpolateTransformDouble(start, end, 0.5)
        assertEquals(100f, mid.positionX, 1e-4f)
        assertEquals(-50f, mid.positionY, 1e-4f)
        assertEquals(100f, mid.positionZ, 1e-4f)
        assertEquals(1.5f, mid.scaleX, 1e-4f)
        assertEquals(1.25f, mid.scaleY, 1e-4f)
        // Shortest-angle 350 -> 10 passes through 360 (0)
        assertEquals(360f, mid.rotationDeg, 1e-4f)
        // Multi-turn > 360 preserves full spin (0 -> 720 -> 360 at midpoint)
        assertEquals(360f, mid.rotationXDeg, 1e-4f)
        assertEquals(360f, mid.rotationYDeg, 1e-4f)
        assertEquals(0.5f, mid.anchorX, 1e-4f)
        assertEquals(0.5f, mid.anchorY, 1e-4f)
        assertEquals(0.55f, mid.opacity, 1e-4f)
    }

    @Test
    fun refreshRatesAndFrameDrops_produceZeroDriftAndIdenticalValuesAtMatchingTimestamps() {
        val durationUs = 4_000_000L
        val track = KeyframeTrack(
            objectId = "obj",
            keyframes = listOf(
                kf(
                    "a", 0L,
                    TransformState(positionX = 0f, scaleX = 1f, rotationDeg = 0f, opacity = 1f),
                    InterpolationSettings(InterpolationMode.BEZIER_CURVE, curve = BezierCurveData(BezierControlPoint(0.25f, 0.1f), BezierControlPoint(0.25f, 1f)))
                ),
                kf("b", durationUs, TransformState(positionX = 1000f, scaleX = 3f, rotationDeg = 270f, opacity = 0.1f))
            )
        )

        val refreshRates = listOf(24, 30, 60, 90, 120)
        val anchorFrameNanos = 1_000_000_000_000L
        val targetCheckpointsUs = listOf(0L, 500_000L, 1_000_000L, 2_000_000L, 3_500_000L, 4_000_000L)

        // Verify PlaybackClockService yields exact absolute timestamp across all refresh rates
        for (hz in refreshRates) {
            val frameStepNanos = 1_000_000_000L / hz.toLong()
            var frameNanos = anchorFrameNanos
            var lastTimeUs = -1L
            while (true) {
                val tUs = PlaybackClockService.computeAbsoluteTimeUs(0L, anchorFrameNanos, frameNanos, durationUs)
                assertTrue("Clock reversed at ${hz}Hz", tUs >= lastTimeUs)
                lastTimeUs = tUs
                if (tUs >= durationUs) break
                frameNanos += frameStepNanos
            }
            assertEquals("Clock did not land cleanly on duration at ${hz}Hz", durationUs, lastTimeUs)

            // Verify preview/export parity for every discrete frame
            val totalFrames = (durationUs * hz.toLong()) / 1_000_000L
            for (f in 0L..totalFrames) {
                val pts = KeyframeInterpolationService.frameTimestampUs(f, hz)
                val previewTf = KeyframeInterpolationService.evaluateTrackAt(track, pts, TransformState())
                val exportTf = KeyframeInterpolationService.evaluateFrameAtFps(track, f, hz, TransformState())
                assertEquals("Preview/export mismatch X at ${hz}Hz frame $f", previewTf.positionX, exportTf.positionX, 0f)
                assertEquals("Preview/export mismatch Y at ${hz}Hz frame $f", previewTf.positionY, exportTf.positionY, 0f)
                assertEquals("Preview/export mismatch scale at ${hz}Hz frame $f", previewTf.scaleX, exportTf.scaleX, 0f)
                assertEquals("Preview/export mismatch rot at ${hz}Hz frame $f", previewTf.rotationDeg, exportTf.rotationDeg, 0f)
                assertEquals("Preview/export mismatch opacity at ${hz}Hz frame $f", previewTf.opacity, exportTf.opacity, 0f)
            }
        }

        // Simulate severe frame stall (+250 ms) and verify zero drift at checkpoints
        val stalledTimeUs = PlaybackClockService.computeAbsoluteTimeUs(
            startTimelineUs = 1_000_000L,
            startFrameNanos = anchorFrameNanos,
            currentFrameNanos = anchorFrameNanos + 250_000_000L,
            durationUs = durationUs
        )
        assertEquals(1_250_000L, stalledTimeUs)

        // Determinism check: calling forward vs reverse order gives bit-identical output
        val forward = targetCheckpointsUs.map { KeyframeInterpolationService.evaluateTrackAt(track, it, TransformState()) }
        val reverse = targetCheckpointsUs.reversed().map { KeyframeInterpolationService.evaluateTrackAt(track, it, TransformState()) }.reversed()
        assertEquals(forward, reverse)
    }

    @Test
    fun speedGraphBounceAndStep_areDeterministicAndMonotonicWhereExpected() {
        val speedData = SpeedGraphData(
            maxSpeed = 4.0f,
            points = listOf(
                SpeedGraphPoint("p1", 0.2f, 0.3f),
                SpeedGraphPoint("p2", 0.5f, 3.2f),
                SpeedGraphPoint("p3", 0.8f, 0.4f)
            )
        )
        assertEquals(0.0, SpeedGraphCalculationService.evaluateDouble(0.0, speedData).cumulativeProgress, 1e-9)
        assertEquals(1.0, SpeedGraphCalculationService.evaluateDouble(1.0, speedData).cumulativeProgress, 1e-9)

        var prevSpeedProgress = -1e-9
        for (i in 0..400) {
            val t = i.toDouble() / 400.0
            val r1 = SpeedGraphCalculationService.evaluateDouble(t, speedData)
            val r2 = SpeedGraphCalculationService.evaluateDouble(t, speedData)
            assertEquals("Speed LUT cache non-determinism", r1.cumulativeProgress, r2.cumulativeProgress, 0.0)
            assertTrue("Speed progress non-monotonic at $t", r1.cumulativeProgress >= prevSpeedProgress - 1e-9)
            prevSpeedProgress = r1.cumulativeProgress
        }

        val bounce = BounceCurveData(handleX = 0.22f, handleY = 0.30f)
        assertEquals(0.0, KeyframeGraphService.evaluateBounceDouble(0.0, bounce), 1e-9)
        assertEquals(1.0, KeyframeGraphService.evaluateBounceDouble(1.0, bounce), 1e-9)
        assertEquals(
            KeyframeGraphService.evaluateBounceDouble(0.37, bounce),
            KeyframeGraphService.evaluateBounceDouble(0.37, bounce),
            0.0
        )

        val step = StepCurveData(stepCount = 5, rampSmoothness = 0.3f, strength = 1f)
        var prevStep = -1e-9
        for (i in 0..400) {
            val t = i.toDouble() / 400.0
            val v = KeyframeGraphService.evaluateStepDouble(t, step)
            assertTrue("Step non-finite at $t", v.isFinite())
            assertTrue("Step reversed at $t", v >= prevStep - 1e-9)
            prevStep = v
        }
    }

    @Test
    fun heavyWorkload_500Keyframes10000Evaluations_staysFastAndFinite() {
        val keyframes = List(500) { idx ->
            val mode = when (idx % 4) {
                0 -> InterpolationMode.BEZIER_CURVE
                1 -> InterpolationMode.SPEED_GRAPH
                2 -> InterpolationMode.BOUNCE_CURVE
                else -> InterpolationMode.STEP_CURVE
            }
            kf(
                id = "kf_$idx",
                timestampUs = idx * 100_000L,
                transform = TransformState(
                    positionX = (idx * 7 % 800 - 400).toFloat(),
                    positionY = (idx * 5 % 600 - 300).toFloat(),
                    scaleX = 0.5f + (idx % 10) * 0.2f,
                    scaleY = 0.5f + (idx % 7) * 0.25f,
                    rotationDeg = (idx * 37 % 720).toFloat(),
                    opacity = ((idx % 11) / 10f)
                ),
                interpolation = InterpolationSettings(
                    mode = mode,
                    curve = BezierCurveData(BezierControlPoint(0.2f, 0.05f), BezierControlPoint(0.8f, 0.95f)),
                    speedGraph = SpeedGraphData(
                        maxSpeed = 4f,
                        points = listOf(SpeedGraphPoint("a", 0.3f, 2.5f), SpeedGraphPoint("b", 0.7f, 0.6f))
                    ),
                    bounceCurve = BounceCurveData(0.3f, 0.4f),
                    stepCurve = StepCurveData(4, 0.2f, 1f)
                )
            )
        }
        val track = KeyframeTrack("heavy", keyframes)
        val totalDurationUs = keyframes.last().timestampUs

        val startNanos = System.nanoTime()
        for (i in 0 until 10_000) {
            val tUs = (totalDurationUs * (i % 10_000)) / 9_999L
            val tf = KeyframeInterpolationService.evaluateTrackAt(track, tUs, TransformState())
            assertTrue(tf.positionX.isFinite() && tf.positionY.isFinite() && tf.scaleX.isFinite() && tf.opacity.isFinite())
        }
        val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L
        assertTrue("Heavy evaluation too slow: ${elapsedMs}ms", elapsedMs < 5_000L)
    }
}
