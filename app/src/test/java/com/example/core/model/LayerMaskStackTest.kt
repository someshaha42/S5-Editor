package com.example.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LayerMaskStackTest {

    @Test
    fun legacySingleMask_migratesAndRemainsReadjustableOnReopen() {
        val legacy = LayerMaskData(
            shape = LayerMaskShape.CIRCLE,
            centerX = 0.42f,
            centerY = 0.58f,
            widthFrac = 0.64f,
            feather = 0.25f,
            inverted = true
        )

        val opened = legacy.onOpenMaskPanel()
        assertTrue(opened.canAdjustActiveMask())
        assertTrue(opened.isShapeCommitted(LayerMaskShape.CIRCLE))
        assertEquals(1, opened.committedMasks().size)

        // Slight tweak to the already-applied Circle syncs in-place inside stackedMasks
        val tweaked = opened.copy(feather = 0.45f, centerX = 0.46f).withCommittedSynced()
        val effective = tweaked.effectiveMasks()
        assertEquals(1, effective.size)
        assertEquals(LayerMaskShape.CIRCLE, effective[0].shape)
        assertEquals(0.46f, effective[0].centerX, 1e-4f)
        assertEquals(0.45f, effective[0].feather, 1e-4f)
        assertTrue(effective[0].inverted)
    }

    @Test
    fun switchingUnusedShapes_doesNotAccumulateBeforeSave_andReturningToCommittedAllowsTweaks() {
        // Session 1: Circle committed and saved
        val circleItem = LayerMaskData.defaultItemFor(LayerMaskShape.CIRCLE).copy(
            centerX = 0.4f,
            widthFrac = 0.7f,
            feather = 0.2f
        )
        val savedAfterSession1 = LayerMaskData(stackedMasks = emptyList(), hasPendingMask = true)
            .withActiveItem(circleItem, pending = true)
            .commitPending()

        assertEquals(1, savedAfterSession1.committedMasks().size)

        // Session 2: re-open Mask panel -> Circle stays applied AND controller is active for re-adjustment
        val session2 = savedAfterSession1.onOpenMaskPanel()
        assertTrue(session2.canAdjustActiveMask())
        assertEquals(LayerMaskShape.CIRCLE, session2.shape)
        assertEquals(0.4f, session2.centerX, 1e-4f)

        // Tap Split (unused) -> Circle remains committed underneath, Split is adjustable pending
        val previewSplit = session2
            .copy(stackedMasks = session2.committedMasks(), hasPendingMask = true)
            .withActiveItem(LayerMaskData.defaultItemFor(LayerMaskShape.SPLIT), pending = true)
        assertTrue(previewSplit.canAdjustActiveMask())
        assertEquals(
            listOf(LayerMaskShape.CIRCLE, LayerMaskShape.SPLIT),
            previewSplit.effectiveMasks().map { it.shape }
        )

        // Switch to Mirror (unused) without saving -> replaces Split, does NOT accumulate Split
        val previewMirror = previewSplit
            .copy(stackedMasks = previewSplit.committedMasks(), hasPendingMask = true)
            .withActiveItem(
                LayerMaskData.defaultItemFor(LayerMaskShape.MIRROR).copy(rotationDeg = 25f),
                pending = true
            )
        assertTrue(previewMirror.canAdjustActiveMask())
        assertEquals(
            listOf(LayerMaskShape.CIRCLE, LayerMaskShape.MIRROR),
            previewMirror.effectiveMasks().map { it.shape }
        )
        assertFalse(previewMirror.isShapeApplied(LayerMaskShape.SPLIT))

        // Switch back to Circle (already committed) without saving -> drops Mirror preview, shows Circle adjustable at saved state
        val backToCircle = previewMirror
            .copy(stackedMasks = previewMirror.committedMasks(), hasPendingMask = false)
            .withActiveItem(previewMirror.committedMasks().first { it.shape == LayerMaskShape.CIRCLE }, pending = false)
        assertTrue(backToCircle.canAdjustActiveMask())
        assertEquals(listOf(LayerMaskShape.CIRCLE), backToCircle.effectiveMasks().map { it.shape })
        val adjustedCircle = backToCircle.copy(widthFrac = 0.82f).withCommittedSynced()
        assertEquals(0.82f, adjustedCircle.effectiveMasks()[0].widthFrac, 1e-4f)

        // Now save Mirror after adjusting it -> both Circle and Mirror are committed sequentially
        val savedAfterSession2 = previewMirror.commitPending()
        assertEquals(
            listOf(LayerMaskShape.CIRCLE, LayerMaskShape.MIRROR),
            savedAfterSession2.effectiveMasks().map { it.shape }
        )
        assertEquals(25f, savedAfterSession2.effectiveMasks()[1].rotationDeg, 1e-4f)
    }

    @Test
    fun removingCommittedMaskWithNone_onlyRemovesThatMask() {
        val circle = LayerMaskData.defaultItemFor(LayerMaskShape.CIRCLE)
        val mirror = LayerMaskData.defaultItemFor(LayerMaskShape.MIRROR)
        val opened = LayerMaskData(stackedMasks = listOf(circle, mirror)).onOpenMaskPanel()
        // Focus on Circle (committed)
        val focusedCircle = opened.withActiveItem(circle, pending = false)
        assertTrue(focusedCircle.canAdjustActiveMask())

        // Tap None while viewing Circle -> only Circle removed, Mirror stays
        val remaining = focusedCircle.committedMasks().filter { it.shape != focusedCircle.shape }
        val afterNone = LayerMaskData(stackedMasks = remaining, hasPendingMask = false)
            .commitPending()

        assertEquals(listOf(LayerMaskShape.MIRROR), afterNone.effectiveMasks().map { it.shape })
        assertTrue(afterNone.isShapeCommitted(LayerMaskShape.MIRROR))
        assertFalse(afterNone.isShapeCommitted(LayerMaskShape.CIRCLE))
    }

    @Test
    fun emptyMask_reportsNoActiveOrAdjustableMasks() {
        val empty = LayerMaskData()
        assertFalse(empty.hasActiveMasks())
        assertFalse(empty.canAdjustActiveMask())
        assertEquals(0, empty.appliedMaskCount())
        assertTrue(empty.effectiveMasks().isEmpty())
    }
}
