package com.example.core.model

import com.example.core.depth.DepthEffectData
import com.example.core.effects.UnifiedEffectData
import com.example.core.emboss.EmbossEffectData
import kotlinx.serialization.Serializable

@Serializable
enum class ThemeMode(val label: String) {
    DARK("Dark"),
    LIGHT("Light"),
    SYSTEM("System Default")
}

@Serializable
enum class AspectRatioPreset(val label: String, val ratio: Float) {
    ORIGINAL("Original", 9f / 16f),
    RATIO_9_16("9:16", 9f / 16f),
    RATIO_1_1("1:1", 1f),
    RATIO_16_9("16:9", 16f / 9f),
    RATIO_4_5("4:5", 4f / 5f),
    RATIO_5_8("5.8", 9f / 19.5f),
    RATIO_3_4("3:4", 3f / 4f),
    RATIO_4_3("4:3", 4f / 3f),
    CUSTOM("Custom", 9f / 16f)
}

@Serializable
enum class ExportResolution(val label: String, val bitrateScale: Float) {
    RES_720P("720p", 0.55f),
    RES_1080P("1080p", 1.0f),
    RES_1440P("1440p", 1.4f),
    RES_2160P("2160p", 1.8f)
}

@Serializable
enum class ExportFormatOption(val label: String, val historyFormat: String) {
    MP4("MP4", "MP4")
}

@Serializable
data class ProjectExportConfig(
    val widthPx: Int = DEFAULT_WIDTH_PX,
    val heightPx: Int = DEFAULT_HEIGHT_PX,
    val frameRate: Int = DEFAULT_FRAME_RATE,
    val videoBitrateMbps: Float = DEFAULT_VIDEO_BITRATE_MBPS,
    val keyframeIntervalSec: Int = DEFAULT_KEYFRAME_INTERVAL_SEC,
    val bitrateMode: String = DEFAULT_BITRATE_MODE,
    val colorDepth: String = DEFAULT_COLOR_DEPTH,
    val colorStandard: String = DEFAULT_COLOR_STANDARD,
    val colorRange: String = DEFAULT_COLOR_RANGE,
    val chromaSubsampling: String = DEFAULT_CHROMA_SUBSAMPLING,
    val container: String = DEFAULT_CONTAINER,
    val audioCodec: String = DEFAULT_AUDIO_CODEC,
    val audioBitrateKbps: Int = DEFAULT_AUDIO_BITRATE_KBPS,
    val sampleRateKhz: Int = DEFAULT_SAMPLE_RATE_KHZ,
    val audioChannels: String = DEFAULT_AUDIO_CHANNELS
) {
    val resolutionLabel: String get() = "$widthPx × $heightPx"
    val frameRateLabel: String get() = "$frameRate FPS"
    val keyframeIntervalLabel: String get() = "$keyframeIntervalSec sec"
    val videoBitrateLabel: String
        get() = if (videoBitrateMbps % 1f == 0f) {
            "${videoBitrateMbps.toInt()} Mbps"
        } else {
            "%.1f Mbps".format(java.util.Locale.US, videoBitrateMbps)
        }
    val audioBitrateLabel: String get() = "$audioBitrateKbps kbps"
    val sampleRateLabel: String get() = "$sampleRateKhz kHz"

    fun normalizedAudio(): ProjectExportConfig = copy(
        frameRate = DEFAULT_FRAME_RATE,
        keyframeIntervalSec = DEFAULT_KEYFRAME_INTERVAL_SEC,
        bitrateMode = DEFAULT_BITRATE_MODE,
        colorDepth = DEFAULT_COLOR_DEPTH,
        colorStandard = DEFAULT_COLOR_STANDARD,
        colorRange = DEFAULT_COLOR_RANGE,
        chromaSubsampling = DEFAULT_CHROMA_SUBSAMPLING,
        audioBitrateKbps = DEFAULT_AUDIO_BITRATE_KBPS,
        sampleRateKhz = DEFAULT_SAMPLE_RATE_KHZ,
        audioChannels = DEFAULT_AUDIO_CHANNELS
    )

    companion object {
        const val DEFAULT_WIDTH_PX = 1280
        const val DEFAULT_HEIGHT_PX = 720
        const val DEFAULT_FRAME_RATE = 25
        const val DEFAULT_VIDEO_BITRATE_MBPS = 5f
        const val DEFAULT_KEYFRAME_INTERVAL_SEC = 5
        const val DEFAULT_BITRATE_MODE = "VBR"
        const val DEFAULT_COLOR_DEPTH = "8-bit YUV420"
        const val DEFAULT_COLOR_STANDARD = "BT.709 (SDR)"
        const val DEFAULT_COLOR_RANGE = "Limited 16-235"
        const val DEFAULT_CHROMA_SUBSAMPLING = "YUV 4:2:0"
        const val DEFAULT_CONTAINER = "MP4"
        const val DEFAULT_AUDIO_CODEC = "AAC-LC"
        const val DEFAULT_AUDIO_BITRATE_KBPS = 96
        const val DEFAULT_SAMPLE_RATE_KHZ = 44
        const val DEFAULT_SAMPLE_RATE_HZ = 44_100
        const val DEFAULT_AUDIO_CHANNELS = "Stereo"

        fun fixed(): ProjectExportConfig = ProjectExportConfig(
            widthPx = DEFAULT_WIDTH_PX,
            heightPx = DEFAULT_HEIGHT_PX,
            frameRate = DEFAULT_FRAME_RATE,
            videoBitrateMbps = DEFAULT_VIDEO_BITRATE_MBPS,
            keyframeIntervalSec = DEFAULT_KEYFRAME_INTERVAL_SEC,
            bitrateMode = DEFAULT_BITRATE_MODE,
            colorDepth = DEFAULT_COLOR_DEPTH,
            colorStandard = DEFAULT_COLOR_STANDARD,
            colorRange = DEFAULT_COLOR_RANGE,
            chromaSubsampling = DEFAULT_CHROMA_SUBSAMPLING,
            container = DEFAULT_CONTAINER,
            audioCodec = DEFAULT_AUDIO_CODEC,
            audioBitrateKbps = DEFAULT_AUDIO_BITRATE_KBPS,
            sampleRateKhz = DEFAULT_SAMPLE_RATE_KHZ,
            audioChannels = DEFAULT_AUDIO_CHANNELS
        )
    }
}

enum class ProjectPanelMode {
    CREATE_PROJECT,
    EDITOR_EXPORT
}

@Serializable
enum class LayerType {
    VIDEO, PHOTO, TEXT, PNG, VECTOR, AUDIO, DRAWING
}

@Serializable
enum class CurvePreset(val label: String) {
    LINEAR("Linear"),
    EASE_IN("Ease In"),
    EASE_OUT("Ease Out"),
    EASE_IN_OUT("Ease In Out"),
    CUSTOM("Custom Curve")
}

@Serializable
enum class SpeedGraphPreset(val label: String) {
    CONSTANT("Constant Speed"),
    SPEED_UP("Speed Up"),
    SLOW_DOWN("Slow Down"),
    FAST_START("Fast Start"),
    SLOW_START("Slow Start"),
    FAST_MIDDLE("Fast Middle"),
    SLOW_MIDDLE("Slow Middle"),
    FAST_END("Fast End"),
    CUSTOM("Custom Speed Graph")
}

@Serializable
enum class InterpolationMode {
    LINE_CURVE,
    BEZIER_CURVE,
    BOUNCE_CURVE,
    STEP_CURVE,
    PRESET_STYLE_CURVE,
    SPEED_GRAPH
}

@Serializable
enum class KeyframeGraphTab(
    val label: String,
    val supportsSliderAndKeypoints: Boolean = true
) {
    LINE("Line", supportsSliderAndKeypoints = true),
    BEZIER("Bezier", supportsSliderAndKeypoints = true),
    BOUNCE("Bounce", supportsSliderAndKeypoints = true),
    STEP("Step", supportsSliderAndKeypoints = true),
    EASE_IN("Ease In", supportsSliderAndKeypoints = false),
    EASE_OUT("Ease Out", supportsSliderAndKeypoints = false),
    EASE_IN_OUT("Ease In Out", supportsSliderAndKeypoints = false),
    EASE_OUT_IN("Ease Out In", supportsSliderAndKeypoints = false),
    BACK_OUT("Back Out", supportsSliderAndKeypoints = false),
    BACK_IN_OUT("Back In Out", supportsSliderAndKeypoints = false),
    ELASTIC_OUT("Elastic Out", supportsSliderAndKeypoints = false),
    ELASTIC_IN("Elastic In", supportsSliderAndKeypoints = false),
    BOUNCE_IN("Bounce In", supportsSliderAndKeypoints = false),
    CUBIC("Cubic", supportsSliderAndKeypoints = false),
    CUBIC_IN("Cubic In", supportsSliderAndKeypoints = false),
    CUBIC_OUT("Cubic Out", supportsSliderAndKeypoints = false),
    QUART("Quart", supportsSliderAndKeypoints = false),
    QUART_IN("Quart In", supportsSliderAndKeypoints = false),
    QUART_OUT("Quart Out", supportsSliderAndKeypoints = false),
    CIRC("Circ", supportsSliderAndKeypoints = false),
    CIRC_IN("Circ In", supportsSliderAndKeypoints = false),
    CIRC_OUT("Circ Out", supportsSliderAndKeypoints = false),
    BACK_IN("Back In", supportsSliderAndKeypoints = false),
    STUTTER_1("Stutter 1", supportsSliderAndKeypoints = false),
    STUTTER_2("Stutter 2", supportsSliderAndKeypoints = false),
    STUTTER_3("Stutter 3", supportsSliderAndKeypoints = false),
    DAMP_1("Damp 1", supportsSliderAndKeypoints = false),
    DAMP_2("Damp 2", supportsSliderAndKeypoints = false),
    DAMP_3("Damp 3", supportsSliderAndKeypoints = false),
    DAMP_4("Damp 4", supportsSliderAndKeypoints = false),
    DAMP_5("Damp 5", supportsSliderAndKeypoints = false),
    DAMP_6("Damp 6", supportsSliderAndKeypoints = false)
}

@Serializable
data class TransformState(
    val positionX: Float = 0f,
    val positionY: Float = 0f,
    val positionZ: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val rotationDeg: Float = 0f,
    val rotationXDeg: Float = 0f,
    val rotationYDeg: Float = 0f,
    val anchorX: Float = 0.5f,
    val anchorY: Float = 0.5f,
    val opacity: Float = 1f,
    val flipX: Boolean = false,
    val flipY: Boolean = false
)

enum class TransformToolTab(val label: String) {
    MOVE("Move"),
    ROTATE("Rotate"),
    SCALE("Scale")
}

enum class TransformMoveAxis { XY, Z }

enum class TransformRotationAxis(val label: String) {
    X("X"),
    Y("Y"),
    Z("Z")
}

enum class ChangedProperty {
    POSITION, SCALE, ROTATION, OPACITY, FLIP, ALL
}

enum class TransformSource {
    ONE_FINGER_DRAG,
    TWO_FINGER_PINCH_ROTATE,
    OPACITY_PANEL,
    TRANSFORM_PANEL,
    FLIP_CONTROL,
    PLAYBACK_EVAL,
    SCRUB_EVAL,
    MANUAL_KEYFRAME,
    RESET
}

data class GestureSession(
    val objectId: String,
    val timestampUs: Long,
    val pointerCount: Int,
    val isActive: Boolean,
    val changedProperties: Set<ChangedProperty> = emptySet(),
    val source: TransformSource = TransformSource.ONE_FINGER_DRAG
)

@Serializable
data class BezierControlPoint(
    val x: Float,
    val y: Float
)

@Serializable
data class BezierCurveData(
    val controlPoint1: BezierControlPoint = BezierControlPoint(0.25f, 0.25f),
    val controlPoint2: BezierControlPoint = BezierControlPoint(0.75f, 0.75f)
)

@Serializable
data class SpeedGraphPoint(
    val id: String,
    val x: Float,
    val speed: Float = 1.0f
)

@Serializable
data class SpeedGraphData(
    val points: List<SpeedGraphPoint> = emptyList(),
    val maxSpeed: Float = 3.0f,
    val preset: SpeedGraphPreset = SpeedGraphPreset.CONSTANT
)

@Serializable
data class BounceCurveData(
    val handleX: Float = 0.25f,
    val handleY: Float = 0.25f
)

@Serializable
data class StepCurveData(
    val stepCount: Int = 4,
    val rampSmoothness: Float = 0.0f,
    val strength: Float = 1.0f
)

@Serializable
data class GraphKeyframePoint(
    val id: String,
    val x: Float,
    val y: Float
)

@Serializable
data class LineCurveData(
    val point1: BezierControlPoint = BezierControlPoint(0f, 0.5f),
    val point2: BezierControlPoint = BezierControlPoint(1f, 0.5f)
)

@Serializable
data class PresetStyleCurveData(
    val style: KeyframeGraphTab = KeyframeGraphTab.EASE_IN,
    val handleX: Float = 0.55f,
    val handleY: Float = 0.18f
)

@Serializable
data class InterpolationSettings(
    val mode: InterpolationMode = InterpolationMode.BEZIER_CURVE,
    val curvePreset: CurvePreset = CurvePreset.LINEAR,
    val curve: BezierCurveData = BezierCurveData(
        BezierControlPoint(0.25f, 0.25f),
        BezierControlPoint(0.75f, 0.75f)
    ),
    val lineCurve: LineCurveData = LineCurveData(),
    val bounceCurve: BounceCurveData = BounceCurveData(),
    val stepCurve: StepCurveData = StepCurveData(),
    val presetCurve: PresetStyleCurveData = PresetStyleCurveData(),
    val presetStyleHandles: Map<KeyframeGraphTab, BezierControlPoint> = emptyMap(),
    val linePoints: List<GraphKeyframePoint> = emptyList(),
    val bezierPoints: List<GraphKeyframePoint> = emptyList(),
    val bouncePoints: List<GraphKeyframePoint> = emptyList(),
    val stepPoints: List<GraphKeyframePoint> = emptyList(),
    val customPoints: List<GraphKeyframePoint> = emptyList(),
    val speedGraph: SpeedGraphData = SpeedGraphData()
)

@Serializable
data class SegmentInterpolationData(
    val startKeyframeId: String,
    val endKeyframeId: String,
    val curve: BezierCurveData,
    val preset: CurvePreset
)

@Serializable
data class SpeedGraphSegment(
    val startKeyframeId: String,
    val endKeyframeId: String,
    val speedGraph: SpeedGraphData
)

data class CurveEvaluationResult(
    val normalizedTime: Float,
    val solvedU: Float,
    val progress: Float
)

data class SpeedGraphEvaluationResult(
    val normalizedTime: Float,
    val instantSpeed: Float,
    val cumulativeProgress: Float
)

@Serializable
data class KeyframeData(
    val id: String,
    val objectId: String,
    val timestampUs: Long,
    val transform: TransformState,
    val interpolation: InterpolationSettings = InterpolationSettings(),
    val isAutomatic: Boolean = false
)

@Serializable
data class KeyframeTrack(
    val objectId: String,
    val keyframes: List<KeyframeData> = emptyList()
)

data class TimelinePosition(
    val timestampUs: Long
) {
    val millis: Long get() = timestampUs / 1000L
    val seconds: Float get() = timestampUs / 1_000_000f

    companion object {
        const val ONE_SECOND_US = 1_000_000L
        fun fromMillis(ms: Long) = TimelinePosition(ms * 1000L)
        fun fromSeconds(sec: Float) = TimelinePosition((sec * 1_000_000f).toLong())
    }
}

data class PlaybackState(
    val isPlaying: Boolean = false,
    val currentTimeUs: Long = 0L,
    val durationUs: Long = 4_500_000L,
    val isLooping: Boolean = false
)

data class KeyframeRecordingState(
    val isRecordingSessionActive: Boolean = false,
    val activeObjectId: String? = null,
    val activeKeyframeId: String? = null,
    val lastAutoCreatedTimestampUs: Long? = null
)

@Serializable
data class FilterSettings(
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val saturation: Float = 1f,
    val warmth: Float = 0f,
    val coolness: Float = 0f,
    val blur: Float = 0f,
    val sharpen: Float = 0f,
    val blackAndWhite: Boolean = false
)

@Serializable
data class CropSettings(
    val preset: String = "Free",
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f,
    val quarterTurns: Int = 0,
    val feather: Float = 0f,
    val featherOuter: Boolean = true,
    val hideInnerMask: Boolean = false,
    val hideOuterMask: Boolean = false
)

@Serializable
enum class TextAnimationType(val label: String) {
    NONE("None"),
    FADE_IN("Fade In"),
    SLIDE("Slide"),
    POP("Pop")
}

@Serializable
enum class TextCaseMode { UPPER, TITLE, LOWER }

@Serializable
enum class TextAlignMode { START, CENTER, END }

@Serializable
data class TextStyleSettings(
    val text: String = "Hello S5",
    val fontName: String = "Bebas Neue",
    val colorArgb: Long = 0xFFFFFFFF,
    val fontSizeSp: Float = 36f,
    val lineSpacing: Float = 0f,
    val letterSpacing: Float = 0f,
    val isBold: Boolean = true,
    val isItalic: Boolean = false,
    val isUnderline: Boolean = false,
    val hasShadow: Boolean = true,
    val caseMode: TextCaseMode = TextCaseMode.UPPER,
    val alignMode: TextAlignMode = TextAlignMode.CENTER,
    val animation: TextAnimationType = TextAnimationType.NONE
)

@Serializable
data class NoiseGateFx(
    val enabled: Boolean = false,
    val mix: Float = 100f,
    val thresholdDb: Float = -50f,
    val attackMs: Float = 5f,
    val holdMs: Float = 50f,
    val releaseMs: Float = 100f,
    val rangeDb: Float = 80f
)

@Serializable
data class FilterPassFx(
    val enabled: Boolean = false,
    val mix: Float = 100f,
    val cutoffHz: Float = 5000f,
    val resonance: Float = 0.71f,
    val slope24Db: Boolean = false
)

@Serializable
data class ReverbFx(
    val enabled: Boolean = false,
    val mix: Float = 81f,
    val roomSize: Float = 50f,
    val decayTimeSec: Float = 1.6f,
    val damping: Float = 50f,
    val wet: Float = 30f,
    val dry: Float = 100f,
    val width: Float = 100f,
    val preDelayMs: Float = 0f
)

@Serializable
data class EchoFx(
    val enabled: Boolean = false,
    val mix: Float = 60f,
    val timeMs: Float = 250f,
    val feedback: Float = 35f,
    val echoLevel: Float = 30f,
    val pingPong: Boolean = false,
    val lowCutHz: Float = 80f
)

@Serializable
data class HallFx(
    val enabled: Boolean = false,
    val echo: Float = 55f,
    val reverberation: Float = 71f
)

@Serializable
data class AudioFxChain(
    val noiseGate: NoiseGateFx = NoiseGateFx(),
    val lowPass: FilterPassFx = FilterPassFx(cutoffHz = 5000f),
    val highPass: FilterPassFx = FilterPassFx(cutoffHz = 200f),
    val reverb: ReverbFx = ReverbFx(),
    val echo: EchoFx = EchoFx(),
    val hall: HallFx = HallFx()
)

@Serializable
data class AudioSettings(
    val volume: Float = 1.0f,
    val isMuted: Boolean = false,
    val fadeInSec: Float = 0f,
    val fadeOutSec: Float = 0f,
    val keepPitch: Boolean = true,
    val pitchSemitones: Float = 0f,
    val eqBandsDb: List<Float> = List(10) { 0f },
    val fxChain: AudioFxChain = AudioFxChain()
)

@Serializable
data class MaskStrokePoint(val x: Float, val y: Float)

@Serializable
data class MaskStroke(
    val points: List<MaskStrokePoint>,
    val brushSize: Float = 68f,
    val opacity: Float = 1.0f,
    val hardness: Float = 0.53f,
    val smoothing: Float = 0f,
    val isRestore: Boolean = false
)

@Serializable
data class EraserMaskData(
    val enabled: Boolean = false,
    val inverted: Boolean = false,
    val strokes: List<MaskStroke> = emptyList(),
    val colorEraseArgb: Long? = null,
    val colorEraseTolerance: Float = 0.22f
)

@Serializable
enum class LayerMaskShape(val label: String) {
    NONE("None"),
    SPLIT("Split"),
    MIRROR("Mirror"),
    ROUND_SQUARE("Rectangle"),
    CIRCLE("Circle");

    val supportsBorder: Boolean
        get() = this == ROUND_SQUARE || this == CIRCLE

    val supportsAutoFit: Boolean
        get() = this == ROUND_SQUARE || this == CIRCLE
}

@Serializable
data class LayerMaskItem(
    val shape: LayerMaskShape = LayerMaskShape.NONE,
    val centerX: Float = 0.5f,
    val centerY: Float = 0.5f,
    val widthFrac: Float = 0.56f,
    val heightFrac: Float = 0.56f,
    val rotationDeg: Float = 0f,
    val cornerRadiusFrac: Float = 0.14f,
    val circleSquashX: Float = 1.0f,
    val circleSquashY: Float = 1.0f,
    val feather: Float = 0f,
    val inverted: Boolean = false,
    val borderWidth: Float = 0f,
    val borderColorArgb: Long = 0xFFFFFFFFL
)

@Serializable
data class LayerMaskData(
    val shape: LayerMaskShape = LayerMaskShape.NONE,
    val centerX: Float = 0.5f,
    val centerY: Float = 0.5f,
    val widthFrac: Float = 0.56f,
    val heightFrac: Float = 0.56f,
    val rotationDeg: Float = 0f,
    val cornerRadiusFrac: Float = 0.14f,
    val circleSquashX: Float = 1.0f,
    val circleSquashY: Float = 1.0f,
    val feather: Float = 0f,
    val inverted: Boolean = false,
    val borderWidth: Float = 0f,
    val borderColorArgb: Long = 0xFFFFFFFFL,
    val autoFittedShapes: Set<LayerMaskShape> = emptySet(),
    val stackedMasks: List<LayerMaskItem> = emptyList(),
    val hasPendingMask: Boolean = false
) {
    fun toMaskItem(): LayerMaskItem = LayerMaskItem(
        shape = shape,
        centerX = centerX,
        centerY = centerY,
        widthFrac = widthFrac,
        heightFrac = heightFrac,
        rotationDeg = rotationDeg,
        cornerRadiusFrac = cornerRadiusFrac,
        circleSquashX = circleSquashX,
        circleSquashY = circleSquashY,
        feather = feather,
        inverted = inverted,
        borderWidth = borderWidth,
        borderColorArgb = borderColorArgb
    )

    fun withActiveItem(item: LayerMaskItem, pending: Boolean = hasPendingMask): LayerMaskData = copy(
        shape = item.shape,
        centerX = item.centerX,
        centerY = item.centerY,
        widthFrac = item.widthFrac,
        heightFrac = item.heightFrac,
        rotationDeg = item.rotationDeg,
        cornerRadiusFrac = item.cornerRadiusFrac,
        circleSquashX = item.circleSquashX,
        circleSquashY = item.circleSquashY,
        feather = item.feather,
        inverted = item.inverted,
        borderWidth = item.borderWidth,
        borderColorArgb = item.borderColorArgb,
        hasPendingMask = pending
    )

    /**
     * Returns all already-saved (committed) masks in sequential order.
     * Automatically migrates legacy single-mask projects where [stackedMasks] is empty.
     */
    fun committedMasks(): List<LayerMaskItem> {
        val validStack = stackedMasks.filter { it.shape != LayerMaskShape.NONE }
        if (validStack.isNotEmpty()) return validStack
        if (!hasPendingMask && shape != LayerMaskShape.NONE) {
            return listOf(toMaskItem())
        }
        return emptyList()
    }

    /**
     * True whenever any mask shape is active (both newly selected pending masks AND
     * already-committed masks being revisited for re-adjustment).
     */
    fun canAdjustActiveMask(): Boolean = shape != LayerMaskShape.NONE

    /**
     * When editing an already-committed mask (`hasPendingMask == false`), syncs its
     * live adjustments into [stackedMasks] in-place without disturbing stack order.
     */
    fun withCommittedSynced(): LayerMaskData {
        val committed = committedMasks()
        if (hasPendingMask || shape == LayerMaskShape.NONE) {
            return copy(stackedMasks = committed)
        }
        val activeItem = toMaskItem()
        val idx = committed.indexOfFirst { it.shape == shape }
        val updated = if (idx >= 0) {
            committed.toMutableList().apply { set(idx, activeItem) }
        } else {
            committed + activeItem
        }
        return copy(stackedMasks = updated)
    }

    /**
     * Prepares persisted [LayerMaskData] for opening the Mask panel:
     * all previously saved masks are restored in [stackedMasks] with `hasPendingMask = false`
     * and the last saved mask focused so its controller is immediately ready for tweaks.
     */
    fun onOpenMaskPanel(): LayerMaskData {
        val committed = committedMasks()
        val last = committed.lastOrNull() ?: defaultItemFor(LayerMaskShape.NONE)
        return copy(
            stackedMasks = committed,
            hasPendingMask = false
        ).withActiveItem(last, pending = false)
    }

    /**
     * Commits the pending mask (if any) onto [stackedMasks] on Save (✓).
     */
    fun commitPending(): LayerMaskData {
        val synced = withCommittedSynced()
        val committed = synced.committedMasks()
        val nextStack = if (synced.hasPendingMask && synced.shape != LayerMaskShape.NONE && committed.none { it.shape == synced.shape }) {
            committed + synced.toMaskItem()
        } else {
            committed
        }
        val focus = nextStack.lastOrNull() ?: defaultItemFor(LayerMaskShape.NONE)
        return synced.copy(
            stackedMasks = nextStack,
            hasPendingMask = false
        ).withActiveItem(focus, pending = false)
    }

    /**
     * Returns all active masks in exact sequential application order:
     * all committed (saved) masks first, followed by the live pending preview mask (if any).
     */
    fun effectiveMasks(): List<LayerMaskData> {
        val synced = withCommittedSynced()
        val committed = synced.committedMasks()
        val combined = if (synced.hasPendingMask && synced.shape != LayerMaskShape.NONE && committed.none { it.shape == synced.shape }) {
            committed + synced.toMaskItem()
        } else {
            committed
        }
        return combined.map { item ->
            LayerMaskData(
                shape = item.shape,
                centerX = item.centerX,
                centerY = item.centerY,
                widthFrac = item.widthFrac,
                heightFrac = item.heightFrac,
                rotationDeg = item.rotationDeg,
                cornerRadiusFrac = item.cornerRadiusFrac,
                circleSquashX = item.circleSquashX,
                circleSquashY = item.circleSquashY,
                feather = item.feather,
                inverted = item.inverted,
                borderWidth = item.borderWidth,
                borderColorArgb = item.borderColorArgb
            )
        }
    }

    fun hasActiveMasks(): Boolean = effectiveMasks().isNotEmpty()

    fun isShapeCommitted(target: LayerMaskShape): Boolean =
        target != LayerMaskShape.NONE && committedMasks().any { it.shape == target }

    fun isShapeApplied(target: LayerMaskShape): Boolean =
        target != LayerMaskShape.NONE && (
            isShapeCommitted(target) || (hasPendingMask && shape == target)
        )

    fun appliedMaskCount(): Int = effectiveMasks().size

    companion object {
        fun defaultItemFor(shape: LayerMaskShape): LayerMaskItem = when (shape) {
            LayerMaskShape.SPLIT -> LayerMaskItem(
                shape = LayerMaskShape.SPLIT,
                centerX = 0.5f,
                centerY = 0.5f,
                rotationDeg = 0f,
                feather = 0f,
                inverted = false
            )
            LayerMaskShape.MIRROR -> LayerMaskItem(
                shape = LayerMaskShape.MIRROR,
                centerX = 0.5f,
                centerY = 0.5f,
                heightFrac = 0.42f,
                rotationDeg = 0f,
                feather = 0f,
                inverted = false
            )
            LayerMaskShape.CIRCLE -> LayerMaskItem(
                shape = LayerMaskShape.CIRCLE,
                centerX = 0.5f,
                centerY = 0.5f,
                widthFrac = 0.56f,
                heightFrac = 0.56f,
                circleSquashX = 1.0f,
                circleSquashY = 1.0f,
                rotationDeg = 0f,
                feather = 0f,
                inverted = false
            )
            LayerMaskShape.ROUND_SQUARE -> LayerMaskItem(
                shape = LayerMaskShape.ROUND_SQUARE,
                centerX = 0.5f,
                centerY = 0.5f,
                widthFrac = 0.56f,
                heightFrac = 0.56f,
                rotationDeg = 0f,
                cornerRadiusFrac = 0.14f,
                feather = 0f,
                inverted = false
            )
            LayerMaskShape.NONE -> LayerMaskItem(shape = LayerMaskShape.NONE)
        }
    }
}

@Serializable
enum class ShadowToolTab(val label: String) {
    STROKE("Stroke"),
    BORDER("Border"),
    SHADOW("Shadow")
}

@Serializable
enum class EffectPlacement(val label: String) {
    INSIDE("INSIDE"),
    CENTER("CENTER"),
    OUTSIDE("OUTSIDE")
}

@Serializable
enum class StrokeCornerStyle(val label: String) {
    MITER("Miter"),
    ROUND("Round"),
    BEVEL("Bevel")
}

@Serializable
data class StrokeEffectData(
    val enabled: Boolean = false,
    val placement: EffectPlacement = EffectPlacement.CENTER,
    val colorArgb: Long = 0xFF000000,
    val size: Float = 4.0f,
    val cornerStyle: StrokeCornerStyle = StrokeCornerStyle.MITER
)

@Serializable
data class BorderEffectData(
    val enabled: Boolean = false,
    val placement: EffectPlacement = EffectPlacement.CENTER,
    val colorArgb: Long = 0xFF000000,
    val size: Float = 6.0f
)

@Serializable
data class ShadowEffectData(
    val enabled: Boolean = false,
    val placement: EffectPlacement = EffectPlacement.OUTSIDE,
    val colorArgb: Long = 0xFF000000,
    val size: Float = 4.0f,
    val alpha: Float = 1.0f,
    val offsetX: Float = 3.0f,
    val offsetY: Float = 3.0f
)

@Serializable
data class LayerShadowBundle(
    val stroke: StrokeEffectData = StrokeEffectData(),
    val border: BorderEffectData = BorderEffectData(),
    val shadow: ShadowEffectData = ShadowEffectData()
)

@Serializable
enum class DrawingToolTab(val label: String) {
    BRUSH("Brush"),
    ERASER("Eraser"),
    FILL("Fill"),
    SETTINGS("Settings")
}

@Serializable
enum class DrawingEraseMode(val label: String) {
    PIXELS("Pixels"),
    WHOLE_STROKES("Whole strokes")
}

@Serializable
enum class DrawingPressureMode(val label: String) {
    OFF("Off"),
    STYLUS("Stylus"),
    SPEED("Speed")
}

@Serializable
enum class DrawingBrushType(val isDragShape: Boolean = false) {
    SOLID,
    DASHED,
    FREEHAND_ARROW,
    NEON_GLOW,
    MARKER,
    CRAYON,
    LINE_ARROW(true),
    DOUBLE_ARROW(true),
    CROSS_X(true),
    RECT_FILLED(true),
    OVAL_FILLED(true),
    RECT_OUTLINE(true),
    OVAL_OUTLINE(true),
    MOSAIC,
    BLUR,
    DIP_PEN;

    val isImageEffectBrush: Boolean
        get() = this == BLUR || this == MOSAIC
}

@Serializable
data class DrawingPoint(
    val x: Float,
    val y: Float,
    val pressure: Float = 1f,
    val timestampMs: Long = 0L
)

@Serializable
data class DrawingStroke(
    val id: String,
    val points: List<DrawingPoint>,
    val colorArgb: Long = 0xFFFF1A1AL,
    val sizePx: Float = 28f,
    val opacity: Float = 1f,
    val hardness: Float = 1f,
    val smoothing: Float = 0f,
    val pressureMode: DrawingPressureMode = DrawingPressureMode.OFF,
    val brushType: DrawingBrushType = DrawingBrushType.SOLID,
    val spacing: Float = 0f,
    val flow: Float = 1f,
    val grain: Float = 0f,
    val isEraser: Boolean = false,
    val isMaskCut: Boolean = false,
    val rotationDeg: Float = 0f
)

@Serializable
enum class DrawingRulerType(val label: String) {
    OFF("OFF"),
    STRAIGHT("Straight"),
    CIRCULAR("Circular"),
    ELLIPTICAL("Elliptical"),
    RADIAL("Radial")
}

@Serializable
data class DrawingRulerState(
    val type: DrawingRulerType = DrawingRulerType.OFF,
    val centerX: Float = 0.5f,
    val centerY: Float = 0.5f,
    val angleDeg: Float = 0f,
    val radiusNorm: Float = 0.22f,
    val ellipseRadiusX: Float = 0.17f,
    val ellipseRadiusY: Float = 0.30f,
    val radialRayCount: Int = 24
)

@Serializable
data class DrawingLayerData(
    val strokes: List<DrawingStroke> = emptyList(),
    val fillColorArgb: Long? = null
)

data class DrawingEditorState(
    val activeTab: DrawingToolTab = DrawingToolTab.BRUSH,
    val brushColorArgb: Long = 0xFFFF1A1AL,
    val brushSize: Float = 28f,
    val brushOpacity: Float = 1f,
    val brushHardness: Float = 1f,
    val brushSmoothing: Float = 0f,
    val savedNormalHardness: Float = 1f,
    val savedNormalSmoothing: Float = 0f,
    val pressureMode: DrawingPressureMode = DrawingPressureMode.OFF,
    val brushType: DrawingBrushType = DrawingBrushType.SOLID,
    val spacing: Float = 0f,
    val flow: Float = 1f,
    val grain: Float = 0f,
    val stabilizerConstant: Int = 0,
    val stabilizerFastStrokes: Int = 0,
    val ruler: DrawingRulerState = DrawingRulerState(),
    val eraserSize: Float = 64f,
    val eraseMode: DrawingEraseMode = DrawingEraseMode.PIXELS,
    val eraserHardness: Float = 1f,
    val eraserSmoothing: Float = 0f,
    val isMaskBrushActive: Boolean = false,
    val maskBrushOn: Boolean = true,
    val maskHardness: Float = 1f,
    val maskSmoothing: Float = 0f,
    val isMaskEyedropperActive: Boolean = false,
    val maskTargetLayerId: String? = null,
    val draftLayerEraserMask: EraserMaskData = EraserMaskData(),
    val isEyedropperActive: Boolean = false,
    val showScalePanel: Boolean = false,
    val showBrushLibrary: Boolean = false,
    val showAdvancedSettings: Boolean = false,
    val activeDrawingLayerId: String? = null,
    val draftData: DrawingLayerData = DrawingLayerData(),
    val undoStack: List<DrawingLayerData> = emptyList(),
    val redoStack: List<DrawingLayerData> = emptyList(),
    val maskStrokes: List<DrawingStroke> = emptyList(),
    val selectedStrokeId: String? = null
)

@Serializable
data class EditorLayer(
    val id: String,
    val name: String,
    val type: LayerType,
    val mediaUri: String? = null,
    val useDemoArt: Boolean = false,
    val startTimeUs: Long = 0L,
    val durationUs: Long = 4_500_000L,
    val trackIndex: Int = 0,
    val isBaseLayer: Boolean = false,
    val isLocked: Boolean = false,
    val isHidden: Boolean = false,
    val speedMultiplier: Float = 1.0f,
    val speedMode: ClipSpeedMode = ClipSpeedMode.SPEED,
    val speedCurve: ClipSpeedCurveData = ClipSpeedCurveData(),
    val activeSpeedPreset: ClipSpeedPreset = ClipSpeedPreset.NONE,
    val savedSpeedCurves: Map<ClipSpeedPreset, ClipSpeedCurveData> = emptyMap(),
    val speedCurveCategory: SpeedCurveCategory = SpeedCurveCategory.SPEED,
    val speedRateActivePreset: ClipSpeedPreset = ClipSpeedPreset.NONE,
    val speedRateCurve: ClipSpeedCurveData = ClipSpeedCurveData(),
    val timeRemapActivePreset: ClipSpeedPreset = ClipSpeedPreset.DIRECT,
    val timeRemapCurve: ClipSpeedCurveData? = null,
    val baseDurationUs: Long? = null,
    val fadeInSec: Float = 0f,
    val fadeOutSec: Float = 0f,
    val baseTransform: TransformState = TransformState(),
    val filter: FilterSettings = FilterSettings(),
    val crop: CropSettings = CropSettings(),
    val textStyle: TextStyleSettings? = null,
    val audio: AudioSettings = AudioSettings(),
    val eraserMask: EraserMaskData = EraserMaskData(),
    val mask: LayerMaskData = LayerMaskData(),
    val background: CanvasBackgroundSettings? = null,
    val shadowEffects: LayerShadowBundle = LayerShadowBundle(),
    val embossEffect: EmbossEffectData? = null,
    val depthEffect: DepthEffectData? = null,
    val unifiedEffect: UnifiedEffectData? = null,
    val drawingData: DrawingLayerData? = null,
    val accentColorHex: Long = 0xFF9CA3AF
) {
    val endTimeUs: Long get() = startTimeUs + durationUs

    /**
     * Resolves the layer's true 1.0x unscaled duration so applying/changing speed or
     * speed curves repeatedly never compounds drift.
     */
    fun resolveBaseDurationUs(): Long {
        baseDurationUs?.takeIf { it >= 50_000L }?.let { return it }
        val safeMult = speedMultiplier.takeIf { it.isFinite() && it > 0f } ?: 1f
        return (durationUs.toDouble() * safeMult.toDouble()).toLong().coerceAtLeast(50_000L)
    }
}

@Serializable
enum class ClipSpeedMode {
    SPEED,
    GRAPH,
    PINCH
}

@Serializable
enum class SpeedCurveCategory(val label: String) {
    SPEED("Speed"),
    TIME_REMAP("Time")
}

@Serializable
enum class ClipSpeedPreset(val label: String) {
    NONE("Normal"),
    MONTAGE("Montage"),
    HERO_TIME("Hero Time"),
    BULLET_TIME("Bullet Time"),
    JUMP_CUT("Jump Cut"),
    FAST_IN("Fast In"),
    FAST_OUT("Fast Out"),
    DIRECT("Direct"),
    REVERSE("Reverse"),
    SMOOTH_REVERSE("Smooth reverse"),
    BOOMERANG("Boomerang"),
    PING_PONG("Ping-pong"),
    REWIND("Rewind"),
    SPEED_RAMP("Speed ramp"),
    SLOW_DOWN("Slow down"),
    SPEED_UP("Speed up"),
    PULSE("Pulse"),
    TIME_BULLET_TIME("Bullet time"),
    IMPACT("Impact"),
    REPLAY("Replay"),
    FREEZE_FRAME("Freeze frame"),
    STUTTER("Stutter"),
    CUSTOM("Custom")
}

@Serializable
enum class TimeRemapControl {
    DURATION,
    REPEATS,
    SMOOTHNESS,
    TURN_POINT
}

@Serializable
data class ClipSpeedPoint(
    val id: String,
    val x: Float,
    val speed: Float = 1.0f,
    /** Normalized source frame position (0..1) when curve is in time-remap mode. */
    val frameProgress: Float? = null,
    /** Incoming cubic Bezier tangent offset relative to this point in graph coordinates. */
    val inTangentDx: Float = -0.08f,
    val inTangentDy: Float = 0f,
    /** Outgoing cubic Bezier tangent offset relative to this point in graph coordinates. */
    val outTangentDx: Float = 0.08f,
    val outTangentDy: Float = 0f,
    /** When true, dragging one tangent handle smoothly mirrors the opposite handle direction. */
    val tangentLinked: Boolean = true
)

@Serializable
data class ClipSpeedCurveData(
    val points: List<ClipSpeedPoint> = listOf(
        ClipSpeedPoint(id = "speed_start", x = 0f, speed = 1f),
        ClipSpeedPoint(id = "speed_end", x = 1f, speed = 1f)
    ),
    val preset: ClipSpeedPreset = ClipSpeedPreset.NONE,
    val isTimeRemap: Boolean = false,
    val durationFactor: Float = 1.0f,
    val baseTravel: Float = 1.0f,
    /** Active parametric Time-Remap preset id (preserved even when user drags a control point). */
    val sourceTimePreset: ClipSpeedPreset? = null,
    /** Normalized smoothness [0..1] (0%..100%) for parametric Time-Remap presets. */
    val smoothness: Float = 0.70f,
    /** Normalized turn point [0..1] (0%..100%) for parametric Time-Remap presets. */
    val turnPoint: Float = 0.50f,
    /** Repeat cycle count (1..10) for Ping-pong, Pulse, and Stutter. */
    val repeats: Int = 3
)

@Serializable
enum class CanvasBackgroundTarget {
    BACKGROUND,
    CURRENT_LAYER
}

@Serializable
enum class CanvasBackgroundMode {
    CHECKERBOARD,
    SOLID_COLOR,
    BLUR,
    IMAGE
}

@Serializable
enum class CanvasExportBackground {
    TRANSPARENT,
    SOLID_BLACK,
    SOLID_COLOR,
    BLUR,
    IMAGE
}

@Serializable
data class CanvasBackgroundSettings(
    val mode: CanvasBackgroundMode = CanvasBackgroundMode.SOLID_COLOR,
    val colorArgb: Long = LIGHT_GREY_ARGB,
    val blurLevel: Int = 2,
    val blurIntensity: Float = 0.5f,
    val imageUri: String? = null
) {
    /**
     * Checkerboard is strictly a preview-only transparency indicator.
     * - PNG / alpha-capable exports resolve CHECKERBOARD to true [CanvasExportBackground.TRANSPARENT].
     * - MP4 / Video exports resolve CHECKERBOARD to [CanvasExportBackground.SOLID_BLACK].
     */
    fun resolveForExport(format: String): CanvasExportBackground {
        return when (mode) {
            CanvasBackgroundMode.CHECKERBOARD -> {
                if (format.contains("PNG", ignoreCase = true)) {
                    CanvasExportBackground.TRANSPARENT
                } else {
                    CanvasExportBackground.SOLID_BLACK
                }
            }
            CanvasBackgroundMode.SOLID_COLOR -> CanvasExportBackground.SOLID_COLOR
            CanvasBackgroundMode.BLUR -> CanvasExportBackground.BLUR
            CanvasBackgroundMode.IMAGE -> CanvasExportBackground.IMAGE
        }
    }

    companion object {
        const val PURE_BLACK_ARGB: Long = 0xFF000000L
        const val PURE_WHITE_ARGB: Long = 0xFFFFFFFFL
        const val LIGHT_GREY_ARGB: Long = 0xFFD9D9D9L
        const val GREEN_ARGB: Long = 0xFF00B13EL

        fun defaultLightGrey(): CanvasBackgroundSettings = CanvasBackgroundSettings(
            mode = CanvasBackgroundMode.SOLID_COLOR,
            colorArgb = LIGHT_GREY_ARGB,
            blurLevel = 2,
            blurIntensity = 0.5f
        )
    }
}

@Serializable
data class EditorProject(
    val id: String,
    val name: String,
    val createdAtMillis: Long,
    val modifiedAtMillis: Long,
    val aspectRatio: AspectRatioPreset = AspectRatioPreset.RATIO_9_16,
    val customAspectWidth: Int = 1080,
    val customAspectHeight: Int = 1920,
    val coverUri: String? = null,
    val layers: List<EditorLayer> = emptyList(),
    val keyframeTracks: Map<String, KeyframeTrack> = emptyMap(),
    val canvasBackground: CanvasBackgroundSettings = CanvasBackgroundSettings.defaultLightGrey(),
    val exportConfig: ProjectExportConfig = ProjectExportConfig(),
    val sizeKb: Double = 1.8
) {
    val endingPointUs: Long
        get() = layers.maxOfOrNull { it.endTimeUs }?.coerceAtLeast(1_000_000L) ?: 4_500_000L

    fun resolvedAspectRatio(): Float = when (aspectRatio) {
        AspectRatioPreset.CUSTOM -> {
            val w = customAspectWidth.coerceAtLeast(1).toFloat()
            val h = customAspectHeight.coerceAtLeast(1).toFloat()
            (w / h).coerceIn(0.3f, 3.0f)
        }
        else -> aspectRatio.ratio.coerceIn(0.3f, 3.0f)
    }
}

@Serializable
data class ExportHistoryEntry(
    val id: String,
    val projectName: String,
    val resolution: String,
    val fps: Int,
    val format: String,
    val exportedAtMillis: Long,
    val sizeMb: Float,
    val backgroundMode: String = "Default"
)

@Serializable
data class EditorSettings(
    val objectDurationSec: Float = 5.0f,
    val themeMode: ThemeMode = ThemeMode.DARK
)

@Serializable
data class GraphEditorState(
    val segment: SegmentInterpolationData? = null,
    val originalInterpolation: InterpolationSettings = InterpolationSettings(),
    val originalCurve: BezierCurveData = BezierCurveData(),
    val originalPreset: CurvePreset = CurvePreset.LINEAR,
    val activeTab: KeyframeGraphTab = KeyframeGraphTab.BEZIER,
    val draftCurve: BezierCurveData = BezierCurveData(),
    val draftPreset: CurvePreset = CurvePreset.LINEAR,
    val draftLine: LineCurveData = LineCurveData(),
    val draftBounce: BounceCurveData = BounceCurveData(),
    val draftStep: StepCurveData = StepCurveData(),
    val draftPresetStyleHandles: Map<KeyframeGraphTab, BezierControlPoint> = defaultPresetStyleHandlesMap(),
    val linePoints: List<GraphKeyframePoint> = emptyList(),
    val bezierPoints: List<GraphKeyframePoint> = emptyList(),
    val bouncePoints: List<GraphKeyframePoint> = emptyList(),
    val stepPoints: List<GraphKeyframePoint> = emptyList(),
    val linePlayheadX: Float = 0.25f,
    val bezierPlayheadX: Float = 0.25f,
    val bouncePlayheadX: Float = 0.25f,
    val stepPlayheadX: Float = 0.25f,
    val selectedPointIdByTab: Map<KeyframeGraphTab, String> = emptyMap(),
    val segmentProgress: Float? = null,
    val previewProgress: Float = 0f,
    val showPresetMenu: Boolean = false
) {
    val activePoints: List<GraphKeyframePoint>
        get() = pointsForTab(activeTab)

    val activePlayheadX: Float
        get() = playheadForTab(activeTab)

    val activeSelectedPointId: String?
        get() = if (activeTab.supportsSliderAndKeypoints) selectedPointIdByTab[activeTab] else null

    fun presetHandleForTab(tab: KeyframeGraphTab): BezierControlPoint =
        draftPresetStyleHandles[tab] ?: defaultPresetHandleForTab(tab)

    fun withPresetHandleForTab(tab: KeyframeGraphTab, handle: BezierControlPoint): GraphEditorState =
        copy(draftPresetStyleHandles = draftPresetStyleHandles + (tab to handle))

    fun pointsForTab(tab: KeyframeGraphTab): List<GraphKeyframePoint> = when (tab) {
        KeyframeGraphTab.LINE -> linePoints
        KeyframeGraphTab.BEZIER -> bezierPoints
        KeyframeGraphTab.BOUNCE -> bouncePoints
        KeyframeGraphTab.STEP -> stepPoints
        else -> emptyList()
    }

    fun playheadForTab(tab: KeyframeGraphTab): Float = when (tab) {
        KeyframeGraphTab.LINE -> linePlayheadX
        KeyframeGraphTab.BEZIER -> bezierPlayheadX
        KeyframeGraphTab.BOUNCE -> bouncePlayheadX
        KeyframeGraphTab.STEP -> stepPlayheadX
        else -> 0.25f
    }

    fun withPointsForTab(tab: KeyframeGraphTab, points: List<GraphKeyframePoint>): GraphEditorState = when (tab) {
        KeyframeGraphTab.LINE -> copy(linePoints = points)
        KeyframeGraphTab.BEZIER -> copy(bezierPoints = points)
        KeyframeGraphTab.BOUNCE -> copy(bouncePoints = points)
        KeyframeGraphTab.STEP -> copy(stepPoints = points)
        else -> this
    }

    fun withPlayheadForTab(tab: KeyframeGraphTab, x: Float): GraphEditorState = when (tab) {
        KeyframeGraphTab.LINE -> copy(linePlayheadX = x)
        KeyframeGraphTab.BEZIER -> copy(bezierPlayheadX = x)
        KeyframeGraphTab.BOUNCE -> copy(bouncePlayheadX = x)
        KeyframeGraphTab.STEP -> copy(stepPlayheadX = x)
        else -> this
    }

    fun withSelectedPointForTab(tab: KeyframeGraphTab, pointId: String?): GraphEditorState {
        if (!tab.supportsSliderAndKeypoints) return this
        val next = if (pointId == null) selectedPointIdByTab - tab else selectedPointIdByTab + (tab to pointId)
        return copy(selectedPointIdByTab = next)
    }

    companion object {
        fun defaultPresetHandleForTab(tab: KeyframeGraphTab): BezierControlPoint = when (tab) {
            KeyframeGraphTab.EASE_IN -> BezierControlPoint(0.50f, 0.16f)
            KeyframeGraphTab.EASE_OUT -> BezierControlPoint(0.50f, 0.84f)
            KeyframeGraphTab.EASE_IN_OUT -> BezierControlPoint(0.25f, 0.07f)
            KeyframeGraphTab.EASE_OUT_IN -> BezierControlPoint(0.25f, 0.43f)
            KeyframeGraphTab.BACK_OUT -> BezierControlPoint(0.49f, 1.27f)
            KeyframeGraphTab.BACK_IN_OUT -> BezierControlPoint(0.73f, 1.28f)
            KeyframeGraphTab.ELASTIC_OUT -> BezierControlPoint(0.24f, 1.38f)
            KeyframeGraphTab.ELASTIC_IN -> BezierControlPoint(0.76f, -0.38f)
            KeyframeGraphTab.BOUNCE_IN -> BezierControlPoint(0.74f, 0.44f)
            KeyframeGraphTab.CUBIC -> BezierControlPoint(0.25f, 0.0625f)
            KeyframeGraphTab.CUBIC_IN -> BezierControlPoint(0.50f, 0.125f)
            KeyframeGraphTab.CUBIC_OUT -> BezierControlPoint(0.50f, 0.875f)
            KeyframeGraphTab.QUART -> BezierControlPoint(0.25f, 0.031f)
            KeyframeGraphTab.QUART_IN -> BezierControlPoint(0.50f, 0.0625f)
            KeyframeGraphTab.QUART_OUT -> BezierControlPoint(0.50f, 0.9375f)
            KeyframeGraphTab.CIRC -> BezierControlPoint(0.25f, 0.067f)
            KeyframeGraphTab.CIRC_IN -> BezierControlPoint(0.50f, 0.134f)
            KeyframeGraphTab.CIRC_OUT -> BezierControlPoint(0.50f, 0.866f)
            KeyframeGraphTab.BACK_IN -> BezierControlPoint(0.51f, -0.27f)
            KeyframeGraphTab.STUTTER_1 -> BezierControlPoint(0.25f, 0.59f)
            KeyframeGraphTab.STUTTER_2 -> BezierControlPoint(0.25f, 0.81f)
            KeyframeGraphTab.STUTTER_3 -> BezierControlPoint(0.17f, 0.57f)
            KeyframeGraphTab.DAMP_1 -> BezierControlPoint(0.17f, 1.32f)
            KeyframeGraphTab.DAMP_2 -> BezierControlPoint(0.14f, 1.34f)
            KeyframeGraphTab.DAMP_3 -> BezierControlPoint(0.11f, 1.35f)
            KeyframeGraphTab.DAMP_4 -> BezierControlPoint(0.09f, 1.36f)
            KeyframeGraphTab.DAMP_5 -> BezierControlPoint(0.08f, 1.37f)
            KeyframeGraphTab.DAMP_6 -> BezierControlPoint(0.07f, 1.38f)
            else -> BezierControlPoint(0.5f, 0.5f)
        }

        fun defaultPresetStyleHandlesMap(): Map<KeyframeGraphTab, BezierControlPoint> =
            KeyframeGraphTab.entries
                .filter { !it.supportsSliderAndKeypoints }
                .associateWith { defaultPresetHandleForTab(it) }
    }
}

@Serializable
data class SpeedGraphEditorState(
    val segmentId: String = "",
    val originalGraph: SpeedGraphData = SpeedGraphData(),
    val draftGraph: SpeedGraphData = SpeedGraphData(),
    val selectedPointId: String? = null,
    val isAddPointMode: Boolean = false,
    val previewTime: Float = 0f
)

enum class OptionPanelType(val title: String) {
    MEDIA("Media"),
    TRANSFORM("Transform"),
    TEXT("Text"),
    MASK("Mask"),
    DRAWING("Drawing"),
    SHADOW("Shadow"),
    EFFECT("Effect"),
    FILTER("Filter"),
    SPEED("Speed"),
    VOLUME("Volume"),
    CANVAS_BACKGROUND("Background"),
    CURVE_GRAPH("Graph")
}

enum class EditorMode {
    NORMAL,
    OPTION_PANEL
}

enum class OverlayScreen {
    NONE,
    CURVE_GRAPH,
    SPEED_GRAPH,
    ERASER
}

fun formatTimeUs(timeUs: Long): String {
    val safeMs = (timeUs / 1000L).coerceAtLeast(0L)
    val mins = safeMs / 60_000L
    val secs = (safeMs % 60_000L) / 1000L
    val ms = safeMs % 1000L
    return "%02d:%02d.%03d".format(mins, secs, ms)
}

fun formatShortTimeUs(timeUs: Long): String {
    val safeMs = (timeUs / 1000L).coerceAtLeast(0L)
    val mins = safeMs / 60_000L
    val secs = (safeMs % 60_000L) / 1000L
    return "%02d:%02d".format(mins, secs)
}
