package com.example.core.service

import com.example.core.model.TransformSource
import com.example.core.model.TransformState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyframeSystemTest {

    @Test
    fun automaticRecording_doesNotActivateBeforeFirstManualKeyframe() {
        val result = AutomaticKeyframeService.recordIfEligible(
            isPlaying = false,
            tracks = emptyMap(),
            objectId = "clip_1",
            timestampUs = 1_000_000L,
            fullTransform = TransformState(positionX = 40f, positionY = 20f),
            source = TransformSource.ONE_FINGER_DRAG
        )
        assertTrue(result.first.isEmpty())
        assertNull(result.second)
    }

    @Test
    fun manualKeyframe_activatesAutomaticRecordingAndUpdatesExistingWithoutDuplicates() {
        // Step 1: manual first keyframe at 1s
        val (tracksAfterManual, manualKf) = KeyframeTimelineService.upsertKeyframe(
            tracks = emptyMap(),
            objectId = "clip_1",
            timestampUs = 1_000_000L,
            fullTransform = TransformState(positionX = 0f, positionY = 0f, scaleX = 1f, scaleY = 1f, rotationDeg = 0f),
            isAutomatic = false
        )
        assertEquals(1, tracksAfterManual["clip_1"]?.keyframes?.size)
        assertFalse(manualKf.isAutomatic)

        // Step 2: property change at new timestamp (2s) creates keyframe automatically
        val (tracksAfterMove, autoKf2) = AutomaticKeyframeService.recordIfEligible(
            isPlaying = false,
            tracks = tracksAfterManual,
            objectId = "clip_1",
            timestampUs = 2_000_000L,
            fullTransform = TransformState(positionX = 80f, positionY = -30f, scaleX = 1.5f, scaleY = 1.5f, rotationDeg = 45f),
            source = TransformSource.TWO_FINGER_PINCH_ROTATE
        )
        assertNotNull(autoKf2)
        assertEquals(2, tracksAfterMove["clip_1"]?.keyframes?.size)

        // Step 3: returning to existing timestamp (within tolerance) updates instead of duplicating
        val (tracksAfterUpdate, updatedKf) = AutomaticKeyframeService.recordIfEligible(
            isPlaying = false,
            tracks = tracksAfterMove,
            objectId = "clip_1",
            timestampUs = 2_010_000L,
            fullTransform = TransformState(positionX = 95f, positionY = -30f, scaleX = 1.8f, scaleY = 1.8f, rotationDeg = 90f),
            source = TransformSource.TWO_FINGER_PINCH_ROTATE
        )
        assertNotNull(updatedKf)
        assertEquals(2, tracksAfterUpdate["clip_1"]?.keyframes?.size)
        val kfAt2s = tracksAfterUpdate["clip_1"]!!.keyframes.last()
        assertEquals(95f, kfAt2s.transform.positionX, 0.001f)
        assertEquals(90f, kfAt2s.transform.rotationDeg, 0.001f)
    }

    @Test
    fun deleteKeyframe_preservesOthersAndDeactivatesAutoRecordWhenOnlyKeyframeRemoved() {
        val (t1, kf1) = KeyframeTimelineService.upsertKeyframe(
            emptyMap(), "clip_1", 1_000_000L, TransformState(positionX = 10f), isAutomatic = false
        )
        val (t2, kf2) = KeyframeTimelineService.upsertKeyframe(
            t1, "clip_1", 3_000_000L, TransformState(positionX = 90f), isAutomatic = true
        )

        // Delete only kf1 -> kf2 remains intact
        val afterFirstDelete = KeyframeTimelineService.deleteKeyframe(t2, "clip_1", kf1.id)
        assertEquals(1, afterFirstDelete["clip_1"]?.keyframes?.size)
        assertEquals(kf2.id, afterFirstDelete["clip_1"]?.keyframes?.first()?.id)

        // Delete only remaining keyframe -> track removed, auto-recording deactivated
        val afterSecondDelete = KeyframeTimelineService.deleteKeyframe(afterFirstDelete, "clip_1", kf2.id)
        assertNull(afterSecondDelete["clip_1"])

        val autoAfterEmpty = AutomaticKeyframeService.recordIfEligible(
            isPlaying = false,
            tracks = afterSecondDelete,
            objectId = "clip_1",
            timestampUs = 2_000_000L,
            fullTransform = TransformState(positionX = 50f),
            source = TransformSource.ONE_FINGER_DRAG
        )
        assertNull(autoAfterEmpty.second)
    }

    @Test
    fun moveKeyframe_clampsPreservesPropertiesAndPreventsDuplicates() {
        val tf1 = TransformState(positionX = 10f, positionY = 20f, scaleX = 1.4f, scaleY = 1.4f, rotationDeg = 35f)
        val tf2 = TransformState(positionX = 80f, positionY = -10f, scaleX = 2.0f, scaleY = 2.0f, rotationDeg = 180f)
        val (t1, kf1) = KeyframeTimelineService.upsertKeyframe(emptyMap(), "clip_1", 1_000_000L, tf1, isAutomatic = false)
        val (t2, kf2) = KeyframeTimelineService.upsertKeyframe(t1, "clip_1", 3_000_000L, tf2, isAutomatic = true)

        // Move kf1 past kf2 to 4s within clip [0.5s, 5s]
        val (movedTracks, newTs) = KeyframeTimelineService.moveKeyframe(
            tracks = t2,
            objectId = "clip_1",
            keyframeId = kf1.id,
            newTimestampUs = 4_000_000L,
            minTimestampUs = 500_000L,
            maxTimestampUs = 5_000_000L
        )
        assertEquals(4_000_000L, newTs)
        val list = movedTracks["clip_1"]!!.keyframes
        assertEquals(listOf(kf2.id, kf1.id), list.map { it.id }) // Chronologically sorted
        assertEquals(tf1, list.last().transform) // Properties preserved

        // Attempt to drag kf1 right onto kf2's timestamp -> avoids duplicate collision
        val (nudgedTracks, nudgedTs) = KeyframeTimelineService.moveKeyframe(
            tracks = movedTracks,
            objectId = "clip_1",
            keyframeId = kf1.id,
            newTimestampUs = 3_000_000L,
            minTimestampUs = 500_000L,
            maxTimestampUs = 5_000_000L
        )
        assertNotNull(nudgedTs)
        assertTrue(kotlin.math.abs(nudgedTs!! - 3_000_000L) >= KeyframeTimelineService.MIN_KEYFRAME_SEPARATION_US)
        assertEquals(2, nudgedTracks["clip_1"]!!.keyframes.size)
    }

    @Test
    fun timelineTracking_activeStateMatchesExactTolerance() {
        val (tracks, kf) = KeyframeTimelineService.upsertKeyframe(
            emptyMap(), "clip_1", 2_000_000L, TransformState(positionX = 50f), isAutomatic = false
        )
        val track = tracks["clip_1"]
        assertEquals(kf.id, TimelineTrackingService.findKeyframeAt(track, 2_000_000L)?.id)
        assertEquals(kf.id, TimelineTrackingService.findKeyframeAt(track, 2_025_000L)?.id)
        assertNull(TimelineTrackingService.findKeyframeAt(track, 2_120_000L))
    }

    @Test
    fun timelineTracking_horizontalEdgeTouchActivatesAndReleasesAcrossZoomLevels() {
        val (tracks, kf) = KeyframeTimelineService.upsertKeyframe(
            emptyMap(), "clip_1", 2_000_000L, TransformState(positionX = 50f), isAutomatic = false
        )
        val track = tracks["clip_1"]

        // Default zoom (68 dp/sec): touching near left/right outer diamond tips activates immediately
        val tolDefault = TimelineTrackingService.playheadTouchToleranceUs(68f)
        assertTrue(tolDefault > TimelineTrackingService.SAME_TIMESTAMP_TOLERANCE_US)
        assertEquals(kf.id, TimelineTrackingService.findKeyframeAt(track, 2_000_000L - tolDefault, tolDefault)?.id)
        assertEquals(kf.id, TimelineTrackingService.findKeyframeAt(track, 2_000_000L + tolDefault, tolDefault)?.id)
        // Leaving either outer tip deactivates immediately
        assertNull(TimelineTrackingService.findKeyframeAt(track, 2_000_000L - tolDefault - 1_000L, tolDefault))
        assertNull(TimelineTrackingService.findKeyframeAt(track, 2_000_000L + tolDefault + 1_000L, tolDefault))

        // Higher zoom (200 dp/sec): tolerance scales down proportionally to match visual diamond edge
        val tolZoomedIn = TimelineTrackingService.playheadTouchToleranceUs(200f)
        assertTrue(tolZoomedIn < tolDefault)
        assertEquals(kf.id, TimelineTrackingService.findKeyframeAt(track, 2_000_000L + tolZoomedIn, tolZoomedIn)?.id)
        assertNull(TimelineTrackingService.findKeyframeAt(track, 2_000_000L + tolZoomedIn + 1_000L, tolZoomedIn))
    }
}
