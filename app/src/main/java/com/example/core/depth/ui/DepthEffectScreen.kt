package com.example.core.depth.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.depth.DepthEffectData
import com.example.core.depth.DepthEffectEngine
import com.example.core.depth.DepthEffectType
import com.example.core.depth.DepthRenderQuality
import com.example.core.depth.processing.RenderedEffectFrame
import com.example.ui.theme.LocalS5Palette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DepthPreviewUiState(
    val selectedType: DepthEffectType? = null,
    val previewFrame: RenderedEffectFrame? = null,
    val thumbnails: Map<DepthEffectType, Bitmap> = emptyMap(),
    val isGeneratingThumbnails: Boolean = false,
    val isProcessingPreview: Boolean = false,
    val isRenderingFinal: Boolean = false,
    val errorMessage: String? = null
) {
    val previewBitmap: Bitmap?
        get() = previewFrame?.bitmap
}

/**
 * Manages cancellable background CPU calculations for the 4 3D Depth Effects.
 */
class DepthEffectPreviewViewModel(
    private val engine: DepthEffectEngine = DepthEffectEngine()
) : ViewModel() {

    private val _uiState = MutableStateFlow(DepthPreviewUiState())
    val uiState: StateFlow<DepthPreviewUiState> = _uiState.asStateFlow()

    private var previewJob: Job? = null
    private var thumbnailsJob: Job? = null
    private var activeSourceKey: String? = null

    fun loadThumbnails(sourceKey: String, sourceBitmap: Bitmap) {
        if (activeSourceKey == sourceKey && _uiState.value.thumbnails.size == DepthEffectType.entries.size) {
            return
        }
        activeSourceKey = sourceKey
        thumbnailsJob?.cancel()
        thumbnailsJob = viewModelScope.launch {
            _uiState.update { it.copy(isGeneratingThumbnails = true, errorMessage = null) }
            val result = LinkedHashMap<DepthEffectType, Bitmap>(DepthEffectType.entries.size)
            try {
                for (type in DepthEffectType.entries) {
                    val thumb = engine.generateThumbnail(sourceBitmap, type)
                    result[type] = thumb
                    _uiState.update { it.copy(thumbnails = result.toMap()) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update { it.copy(errorMessage = t.message ?: "Depth preview failed") }
            } finally {
                _uiState.update { it.copy(isGeneratingThumbnails = false) }
            }
        }
    }

    fun updatePreview(sourceBitmap: Bitmap?, effect: DepthEffectData) {
        val type = effect.type
        if (type == null) {
            clearPreview()
            return
        }
        _uiState.update { it.copy(selectedType = type, errorMessage = null) }
        if (sourceBitmap == null) return

        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            _uiState.update { it.copy(isProcessingPreview = true) }
            try {
                val frame = engine.processFrame(
                    sourceBitmap = sourceBitmap,
                    effect = effect,
                    quality = DepthRenderQuality.PREVIEW
                )
                _uiState.update { it.copy(previewFrame = frame, isProcessingPreview = false, errorMessage = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _uiState.update { it.copy(isProcessingPreview = false, errorMessage = t.message ?: "Preview failed") }
            }
        }
    }

    suspend fun renderFinal(sourceBitmap: Bitmap, effect: DepthEffectData): RenderedEffectFrame? {
        if (effect.type == null) return null
        _uiState.update { it.copy(isRenderingFinal = true, errorMessage = null) }
        return try {
            engine.processFrame(
                sourceBitmap = sourceBitmap,
                effect = effect,
                quality = DepthRenderQuality.FINAL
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
        _uiState.update { it.copy(selectedType = null, previewFrame = null, isProcessingPreview = false) }
    }

    override fun onCleared() {
        super.onCleared()
        previewJob?.cancel()
        thumbnailsJob?.cancel()
        engine.releaseCaches()
    }
}

/**
 * Dynamic settings panel displaying strictly the controllers mandated for [effect.type]:
 * - Solid Color Extrusion -> Extrusion Depth + Extrusion Color Blend + Solid Color palette
 * - Inset Depth           -> Inset Depth only
 * - Inflated 3D           -> Inflated Depth only
 * - 3D Drop Shadow        -> Shadow Depth only
 */
@Composable
fun DepthEffectControllersPanel(
    effect: DepthEffectData,
    onDepthChange: (Float) -> Unit,
    onColorBlendChange: (Float) -> Unit,
    onSolidColorChange: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
    val type = effect.type ?: return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.cardSurface)
            .border(1.dp, palette.borderSubtle.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Primary depth controller (exact label per effect)
        EffectDepthSlider(
            label = type.depthLabel,
            value = effect.depth,
            onValueChange = onDepthChange,
            testTag = "depth_effect_primary_slider"
        )

        // Second controller + solid color palette strictly for Solid Color Extrusion ONLY
        if (type == DepthEffectType.SOLID_COLOR_EXTRUSION) {
            EffectDepthSlider(
                label = "Extrusion Color Blend",
                value = effect.colorBlend,
                onValueChange = onColorBlendChange,
                testTag = "extrusion_color_blend_slider"
            )
            ExtrusionColorPaletteRow(
                selectedColorArgb = effect.solidColorArgb,
                onSelectColor = onSolidColorChange
            )
        }
    }
}
