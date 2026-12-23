package com.example.features.panels.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.LruCache
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.core.emboss.CPUImageProcessor
import com.example.core.emboss.EmbossEffectData
import com.example.core.emboss.EmbossStyle
import com.example.core.model.DrawingLayerData
import com.example.core.model.EditorLayer
import com.example.core.model.LayerType
import com.example.core.model.TextAlignMode
import com.example.core.model.TextCaseMode
import com.example.core.model.TextStyleSettings
import com.example.features.drawing.DrawingCanvasEngine
import com.example.features.editor.VideoThumbnailCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Loads software ARGB_8888 Bitmaps for any [EditorLayer] so the CPU Emboss & Deboss Engine
 * can process photos, video posters, text alpha masks, drawing strokes, and demo scenes uniformly.
 */
object EmbossLayerSourceLoader {

    // Fast in-memory cache of finalized CPU-processed bitmaps keyed by layerId + effect + sourceKey
    private val renderedCache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount.coerceAtLeast(1)
    }

    private val sourceCache = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount.coerceAtLeast(1)
    }

    fun buildSourceKey(layer: EditorLayer): String = when (layer.type) {
        LayerType.TEXT -> "text:${layer.id}:${layer.textStyle.hashCode()}"
        LayerType.DRAWING -> "draw:${layer.id}:${layer.drawingData.hashCode()}"
        LayerType.VIDEO -> "video:${layer.mediaUri ?: layer.accentColorHex}"
        else -> when {
            layer.mediaUri != null -> "uri:${layer.mediaUri}"
            layer.useDemoArt -> "demo:img_demo_scene"
            else -> "solid:${layer.accentColorHex}"
        }
    }

    fun buildRenderKey(layer: EditorLayer, effect: EmbossEffectData): String =
        "${buildSourceKey(layer)}|${effect.style?.name}|${effect.clampedDepth().roundToInt()}"

    fun getCachedRender(key: String): Bitmap? =
        renderedCache.get(key)?.takeIf { !it.isRecycled }

    fun putCachedRender(key: String, bitmap: Bitmap) {
        if (!bitmap.isRecycled) {
            renderedCache.put(key, bitmap)
        }
    }

    suspend fun loadSourceBitmap(
        context: Context,
        layer: EditorLayer,
        maxDecodeDim: Int = 1080
    ): Bitmap? = withContext(Dispatchers.IO) {
        val key = "${buildSourceKey(layer)}@$maxDecodeDim"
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
            val soft = CPUImageProcessor.ensureSoftwareBitmap(loaded)
            sourceCache.put(key, soft)
            soft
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
