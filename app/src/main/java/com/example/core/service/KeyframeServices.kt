package com.example.core.service

import com.example.core.model.ChangedProperty
import com.example.core.model.GestureSession
import com.example.core.model.InterpolationSettings
import com.example.core.model.KeyframeData
import com.example.core.model.KeyframeRecordingState
import com.example.core.model.KeyframeTrack
import com.example.core.model.TransformSource
import com.example.core.model.TransformState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Shared TransformState single source of truth across gesture, selection, keyframe, and playback systems.
 */
class TransformStateService {
    private val _liveTransforms = MutableStateFlow<Map<String, TransformState>>(emptyMap())
    val liveTransforms: StateFlow<Map<String, TransformState>> = _liveTransforms.asStateFlow()

    fun get(objectId: String, fallback: TransformState = TransformState()): TransformState =
        _liveTransforms.value[objectId] ?: fallback

    fun set(objectId: String, transform: TransformState) {
        _liveTransforms.value = _liveTransforms.value + (objectId to transform)
    }

    fun remove(objectId: String) {
        _liveTransforms.value = _liveTransforms.value - objectId
    }

    fun replaceAll(map: Map<String, TransformState>) {
        _liveTransforms.value = map
    }
}

/**
 * Strictly handles ONE-FINGER Position-Only gestures.
 * Never mutates scale or rotation.
 */
object OneFingerPositionService {
    fun applyDragDelta(
        current: TransformState,
        deltaX: Float,
        deltaY: Float
    ): TransformState = current.copy(
        positionX = current.positionX + deltaX,
        positionY = current.positionY + deltaY
    )
}

/**
 * Strictly handles TWO-FINGER Zoom + Rotation gestures around the object's center.
 * Never mutates positionX or positionY.
 * Three or more pointers are rejected by the caller.
 */
object TwoFingerGestureService {
    data class TwoFingerMetrics(val distance: Float, val angleDeg: Float)

    fun computeMetrics(x1: Float, y1: Float, x2: Float, y2: Float): TwoFingerMetrics {
        val dx = x2 - x1
        val dy = y2 - y1
        return TwoFingerMetrics(
            distance = hypot(dx, dy).coerceAtLeast(1f),
            angleDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        )
    }

    fun applyZoomAndRotation(
        current: TransformState,
        baseline: TwoFingerMetrics,
        latest: TwoFingerMetrics
    ): Pair<TransformState, Set<ChangedProperty>> {
        val zoomRatio = (latest.distance / baseline.distance).let { if (it.isFinite() && it > 0f) it else 1f }
        var angleDelta = latest.angleDeg - baseline.angleDeg
        if (angleDelta > 180f) angleDelta -= 360f
        if (angleDelta < -180f) angleDelta += 360f

        val changed = mutableSetOf<ChangedProperty>()
        if (abs(zoomRatio - 1f) > 0.002f) changed.add(ChangedProperty.SCALE)
        if (abs(angleDelta) > 0.1f) changed.add(ChangedProperty.ROTATION)

        val rawScaleX = current.scaleX * zoomRatio
        val rawScaleY = current.scaleY * zoomRatio
        val nextScaleX = if (rawScaleX.isFinite() && rawScaleX > 0f) rawScaleX else current.scaleX
        val nextScaleY = if (rawScaleY.isFinite() && rawScaleY > 0f) rawScaleY else current.scaleY
        val nextRotation = current.rotationDeg + angleDelta

        // Position X and Y remain strictly untouched!
        val updated = current.copy(
            scaleX = nextScaleX,
            scaleY = nextScaleY,
            rotationDeg = nextRotation
        )
        return updated to changed
    }
}

/**
 * Microsecond-precision timeline position tracker.
 */
object TimelineTrackingService {
    const val SAME_TIMESTAMP_TOLERANCE_US = 33_000L // ~1 frame at 30fps

    const val PLAYHEAD_WIDTH_DP = 2.5f
    const val KEYFRAME_INACTIVE_WIDTH_DP = 23f
    const val KEYFRAME_INACTIVE_HEIGHT_DP = 28f
    const val KEYFRAME_ACTIVE_WIDTH_DP = 35f
    const val KEYFRAME_ACTIVE_HEIGHT_DP = 42f
    const val KEYFRAME_DIAMOND_RX_FACTOR = 0.46f
    const val KEYFRAME_INACTIVE_STROKE_DP = 1.5f

    /**
     * Exact horizontal half-span (in dp) where the vertical white playhead line
     * first makes contact with either outer left/right tip of the inactive diamond marker.
     */
    const val KEYFRAME_TOUCH_HALF_SPAN_DP =
        (KEYFRAME_INACTIVE_WIDTH_DP * KEYFRAME_DIAMOND_RX_FACTOR) +
            (KEYFRAME_INACTIVE_STROKE_DP / 2f) +
            (PLAYHEAD_WIDTH_DP / 2f)

    /**
     * Converts the visual horizontal edge-touch span between the playhead line and a
     * keyframe diamond marker into microseconds for the current timeline zoom level.
     */
    fun playheadTouchToleranceUs(pxPerSec: Float): Long {
        val safePxPerSec = pxPerSec.coerceAtLeast(1f)
        return ((KEYFRAME_TOUCH_HALF_SPAN_DP / safePxPerSec) * 1_000_000f)
            .toLong()
            .coerceAtLeast(SAME_TIMESTAMP_TOLERANCE_US)
    }

    fun findKeyframeAt(
        track: KeyframeTrack?,
        timestampUs: Long,
        toleranceUs: Long = SAME_TIMESTAMP_TOLERANCE_US
    ): KeyframeData? {
        if (track == null) return null
        return track.keyframes.minByOrNull { abs(it.timestampUs - timestampUs) }
            ?.takeIf { abs(it.timestampUs - timestampUs) <= toleranceUs }
    }

    fun findPreviousKeyframe(track: KeyframeTrack?, timestampUs: Long): KeyframeData? {
        if (track == null) return null
        return track.keyframes
            .filter { it.timestampUs < timestampUs - SAME_TIMESTAMP_TOLERANCE_US }
            .maxByOrNull { it.timestampUs }
    }

    fun findNextKeyframe(track: KeyframeTrack?, timestampUs: Long): KeyframeData? {
        if (track == null) return null
        return track.keyframes
            .filter { it.timestampUs > timestampUs + SAME_TIMESTAMP_TOLERANCE_US }
            .minByOrNull { it.timestampUs }
    }
}

/**
 * Unified Keyframe Track storage service.
 * Enforces: ONE OBJECT = ONE TRACK, ONE OBJECT + ONE TIMESTAMP = ONE KEYFRAME.
 */
object KeyframeTimelineService {
    const val MIN_KEYFRAME_SEPARATION_US = 1_000L

    fun upsertKeyframe(
        tracks: Map<String, KeyframeTrack>,
        objectId: String,
        timestampUs: Long,
        fullTransform: TransformState,
        isAutomatic: Boolean,
        preserveInterpolation: InterpolationSettings? = null
    ): Pair<Map<String, KeyframeTrack>, KeyframeData> {
        val currentTrack = tracks[objectId] ?: KeyframeTrack(objectId)
        val existing = TimelineTrackingService.findKeyframeAt(currentTrack, timestampUs)

        val savedKf: KeyframeData
        val updatedList: List<KeyframeData>
        if (existing != null) {
            savedKf = existing.copy(
                transform = fullTransform,
                interpolation = preserveInterpolation ?: existing.interpolation
            )
            updatedList = currentTrack.keyframes
                .map { if (it.id == existing.id) savedKf else it }
                .sortedBy { it.timestampUs }
        } else {
            // Preserve existing segment curve defaults on new intermediate keyframe
            savedKf = KeyframeData(
                id = UUID.randomUUID().toString(),
                objectId = objectId,
                timestampUs = timestampUs.coerceAtLeast(0L),
                transform = fullTransform,
                interpolation = preserveInterpolation ?: InterpolationSettings(),
                isAutomatic = isAutomatic
            )
            updatedList = (currentTrack.keyframes + savedKf).sortedBy { it.timestampUs }
        }

        val updatedTracks = tracks + (objectId to currentTrack.copy(keyframes = updatedList))
        return updatedTracks to savedKf
    }

    /**
     * Repositions an existing keyframe horizontally within [minTimestampUs, maxTimestampUs]
     * while preserving all animation properties, maintaining chronological order, and
     * preventing duplicate timestamps with neighboring keyframes.
     */
    fun moveKeyframe(
        tracks: Map<String, KeyframeTrack>,
        objectId: String,
        keyframeId: String,
        newTimestampUs: Long,
        minTimestampUs: Long,
        maxTimestampUs: Long
    ): Pair<Map<String, KeyframeTrack>, Long?> {
        val track = tracks[objectId] ?: return tracks to null
        val target = track.keyframes.firstOrNull { it.id == keyframeId } ?: return tracks to null
        val safeMin = minTimestampUs.coerceAtLeast(0L)
        val safeMax = maxTimestampUs.coerceAtLeast(safeMin)
        val desired = newTimestampUs.coerceIn(safeMin, safeMax)

        val others = track.keyframes.filterNot { it.id == keyframeId }.sortedBy { it.timestampUs }
        var resolved = desired
        val colliding = others.firstOrNull { abs(it.timestampUs - resolved) < MIN_KEYFRAME_SEPARATION_US }
        if (colliding != null) {
            val leftCandidate = (colliding.timestampUs - MIN_KEYFRAME_SEPARATION_US).coerceIn(safeMin, safeMax)
            val rightCandidate = (colliding.timestampUs + MIN_KEYFRAME_SEPARATION_US).coerceIn(safeMin, safeMax)
            val leftFree = others.none { abs(it.timestampUs - leftCandidate) < MIN_KEYFRAME_SEPARATION_US }
            val rightFree = others.none { abs(it.timestampUs - rightCandidate) < MIN_KEYFRAME_SEPARATION_US }
            resolved = when {
                desired <= colliding.timestampUs && leftFree -> leftCandidate
                desired > colliding.timestampUs && rightFree -> rightCandidate
                leftFree -> leftCandidate
                rightFree -> rightCandidate
                else -> target.timestampUs
            }
        }

        val moved = target.copy(timestampUs = resolved)
        val updatedList = (others + moved).sortedBy { it.timestampUs }
        return (tracks + (objectId to track.copy(keyframes = updatedList))) to resolved
    }

    fun deleteKeyframe(
        tracks: Map<String, KeyframeTrack>,
        objectId: String,
        keyframeId: String
    ): Map<String, KeyframeTrack> {
        val track = tracks[objectId] ?: return tracks
        val remaining = track.keyframes.filterNot { it.id == keyframeId }
        return if (remaining.isEmpty()) {
            tracks - objectId
        } else {
            tracks + (objectId to track.copy(keyframes = remaining))
        }
    }

    fun updateInterpolation(
        tracks: Map<String, KeyframeTrack>,
        objectId: String,
        startKeyframeId: String,
        interpolation: InterpolationSettings
    ): Map<String, KeyframeTrack> {
        val track = tracks[objectId] ?: return tracks
        val updated = track.keyframes.map { kf ->
            if (kf.id == startKeyframeId) kf.copy(interpolation = interpolation) else kf
        }
        return tracks + (objectId to track.copy(keyframes = updated))
    }
}

/**
 * Coordinates automatic & manual event-driven keyframe recording.
 */
object KeyframeRecordingService {
    fun buildSession(
        objectId: String,
        timestampUs: Long,
        pointerCount: Int,
        source: TransformSource,
        changed: Set<ChangedProperty>
    ): GestureSession = GestureSession(
        objectId = objectId,
        timestampUs = timestampUs,
        pointerCount = pointerCount,
        isActive = true,
        changedProperties = changed,
        source = source
    )
}

object AutomaticKeyframeService {
    /**
     * Automatically creates or updates a full-state keyframe at the current playhead
     * when a user modifies an object via gesture or controller — ONLY after the first
     * manual keyframe has activated recording for that clip. Does NOT trigger during playback.
     */
    fun recordIfEligible(
        isPlaying: Boolean,
        tracks: Map<String, KeyframeTrack>,
        objectId: String,
        timestampUs: Long,
        fullTransform: TransformState,
        source: TransformSource
    ): Pair<Map<String, KeyframeTrack>, KeyframeData?> {
        if (isPlaying || source == TransformSource.PLAYBACK_EVAL || source == TransformSource.SCRUB_EVAL) {
            return tracks to null
        }
        val track = tracks[objectId]
        if (track == null || track.keyframes.isEmpty()) {
            // Do not activate automatic recording before the first manual keyframe is created.
            return tracks to null
        }
        val existing = TimelineTrackingService.findKeyframeAt(track, timestampUs)
        val (nextTracks, kf) = KeyframeTimelineService.upsertKeyframe(
            tracks = tracks,
            objectId = objectId,
            timestampUs = timestampUs,
            fullTransform = fullTransform,
            isAutomatic = existing == null || existing.isAutomatic
        )
        return nextTracks to kf
    }
}

object KeyframeSelectionService {
    fun selectActiveAt(
        track: KeyframeTrack?,
        timestampUs: Long,
        toleranceUs: Long = TimelineTrackingService.SAME_TIMESTAMP_TOLERANCE_US
    ): KeyframeData? =
        TimelineTrackingService.findKeyframeAt(track, timestampUs, toleranceUs)

    fun navigatePrevious(track: KeyframeTrack?, timestampUs: Long): KeyframeData? =
        TimelineTrackingService.findPreviousKeyframe(track, timestampUs)

    fun navigateNext(track: KeyframeTrack?, timestampUs: Long): KeyframeData? =
        TimelineTrackingService.findNextKeyframe(track, timestampUs)
}

/**
 * Absolute-timestamp playback clock anchored to display VSYNC frame timestamps.
 * Prevents cumulative delta/floating-point drift across 24/30/60/90/120 Hz refresh rates
 * and stalled frames.
 */
object PlaybackClockService {
    fun computeAbsoluteTimeUs(
        startTimelineUs: Long,
        startFrameNanos: Long,
        currentFrameNanos: Long,
        durationUs: Long
    ): Long {
        val safeDuration = durationUs.coerceAtLeast(0L)
        val safeStart = startTimelineUs.coerceIn(0L, safeDuration)
        val elapsedNanos = (currentFrameNanos - startFrameNanos).coerceAtLeast(0L)
        val elapsedUs = elapsedNanos / 1_000L
        return (safeStart + elapsedUs).coerceIn(0L, safeDuration)
    }

    fun computeNormalizedProgress(
        startFrameNanos: Long,
        currentFrameNanos: Long,
        durationNanos: Long
    ): Double {
        if (durationNanos <= 0L) return 1.0
        val elapsedNanos = (currentFrameNanos - startFrameNanos).coerceAtLeast(0L)
        return (elapsedNanos.toDouble() / durationNanos.toDouble()).coerceIn(0.0, 1.0)
    }
}

