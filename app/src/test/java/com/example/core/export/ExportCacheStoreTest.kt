package com.example.core.export

import com.example.core.model.AspectRatioPreset
import com.example.core.model.CanvasBackgroundSettings
import com.example.core.model.EditorLayer
import com.example.core.model.EditorProject
import com.example.core.model.KeyframeData
import com.example.core.model.KeyframeTrack
import com.example.core.model.LayerType
import com.example.core.model.TransformState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ExportCacheStoreTest {

    private fun baseProject(): EditorProject {
        val layer1 = EditorLayer(
            id = "layer_1",
            name = "Clip 1",
            type = LayerType.VIDEO,
            mediaUri = "content://media/video/1",
            startTimeUs = 0L,
            durationUs = 3_000_000L,
            baseTransform = TransformState(positionX = 12f, positionY = -8f, scaleX = 1.25f, scaleY = 1.25f)
        )
        val layer2 = EditorLayer(
            id = "layer_2",
            name = "Text",
            type = LayerType.TEXT,
            startTimeUs = 200_000L,
            durationUs = 1_500_000L
        )
        val trackA = KeyframeTrack("layer_1", listOf(KeyframeData("kf1", "layer_1", 0L, TransformState())))
        val trackB = KeyframeTrack("layer_2", listOf(KeyframeData("kf2", "layer_2", 500_000L, TransformState(opacity = 0.5f))))
        return EditorProject(
            id = "proj_1",
            name = "Demo",
            createdAtMillis = 1000L,
            modifiedAtMillis = 2000L,
            layers = listOf(layer1, layer2),
            keyframeTracks = linkedMapOf("layer_1" to trackA, "layer_2" to trackB)
        )
    }

    @Test
    fun unchangedProjectProducesIdenticalFingerprintAcrossMetadataAndMapOrder() {
        val p1 = baseProject()
        val tracksReversed = linkedMapOf(
            "layer_2" to p1.keyframeTracks.getValue("layer_2"),
            "layer_1" to p1.keyframeTracks.getValue("layer_1")
        )
        val p2 = p1.copy(
            name = "Renamed Copy",
            createdAtMillis = 9999L,
            modifiedAtMillis = 88888L,
            coverUri = "content://cover/2",
            sizeKb = 99.5,
            keyframeTracks = tracksReversed
        )

        assertEquals(
            ExportCacheStore.computeFingerprint(p1),
            ExportCacheStore.computeFingerprint(p2)
        )
    }

    @Test
    fun slightestEditInvalidatesExportFingerprint() {
        val p1 = baseProject()
        val h1 = ExportCacheStore.computeFingerprint(p1)

        val tinyMove = p1.copy(
            layers = p1.layers.mapIndexed { idx, layer ->
                if (idx == 0) layer.copy(baseTransform = layer.baseTransform.copy(positionX = 12.1f)) else layer
            }
        )
        assertNotEquals(h1, ExportCacheStore.computeFingerprint(tinyMove))

        val aspectChange = p1.copy(aspectRatio = AspectRatioPreset.RATIO_16_9)
        assertNotEquals(h1, ExportCacheStore.computeFingerprint(aspectChange))

        val bgChange = p1.copy(
            canvasBackground = CanvasBackgroundSettings.defaultLightGrey().copy(colorArgb = 0xFF000000L)
        )
        assertNotEquals(h1, ExportCacheStore.computeFingerprint(bgChange))
    }
}
