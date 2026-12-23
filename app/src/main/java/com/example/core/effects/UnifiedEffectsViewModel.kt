package com.example.core.effects

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class UnifiedEffectsUiState(
    val thumbnails: Map<UnifiedEffectType, Bitmap> = emptyMap(),
    val previewBitmap: Bitmap? = null,
    val isGeneratingThumbnails: Boolean = false,
    val isProcessingPreview: Boolean = false,
    val isRenderingFinal: Boolean = false,
    val showBeforeComparison: Boolean = false,
    val errorMessage: String? = null
)

/**
 * Manages asynchronous CPU thumbnail generation, cancellable latest-wins live preview rendering,
 * Before/After comparison toggle state, and full-resolution FINAL rendering for all 12 unified effects.
 */
class UnifiedEffectsViewModel(application: Application) : AndroidViewModel(application) {

    private val engine = UnifiedEffectsEngine()
    private val _uiState = MutableStateFlow(UnifiedEffectsUiState())
    val uiState: StateFlow<UnifiedEffectsUiState> = _uiState.asStateFlow()

    private var thumbnailJob: Job? = null
    private var previewJob: Job? = null
    private var lastThumbnailSourceKey: String? = null

    fun loadThumbnails(sourceKey: String, sourceBitmap: Bitmap) {
        if (sourceKey == lastThumbnailSourceKey && _uiState.value.thumbnails.size == UnifiedEffectType.entries.size) {
            return
        }
        lastThumbnailSourceKey = sourceKey
        thumbnailJob?.cancel()
        thumbnailJob = viewModelScope.launch {
            _uiState.update { it.copy(isGeneratingThumbnails = true, errorMessage = null, thumbnails = emptyMap()) }
            try {
                for (type in UnifiedEffectType.entries) {
                    val bmp = engine.generateThumbnail(sourceBitmap, type)
                    _uiState.update { st ->
                        st.copy(thumbnails = st.thumbnails + (type to bmp))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update { it.copy(errorMessage = "Could not generate effect previews.") }
            } finally {
                _uiState.update { it.copy(isGeneratingThumbnails = false) }
            }
        }
    }

    fun updatePreview(sourceBitmap: Bitmap?, effect: UnifiedEffectData) {
        previewJob?.cancel()
        if (sourceBitmap == null || !effect.isActive) {
            _uiState.update { it.copy(previewBitmap = null, isProcessingPreview = false, errorMessage = null) }
            return
        }
        previewJob = viewModelScope.launch {
            _uiState.update { it.copy(isProcessingPreview = true, errorMessage = null) }
            try {
                val rendered = engine.process(
                    sourceBitmap = sourceBitmap,
                    effect = effect,
                    quality = EffectRenderQuality.PREVIEW
                )
                _uiState.update { it.copy(previewBitmap = rendered, isProcessingPreview = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update { it.copy(isProcessingPreview = false, errorMessage = "Preview failed. Try another value.") }
            }
        }
    }

    fun setShowBeforeComparison(showBefore: Boolean) {
        _uiState.update { it.copy(showBeforeComparison = showBefore) }
    }

    suspend fun renderFinal(sourceBitmap: Bitmap, effect: UnifiedEffectData): Bitmap? {
        if (!effect.isActive) return null
        _uiState.update { it.copy(isRenderingFinal = true, errorMessage = null) }
        return try {
            engine.process(
                sourceBitmap = sourceBitmap,
                effect = effect,
                quality = EffectRenderQuality.FINAL
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            _uiState.update { it.copy(errorMessage = "Could not apply effect at full resolution.") }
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
        _uiState.update {
            it.copy(
                previewBitmap = null,
                isProcessingPreview = false,
                showBeforeComparison = false,
                errorMessage = null
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        thumbnailJob?.cancel()
        previewJob?.cancel()
        engine.releaseBuffers()
    }
}
