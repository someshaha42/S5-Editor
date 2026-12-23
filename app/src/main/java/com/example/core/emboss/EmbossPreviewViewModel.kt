package com.example.core.emboss

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EmbossPreviewUiState(
    val selectedStyle: EmbossStyle? = null,
    val depth: Float = EmbossEffectData.DEFAULT_DEPTH,
    val previewBitmap: Bitmap? = null,
    val thumbnails: Map<EmbossStyle, Bitmap> = emptyMap(),
    val isGeneratingThumbnails: Boolean = false,
    val isProcessingPreview: Boolean = false,
    val isRenderingFinal: Boolean = false,
    val errorMessage: String? = null
)

/**
 * Manages asynchronous CPU Emboss & Deboss preview computation, thumbnail generation,
 * and automatic cancellation of outdated slider requests.
 */
class EmbossPreviewViewModel(
    private val engine: EmbossEngine = EmbossEngine()
) : ViewModel() {

    private val _uiState = MutableStateFlow(EmbossPreviewUiState())
    val uiState: StateFlow<EmbossPreviewUiState> = _uiState.asStateFlow()

    private var previewJob: Job? = null
    private var thumbnailsJob: Job? = null
    private var activeSourceKey: String? = null

    fun loadThumbnails(sourceKey: String, sourceBitmap: Bitmap) {
        if (activeSourceKey == sourceKey && _uiState.value.thumbnails.size == EmbossStyle.entries.size) {
            return
        }
        activeSourceKey = sourceKey
        thumbnailsJob?.cancel()
        thumbnailsJob = viewModelScope.launch {
            _uiState.update { it.copy(isGeneratingThumbnails = true, errorMessage = null) }
            val resultMap = LinkedHashMap<EmbossStyle, Bitmap>(EmbossStyle.entries.size)
            try {
                for (style in EmbossStyle.entries) {
                    val thumb = engine.generateThumbnail(sourceBitmap, style)
                    resultMap[style] = thumb
                    _uiState.update { it.copy(thumbnails = resultMap.toMap()) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update { it.copy(errorMessage = t.message ?: "Preview generation failed") }
            } finally {
                _uiState.update { it.copy(isGeneratingThumbnails = false) }
            }
        }
    }

    fun selectEffectAndPreview(
        sourceBitmap: Bitmap?,
        style: EmbossStyle,
        depth: Float = _uiState.value.depth
    ) {
        val clampedDepth = depth.coerceIn(EmbossEffectData.MIN_DEPTH, EmbossEffectData.MAX_DEPTH)
        _uiState.update { it.copy(selectedStyle = style, depth = clampedDepth, errorMessage = null) }
        if (sourceBitmap != null) {
            schedulePreview(sourceBitmap, style, clampedDepth)
        }
    }

    fun updateDepth(sourceBitmap: Bitmap?, newDepth: Float) {
        val clamped = newDepth.coerceIn(EmbossEffectData.MIN_DEPTH, EmbossEffectData.MAX_DEPTH)
        val style = _uiState.value.selectedStyle
        _uiState.update { it.copy(depth = clamped, errorMessage = null) }
        if (sourceBitmap != null && style != null) {
            schedulePreview(sourceBitmap, style, clamped)
        }
    }

    private fun schedulePreview(sourceBitmap: Bitmap, style: EmbossStyle, depth: Float) {
        // Cancel any outdated in-flight calculation immediately for latest-request responsiveness
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            _uiState.update { it.copy(isProcessingPreview = true) }
            try {
                val bmp = engine.process(
                    sourceBitmap = sourceBitmap,
                    style = style,
                    depth = depth,
                    quality = EmbossRenderQuality.PREVIEW
                )
                _uiState.update { it.copy(previewBitmap = bmp, isProcessingPreview = false, errorMessage = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update { it.copy(isProcessingPreview = false, errorMessage = t.message ?: "Failed to render preview") }
            }
        }
    }

    suspend fun renderFinal(sourceBitmap: Bitmap, style: EmbossStyle, depth: Float): Bitmap? {
        _uiState.update { it.copy(isRenderingFinal = true, errorMessage = null) }
        return try {
            engine.process(
                sourceBitmap = sourceBitmap,
                style = style,
                depth = depth,
                quality = EmbossRenderQuality.FINAL
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            _uiState.update { it.copy(errorMessage = t.message ?: "Final render failed") }
            null
        } finally {
            _uiState.update { it.copy(isRenderingFinal = false) }
        }
    }

    fun cancelPreviewJobOnly() {
        previewJob?.cancel()
        _uiState.update { it.copy(isProcessingPreview = false) }
    }

    fun clearPreview() {
        previewJob?.cancel()
        _uiState.update { it.copy(selectedStyle = null, previewBitmap = null, isProcessingPreview = false) }
    }

    override fun onCleared() {
        super.onCleared()
        previewJob?.cancel()
        thumbnailsJob?.cancel()
        engine.releaseCaches()
    }
}
