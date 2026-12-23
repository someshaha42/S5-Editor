package com.example.core.service

import com.example.core.model.ClipSpeedCurveData
import com.example.core.model.ClipSpeedPoint
import com.example.core.model.ClipSpeedPreset
import com.example.core.model.SpeedCurveCategory
import java.util.UUID
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * Unified clip speed & time-remap curve engine supporting BOTH:
 *  1. Traditional logarithmic speed-rate curves (0.1x .. 10.0x, centered at 1.0x)
 *  2. Cubic Bezier time-remap curves (source frame progress 0..1 with diamond nodes &
 *     draggable tangent handles, including reverse, boomerang, ping-pong, rewind, freeze,
 *     stutter, speed ramp, slow down, speed up, pulse, impact, replay).
 */
object ClipSpeedCurveService {

    const val MIN_SPEED = 0.1
    const val MAX_SPEED = 10.0
    const val DEFAULT_SPEED = 1.0
    const val MIN_POINT_GAP = 0.03
    const val ENDPOINT_START_ID = "speed_start"
    const val ENDPOINT_END_ID = "speed_end"

    private const val LOG_MIN = -1.0 // log10(0.1)
    private const val LOG_MAX = 1.0  // log10(10.0)
    private const val LOG_SPAN = LOG_MAX - LOG_MIN
    private const val DURATION_SAMPLES = 256

    val speedRatePresets: List<ClipSpeedPreset> = listOf(
        ClipSpeedPreset.NONE,
        ClipSpeedPreset.MONTAGE,
        ClipSpeedPreset.HERO_TIME,
        ClipSpeedPreset.BULLET_TIME,
        ClipSpeedPreset.JUMP_CUT,
        ClipSpeedPreset.FAST_IN,
        ClipSpeedPreset.FAST_OUT
    )

    val timeRemapPresets: List<ClipSpeedPreset> = listOf(
        ClipSpeedPreset.DIRECT,
        ClipSpeedPreset.REVERSE,
        ClipSpeedPreset.SMOOTH_REVERSE,
        ClipSpeedPreset.BOOMERANG,
        ClipSpeedPreset.PING_PONG,
        ClipSpeedPreset.REWIND,
        ClipSpeedPreset.SPEED_RAMP,
        ClipSpeedPreset.SLOW_DOWN,
        ClipSpeedPreset.SPEED_UP,
        ClipSpeedPreset.PULSE,
        ClipSpeedPreset.TIME_BULLET_TIME,
        ClipSpeedPreset.IMPACT,
        ClipSpeedPreset.REPLAY,
        ClipSpeedPreset.FREEZE_FRAME,
        ClipSpeedPreset.STUTTER
    )

    fun controlsForTimePreset(preset: ClipSpeedPreset): List<com.example.core.model.TimeRemapControl> {
        val core = listOf(
            com.example.core.model.TimeRemapControl.DURATION,
            com.example.core.model.TimeRemapControl.SMOOTHNESS,
            com.example.core.model.TimeRemapControl.TURN_POINT
        )
        return when (preset) {
            ClipSpeedPreset.PING_PONG,
            ClipSpeedPreset.PULSE,
            ClipSpeedPreset.STUTTER -> core + com.example.core.model.TimeRemapControl.REPEATS
            else -> core
        }
    }

    fun defaultSmoothnessFor(preset: ClipSpeedPreset): Float = when (preset) {
        ClipSpeedPreset.DIRECT,
        ClipSpeedPreset.REVERSE,
        ClipSpeedPreset.BOOMERANG,
        ClipSpeedPreset.STUTTER -> 0.0f
        else -> 0.70f
    }

    fun defaultTurnPointFor(preset: ClipSpeedPreset): Float = when (preset) {
        ClipSpeedPreset.SMOOTH_REVERSE,
        ClipSpeedPreset.BOOMERANG,
        ClipSpeedPreset.PING_PONG -> 1.0f
        ClipSpeedPreset.REPLAY -> 0.70f
        ClipSpeedPreset.SLOW_DOWN -> 0.25f
        ClipSpeedPreset.SPEED_UP -> 0.35f
        ClipSpeedPreset.DIRECT,
        ClipSpeedPreset.REVERSE,
        ClipSpeedPreset.REWIND,
        ClipSpeedPreset.SPEED_RAMP,
        ClipSpeedPreset.PULSE,
        ClipSpeedPreset.TIME_BULLET_TIME,
        ClipSpeedPreset.IMPACT,
        ClipSpeedPreset.FREEZE_FRAME,
        ClipSpeedPreset.STUTTER -> 0.50f
        else -> 0.50f
    }

    fun defaultRepeatsFor(preset: ClipSpeedPreset): Int = 3

    fun defaultDurationFactorFor(
        preset: ClipSpeedPreset,
        repeats: Int = defaultRepeatsFor(preset),
        turnPoint: Float = defaultTurnPointFor(preset)
    ): Float {
        val r = repeats.coerceIn(1, 10)
        val tp = turnPoint.coerceIn(0.05f, 1.0f)
        val peakScale = (0.10f + 0.90f * tp).coerceIn(0.15f, 1.0f)
        return when (preset) {
            ClipSpeedPreset.DIRECT -> 1.0f
            ClipSpeedPreset.REVERSE -> 1.0f
            ClipSpeedPreset.SMOOTH_REVERSE -> (2.0f * peakScale).coerceIn(0.3f, 3.0f)
            ClipSpeedPreset.BOOMERANG -> (2.0f * peakScale).coerceIn(0.3f, 3.0f)
            ClipSpeedPreset.PING_PONG -> (2.0f * r * peakScale).coerceIn(0.5f, 20.0f)
            ClipSpeedPreset.REWIND -> 1.5f
            ClipSpeedPreset.SPEED_RAMP -> 1.6f
            ClipSpeedPreset.SLOW_DOWN -> 1.4f
            ClipSpeedPreset.SPEED_UP -> 1.4f
            ClipSpeedPreset.PULSE -> 1.3f + (r - 3) * 0.15f
            ClipSpeedPreset.TIME_BULLET_TIME -> 1.5f
            ClipSpeedPreset.IMPACT -> 1.3f
            ClipSpeedPreset.REPLAY -> 1.5f
            ClipSpeedPreset.FREEZE_FRAME -> 1.5f
            ClipSpeedPreset.STUTTER -> 1.3f + (r - 3) * 0.15f
            else -> 1.0f
        }.coerceIn(0.15f, 20.0f)
    }

    fun badgeFactorFor(preset: ClipSpeedPreset, repeats: Int = defaultRepeatsFor(preset)): Float = when (preset) {
        ClipSpeedPreset.PING_PONG -> (2 * repeats.coerceIn(1, 10)).toFloat()
        else -> defaultDurationFactorFor(preset, repeats = repeats, turnPoint = defaultTurnPointFor(preset))
    }

    fun presetsForCategory(category: SpeedCurveCategory): List<ClipSpeedPreset> = when (category) {
        SpeedCurveCategory.SPEED -> speedRatePresets
        SpeedCurveCategory.TIME_REMAP -> timeRemapPresets
    }

    fun sanitizePresetForCategory(preset: ClipSpeedPreset, category: SpeedCurveCategory): ClipSpeedPreset {
        val allowed = presetsForCategory(category)
        return if (preset in allowed) preset else allowed.first()
    }

    val visiblePresets: List<ClipSpeedPreset> = speedRatePresets.drop(1) + timeRemapPresets

    fun speedToYNorm(speed: Double): Double {
        val safe = if (speed.isFinite()) speed.coerceIn(MIN_SPEED, MAX_SPEED) else DEFAULT_SPEED
        return ((log10(safe) - LOG_MIN) / LOG_SPAN).coerceIn(0.0, 1.0)
    }

    fun yNormToSpeed(yNorm: Double): Double {
        val safe = if (yNorm.isFinite()) yNorm.coerceIn(0.0, 1.0) else 0.5
        return 10.0.pow(LOG_MIN + safe * LOG_SPAN).coerceIn(MIN_SPEED, MAX_SPEED)
    }

    /** Graph vertical position in normalized `[0, 1]` space for any point. */
    fun pointYNorm(pt: ClipSpeedPoint, isTimeRemap: Boolean): Double {
        return if (isTimeRemap) {
            (pt.frameProgress ?: pt.x).toDouble().coerceIn(0.0, 1.0)
        } else {
            speedToYNorm(pt.speed.toDouble())
        }
    }

    private fun remapPt(
        id: String,
        x: Float,
        frameProgress: Float,
        inDx: Float = -0.06f,
        inDy: Float = 0f,
        outDx: Float = 0.06f,
        outDy: Float = 0f,
        linked: Boolean = true
    ) = ClipSpeedPoint(
        id = id,
        x = x,
        speed = 1.0f,
        frameProgress = frameProgress.coerceIn(0f, 1f),
        inTangentDx = inDx,
        inTangentDy = inDy,
        outTangentDx = outDx,
        outTangentDy = outDy,
        tangentLinked = linked
    )

    private fun ratePt(
        id: String,
        x: Float,
        speed: Float
    ) = ClipSpeedPoint(
        id = id,
        x = x,
        speed = speed,
        frameProgress = null,
        inTangentDx = -0.06f,
        inTangentDy = 0f,
        outTangentDx = 0.06f,
        outTangentDy = 0f,
        tangentLinked = true
    )

    private fun makeRemapCurve(
        preset: ClipSpeedPreset,
        points: List<ClipSpeedPoint>,
        durationFactor: Float,
        smoothness: Float = defaultSmoothnessFor(preset),
        turnPoint: Float = defaultTurnPointFor(preset),
        repeats: Int = defaultRepeatsFor(preset)
    ): ClipSpeedCurveData {
        val seed = ClipSpeedCurveData(
            points = points,
            preset = preset,
            isTimeRemap = true,
            durationFactor = durationFactor.coerceIn(0.10f, 20.0f),
            baseTravel = 1.0f,
            sourceTimePreset = preset,
            smoothness = smoothness.coerceIn(0f, 1f),
            turnPoint = turnPoint.coerceIn(0f, 1f),
            repeats = repeats.coerceIn(1, 10)
        )
        val travel = computeTravelLength(seed).toFloat().coerceAtLeast(0.05f)
        return seed.copy(baseTravel = travel)
    }

    /**
     * Rebuilds any of the 15 exact Time-Remap presets from its parametric controller values:
     * - [durationFactor]: output duration ratio relative to original 1.0x clip length
     * - [smoothness]: 0f..1f (0% sharp corners .. 100% smooth Bezier arcs)
     * - [turnPoint]: 0f..1f (0%..100% pivot / turnaround position)
     * - [repeats]: 1..10 (cycle count for Ping-pong, Pulse, and Stutter)
     */
    fun buildTimeRemapCurve(
        preset: ClipSpeedPreset,
        smoothness: Float = defaultSmoothnessFor(preset),
        turnPoint: Float = defaultTurnPointFor(preset),
        repeats: Int = defaultRepeatsFor(preset),
        durationFactor: Float? = null
    ): ClipSpeedCurveData {
        val target = if (preset in timeRemapPresets) preset else ClipSpeedPreset.DIRECT
        val sm = smoothness.coerceIn(0f, 1f)
        val tp = turnPoint.coerceIn(0.05f, 1.0f)
        val rep = repeats.coerceIn(1, 10)
        val dur = (durationFactor ?: defaultDurationFactorFor(target, repeats = rep, turnPoint = tp))
            .coerceIn(0.10f, 20.0f)

        val points: List<ClipSpeedPoint> = when (target) {
            ClipSpeedPreset.DIRECT -> {
                // Default sm=0, tp=0.5 gives exact linear y = x (v = +1.0x everywhere).
                // Turn point shifts midpoint timing; Smoothness blends linear segments into smooth Bezier curves.
                val mx = tp.coerceIn(0.10f, 0.90f)
                val seg1Dx = mx * 0.35f
                val seg2Dx = (1f - mx) * 0.35f
                val startDy = 0.50f * (seg1Dx / mx) * (1f - sm)
                val endDy = -0.50f * (seg2Dx / (1f - mx)) * (1f - sm)
                val avgSlope = ((0.50f / mx) + (0.50f / (1f - mx))) * 0.5f * sm
                val midInDy = -(0.50f / mx) * seg1Dx * (1f - sm) - avgSlope * seg1Dx * 0.45f
                val midOutDy = (0.50f / (1f - mx)) * seg2Dx * (1f - sm) + avgSlope * seg2Dx * 0.45f
                listOf(
                    remapPt(ENDPOINT_START_ID, 0f, 0f, 0f, 0f, seg1Dx, startDy, linked = false),
                    remapPt("dr_mid", mx, 0.50f, -seg1Dx, midInDy.coerceIn(-0.45f, 0f), seg2Dx, midOutDy.coerceIn(0f, 0.45f), linked = sm > 0.01f || abs(mx - 0.50f) < 0.01f),
                    remapPt(ENDPOINT_END_ID, 1f, 1f, -seg2Dx, endDy, 0f, 0f, linked = false)
                )
            }
            ClipSpeedPreset.REVERSE -> {
                // Default sm=0, tp=0.5 gives exact linear y = 1 - x (v = -1.0x everywhere).
                // Turn point shifts midpoint timing; Smoothness blends linear segments into smooth Bezier curves.
                val mx = tp.coerceIn(0.10f, 0.90f)
                val seg1Dx = mx * 0.35f
                val seg2Dx = (1f - mx) * 0.35f
                val startDy = -0.50f * (seg1Dx / mx) * (1f - sm)
                val endDy = 0.50f * (seg2Dx / (1f - mx)) * (1f - sm)
                val avgSlope = ((0.50f / mx) + (0.50f / (1f - mx))) * 0.5f * sm
                val midInDy = (0.50f / mx) * seg1Dx * (1f - sm) + avgSlope * seg1Dx * 0.45f
                val midOutDy = -(0.50f / (1f - mx)) * seg2Dx * (1f - sm) - avgSlope * seg2Dx * 0.45f
                listOf(
                    remapPt(ENDPOINT_START_ID, 0f, 1f, 0f, 0f, seg1Dx, startDy, linked = false),
                    remapPt("rv_mid", mx, 0.50f, -seg1Dx, midInDy.coerceIn(0f, 0.45f), seg2Dx, midOutDy.coerceIn(-0.45f, 0f), linked = sm > 0.01f || abs(mx - 0.50f) < 0.01f),
                    remapPt(ENDPOINT_END_ID, 1f, 0f, -seg2Dx, endDy, 0f, 0f, linked = false)
                )
            }
            ClipSpeedPreset.SMOOTH_REVERSE -> {
                // Turn point controls how far through the clip the forward pass goes before reversing (matches video: 55% -> ~2.2s, 100% -> ~3.9s)
                val peakFrame = (0.10f + 0.90f * tp).coerceIn(0.15f, 1.0f)
                val peakDx = 0.01f + 0.21f * sm
                val endDy = 0.08f + 0.34f * sm
                listOf(
                    remapPt(ENDPOINT_START_ID, 0f, 0f, 0f, 0f, 0.14f, endDy * peakFrame, linked = false),
                    remapPt("sr_peak", 0.50f, peakFrame, -peakDx, 0f, peakDx, 0f, linked = true),
                    remapPt(ENDPOINT_END_ID, 1f, 0f, -0.14f, endDy * peakFrame, 0f, 0f, linked = false)
                )
            }
            ClipSpeedPreset.BOOMERANG -> {
                // Default sm=0 keeps signature sharp apex; Smoothness rounds peak & shoulders into a smooth arc
                val peakFrame = (0.10f + 0.90f * tp).coerceIn(0.15f, 1.0f)
                val peakDx = 0.02f + 0.19f * sm
                val peakDy = -0.04f * (1f - sm)
                val endDy = (0.28f * (1f - sm) + 0.42f * sm) * peakFrame
                listOf(
                    remapPt(ENDPOINT_START_ID, 0f, 0f, 0f, 0f, 0.14f, endDy, linked = false),
                    remapPt("bm_peak", 0.50f, peakFrame, -peakDx, peakDy, peakDx, peakDy, linked = sm > 0.01f),
                    remapPt(ENDPOINT_END_ID, 1f, 0f, -0.14f, endDy, 0f, 0f, linked = false)
                )
            }
            ClipSpeedPreset.PING_PONG -> {
                val legs = rep * 2
                val legW = 1f / legs.toFloat()
                val peakFrame = (0.10f + 0.90f * tp).coerceIn(0.15f, 1.0f)
                val peakTan = legW * (0.04f + 0.40f * sm)
                val endTanDy = (0.15f + 0.35f * sm) * peakFrame
                buildList {
                    add(remapPt(ENDPOINT_START_ID, 0f, 0f, 0f, 0f, legW * 0.32f, endTanDy, linked = false))
                    for (i in 1 until legs) {
                        val isHigh = (i % 2 == 1)
                        val x = i * legW
                        add(
                            remapPt(
                                id = "pp_$i",
                                x = x,
                                frameProgress = if (isHigh) peakFrame else 0f,
                                inDx = -peakTan,
                                inDy = 0f,
                                outDx = peakTan,
                                outDy = 0f,
                                linked = true
                            )
                        )
                    }
                    add(remapPt(ENDPOINT_END_ID, 1f, 0f, -legW * 0.32f, endTanDy, 0f, 0f, linked = false))
                }
            }
            ClipSpeedPreset.REWIND -> {
                // Turn point shifts where the rewind dip occurs horizontally along the clip
                val pivot = (0.28f + 0.54f * tp).coerceIn(0.28f, 0.82f)
                val x1 = (pivot - 0.09f).coerceIn(0.18f, 0.72f)
                val x2 = (pivot + 0.09f).coerceIn(x1 + 0.12f, 0.90f)
                val tan = 0.01f + 0.12f * sm
                listOf(
                    remapPt(ENDPOINT_START_ID, 0f, 0f, 0f, 0f, x1 * 0.26f, 0.18f * (0.3f + 0.7f * sm), linked = false),
                    remapPt("rw_1", x1, 0.74f, -tan, 0f, tan, 0f, linked = true),
                    remapPt("rw_2", x2, 0.22f, -tan * 0.8f, 0f, tan, 0f, linked = true),
                    remapPt(ENDPOINT_END_ID, 1f, 1f, -(1f - x2) * 0.33f, -0.26f * (0.3f + 0.7f * sm), 0f, 0f, linked = false)
                )
            }
            ClipSpeedPreset.SPEED_RAMP -> {
                val pivot = tp.coerceIn(0.22f, 0.78f)
                val halfSlow = 0.24f
                val x1 = (pivot - halfSlow).coerceIn(0.10f, 0.48f)
                val x2 = (pivot + halfSlow).coerceIn(x1 + 0.12f, 0.90f)
                val s = 0.02f + 0.16f * sm
                listOf(
                    remapPt(ENDPOINT_START_ID, 0f, 0f, 0f, 0f, x1 * 0.5f, 0.26f * sm, linked = false),
                    remapPt("srp_1", x1, 0.42f, -s * 0.6f, -0.10f * sm, s, 0.04f, linked = true),
                    remapPt("srp_2", x2, 0.64f, -s, -0.04f, s * 0.6f, 0.10f * sm, linked = true),
                    remapPt(ENDPOINT_END_ID, 1f, 1f, -(1f - x2) * 0.5f, -0.24f * sm, 0f, 0f, linked = false)
                )
            }
            ClipSpeedPreset.SLOW_DOWN -> {
                // Turn point shifts where the fast->slow bend sits (default tp=0.25 -> x1≈0.31)
                val x1 = (0.14f + 0.64f * tp).coerceIn(0.14f, 0.78f)
                val s = 0.02f + 0.20f * sm
                listOf(
                    remapPt(ENDPOINT_START_ID, 0f, 0f, 0f, 0f, x1 * 0.27f, 0.24f * (0.4f + 0.6f * sm), linked = false),
                    remapPt("sd_1", x1, 0.66f, -s * 0.55f, -0.09f * sm, s, 0.05f * sm, linked = true),
                    remapPt(ENDPOINT_END_ID, 1f, 1f, -(1f - x1) * 0.28f * (0.4f + 0.6f * sm), -0.05f * sm, 0f, 0f, linked = false)
                )
            }
            ClipSpeedPreset.SPEED_UP -> {
                // Default turnPoint 0.35 -> pivot near 70% along timeline so first two thirds stay slow
                val x1 = (1f - tp * 0.85f).coerceIn(0.18f, 0.82f)
                val y1 = 0.34f
                val s = 0.02f + 0.18f * sm
                listOf(
                    remapPt(ENDPOINT_START_ID, 0f, 0f, 0f, 0f, x1 * 0.35f, 0.05f * sm, linked = false),
                    remapPt("su_1", x1, y1, -s, -0.06f * sm, s * 0.55f, 0.10f * sm, linked = true),
                    remapPt(ENDPOINT_END_ID, 1f, 1f, -(1f - x1) * 0.35f, -0.26f * (0.4f + 0.6f * sm), 0f, 0f, linked = false)
                )
            }
            ClipSpeedPreset.PULSE -> {
                // Turn point scales the pulse wave intensity/offset (default tp=0.50 -> exact 1.0x intensity)
                val segs = rep * 2
                val dx = 1f / segs.toFloat()
                val intensity = (0.30f + 1.40f * tp).coerceIn(0.30f, 1.70f)
                val amp = (0.025f + 0.055f * sm) * intensity
                buildList {
                    add(remapPt(ENDPOINT_START_ID, 0f, 0f, 0f, 0f, dx * 0.45f, amp * 0.4f, linked = false))
                    for (i in 1 until segs) {
                        val x = i * dx
                        val isSlowTrough = (i % 2 == 1)
                        val rawOffset = (if (isSlowTrough) -0.055f else 0.045f) * intensity
                        val y = (x + rawOffset).coerceIn(0.02f, 0.98f)
                        val dy = if (isSlowTrough) amp else amp * 0.35f
                        add(
                            remapPt(
                                id = "pl_$i",
                                x = x,
                                frameProgress = y,
                                inDx = -dx * 0.35f,
                                inDy = -dy,
                                outDx = dx * 0.35f,
                                outDy = dy,
                                linked = true
                            )
                        )
                    }
                    add(remapPt(ENDPOINT_END_ID, 1f, 1f, -dx * 0.45f, -amp * 0.4f, 0f, 0f, linked = false))
                }
            }
            ClipSpeedPreset.TIME_BULLET_TIME -> {
                val pivot = tp.coerceIn(0.24f, 0.76f)
                val x1 = (pivot - 0.18f).coerceIn(0.10f, 0.46f)
                val x2 = (pivot + 0.18f).coerceIn(x1 + 0.12f, 0.90f)
                val s = 0.02f + 0.14f * sm
                listOf(
                    remapPt(ENDPOINT_START_ID, 0f, 0f, 0f, 0f, x1 * 0.45f, 0.28f * sm, linked = false),
                    remapPt("bt_1", x1, 0.45f, -s * 0.55f, -0.08f * sm, s * 0.7f, 0.02f * sm, linked = false),
                    remapPt("bt_2", x2, 0.55f, -s * 0.7f, -0.02f * sm, s * 0.55f, 0.08f * sm, linked = false),
                    remapPt(ENDPOINT_END_ID, 1f, 1f, -(1f - x2) * 0.45f, -0.28f * sm, 0f, 0f, linked = false)
                )
            }
            ClipSpeedPreset.IMPACT -> {
                val pivot = tp.coerceIn(0.22f, 0.78f)
                val x1 = (pivot - 0.20f).coerceIn(0.10f, 0.46f)
                val x2 = (pivot + 0.20f).coerceIn(x1 + 0.12f, 0.90f)
                val s = 0.015f + 0.11f * sm
                val endDy = 0.26f * (0.25f + 0.75f * sm)
                listOf(
                    remapPt(ENDPOINT_START_ID, 0f, 0f, 0f, 0f, 0.06f, endDy, linked = false),
                    remapPt("im_1", x1, 0.48f, -s, -0.06f * sm, s * 0.8f, 0f, linked = false),
                    remapPt("im_2", x2, 0.50f, -s * 0.8f, 0f, s, 0.06f * sm, linked = false),
                    remapPt(ENDPOINT_END_ID, 1f, 1f, -0.06f, -endDy, 0f, 0f, linked = false)
                )
            }
            ClipSpeedPreset.REPLAY -> {
                val dipPeak = tp.coerceIn(0.28f, 0.92f)
                val dipLow = (dipPeak - 0.24f).coerceIn(0.04f, dipPeak - 0.08f)
                val s = 0.01f + 0.09f * sm
                listOf(
                    remapPt(ENDPOINT_START_ID, 0f, 0f, 0f, 0f, 0.10f, 0.22f * sm, linked = false),
                    remapPt("rp_1", 0.36f, dipPeak, -s, 0f, s * 0.35f, 0f, linked = true),
                    remapPt("rp_2", 0.46f, dipLow, -s * 0.35f, 0f, s * 1.1f, 0f, linked = false),
                    remapPt(ENDPOINT_END_ID, 1f, 1f, -0.14f, -0.05f * sm, 0f, 0f, linked = false)
                )
            }
            ClipSpeedPreset.FREEZE_FRAME -> {
                // Turn point shifts which source frame is frozen and centers the hold window around it (default tp=0.50 -> 0.50 frame in [0.35, 0.60])
                val holdY = (0.15f + 0.70f * tp).coerceIn(0.15f, 0.85f)
                val centerX = (0.25f + 0.45f * tp).coerceIn(0.25f, 0.70f)
                val x1 = (centerX - 0.125f).coerceIn(0.12f, 0.58f)
                val x2 = (x1 + 0.25f).coerceIn(x1 + 0.12f, 0.88f)
                val s = 0.01f + 0.10f * sm
                listOf(
                    remapPt(ENDPOINT_START_ID, 0f, 0f, 0f, 0f, 0.10f, 0.02f * sm, linked = false),
                    remapPt("ff_1", x1, holdY, -s, 0f, 0.08f, 0f, linked = false),
                    remapPt("ff_2", x2, holdY, -0.08f, 0f, s, 0f, linked = false),
                    remapPt(ENDPOINT_END_ID, 1f, 1f, -0.10f, -0.02f * sm, 0f, 0f, linked = false)
                )
            }
            ClipSpeedPreset.STUTTER -> {
                // Smoothness rounds sharp stutter steps (0% crisp robotic <-> 100% bouncy smooth waves)
                val pivot = tp.coerceIn(0.20f, 0.80f)
                val halfSpan = (0.04f * rep).coerceIn(0.05f, 0.22f)
                val startX = (pivot - halfSpan).coerceIn(0.08f, 0.72f)
                val endX = (pivot + halfSpan).coerceIn(startX + 0.08f, 0.92f)
                val nodes = rep * 2
                val stepX = (endX - startX) / nodes.toFloat()
                val highY = pivot.coerceIn(0.20f, 0.85f)
                val lowY = (highY - 0.075f).coerceIn(0.08f, 0.78f)
                val tanDx = stepX * (0.10f + 0.34f * sm)
                val tanDy = 0.02f * (1f - sm)
                buildList {
                    add(remapPt(ENDPOINT_START_ID, 0f, 0f, 0f, 0f, startX * 0.35f, 0.10f * (0.4f + 0.6f * sm), linked = false))
                    for (i in 0..nodes) {
                        val x = startX + i * stepX
                        val isHigh = (i % 2 == 0)
                        val y = if (isHigh) highY else lowY
                        add(
                            remapPt(
                                id = "st_$i",
                                x = x,
                                frameProgress = y,
                                inDx = -tanDx,
                                inDy = if (isHigh) -tanDy else tanDy,
                                outDx = tanDx,
                                outDy = if (isHigh) -tanDy else tanDy,
                                linked = sm > 0.05f
                            )
                        )
                    }
                    add(remapPt(ENDPOINT_END_ID, 1f, 1f, -(1f - endX) * 0.35f, -0.10f * (0.4f + 0.6f * sm), 0f, 0f, linked = false))
                }
            }
            else -> listOf(
                remapPt(ENDPOINT_START_ID, 0f, 0f, 0f, 0f, 0.25f, 0.25f, linked = false),
                remapPt(ENDPOINT_END_ID, 1f, 1f, -0.25f, -0.25f, 0f, 0f, linked = false)
            )
        }

        return makeRemapCurve(
            preset = target,
            points = points,
            durationFactor = dur,
            smoothness = sm,
            turnPoint = tp,
            repeats = rep
        )
    }

    fun presetCurve(preset: ClipSpeedPreset): ClipSpeedCurveData {
        if (preset in timeRemapPresets) {
            return buildTimeRemapCurve(preset)
        }
        return when (preset) {
            ClipSpeedPreset.NONE, ClipSpeedPreset.CUSTOM -> ClipSpeedCurveData(
                points = listOf(
                    ratePt(ENDPOINT_START_ID, 0f, 1.0f),
                    ratePt(ENDPOINT_END_ID, 1f, 1.0f)
                ),
                preset = preset,
                isTimeRemap = false
            )
            ClipSpeedPreset.MONTAGE -> ClipSpeedCurveData(
                points = listOf(
                    ratePt(ENDPOINT_START_ID, 0f, 1.0f),
                    ratePt("preset_m1", 0.48f, 4.8f),
                    ratePt("preset_m2", 0.63f, 0.32f),
                    ratePt("preset_m3", 0.78f, 1.0f),
                    ratePt(ENDPOINT_END_ID, 1f, 1.0f)
                ),
                preset = preset
            )
            ClipSpeedPreset.HERO_TIME -> ClipSpeedCurveData(
                points = listOf(
                    ratePt(ENDPOINT_START_ID, 0f, 1.0f),
                    ratePt("preset_h1", 0.34f, 4.6f),
                    ratePt("preset_h2", 0.50f, 0.28f),
                    ratePt("preset_h3", 0.66f, 4.6f),
                    ratePt(ENDPOINT_END_ID, 1f, 1.0f)
                ),
                preset = preset
            )
            ClipSpeedPreset.BULLET_TIME -> ClipSpeedCurveData(
                points = listOf(
                    ratePt(ENDPOINT_START_ID, 0f, 1.0f),
                    ratePt("preset_b1", 0.36f, 1.0f),
                    ratePt("preset_b2", 0.50f, 0.26f),
                    ratePt("preset_b3", 0.64f, 1.0f),
                    ratePt(ENDPOINT_END_ID, 1f, 1.0f)
                ),
                preset = preset
            )
            ClipSpeedPreset.JUMP_CUT -> ClipSpeedCurveData(
                points = listOf(
                    ratePt(ENDPOINT_START_ID, 0f, 1.0f),
                    ratePt("preset_j1", 0.38f, 1.0f),
                    ratePt("preset_j2", 0.50f, 4.8f),
                    ratePt("preset_j3", 0.62f, 1.0f),
                    ratePt(ENDPOINT_END_ID, 1f, 1.0f)
                ),
                preset = preset
            )
            ClipSpeedPreset.FAST_IN -> ClipSpeedCurveData(
                points = listOf(
                    ratePt(ENDPOINT_START_ID, 0f, 3.8f),
                    ratePt("preset_fi1", 0.40f, 3.8f),
                    ratePt("preset_fi2", 0.58f, 1.0f),
                    ratePt(ENDPOINT_END_ID, 1f, 1.0f)
                ),
                preset = preset
            )
            ClipSpeedPreset.FAST_OUT -> ClipSpeedCurveData(
                points = listOf(
                    ratePt(ENDPOINT_START_ID, 0f, 1.0f),
                    ratePt("preset_fo1", 0.42f, 1.0f),
                    ratePt("preset_fo2", 0.60f, 3.8f),
                    ratePt(ENDPOINT_END_ID, 1f, 3.8f)
                ),
                preset = preset
            )
            else -> buildTimeRemapCurve(ClipSpeedPreset.DIRECT)
        }
    }

    fun normalize(curve: ClipSpeedCurveData): ClipSpeedCurveData {
        if (curve.points.size < 2) {
            return presetCurve(ClipSpeedPreset.NONE)
        }
        val sorted = curve.points
            .map { pt ->
                pt.copy(
                    x = if (pt.x.isFinite()) pt.x.coerceIn(0f, 1f) else 0.5f,
                    speed = if (pt.speed.isFinite()) pt.speed.coerceIn(MIN_SPEED.toFloat(), MAX_SPEED.toFloat()) else 1f,
                    frameProgress = pt.frameProgress?.let { fp ->
                        if (fp.isFinite()) fp.coerceIn(0f, 1f) else pt.x.coerceIn(0f, 1f)
                    },
                    inTangentDx = if (pt.inTangentDx.isFinite()) pt.inTangentDx.coerceAtMost(0f) else -0.06f,
                    inTangentDy = if (pt.inTangentDy.isFinite()) pt.inTangentDy.coerceIn(-1.2f, 1.2f) else 0f,
                    outTangentDx = if (pt.outTangentDx.isFinite()) pt.outTangentDx.coerceAtLeast(0f) else 0.06f,
                    outTangentDy = if (pt.outTangentDy.isFinite()) pt.outTangentDy.coerceIn(-1.2f, 1.2f) else 0f
                )
            }
            .sortedBy { it.x }
            .toMutableList()
        sorted[0] = sorted[0].copy(x = 0f)
        sorted[sorted.lastIndex] = sorted[sorted.lastIndex].copy(x = 1f)
        val maxFactor = if (curve.isTimeRemap) 20f else 10f
        return curve.copy(
            points = sorted,
            durationFactor = if (curve.durationFactor.isFinite()) curve.durationFactor.coerceIn(0.1f, maxFactor) else 1f,
            baseTravel = if (curve.baseTravel.isFinite()) curve.baseTravel.coerceAtLeast(0.05f) else 1f,
            smoothness = if (curve.smoothness.isFinite()) curve.smoothness.coerceIn(0f, 1f) else 0.70f,
            turnPoint = if (curve.turnPoint.isFinite()) curve.turnPoint.coerceIn(0f, 1f) else 0.50f,
            repeats = curve.repeats.coerceIn(1, 10)
        )
    }

    fun isEndpoint(curve: ClipSpeedCurveData, pointId: String): Boolean {
        val norm = normalize(curve)
        return norm.points.first().id == pointId || norm.points.last().id == pointId
    }

    fun findPointNear(curve: ClipSpeedCurveData, x: Float, toleranceX: Float = 0.045f): ClipSpeedPoint? {
        val norm = normalize(curve)
        return norm.points.minByOrNull { abs(it.x - x) }
            ?.takeIf { abs(it.x - x) <= toleranceX }
    }

    fun findIntermediatePointNear(curve: ClipSpeedCurveData, x: Float, toleranceX: Float = 0.045f): ClipSpeedPoint? {
        val norm = normalize(curve)
        if (norm.points.size <= 2) return null
        return norm.points
            .subList(1, norm.points.lastIndex)
            .minByOrNull { abs(it.x - x) }
            ?.takeIf { abs(it.x - x) <= toleranceX }
    }

    fun addOrUpdatePoint(curve: ClipSpeedCurveData, x: Float, speed: Float): Pair<ClipSpeedCurveData, String> {
        val norm = normalize(curve)
        val clampedX = x.coerceIn(MIN_POINT_GAP.toFloat(), (1.0 - MIN_POINT_GAP).toFloat())
        val existing = findIntermediatePointNear(norm, clampedX, toleranceX = MIN_POINT_GAP.toFloat() * 0.9f)
        if (norm.isTimeRemap) {
            val fp = evaluateFrameProgress(norm, clampedX.toDouble()).toFloat().coerceIn(0f, 1f)
            if (existing != null) {
                val updated = norm.points.map {
                    if (it.id == existing.id) it.copy(frameProgress = fp) else it
                }
                return norm.copy(points = updated, preset = ClipSpeedPreset.CUSTOM) to existing.id
            }
            val slope = evaluateFrameSlope(norm, clampedX.toDouble()).coerceIn(-3.0, 3.0)
            val tanDx = 0.05f
            val tanDy = (slope * tanDx.toDouble()).toFloat().coerceIn(-0.25f, 0.25f)
            val id = "sp_${UUID.randomUUID().toString().take(8)}"
            val newPt = remapPt(
                id = id,
                x = clampedX,
                frameProgress = fp,
                inDx = -tanDx,
                inDy = -tanDy,
                outDx = tanDx,
                outDy = tanDy,
                linked = true
            )
            val added = (norm.points + newPt).sortedBy { it.x }
            return norm.copy(points = added, preset = ClipSpeedPreset.CUSTOM) to id
        }

        val clampedSpeed = speed.coerceIn(MIN_SPEED.toFloat(), MAX_SPEED.toFloat())
        if (existing != null) {
            val updated = norm.points.map {
                if (it.id == existing.id) it.copy(speed = clampedSpeed) else it
            }
            return norm.copy(points = updated, preset = ClipSpeedPreset.CUSTOM) to existing.id
        }
        val id = "sp_${UUID.randomUUID().toString().take(8)}"
        val added = (norm.points + ratePt(id = id, x = clampedX, speed = clampedSpeed))
            .sortedBy { it.x }
        return norm.copy(points = added, preset = ClipSpeedPreset.CUSTOM) to id
    }

    fun deletePoint(curve: ClipSpeedCurveData, pointId: String): ClipSpeedCurveData {
        val norm = normalize(curve)
        if (norm.points.size <= 2 || isEndpoint(norm, pointId)) return norm
        val next = norm.points.filterNot { it.id == pointId }
        return norm.copy(
            points = next,
            preset = if (!norm.isTimeRemap && next.size == 2 && abs(next[0].speed - 1f) < 0.01f && abs(next[1].speed - 1f) < 0.01f) {
                ClipSpeedPreset.NONE
            } else {
                ClipSpeedPreset.CUSTOM
            }
        )
    }

    fun movePoint(
        curve: ClipSpeedCurveData,
        pointId: String,
        newX: Float,
        newSpeed: Float
    ): ClipSpeedCurveData {
        val norm = normalize(curve)
        val idx = norm.points.indexOfFirst { it.id == pointId }
        if (idx == -1) return norm
        val clampedSpeed = newSpeed.coerceIn(MIN_SPEED.toFloat(), MAX_SPEED.toFloat())
        val clampedX = when (idx) {
            0 -> 0f
            norm.points.lastIndex -> 1f
            else -> {
                val minX = norm.points[idx - 1].x + MIN_POINT_GAP.toFloat()
                val maxX = norm.points[idx + 1].x - MIN_POINT_GAP.toFloat()
                if (minX <= maxX) newX.coerceIn(minX, maxX) else norm.points[idx].x
            }
        }
        val updated = norm.points.toMutableList()
        updated[idx] = updated[idx].copy(x = clampedX, speed = clampedSpeed)
        return norm.copy(points = updated, preset = ClipSpeedPreset.CUSTOM)
    }

    /** Moves a diamond node inside a time-remap curve using normalized `(x, frameProgress)`. */
    fun moveRemapPoint(
        curve: ClipSpeedCurveData,
        pointId: String,
        newX: Float,
        newFrameProgress: Float
    ): ClipSpeedCurveData {
        val norm = normalize(curve)
        val idx = norm.points.indexOfFirst { it.id == pointId }
        if (idx == -1) return norm
        val clampedX = when (idx) {
            0 -> 0f
            norm.points.lastIndex -> 1f
            else -> {
                val minX = norm.points[idx - 1].x + MIN_POINT_GAP.toFloat()
                val maxX = norm.points[idx + 1].x - MIN_POINT_GAP.toFloat()
                if (minX <= maxX) newX.coerceIn(minX, maxX) else norm.points[idx].x
            }
        }
        val clampedFp = newFrameProgress.coerceIn(0f, 1f)
        val updated = norm.points.toMutableList()
        updated[idx] = updated[idx].copy(x = clampedX, frameProgress = clampedFp)
        return norm.copy(points = updated, preset = ClipSpeedPreset.CUSTOM)
    }

    /**
     * Drags a diamond node's incoming or outgoing Bezier tangent handle.
     * Supports BOTH time-remap curves and speed-rate curves cleanly.
     */
    fun updateTangent(
        curve: ClipSpeedCurveData,
        pointId: String,
        isInHandle: Boolean,
        newDx: Float,
        newDy: Float
    ): ClipSpeedCurveData {
        val norm = normalize(curve)
        val idx = norm.points.indexOfFirst { it.id == pointId }
        if (idx == -1) return norm
        val pt = norm.points[idx]
        val updated = norm.points.toMutableList()

        val maxInDx = if (idx > 0) (pt.x - norm.points[idx - 1].x).coerceAtLeast(0.01f) * 0.92f else 0f
        val maxOutDx = if (idx < norm.points.lastIndex) (norm.points[idx + 1].x - pt.x).coerceAtLeast(0.01f) * 0.92f else 0f

        var nextInDx = pt.inTangentDx
        var nextInDy = pt.inTangentDy
        var nextOutDx = pt.outTangentDx
        var nextOutDy = pt.outTangentDy

        if (isInHandle) {
            nextInDx = newDx.coerceIn(-maxInDx, -0.002f.coerceAtLeast(-maxInDx))
            nextInDy = newDy.coerceIn(-0.9f, 0.9f)
            if (pt.tangentLinked && idx < norm.points.lastIndex) {
                val lenIn = hypot(nextInDx, nextInDy).coerceAtLeast(1e-4f)
                val lenOut = hypot(pt.outTangentDx, pt.outTangentDy).coerceAtLeast(0.04f)
                val ux = -nextInDx / lenIn
                val uy = -nextInDy / lenIn
                nextOutDx = (ux * lenOut).coerceIn(0f, maxOutDx)
                nextOutDy = (uy * lenOut).coerceIn(-0.9f, 0.9f)
            }
        } else {
            nextOutDx = newDx.coerceIn(0.002f.coerceAtMost(maxOutDx), maxOutDx)
            nextOutDy = newDy.coerceIn(-0.9f, 0.9f)
            if (pt.tangentLinked && idx > 0) {
                val lenOut = hypot(nextOutDx, nextOutDy).coerceAtLeast(1e-4f)
                val lenIn = hypot(pt.inTangentDx, pt.inTangentDy).coerceAtLeast(0.04f)
                val ux = -nextOutDx / lenOut
                val uy = -nextOutDy / lenOut
                nextInDx = (ux * lenIn).coerceIn(-maxInDx, 0f)
                nextInDy = (uy * lenIn).coerceIn(-0.9f, 0.9f)
            }
        }

        updated[idx] = pt.copy(
            inTangentDx = nextInDx,
            inTangentDy = nextInDy,
            outTangentDx = nextOutDx,
            outTangentDy = nextOutDy
        )
        return norm.copy(points = updated, preset = ClipSpeedPreset.CUSTOM)
    }

    /** Computes default smooth tangent deltas for a speed-rate curve segment endpoint. */
    fun defaultRateTangents(curve: ClipSpeedCurveData): Pair<FloatArray, FloatArray> {
        val norm = normalize(curve)
        val n = norm.points.size
        val xs = DoubleArray(n) { norm.points[it].x.toDouble() }
        val logYs = DoubleArray(n) { log10(norm.points[it].speed.toDouble().coerceIn(MIN_SPEED, MAX_SPEED)) }
        val ms = computeLogTangents(xs, logYs)
        val yNorms = DoubleArray(n) { speedToYNorm(norm.points[it].speed.toDouble()) }
        val inDx = FloatArray(n)
        val inDy = FloatArray(n)
        val outDx = FloatArray(n)
        val outDy = FloatArray(n)
        for (i in 0 until n) {
            val slopeNorm = ms[i] / LOG_SPAN
            if (i > 0) {
                val dx = (xs[i] - xs[i - 1]) / 3.0
                inDx[i] = (-dx).toFloat()
                inDy[i] = (-slopeNorm * dx).toFloat()
            }
            if (i < n - 1) {
                val dx = (xs[i + 1] - xs[i]) / 3.0
                outDx[i] = dx.toFloat()
                outDy[i] = (slopeNorm * dx).toFloat()
            }
        }
        return FloatArray(n * 2) { if (it % 2 == 0) inDx[it / 2] else inDy[it / 2] } to
            FloatArray(n * 2) { if (it % 2 == 0) outDx[it / 2] else outDy[it / 2] }
    }

    /**
     * Exact mathematical state of a Time-Remap curve at normalized timeline progress `t ∈ [0, 1]`:
     * - [sourceProgress]: `T(t) ∈ [0, 1]` mapped directly to source video frame time
     * - [curveSlope]: `dT(t)/dt` in normalized graph coordinates
     * - [signedVelocity]: exact unclamped `v(t) = dS/dτ = (dT/dt) / durationFactor`
     *   in source-seconds per output-second (`> 0` forward, `< 0` reverse, `0` flat hold).
     */
    data class TimeRemapSample(
        val sourceProgress: Double,
        val curveSlope: Double,
        val signedVelocity: Double
    )

    /** Solves cubic Bezier `(p0, p1, p2, p3)` at target x via high-precision bisection and returns `(y, dy/dx)`. */
    private fun evaluateCubicBezierXY(
        x0: Double, y0: Double,
        cx1: Double, cy1: Double,
        cx2: Double, cy2: Double,
        x3: Double, y3: Double,
        targetX: Double
    ): Pair<Double, Double> {
        // Keep control point X strictly inside [x0, x3] for a single-valued function of time
        val scx1 = cx1.coerceIn(x0, x3)
        val scx2 = cx2.coerceIn(x0, x3)
        if (targetX <= x0) {
            val dx0 = scx1 - x0
            val dy0 = cy1 - y0
            val slope = when {
                abs(dx0) > 1e-6 -> dy0 / dx0
                abs(dy0) < 1e-9 -> 0.0
                else -> {
                    val dxAlt = scx2 - x0
                    if (abs(dxAlt) > 1e-6) (cy2 - y0) / dxAlt else 0.0
                }
            }
            return y0 to slope
        }
        if (targetX >= x3) {
            val dx3 = x3 - scx2
            val dy3 = y3 - cy2
            val slope = when {
                abs(dx3) > 1e-6 -> dy3 / dx3
                abs(dy3) < 1e-9 -> 0.0
                else -> {
                    val dxAlt = x3 - scx1
                    if (abs(dxAlt) > 1e-6) (y3 - cy1) / dxAlt else 0.0
                }
            }
            return y3 to slope
        }
        var lo = 0.0
        var hi = 1.0
        repeat(26) {
            val mid = 0.5 * (lo + hi)
            val mm = 1.0 - mid
            val bx = mm * mm * mm * x0 + 3 * mm * mm * mid * scx1 + 3 * mm * mid * mid * scx2 + mid * mid * mid * x3
            if (bx < targetX) lo = mid else hi = mid
        }
        val u = 0.5 * (lo + hi)
        val mu = 1.0 - u
        val y = mu * mu * mu * y0 + 3 * mu * mu * u * cy1 + 3 * mu * u * u * cy2 + u * u * u * y3
        val dxdU = 3 * mu * mu * (scx1 - x0) + 6 * mu * u * (scx2 - scx1) + 3 * u * u * (x3 - scx2)
        val dydU = 3 * mu * mu * (cy1 - y0) + 6 * mu * u * (cy2 - cy1) + 3 * u * u * (y3 - cy2)
        val slope = if (abs(dxdU) < 1e-7) 0.0 else dydU / dxdU
        return y to slope
    }

    /** Evaluates normalized source frame position `T(t) ∈ [0, 1]` and exact derivative `dT/dt` for a normalized time-remap curve. */
    private fun evaluateRemapAtWithSlope(curve: ClipSpeedCurveData, normalizedTime: Double): Pair<Double, Double> {
        val norm = normalize(curve)
        return evaluateNormalizedRemapAtWithSlope(norm, normalizedTime)
    }

    private fun evaluateNormalizedRemapAtWithSlope(norm: ClipSpeedCurveData, normalizedTime: Double): Pair<Double, Double> {
        val pts = norm.points
        if (pts.size < 2) return normalizedTime.coerceIn(0.0, 1.0) to 1.0
        val t = if (normalizedTime.isFinite()) normalizedTime.coerceIn(0.0, 1.0) else 0.0

        var seg = 0
        for (i in 0 until pts.lastIndex) {
            val span = pts[i + 1].x - pts[i].x
            if (span > 1e-9 && t >= pts[i].x && t <= pts[i + 1].x) {
                seg = i
                break
            }
        }
        val p0 = pts[seg]
        val p1 = pts[seg + 1]
        val y0 = pointYNorm(p0, isTimeRemap = true)
        val y1 = pointYNorm(p1, isTimeRemap = true)
        val (rawY, slope) = evaluateCubicBezierXY(
            p0.x.toDouble(), y0,
            p0.x.toDouble() + p0.outTangentDx.toDouble(), y0 + p0.outTangentDy.toDouble(),
            p1.x.toDouble() + p1.inTangentDx.toDouble(), y1 + p1.inTangentDy.toDouble(),
            p1.x.toDouble(), y1,
            t
        )
        val effectiveSlope = if ((rawY < -1e-9 && slope < 0.0) || (rawY > 1.0 + 1e-9 && slope > 0.0)) {
            0.0
        } else {
            slope
        }
        return rawY.coerceIn(0.0, 1.0) to effectiveSlope
    }

    /**
     * Single-pass pure mathematical evaluation of `T(t)`, curve slope `dT/dt`, and exact signed
     * real-time velocity `v(t) = dS/dτ = (dT/dt) / effectiveDurationFactor` (unclamped!).
     */
    fun evaluateTimeRemapState(curve: ClipSpeedCurveData, normalizedTime: Double): TimeRemapSample {
        val norm = normalize(curve)
        val t = if (normalizedTime.isFinite()) normalizedTime.coerceIn(0.0, 1.0) else 0.0
        if (!norm.isTimeRemap) {
            val v = evaluateSpeedAt(norm, t)
            return TimeRemapSample(
                sourceProgress = evaluateFrameProgress(norm, t),
                curveSlope = v,
                signedVelocity = v
            )
        }
        val (progress, slope) = evaluateNormalizedRemapAtWithSlope(norm, t)
        val durFactor = computeTimeRemapDurationFactor(norm).coerceAtLeast(1e-6)
        val signedVelocity = slope / durFactor
        return TimeRemapSample(
            sourceProgress = progress,
            curveSlope = slope,
            signedVelocity = if (signedVelocity.isFinite()) signedVelocity else 0.0
        )
    }

    /** Exact unclamped signed playback velocity `v(t) = dS/dτ` (`+` forward, `-` reverse, `0` flat hold). */
    fun evaluateSignedTimeVelocity(curve: ClipSpeedCurveData, normalizedTime: Double): Double {
        return evaluateTimeRemapState(curve, normalizedTime).signedVelocity
    }

    /**
     * Maps an output timeline timestamp `timelineTimeUs` into the exact remapped source timestamp
     * inside a layer's keyframe coordinate space `[startTimeUs, startTimeUs + trackSpanDurationUs]`.
     *
     * Strictly separates both graph mathematics:
     *  - **Time-Remap Graph (`isTimeRemap == true`)**: direct source-time value curve `τ(t) = T(t)`.
     *    Direction comes purely from the sign of `dT/dt` (ascending = forward, descending = reverse);
     *    speed comes purely from `|v(t)|`.
     *  - **Speed Graph (`isTimeRemap == false`)**: integrates velocity `v(t)` over `[0, t]`
     *    normalized by `∫₀¹ v(x) dx` — never infers direction from curve shape slope.
     *  - **Constant Speed (`speedMode != GRAPH`)**: linear normalized progress `t ∈ [0, 1]`.
     */
    fun remapLayerTimestampUs(
        startTimeUs: Long,
        timelineTimeUs: Long,
        speedMode: com.example.core.model.ClipSpeedMode,
        speedCurve: ClipSpeedCurveData,
        effectiveOutputDurationUs: Long,
        trackSpanDurationUs: Long
    ): Long {
        val outDur = effectiveOutputDurationUs.coerceAtLeast(1L)
        val trackDur = trackSpanDurationUs.coerceAtLeast(1L)
        val normT = ((timelineTimeUs - startTimeUs).toDouble() / outDur.toDouble()).coerceIn(0.0, 1.0)
        val sourceProgress = when {
            speedMode == com.example.core.model.ClipSpeedMode.GRAPH && speedCurve.isTimeRemap ->
                evaluateTimeRemapState(speedCurve, normT).sourceProgress
            speedMode == com.example.core.model.ClipSpeedMode.GRAPH ->
                evaluateFrameProgress(speedCurve, normT)
            else -> normT
        }
        return startTimeUs + (sourceProgress.coerceIn(0.0, 1.0) * trackDur.toDouble()).roundToLong()
    }

    /**
     * Evaluates normalized source frame position `[0, 1]` at timeline progress `t ∈ [0, 1]`.
     * Works for BOTH time-remap curves (including reverse, boomerang, ping-pong, freeze,
     * stutter) AND traditional speed-rate curves!
     */
    fun evaluateFrameProgress(curve: ClipSpeedCurveData, normalizedTime: Double): Double {
        val norm = normalize(curve)
        val t = if (normalizedTime.isFinite()) normalizedTime.coerceIn(0.0, 1.0) else 0.0
        if (norm.isTimeRemap) {
            return evaluateNormalizedRemapAtWithSlope(norm, t).first
        }
        // Speed Graph: integrate velocity v(x) strictly once over [0, 1] using 256 samples
        if (t <= 0.0) return 0.0
        if (t >= 1.0) return 1.0
        val steps = DURATION_SAMPLES
        val dt = 1.0 / steps.toDouble()
        var prevV = evaluateSpeedAt(norm, 0.0)
        var area = 0.0
        var areaAtT = 0.0
        var captured = false
        for (i in 1..steps) {
            val x = i * dt
            val v = evaluateSpeedAt(norm, x)
            val prevX = (i - 1) * dt
            if (!captured && t <= x) {
                val frac = ((t - prevX) / dt).coerceIn(0.0, 1.0)
                val vAtT = prevV + (v - prevV) * frac
                areaAtT = area + 0.5 * (prevV + vAtT) * (t - prevX)
                captured = true
            }
            area += 0.5 * (prevV + v) * dt
            prevV = v
        }
        if (!captured) areaAtT = area
        return (areaAtT / area.coerceAtLeast(1e-6)).coerceIn(0.0, 1.0)
    }

    /** Instantaneous slope `df/dt` at normalized time `t`; negative means reverse playback. */
    fun evaluateFrameSlope(curve: ClipSpeedCurveData, normalizedTime: Double): Double {
        val norm = normalize(curve)
        return if (norm.isTimeRemap) {
            evaluateNormalizedRemapAtWithSlope(norm, normalizedTime).second
        } else {
            evaluateSpeedAt(norm, normalizedTime)
        }
    }

    /** Total cumulative `∫₀¹ |df/dt| dt` travel length for a time-remap curve. */
    fun computeTravelLength(curve: ClipSpeedCurveData): Double {
        val norm = normalize(curve)
        val steps = 128
        var prev = evaluateRemapAtWithSlope(norm, 0.0).first
        var travel = 0.0
        for (i in 1..steps) {
            val cur = evaluateRemapAtWithSlope(norm, i.toDouble() / steps.toDouble()).first
            travel += abs(cur - prev)
            prev = cur
        }
        return travel
    }

    private fun computeLogTangents(xs: DoubleArray, ys: DoubleArray): DoubleArray {
        val n = xs.size
        val m = DoubleArray(n)
        if (n < 2) return m
        val delta = DoubleArray(n - 1)
        for (i in 0 until n - 1) {
            val h = max(xs[i + 1] - xs[i], 1e-9)
            delta[i] = (ys[i + 1] - ys[i]) / h
        }
        m[0] = delta[0]
        m[n - 1] = delta[n - 2]
        for (i in 1 until n - 1) {
            m[i] = if (delta[i - 1] * delta[i] <= 0.0) {
                0.0
            } else {
                (delta[i - 1] + delta[i]) * 0.5
            }
        }
        for (i in 0 until n - 1) {
            if (abs(delta[i]) < 1e-12) {
                m[i] = 0.0
                m[i + 1] = 0.0
            } else {
                val a = m[i] / delta[i]
                val b = m[i + 1] / delta[i]
                val sumSq = a * a + b * b
                if (sumSq > 9.0) {
                    val tau = 3.0 / sqrt(sumSq)
                    m[i] = tau * a * delta[i]
                    m[i + 1] = tau * b * delta[i]
                }
            }
        }
        return m
    }

    /**
     * Evaluates instantaneous speed magnitude (0.1x .. 10.0x) at normalized position t in [0, 1].
     */
    fun evaluateSpeedAt(curve: ClipSpeedCurveData, normalizedTime: Double): Double {
        val norm = normalize(curve)
        if (norm.isTimeRemap) {
            val slope = abs(evaluateRemapAtWithSlope(norm, normalizedTime).second)
            val durFactor = computeTimeRemapDurationFactor(norm)
            return (slope / durFactor.coerceAtLeast(0.1)).coerceIn(MIN_SPEED, MAX_SPEED)
        }
        val pts = norm.points
        val n = pts.size
        if (n < 2) return DEFAULT_SPEED
        val t = if (normalizedTime.isFinite()) normalizedTime.coerceIn(0.0, 1.0) else 0.0

        val xs = DoubleArray(n) { pts[it].x.toDouble() }
        val logYs = DoubleArray(n) { log10(pts[it].speed.toDouble().coerceIn(MIN_SPEED, MAX_SPEED)) }
        val ms = computeLogTangents(xs, logYs)

        if (t <= xs[0]) return 10.0.pow(logYs[0]).coerceIn(MIN_SPEED, MAX_SPEED)
        if (t >= xs[n - 1]) return 10.0.pow(logYs[n - 1]).coerceIn(MIN_SPEED, MAX_SPEED)

        var lo = 0
        var hi = n - 2
        var seg = 0
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            when {
                t < xs[mid] -> hi = mid - 1
                t > xs[mid + 1] -> lo = mid + 1
                else -> {
                    seg = mid
                    break
                }
            }
        }
        val h = max(xs[seg + 1] - xs[seg], 1e-9)
        val s = ((t - xs[seg]) / h).coerceIn(0.0, 1.0)
        val s2 = s * s
        val s3 = s2 * s
        val h00 = 2.0 * s3 - 3.0 * s2 + 1.0
        val h10 = s3 - 2.0 * s2 + s
        val h01 = -2.0 * s3 + 3.0 * s2
        val h11 = s3 - s2

        val logY = (h00 * logYs[seg] + h10 * h * ms[seg] + h01 * logYs[seg + 1] + h11 * h * ms[seg + 1])
            .coerceIn(LOG_MIN, LOG_MAX)
        return 10.0.pow(logY).coerceIn(MIN_SPEED, MAX_SPEED)
    }

    private fun computeTimeRemapDurationFactor(norm: ClipSpeedCurveData): Double {
        val baseTravel = norm.baseTravel.toDouble().coerceAtLeast(0.05)
        val curTravel = computeTravelLength(norm).coerceAtLeast(0.05)
        val travelScale = (curTravel / baseTravel).coerceIn(0.25, 4.0)
        return (norm.durationFactor.toDouble() * travelScale).coerceIn(MIN_SPEED, 20.0)
    }

    /**
     * Integrates exact output duration for ANY curve (both speed-rate AND time-remap):
     *  - Speed-rate: `Duration_new = Duration_orig * ∫₀¹ (1 / v(t)) dt`
     *  - Time-remap: `Duration_new = Duration_orig * durationFactor * (currentTravel / baseTravel)`
     */
    fun computeEffectiveDurationSec(originalDurationSec: Double, curve: ClipSpeedCurveData): Double {
        val safeOrig = if (originalDurationSec.isFinite() && originalDurationSec > 0.0) {
            originalDurationSec
        } else {
            1.0
        }
        val norm = normalize(curve)
        if (norm.isTimeRemap) {
            val factor = computeTimeRemapDurationFactor(norm)
            return (safeOrig * factor).coerceAtLeast(0.05)
        }
        if (norm.points.size == 2 &&
            abs(norm.points[0].speed - 1f) < 1e-4f &&
            abs(norm.points[1].speed - 1f) < 1e-4f
        ) {
            return safeOrig
        }
        val dt = 1.0 / DURATION_SAMPLES.toDouble()
        var prevInv = 1.0 / evaluateSpeedAt(norm, 0.0)
        var area = 0.0
        for (i in 1..DURATION_SAMPLES) {
            val inv = 1.0 / evaluateSpeedAt(norm, i * dt)
            area += 0.5 * (prevInv + inv) * dt
            prevInv = inv
        }
        return (safeOrig * area).coerceAtLeast(0.05)
    }

    fun computeEffectiveDurationUs(originalDurationUs: Long, curve: ClipSpeedCurveData): Long {
        val origSec = originalDurationUs.coerceAtLeast(50_000L).toDouble() / 1_000_000.0
        return (computeEffectiveDurationSec(origSec, curve) * 1_000_000.0).toLong().coerceAtLeast(50_000L)
    }

    fun computeAverageSpeedMultiplier(curve: ClipSpeedCurveData): Float {
        val factor = computeEffectiveDurationSec(1.0, curve)
        return (1.0 / factor.coerceAtLeast(0.1)).toFloat().coerceIn(MIN_SPEED.toFloat(), MAX_SPEED.toFloat())
    }

    /**
     * Formats duration compactly to match the speed panel readout:
     *  - >= 1h: "1h 2m 5s"
     *  - >= 1m: "4m 55s"
     *  - <  1m: "2.06s"
     */
    fun formatDuration(durationSec: Double): String {
        val safe = if (durationSec.isFinite() && durationSec > 0.0) durationSec else 0.0
        val totalSeconds = kotlin.math.round(safe).toLong()
        return when {
            totalSeconds >= 3600L -> {
                val h = totalSeconds / 3600L
                val m = (totalSeconds % 3600L) / 60L
                val s = totalSeconds % 60L
                "${h}h ${m}m ${s}s"
            }
            safe >= 60.0 -> {
                val m = totalSeconds / 60L
                val s = totalSeconds % 60L
                "${m}m ${s}s"
            }
            else -> String.format(java.util.Locale.US, "%.2fs", safe)
        }
    }
}
