package com.example.core.export

import com.example.core.export.intelligence.CodecEngineInventory
import com.example.core.export.intelligence.DeviceFingerprint
import com.example.core.export.intelligence.DeviceHardwareProfile
import com.example.core.export.intelligence.ExportPipelineType
import com.example.core.export.intelligence.GpuCharacteristics
import com.example.core.export.intelligence.HardwarePerformanceAnalyzer
import com.example.core.export.intelligence.HardwareProfileRepository
import com.example.core.export.intelligence.InitializationCheckpoint
import com.example.core.export.intelligence.InitializationStage
import com.example.core.export.intelligence.PipelineBottleneck
import com.example.core.export.intelligence.PipelineMetrics
import com.example.core.model.ProjectExportConfig
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class HardwareIntelligenceTest {

    private lateinit var tempDir: File
    private lateinit var repository: HardwareProfileRepository

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("s5_hw_intel_test").toFile()
        repository = HardwareProfileRepository(tempDir)
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    private fun sampleFingerprint(
        sdkInt: Int = 34,
        buildFingerprint: String = "google/husky/husky:14/UQ1A.240105.004/11206848:user/release-keys",
        manufacturer: String = "Google",
        model: String = "Pixel 8 Pro",
        hardware: String = "husky",
        board: String = "zuma",
        glRenderer: String = "Mali-G715",
        glVersion: String = "OpenGL ES 3.2 v1.r44p1"
    ) = DeviceFingerprint(
        sdkInt = sdkInt,
        buildFingerprint = buildFingerprint,
        manufacturer = manufacturer,
        model = model,
        hardware = hardware,
        board = board,
        glRenderer = glRenderer,
        glVersion = glVersion
    )

    private fun sampleGpu(
        renderer: String = "Mali-G715",
        isSoftware: Boolean = false,
        eglAvailable: Boolean = true
    ) = GpuCharacteristics(
        vendor = "ARM",
        renderer = renderer,
        glVersion = "OpenGL ES 3.2",
        glEsVersionCode = 0x00030002,
        maxTextureSize = 8192,
        isSoftwareRenderer = isSoftware,
        eglAvailable = eglAvailable,
        syntheticGpuDrawMs = 1.4f,
        renderingEfficiencyScore = if (isSoftware) 35 else 95
    )

    private fun sampleCodecs(
        hwAvcEnc: Boolean = true,
        hwAvcDec: Boolean = true,
        hwAacEnc: Boolean = true,
        surfaceInput: Boolean = true
    ) = CodecEngineInventory(
        preferredAvcEncoderName = if (hwAvcEnc) "c2.exynos.h264.encoder" else "c2.android.avc.encoder",
        isAvcEncoderHardware = hwAvcEnc,
        supportsAvcSurfaceInput = surfaceInput,
        preferredAvcDecoderName = if (hwAvcDec) "c2.exynos.h264.decoder" else "c2.android.avc.decoder",
        isAvcDecoderHardware = hwAvcDec,
        preferredAacEncoderName = if (hwAacEnc) "c2.vendor.aac.encoder" else "c2.android.aac.encoder",
        isAacEncoderHardware = hwAacEnc,
        preferredAacDecoderName = "c2.android.aac.decoder",
        isAacDecoderHardware = false,
        identifiedAvcEncoderCount = 2,
        identifiedAvcDecoderCount = 2
    )

    private fun sampleMetrics(
        surfaceTransferMs: Float = 2.5f,
        freshAllocMs: Float = 0.2f,
        reuseMs: Float = 0.05f,
        jitterMs: Float = 1.5f,
        totalRamMb: Long = 8192L,
        isLowRam: Boolean = false,
        cores: Int = 8
    ) = PipelineMetrics(
        surfaceTransferMs = surfaceTransferMs,
        bufferAllocFreshMs = freshAllocMs,
        bufferReuseMs = reuseMs,
        schedulingJitterMs = jitterMs,
        totalRamMb = totalRamMb,
        availableRamMb = totalRamMb / 2L,
        isLowRamDevice = isLowRam,
        cpuCoreCount = cores,
        overallEfficiencyScore = 90
    )

    private fun sampleProfile(
        version: Int = DeviceHardwareProfile.CURRENT_PROFILE_VERSION,
        fingerprint: DeviceFingerprint = sampleFingerprint()
    ) = DeviceHardwareProfile(
        profileVersion = version,
        initializedAtMillis = 1_700_000_000_000L,
        fingerprint = fingerprint,
        gpu = sampleGpu(),
        codecs = sampleCodecs(),
        metrics = sampleMetrics(),
        bottlenecks = emptyList(),
        selectedPipeline = ExportPipelineType.HARDWARE_SURFACE_AVC,
        preferBufferReusePool = true,
        preferHardwareAvcEncoder = true
    )

    @Test
    fun repository_saveAndLoadProfile_roundTripsAtomicallyWithoutTempFile() {
        val original = sampleProfile()
        assertTrue(repository.saveProfile(original))

        val profileFile = File(tempDir, HardwareProfileRepository.PROFILE_FILENAME)
        val tempFile = File(tempDir, "${HardwareProfileRepository.PROFILE_FILENAME}.tmp")
        assertTrue(profileFile.exists())
        assertFalse(tempFile.exists())

        val loaded = repository.loadProfile()
        assertEquals(original, loaded)
    }

    @Test
    fun repository_versionMismatch_returnsNullSafely() {
        val outdated = sampleProfile(version = DeviceHardwareProfile.CURRENT_PROFILE_VERSION + 99)
        assertTrue(repository.saveProfile(outdated))
        assertNull(repository.loadProfile())
    }

    @Test
    fun repository_corruptedOrBlankJson_returnsNullSafely() {
        val profileFile = File(tempDir, HardwareProfileRepository.PROFILE_FILENAME)
        profileFile.writeText("{corrupted-json")
        assertNull(repository.loadProfile())

        profileFile.writeText("   ")
        assertNull(repository.loadProfile())
    }

    @Test
    fun repository_checkpointSaveLoadAndClear() {
        assertNull(repository.loadCheckpoint())

        val checkpoint = InitializationCheckpoint(
            stage = InitializationStage.SURFACE_TRANSFER,
            progress = 0.66f,
            message = "Measuring surface transfer",
            inProgress = true,
            updatedAtMillis = 1_700_000_001_000L,
            fingerprint = sampleFingerprint(),
            gpu = sampleGpu(),
            codecs = sampleCodecs()
        )
        assertTrue(repository.saveCheckpoint(checkpoint))
        assertEquals(checkpoint, repository.loadCheckpoint())

        val tmpFile = File(tempDir, "${HardwareProfileRepository.CHECKPOINT_FILENAME}.tmp")
        assertFalse(tmpFile.exists())

        repository.clearCheckpoint()
        assertNull(repository.loadCheckpoint())
    }

    @Test
    fun isProfileValid_sameDeviceAndOs_remainsValid() {
        val fp = sampleFingerprint()
        val profile = sampleProfile(fingerprint = fp)

        // Identical device/OS (app restart, device reboot, project switch, export setting change)
        assertTrue(
            HardwareProfileRepository.isProfileValid(
                profile = profile,
                current = fp.copy(glRenderer = "", glVersion = "")
            )
        )
        assertTrue(
            HardwareProfileRepository.isProfileValid(
                profile = profile,
                current = fp,
                currentGlRenderer = fp.glRenderer,
                currentGlVersion = fp.glVersion
            )
        )
    }

    @Test
    fun isProfileValid_invalidatesOnDeviceOrOsOrGlChanges() {
        val fp = sampleFingerprint()
        val profile = sampleProfile(fingerprint = fp)

        assertFalse(HardwareProfileRepository.isProfileValid(null, fp))
        assertFalse(HardwareProfileRepository.isProfileValid(sampleProfile(version = 0), fp))
        assertFalse(HardwareProfileRepository.isProfileValid(profile, fp.copy(sdkInt = 35)))
        assertFalse(HardwareProfileRepository.isProfileValid(profile, fp.copy(buildFingerprint = "other/build")))
        assertFalse(HardwareProfileRepository.isProfileValid(profile, fp.copy(hardware = "shiba")))
        assertFalse(HardwareProfileRepository.isProfileValid(profile, fp.copy(board = "gs201")))
        assertFalse(HardwareProfileRepository.isProfileValid(profile, fp.copy(model = "Pixel 9")))
        assertFalse(
            HardwareProfileRepository.isProfileValid(
                profile = profile,
                current = fp,
                currentGlRenderer = "Adreno (TM) 750"
            )
        )
        assertFalse(
            HardwareProfileRepository.isProfileValid(
                profile = profile,
                current = fp,
                currentGlVersion = "OpenGL ES 3.2 v1.r49p0"
            )
        )
    }

    @Test
    fun isSoftwareGlRenderer_distinguishesHardwareFromSoftware() {
        assertTrue(HardwarePerformanceAnalyzer.isSoftwareGlRenderer("SwiftShader"))
        assertTrue(HardwarePerformanceAnalyzer.isSoftwareGlRenderer("llvmpipe (LLVM 15.0.7)"))
        assertTrue(HardwarePerformanceAnalyzer.isSoftwareGlRenderer("Android Emulator OpenGL ES Translator"))
        assertTrue(HardwarePerformanceAnalyzer.isSoftwareGlRenderer(""))
        assertTrue(HardwarePerformanceAnalyzer.isSoftwareGlRenderer("Unavailable"))

        assertFalse(HardwarePerformanceAnalyzer.isSoftwareGlRenderer("Adreno (TM) 740"))
        assertFalse(HardwarePerformanceAnalyzer.isSoftwareGlRenderer("Mali-G715-Immortalis MC11"))
        assertFalse(HardwarePerformanceAnalyzer.isSoftwareGlRenderer("PowerVR Rogue GE8320"))
    }

    @Test
    fun selectOptimalPipeline_routesStrictlyByHardwareCapability() {
        // Hardware AVC + surface input -> HARDWARE_SURFACE_AVC
        assertEquals(
            ExportPipelineType.HARDWARE_SURFACE_AVC,
            HardwarePerformanceAnalyzer.selectOptimalPipeline(
                gpu = sampleGpu(),
                codecs = sampleCodecs(hwAvcEnc = true, surfaceInput = true),
                metrics = sampleMetrics(surfaceTransferMs = 3.0f)
            )
        )

        // Software AVC + surface input + fast transfer -> SOFTWARE_SURFACE_AVC
        assertEquals(
            ExportPipelineType.SOFTWARE_SURFACE_AVC,
            HardwarePerformanceAnalyzer.selectOptimalPipeline(
                gpu = sampleGpu(),
                codecs = sampleCodecs(hwAvcEnc = false, surfaceInput = true),
                metrics = sampleMetrics(surfaceTransferMs = 6.0f)
            )
        )

        // No surface input -> NATIVE_BYTEBUFFER_AVC
        assertEquals(
            ExportPipelineType.NATIVE_BYTEBUFFER_AVC,
            HardwarePerformanceAnalyzer.selectOptimalPipeline(
                gpu = sampleGpu(),
                codecs = sampleCodecs(hwAvcEnc = true, surfaceInput = false),
                metrics = sampleMetrics(surfaceTransferMs = 2.0f)
            )
        )

        // Slow surface transfer (> 16ms) with EGL available -> NATIVE_BYTEBUFFER_AVC
        assertEquals(
            ExportPipelineType.NATIVE_BYTEBUFFER_AVC,
            HardwarePerformanceAnalyzer.selectOptimalPipeline(
                gpu = sampleGpu(eglAvailable = true),
                codecs = sampleCodecs(hwAvcEnc = false, surfaceInput = true),
                metrics = sampleMetrics(surfaceTransferMs = 18.5f)
            )
        )
    }

    @Test
    fun analyzeBottlenecks_reportsDetectedConstraintsCleanly() {
        val noIssues = HardwarePerformanceAnalyzer.analyzeBottlenecks(
            gpu = sampleGpu(isSoftware = false),
            codecs = sampleCodecs(hwAvcEnc = true, hwAvcDec = true, hwAacEnc = true, surfaceInput = true),
            metrics = sampleMetrics(
                surfaceTransferMs = 2.0f,
                freshAllocMs = 0.1f,
                reuseMs = 0.05f,
                jitterMs = 1.0f,
                totalRamMb = 8192L,
                isLowRam = false,
                cores = 8
            )
        )
        assertTrue(noIssues.isEmpty())

        val constrained = HardwarePerformanceAnalyzer.analyzeBottlenecks(
            gpu = sampleGpu(renderer = "SwiftShader", isSoftware = true),
            codecs = sampleCodecs(hwAvcEnc = false, hwAvcDec = false, hwAacEnc = false, surfaceInput = false),
            metrics = sampleMetrics(
                surfaceTransferMs = 14.0f,
                freshAllocMs = 1.5f,
                reuseMs = 0.1f,
                jitterMs = 18.0f,
                totalRamMb = 2048L,
                isLowRam = true,
                cores = 2
            )
        )
        assertTrue(constrained.contains(PipelineBottleneck.SOFTWARE_GPU_RENDERER))
        assertTrue(constrained.contains(PipelineBottleneck.NO_HARDWARE_AVC_ENCODER))
        assertTrue(constrained.contains(PipelineBottleneck.NO_HARDWARE_AVC_DECODER))
        assertTrue(constrained.contains(PipelineBottleneck.NO_HARDWARE_AAC_ENCODER))
        assertTrue(constrained.contains(PipelineBottleneck.NO_SURFACE_INPUT_SUPPORT))
        assertTrue(constrained.contains(PipelineBottleneck.SLOW_SURFACE_TRANSFER))
        assertTrue(constrained.contains(PipelineBottleneck.HIGH_BUFFER_ALLOC_OVERHEAD))
        assertTrue(constrained.contains(PipelineBottleneck.LOW_MEMORY_DEVICE))
        assertTrue(constrained.contains(PipelineBottleneck.LOW_CPU_CORE_COUNT))
        assertTrue(constrained.contains(PipelineBottleneck.HIGH_SCHEDULING_JITTER))
    }

    @Test
    fun resolveExportDimensions_preservesAspectAndReturnsEvenSizes() {
        val defaultConfig = ProjectExportConfig()

        val (pw, ph) = ProjectMediaExporter.resolveExportDimensions(9f / 16f, defaultConfig)
        assertEquals(0, pw % 2)
        assertEquals(0, ph % 2)
        assertTrue(ph > pw)
        val portraitRatio = pw.toFloat() / ph.toFloat()
        assertEquals(9f / 16f, portraitRatio, 0.02f)

        val (lw, lh) = ProjectMediaExporter.resolveExportDimensions(16f / 9f, defaultConfig)
        assertEquals(0, lw % 2)
        assertEquals(0, lh % 2)
        assertTrue(lw > lh)
        val landscapeRatio = lw.toFloat() / lh.toFloat()
        assertEquals(16f / 9f, landscapeRatio, 0.02f)
        assertNotNull(ProjectMediaExporter.formatFileSize(1024L * 1024L))
    }
}
