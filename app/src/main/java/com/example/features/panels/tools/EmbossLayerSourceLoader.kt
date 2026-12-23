package com.example.features.panels.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.core.depth.DepthEffectData
import com.example.core.depth.DepthEffectEngine
import com.example.core.depth.DepthRenderQuality
import com.example.core.depth.processing.CPUImageCompositor
import com.example.core.depth.processing.RenderedEffectFrame
import com.example.core.effects.EffectRenderQuality
import com.example.core.effects.UnifiedEffectData
import com.example.core.effects.UnifiedEffectsEngine
import com.example.core.emboss.CPUImageProcessor
import com.example.core.emboss.EmbossEffectData
import com.example.core.emboss.EmbossEngine
import com.example.core.emboss.EmbossRenderQuality
import com.example.core.emboss.EmbossStyle
import com.example.core.model.DrawingLayerData
import com.example.core.model.EditorLayer
import com.example.core.model.LayerType
import com.example.core.model.TextAlignMode
import com.example.core.model.TextCaseMode
import com.example.core.model.TextStyleSettings
import com.example.features.drawing.DrawingCanvasEngine
import com.example.features.editor.VideoThumbnailCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Loads software ARGB_8888 Bitmaps for any [EditorLayer] so the CPU Effect Engines
 * can process photos, video posters, text alpha masks, drawing strokes, and demo scenes uniformly.
 */
object EmbossLayerSourceLoader {

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    // Observable cache revision so LayerObjectNode never holds onto a stale `remember { null }` miss
    var cacheVersion by mutableIntStateOf(0)
        private set

    // Shared singleton CPU engines for saved layer rendering (avoids 50MB+ per-node buffer spikes)
    private val sharedUnifiedEngine by lazy { UnifiedEffectsEngine() }
    private val sharedDepthEngine by lazy { DepthEffectEngine() }
    private val sharedEmbossEngine by lazy { EmbossEngine() }

    // Fast in-memory cache of CPU-processed RenderedEffectFrames keyed by layerId + effect + sourceKey + quality tier
    private val renderedCache = object : LruCache<String, RenderedEffectFrame>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: RenderedEffectFrame): Int =
            value.bitmap.allocationByteCount.coerceAtLeast(1)
    }

    private val sourceCache = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount.coerceAtLeast(1)
    }

    fun buildSourceKey(layer: EditorLayer, targetAspectRatio: Float? = null): String {
        val aspectTag = if (layer.type != LayerType.TEXT && layer.type != LayerType.DRAWING && targetAspectRatio != null && targetAspectRatio > 0f) {
            "@ar${(targetAspectRatio * 1000f).roundToInt()}"
        } else {
            ""
        }
        val base = when (layer.type) {
            LayerType.TEXT -> "text:${layer.id}:${layer.textStyle.hashCode()}"
            LayerType.DRAWING -> "draw:${layer.id}:${layer.drawingData.hashCode()}"
            LayerType.VIDEO -> "video:${layer.mediaUri ?: layer.accentColorHex}"
            else -> when {
                layer.mediaUri != null -> "uri:${layer.mediaUri}"
                layer.useDemoArt -> "demo:img_demo_scene"
                else -> "solid:${layer.accentColorHex}"
            }
        }
        return "$base$aspectTag"
    }

    fun buildRenderKey(
        layer: EditorLayer,
        effect: EmbossEffectData,
        qualityTag: String = "FINAL",
        targetAspectRatio: Float? = null
    ): String =
        "${buildSourceKey(layer, targetAspectRatio)}|emboss|${effect.style?.name}|${effect.clampedDepth().roundToInt()}|$qualityTag"

    fun buildDepthRenderKey(
        layer: EditorLayer,
        effect: DepthEffectData,
        qualityTag: String = "FINAL",
        targetAspectRatio: Float? = null
    ): String =
        "${buildSourceKey(layer, targetAspectRatio)}|depth|${effect.type?.name}|${effect.clampedDepth().roundToInt()}|${effect.clampedColorBlend().roundToInt()}|${effect.solidColorArgb}|$qualityTag"

    fun buildUnifiedEffectRenderKey(
        layer: EditorLayer,
        effect: UnifiedEffectData,
        qualityTag: String = "FINAL",
        targetAspectRatio: Float? = null
    ): String =
        "${buildSourceKey(layer, targetAspectRatio)}|unified|${effect.type?.name}|${effect.clampedIntensity().roundToInt()}|${effect.shadowColorArgb}|$qualityTag"

    fun getCachedRender(key: String): RenderedEffectFrame? =
        renderedCache.get(key)?.takeIf { !it.bitmap.isRecycled }

    fun getBestCachedRender(finalKey: String, previewKey: String): Pair<RenderedEffectFrame, Boolean>? {
        getCachedRender(finalKey)?.let { return it to true }
        getCachedRender(previewKey)?.let { return it to false }
        return null
    }

    fun putCachedRender(key: String, frame: RenderedEffectFrame) {
        if (!frame.bitmap.isRecycled) {
            renderedCache.put(key, frame)
            if (Looper.myLooper() == Looper.getMainLooper()) {
                cacheVersion++
            } else {
                mainHandler.post { cacheVersion++ }
            }
        }
    }

    /**
     * Renders a saved effect cleanly using the shared CPU engine at FINAL quality, falling back
     * automatically to PREVIEW quality if the device is low on heap, and caches the result.
     */
    suspend fun renderSavedEffectWithFallback(
        context: Context,
        layer: EditorLayer,
        savedUnified: UnifiedEffectData?,
        savedDepth: DepthEffectData?,
        savedEmboss: EmbossEffectData?,
        finalKey: String,
        targetAspectRatio: Float? = null
    ): RenderedEffectFrame? {
        getCachedRender(finalKey)?.let { return it }
        val src = loadSourceBitmap(context, layer, maxDecodeDim = 900, targetAspectRatio = targetAspectRatio)
            ?: return null
        val rendered: RenderedEffectFrame? = when {
            savedUnified != null && savedUnified.type != null -> {
                try {
                    sharedUnifiedEngine.processFrame(src, savedUnified, EffectRenderQuality.FINAL)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    try {
                        sharedUnifiedEngine.processFrame(src, savedUnified, EffectRenderQuality.PREVIEW)
                    } catch (e2: CancellationException) {
                        throw e2
                    } catch (_: Throwable) {
                        null
                    }
                }
            }
            savedDepth != null && savedDepth.type != null -> {
                try {
                    sharedDepthEngine.processFrame(src, savedDepth, DepthRenderQuality.FINAL)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    try {
                        sharedDepthEngine.processFrame(src, savedDepth, DepthRenderQuality.PREVIEW)
                    } catch (e2: CancellationException) {
                        throw e2
                    } catch (_: Throwable) {
                        null
                    }
                }
            }
            savedEmboss != null && savedEmboss.style != null -> {
                val depth = savedEmboss.clampedDepth()
                try {
                    RenderedEffectFrame(sharedEmbossEngine.process(src, savedEmboss.style, depth, EmbossRenderQuality.FINAL))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    try {
                        RenderedEffectFrame(sharedEmbossEngine.process(src, savedEmboss.style, depth, EmbossRenderQuality.PREVIEW))
                    } catch (e2: CancellationException) {
                        throw e2
                    } catch (_: Throwable) {
                        null
                    }
                }
            }
            else -> null
        }
        if (rendered != null && !rendered.bitmap.isRecycled) {
            putCachedRender(finalKey, rendered)
        }
        return rendered
    }

    suspend fun loadSourceBitmap(
        context: Context,
        layer: EditorLayer,
        maxDecodeDim: Int = 1080,
        targetAspectRatio: Float? = null
    ): Bitmap? = withContext(Dispatchers.IO) {
        val key = "${buildSourceKey(layer, targetAspectRatio)}@$maxDecodeDim"
        sourceCache.get(key)?.takeIf { !it.isRecycled }?.let { return@withContext it }

        val loaded: Bitmap? = runCatching {
            when (layer.type) {
                LayerType.TEXT -> {
                    val style = layer.textStyle ?: TextStyleSettings()
                    renderTextToAlphaBitmap(context, style, maxDecodeDim.coerceIn(480, 960))
                }
                LayerType.DRAWING -> {
                    val dd = layer.drawingData ?: DrawingLayerData()
                    renderDrawingToAlphaBitmap(dd, context.resources.displayMetrics.density, maxDecodeDim.coerceIn(480, 960))
                }
                LayerType.VIDEO -> {
                    val uri = layer.mediaUri
                    if (!uri.isNullOrBlank()) {
                        VideoThumbnailCache.loadFrame(context, uri, 0L)?.let {
                            CPUImageProcessor.ensureSoftwareBitmap(it)
                        }
                    } else {
                        null
                    }
                }
                else -> {
                    when {
                        layer.mediaUri != null -> decodeUriBitmap(context, layer.mediaUri, maxDecodeDim)
                        layer.useDemoArt -> decodeResourceBitmap(context, R.drawable.img_demo_scene, maxDecodeDim)
                        else -> createSolidBitmap(layer.accentColorHex, 512, 512)
                    }
                }
            }
        }.getOrNull()

        if (loaded != null && !loaded.isRecycled) {
            val aspectMatched = if (
                layer.type != LayerType.TEXT &&
                layer.type != LayerType.DRAWING &&
                targetAspectRatio != null &&
                targetAspectRatio > 0f
            ) {
                CPUImageCompositor.centerCropToAspect(loaded, targetAspectRatio)
            } else {
                CPUImageProcessor.ensureSoftwareBitmap(loaded)
            }
            sourceCache.put(key, aspectMatched)
            aspectMatched
        } else {
            null
        }
    }

    /**
     * Generates a crisp built-in fallback sample image when needed for Effect gallery thumbnails.
     */
    suspend fun loadDemoSampleBitmap(context: Context): Bitmap? = withContext(Dispatchers.IO) {
        val key = "demo_sample_thumb"
        sourceCache.get(key)?.takeIf { !it.isRecycled }?.let { return@withContext it }
        val bmp = runCatching {
            decodeResourceBitmap(context, R.drawable.img_demo_scene, 360)
        }.getOrNull()?.let { CPUImageProcessor.ensureSoftwareBitmap(it) }
        if (bmp != null) {
            sourceCache.put(key, bmp)
        }
        bmp
    }

    /**
     * Renders a clean, bold transparent text sample ("Aa") exclusively for the Effect gallery cards
     * so every shadow, bevel, extrusion, glass, chrome, and perspective effect is unmistakably clear.
     * Applying an effect still uses the real selected layer bitmap (photo, video, text, drawing, etc.).
     */
    suspend fun loadEffectGallerySampleTextBitmap(context: Context): Bitmap = withContext(Dispatchers.IO) {
        val key = "effect_gallery_sample_text_v1"
        sourceCache.get(key)?.takeIf { !it.isRecycled }?.let { return@withContext it }

        val w = 260
        val h = 220
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.TRANSPARENT)

        val baseTypeface = runCatching { ResourcesCompat.getFont(context, R.font.inter) }.getOrNull()
            ?: Typeface.DEFAULT
        val boldTf = Typeface.create(baseTypeface, Typeface.BOLD)

        val text = "Aa"
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 112f
            typeface = boldTf
            textAlign = Paint.Align.CENTER
            style = Paint.Style.FILL
            shader = android.graphics.LinearGradient(
                40f, 36f, w - 40f, h - 36f,
                intArrayOf(
                    Color.rgb(52, 108, 245),
                    Color.rgb(92, 68, 232),
                    Color.rgb(46, 134, 222)
                ),
                floatArrayOf(0f, 0.55f, 1f),
                android.graphics.Shader.TileMode.CLAMP
            )
        }

        val fm = paint.fontMetrics
        // Slight upward/left bias leaves generous breathing room for shadows, perspective & long shadow
        val cx = w * 0.48f
        val baseline = h * 0.48f - (fm.ascent + fm.descent) * 0.5f
        canvas.drawText(text, cx, baseline, paint)

        sourceCache.put(key, bmp)
        bmp
    }

    private fun decodeResourceBitmap(context: Context, resId: Int, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeResource(context.resources, resId, bounds)
        val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeResource(context.resources, resId, opts)
    }

    private fun decodeUriBitmap(context: Context, uriString: String, maxDim: Int): Bitmap? {
        val uri = Uri.parse(uriString)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, opts)
        }
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var sample = 1
        val longest = max(width, height)
        if (longest > maxDim) {
            val half = longest / 2
            while (half / sample >= maxDim) {
                sample *= 2
            }
        }
        return sample.coerceAtLeast(1)
    }

    private fun createSolidBitmap(colorArgb: Long, width: Int, height: Int): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(colorArgb.toInt())
        return bmp
    }

    /**
     * Renders text into a transparent ARGB_8888 Bitmap so alpha-mask distance-field bevels
     * sculpt every letter accurately on the CPU.
     */
    private fun renderTextToAlphaBitmap(
        context: Context,
        style: TextStyleSettings,
        canvasSize: Int
    ): Bitmap {
        val bmp = Bitmap.createBitmap(canvasSize, canvasSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.TRANSPARENT)

        val display = when (style.caseMode) {
            TextCaseMode.UPPER -> style.text.uppercase()
            TextCaseMode.LOWER -> style.text.lowercase()
            TextCaseMode.TITLE -> style.text.replaceFirstChar { it.uppercase() }
        }.ifBlank { "S5" }

        val fontRes = when (style.fontName) {
            "Bebas Neue" -> R.font.bebas_neue
            "Permanent Marker" -> R.font.permanent_marker
            "JetBrains Mono" -> R.font.jetbrains_mono
            else -> R.font.inter
        }
        val baseTypeface = runCatching { ResourcesCompat.getFont(context, fontRes) }.getOrNull() ?: Typeface.DEFAULT
        val tfStyle = when {
            style.isBold && style.isItalic -> Typeface.BOLD_ITALIC
            style.isBold -> Typeface.BOLD
            style.isItalic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        val textSizePx = (style.fontSizeSp / 36f * (canvasSize * 0.19f)).coerceIn(28f, canvasSize * 0.34f)
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = style.colorArgb.toInt()
            textSize = textSizePx
            typeface = Typeface.create(baseTypeface, tfStyle)
            isUnderlineText = style.isUnderline
            letterSpacing = style.letterSpacing / 24f
        }

        val maxWidth = (canvasSize * 0.86f).roundToInt().coerceAtLeast(1)
        val alignment = when (style.alignMode) {
            TextAlignMode.START -> Layout.Alignment.ALIGN_NORMAL
            TextAlignMode.CENTER -> Layout.Alignment.ALIGN_CENTER
            TextAlignMode.END -> Layout.Alignment.ALIGN_OPPOSITE
        }
        val layout = StaticLayout.Builder.obtain(display, 0, display.length, paint, maxWidth)
            .setAlignment(alignment)
            .setIncludePad(false)
            .build()

        val dx = (canvasSize - maxWidth) * 0.5f
        val dy = (canvasSize - layout.height) * 0.5f
        canvas.save()
        canvas.translate(dx, dy)
        layout.draw(canvas)
        canvas.restore()
        return bmp
    }

    private fun renderDrawingToAlphaBitmap(
        data: DrawingLayerData,
        density: Float,
        canvasSize: Int
    ): Bitmap {
        val bmp = Bitmap.createBitmap(canvasSize, canvasSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.TRANSPARENT)
        DrawingCanvasEngine.drawDrawingLayer(
            canvas = canvas,
            width = canvasSize.toFloat(),
            height = canvasSize.toFloat(),
            data = data,
            density = density
        )
        return bmp
    }

    /**
     * Quick check to avoid displaying recycled bitmaps.
     */
    fun isRenderable(bitmap: Bitmap?): Boolean = bitmap != null && !bitmap.isRecycled

    /**
     * Clears caches if the system signals low memory.
     */
    fun trimCaches() {
        renderedCache.evictAll()
        sourceCache.evictAll()
    }
}
