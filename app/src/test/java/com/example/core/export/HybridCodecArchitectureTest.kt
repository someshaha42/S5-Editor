package com.example.core.export

import com.example.core.model.ProjectExportConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HybridCodecArchitectureTest {

    private val videoDecCandidates = listOf(
        CodecCandidate("c2.android.avc.decoder", CodecTier.SOFTWARE),
        CodecCandidate("c2.qti.avc.decoder", CodecTier.HARDWARE),
        CodecCandidate("c2.mtk.avc.decoder", CodecTier.HARDWARE)
    )

    private val videoEncCandidates = listOf(
        CodecCandidate("c2.android.avc.encoder", CodecTier.SOFTWARE, supportsSurfaceInput = false),
        CodecCandidate("c2.qti.avc.encoder", CodecTier.HARDWARE, supportsSurfaceInput = true)
    )

    private val audioDecOpusCandidates = listOf(
        CodecCandidate("c2.android.opus.decoder", CodecTier.SOFTWARE)
    )

    private val audioEncCandidates = listOf(
        CodecCandidate("OMX.google.aac.encoder", CodecTier.SOFTWARE),
        CodecCandidate("c2.qti.aac.encoder", CodecTier.HARDWARE)
    )

    @Test
    fun classifierPrefersHardwareVendorAndMarksSoftwareCorrectly() {
        assertEquals(CodecTier.SOFTWARE, HybridCodecClassifier.classifyTier("c2.android.avc.decoder"))
        assertEquals(CodecTier.SOFTWARE, HybridCodecClassifier.classifyTier("OMX.google.aac.encoder"))
        assertEquals(CodecTier.SOFTWARE, HybridCodecClassifier.classifyTier("vendor.ffmpeg.opus.decoder"))
        assertEquals(CodecTier.HARDWARE, HybridCodecClassifier.classifyTier("c2.qti.avc.encoder"))
        assertEquals(
            CodecTier.SOFTWARE,
            HybridCodecClassifier.classifyTier(
                codecName = "c2.custom.avc.encoder",
                hasApi29Flags = true,
                isHardwareAccelerated = false,
                isSoftwareOnly = true
            )
        )
        assertEquals(
            CodecTier.HARDWARE,
            HybridCodecClassifier.classifyTier(
                codecName = "c2.custom.avc.encoder",
                hasApi29Flags = true,
                isHardwareAccelerated = true,
                isSoftwareOnly = false
            )
        )

        val sorted = HybridCodecClassifier.sortHardwareFirst(videoDecCandidates)
        assertEquals("c2.qti.avc.decoder", sorted[0].name)
        assertEquals("c2.mtk.avc.decoder", sorted[1].name)
        assertEquals("c2.android.avc.decoder", sorted[2].name)
    }

    @Test
    fun case1_allFourPipelinesIndependentlySelectHardwareFirst() {
        val vDec = PipelineCodecState(PipelineRole.VIDEO_DECODER)
        val vEnc = PipelineCodecState(PipelineRole.VIDEO_ENCODER)
        val aDec = PipelineCodecState(PipelineRole.AUDIO_DECODER)
        val aEnc = PipelineCodecState(PipelineRole.AUDIO_ENCODER)

        val aDecCandidates = listOf(
            CodecCandidate("c2.qti.aac.decoder", CodecTier.HARDWARE),
            CodecCandidate("c2.android.aac.decoder", CodecTier.SOFTWARE)
        )

        assertEquals(CodecTier.HARDWARE, vDec.selectNextCandidate(videoDecCandidates)?.tier)
        assertEquals(CodecTier.HARDWARE, vEnc.selectNextCandidate(videoEncCandidates, requireSurfaceInput = true)?.tier)
        assertEquals(CodecTier.HARDWARE, aDec.selectNextCandidate(aDecCandidates)?.tier)
        assertEquals(CodecTier.HARDWARE, aEnc.selectNextCandidate(audioEncCandidates)?.tier)
    }

    @Test
    fun case5_opusSoftwareAudioDoesNotAffectHardwareVideo() {
        val vDec = PipelineCodecState(PipelineRole.VIDEO_DECODER)
        val vEnc = PipelineCodecState(PipelineRole.VIDEO_ENCODER)
        val aDec = PipelineCodecState(PipelineRole.AUDIO_DECODER)
        val aEnc = PipelineCodecState(PipelineRole.AUDIO_ENCODER)

        assertEquals("c2.qti.avc.decoder", vDec.selectNextCandidate(videoDecCandidates)?.name)
        assertEquals("c2.qti.avc.encoder", vEnc.selectNextCandidate(videoEncCandidates, requireSurfaceInput = true)?.name)
        assertEquals("c2.android.opus.decoder", aDec.selectNextCandidate(audioDecOpusCandidates)?.name)
        assertEquals("c2.qti.aac.encoder", aEnc.selectNextCandidate(audioEncCandidates)?.name)

        // Video remains HARDWARE while OPUS Audio Decoder runs SOFTWARE
        assertEquals(CodecTier.HARDWARE, vDec.snapshot().activeTier)
        assertEquals(CodecTier.HARDWARE, vEnc.snapshot().activeTier)
        assertEquals(CodecTier.SOFTWARE, aDec.snapshot().activeTier)
        assertEquals(CodecTier.HARDWARE, aEnc.snapshot().activeTier)
    }

    @Test
    fun runtimeHardwareVideoDecoderFailureFallsBackWithoutAffectingAudio() {
        val vDec = PipelineCodecState(PipelineRole.VIDEO_DECODER)
        val aEnc = PipelineCodecState(PipelineRole.AUDIO_ENCODER)

        val hwVDec = vDec.selectNextCandidate(videoDecCandidates)!!
        val hwAEnc = aEnc.selectNextCandidate(audioEncCandidates)!!
        assertEquals(CodecTier.HARDWARE, hwVDec.tier)
        assertEquals(CodecTier.HARDWARE, hwAEnc.tier)

        assertTrue(vDec.commitPts(1_000_000L))
        assertTrue(vDec.commitPts(1_040_000L))
        assertFalse(vDec.commitPts(1_040_000L)) // Duplicate suppressed
        assertTrue(vDec.isDuplicateOrOlderPts(1_000_000L))

        // Simulate runtime failure on HW video decoder
        vDec.markCandidateFailed(hwVDec.name, "CodecException runtime failure", isRuntimeFailure = true)
        val fallbackVDec = vDec.selectNextCandidate(videoDecCandidates)
        assertNotNull(fallbackVDec)
        assertEquals(CodecTier.SOFTWARE, fallbackVDec?.tier)
        assertEquals("c2.android.avc.decoder", fallbackVDec?.name)
        assertEquals(1_040_000L, vDec.lastCommittedPtsOrZero())
        assertTrue(vDec.snapshot().softwareFallbackTriggered)

        // Audio pipeline stays untouched on HARDWARE
        assertEquals(CodecTier.HARDWARE, aEnc.snapshot().activeTier)
        assertFalse(aEnc.snapshot().softwareFallbackTriggered)
    }

    @Test
    fun softwareEncoderWithoutSurfaceSupportIsNeverForcedIntoDirectSurface() {
        val vEnc = PipelineCodecState(PipelineRole.VIDEO_ENCODER)

        val hwEnc = vEnc.selectNextCandidate(videoEncCandidates, requireSurfaceInput = true)!!
        assertEquals("c2.qti.avc.encoder", hwEnc.name)

        // Simulate runtime failure on HW encoder
        vEnc.markCandidateFailed(hwEnc.name, "HW encoder crash mid-stream", isRuntimeFailure = true)

        // Requesting Surface-capable encoder returns null instead of forcing Surface onto SW encoder
        assertNull(vEnc.selectNextCandidate(videoEncCandidates, requireSurfaceInput = true))

        // ByteBuffer path gets the SW encoder cleanly
        val swFallback = vEnc.selectNextCandidate(videoEncCandidates, requireSurfaceInput = false)
        assertNotNull(swFallback)
        assertEquals("c2.android.avc.encoder", swFallback?.name)
        assertEquals(CodecTier.SOFTWARE, swFallback?.tier)

        // After SW also fails, no infinite loop — returns null
        vEnc.markCandidateFailed(swFallback!!.name, "SW failure", isRuntimeFailure = true)
        assertNull(vEnc.selectNextCandidate(videoEncCandidates))
    }

    @Test
    fun lockedExportSpecsRemainPreserved() {
        val cfg = ProjectExportConfig(
            frameRate = 60,
            keyframeIntervalSec = 1,
            bitrateMode = "CBR",
            colorDepth = "10-bit",
            colorStandard = "BT.601",
            colorRange = "Full",
            chromaSubsampling = "YUV 4:4:4",
            audioBitrateKbps = 320,
            sampleRateKhz = 48,
            audioChannels = "Mono"
        ).normalizedAudio()

        assertEquals(25, cfg.frameRate)
        assertEquals(5, cfg.keyframeIntervalSec)
        assertEquals("VBR", cfg.bitrateMode)
        assertEquals("8-bit YUV420", cfg.colorDepth)
        assertEquals("BT.709 (SDR)", cfg.colorStandard)
        assertEquals("Limited 16-235", cfg.colorRange)
        assertEquals("YUV 4:2:0", cfg.chromaSubsampling)
        assertEquals(96, cfg.audioBitrateKbps)
        assertEquals(44, cfg.sampleRateKhz)
        assertEquals("Stereo", cfg.audioChannels)
    }
}
