package com.example.features.panels.tools

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.depth.DepthEffectData
import com.example.core.depth.DepthEffectType
import com.example.core.depth.ui.DepthEffectControllersPanel
import com.example.core.effects.UnifiedEffectData
import com.example.core.effects.UnifiedEffectType
import com.example.core.emboss.EmbossDepthController
import com.example.core.emboss.EmbossEffectData
import com.example.core.emboss.EmbossStyle
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette
import kotlin.math.roundToInt

private sealed interface GalleryEffectEntry {
    val key: String
    val label: String

    data class Unified(val type: UnifiedEffectType) : GalleryEffectEntry {
        override val key: String = "unified_${type.name}"
        override val label: String = type.displayName
    }

    data class Depth3D(val type: DepthEffectType) : GalleryEffectEntry {
        override val key: String = "depth_${type.name}"
        override val label: String = type.shortName
    }

    data class Emboss(val style: EmbossStyle) : GalleryEffectEntry {
        override val key: String = "emboss_${style.name}"
        override val label: String = style.shortName
    }
}

private val ALL_24_EFFECTS: List<GalleryEffectEntry> = buildList {
    UnifiedEffectType.entries.forEach { add(GalleryEffectEntry.Unified(it)) }
    DepthEffectType.entries.forEach { add(GalleryEffectEntry.Depth3D(it)) }
    EmbossStyle.entries.forEach { add(GalleryEffectEntry.Emboss(it)) }
}

private val SampleCardSurfaceBrush = Brush.verticalGradient(
    colors = listOf(Color(0xFFEEF1F7), Color(0xFFDDE3EF))
)

/**
 * Unified Effect Option Panel showing ALL 24 CPU effects inside one vertically scrollable grid:
 * - 12 Shadow & Surface Depth effects
 * - 4 3D Depth effects (Solid Color Extrusion, Inset Depth, Inflated 3D, 3D Drop Shadow)
 * - 8 Emboss & Deboss effects
 *
 * Every gallery thumbnail renders over a crisp transparent bold text sample ("Aa") on a clean
 * soft-light studio surface so shadows, highlights, extrusions, bevels, and tilts are clearly visible.
 * Tapping any effect applies it immediately to whichever object/layer is selected on the main canvas
 * (photo, video, text, drawing, etc.) and opens its settings. Tapping header ✓ saves at full resolution.
 */
@Composable
fun EffectPanelBody(
    draftUnifiedEffect: UnifiedEffectData,
    savedUnifiedEffect: UnifiedEffectData?,
    draftDepthEffect: DepthEffectData,
    savedDepthEffect: DepthEffectData?,
    draftEmbossEffect: EmbossEffectData,
    savedEmbossEffect: EmbossEffectData?,
    isShowingSettings: Boolean,
    sourceBitmap: Bitmap?,
    previewBitmap: Bitmap?,
    unifiedThumbnails: Map<UnifiedEffectType, Bitmap>,
    depthThumbnails: Map<DepthEffectType, Bitmap>,
    embossThumbnails: Map<EmbossStyle, Bitmap>,
    isGeneratingThumbnails: Boolean,
    isProcessingPreview: Boolean,
    isRenderingFinal: Boolean,
    showBeforeComparison: Boolean,
    errorMessage: String?,
    onSelectUnifiedEffect: (UnifiedEffectType) -> Unit,
    onUnifiedIntensityChange: (Float) -> Unit,
    onColoredShadowColorChange: (Long) -> Unit,
    onSelectDepthEffect: (DepthEffectType) -> Unit,
    onDepthValueChange: (Float) -> Unit,
    onExtrusionColorBlendChange: (Float) -> Unit,
    onExtrusionColorChange: (Long) -> Unit,
    onSelectEmbossStyle: (EmbossStyle) -> Unit,
    onEmbossDepthChange: (Float) -> Unit,
    onToggleBeforeComparison: (Boolean) -> Unit,
    onBackToGallery: () -> Unit,
    onClearEffect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
    val hasAnyActive = draftUnifiedEffect.type != null ||
        draftDepthEffect.type != null ||
        draftEmbossEffect.style != null ||
        savedUnifiedEffect?.type != null ||
        savedDepthEffect?.type != null ||
        savedEmbossEffect?.style != null

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        if (!isShowingSettings) {
            if (hasAnyActive || errorMessage != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = errorMessage.orEmpty(),
                        color = Color(0xFFFF8A80),
                        fontFamily = InterFont,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (hasAnyActive) {
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onClearEffect)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("effect_clear_none"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Remove effect",
                                tint = palette.textSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "None",
                                color = palette.textSecondary,
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(top = 4.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("effect_gallery_grid")
            ) {
                items(
                    items = ALL_24_EFFECTS,
                    key = { it.key }
                ) { entry ->
                    when (entry) {
                        is GalleryEffectEntry.Unified -> {
                            val isSelected = draftUnifiedEffect.type == entry.type
                            val isSaved = savedUnifiedEffect?.type == entry.type && isSelected
                            val thumb = unifiedThumbnails[entry.type]
                            EffectSampleCard(
                                label = entry.label,
                                thumbnail = thumb,
                                isSelected = isSelected,
                                isSaved = isSaved,
                                isLoading = thumb == null && isGeneratingThumbnails,
                                testTag = "effect_card_${entry.key}",
                                onClick = { onSelectUnifiedEffect(entry.type) }
                            )
                        }

                        is GalleryEffectEntry.Depth3D -> {
                            val isSelected = draftDepthEffect.type == entry.type
                            val isSaved = savedDepthEffect?.type == entry.type && isSelected
                            val thumb = depthThumbnails[entry.type]
                            EffectSampleCard(
                                label = entry.label,
                                thumbnail = thumb,
                                isSelected = isSelected,
                                isSaved = isSaved,
                                isLoading = thumb == null && isGeneratingThumbnails,
                                testTag = "effect_card_${entry.key}",
                                onClick = { onSelectDepthEffect(entry.type) }
                            )
                        }

                        is GalleryEffectEntry.Emboss -> {
                            val isSelected = draftEmbossEffect.style == entry.style
                            val isSaved = savedEmbossEffect?.style == entry.style && isSelected
                            val thumb = embossThumbnails[entry.style]
                            EffectSampleCard(
                                label = entry.label,
                                thumbnail = thumb,
                                isSelected = isSelected,
                                isSaved = isSaved,
                                isLoading = thumb == null && isGeneratingThumbnails,
                                testTag = "effect_card_${entry.key}",
                                onClick = { onSelectEmbossStyle(entry.style) }
                            )
                        }
                    }
                }
            }
        } else {
            // STEP 2: Settings panel for whichever of the 24 effects is active
            val activeUnifiedType = draftUnifiedEffect.type
            val activeDepthType = draftDepthEffect.type
            val activeEmbossStyle = draftEmbossEffect.style

            val title = when {
                activeUnifiedType != null -> activeUnifiedType.displayName
                activeDepthType != null -> activeDepthType.shortName
                activeEmbossStyle != null -> activeEmbossStyle.shortName
                else -> "Effect"
            }
            val subtitle = when {
                activeUnifiedType != null -> activeUnifiedType.description
                activeDepthType != null -> activeDepthType.description
                activeEmbossStyle != null -> activeEmbossStyle.description
                else -> ""
            }
            val fallbackThumb = when {
                activeUnifiedType != null -> unifiedThumbnails[activeUnifiedType]
                activeDepthType != null -> depthThumbnails[activeDepthType]
                activeEmbossStyle != null -> embossThumbnails[activeEmbossStyle]
                else -> null
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.cardElevated)
                        .border(1.dp, palette.borderSubtle.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                        .padding(start = 2.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBackToGallery,
                        modifier = Modifier.testTag("effect_back_to_gallery")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to effects",
                            tint = palette.textPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            color = palette.textPrimary,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (subtitle.isNotBlank()) {
                            Text(
                                text = subtitle,
                                color = palette.textSecondary,
                                fontFamily = InterFont,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (isProcessingPreview || isRenderingFinal) {
                        CircularProgressIndicator(
                            color = palette.textPrimary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                BeforeAfterComparisonRow(
                    sourceBitmap = sourceBitmap,
                    afterBitmap = previewBitmap ?: fallbackThumb,
                    showBeforeOnCanvas = showBeforeComparison,
                    onSelectBeforeOnCanvas = onToggleBeforeComparison
                )

                Spacer(Modifier.height(10.dp))

                when {
                    activeUnifiedType != null -> {
                        val intensity = draftUnifiedEffect.clampedIntensity()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(palette.cardSurface)
                                .border(1.dp, palette.borderSubtle.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Intensity",
                                    color = palette.textPrimary,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = "${intensity.roundToInt()}%",
                                    color = palette.textPrimary,
                                    fontFamily = JetBrainsMonoFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.5.sp
                                )
                            }
                            Slider(
                                value = intensity,
                                onValueChange = onUnifiedIntensityChange,
                                valueRange = UnifiedEffectData.MIN_INTENSITY..UnifiedEffectData.MAX_INTENSITY,
                                colors = SliderDefaults.colors(
                                    thumbColor = palette.textPrimary,
                                    activeTrackColor = palette.textPrimary,
                                    inactiveTrackColor = palette.borderSubtle
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("effect_intensity_slider")
                            )

                            if (activeUnifiedType.supportsColorPalette) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "Shadow Color",
                                    color = palette.textSecondary,
                                    fontFamily = InterFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp
                                )
                                Spacer(Modifier.height(4.dp))
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    items(UnifiedEffectData.COLORED_SHADOW_PALETTE) { colorArgb ->
                                        val selected = draftUnifiedEffect.shadowColorArgb == colorArgb
                                        val borderColor by animateColorAsState(
                                            targetValue = if (selected) palette.textPrimary else Color.Transparent,
                                            label = "shadow_swatch_border"
                                        )
                                        Box(
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clip(CircleShape)
                                                .clickable { onColoredShadowColorChange(colorArgb) }
                                                .padding(6.dp)
                                                .testTag("colored_shadow_swatch_${colorArgb.toString(16)}"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(30.dp)
                                                    .clip(CircleShape)
                                                    .border(2.dp, borderColor, CircleShape)
                                                    .padding(2.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(colorArgb))
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    activeDepthType != null -> {
                        DepthEffectControllersPanel(
                            effect = draftDepthEffect,
                            onDepthChange = onDepthValueChange,
                            onColorBlendChange = onExtrusionColorBlendChange,
                            onSolidColorChange = onExtrusionColorChange
                        )
                    }

                    activeEmbossStyle != null -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(palette.cardSurface)
                                .border(1.dp, palette.borderSubtle.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 10.dp, vertical = 14.dp)
                        ) {
                            EmbossDepthController(
                                depth = draftEmbossEffect.depth,
                                onDepthChange = onEmbossDepthChange
                            )
                        }
                    }
                }

                if (errorMessage != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = errorMessage,
                        color = Color(0xFFFF8A80),
                        fontFamily = InterFont,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun BeforeAfterComparisonRow(
    sourceBitmap: Bitmap?,
    afterBitmap: Bitmap?,
    showBeforeOnCanvas: Boolean,
    onSelectBeforeOnCanvas: (Boolean) -> Unit
) {
    val palette = LocalS5Palette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.cardSurface)
            .border(1.dp, palette.borderSubtle.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
            .padding(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Compare,
                contentDescription = "Before and After",
                tint = palette.textSecondary,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = "Before & After",
                color = palette.textPrimary,
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.5.sp
            )
        }

        Spacer(Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ComparisonTile(
                label = "Before",
                bitmap = sourceBitmap,
                isActive = showBeforeOnCanvas,
                onClick = { onSelectBeforeOnCanvas(true) },
                testTag = "effect_compare_before",
                modifier = Modifier.weight(1f)
            )
            ComparisonTile(
                label = "After",
                bitmap = afterBitmap,
                isActive = !showBeforeOnCanvas,
                onClick = { onSelectBeforeOnCanvas(false) },
                testTag = "effect_compare_after",
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ComparisonTile(
    label: String,
    bitmap: Bitmap?,
    isActive: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
    val imageBitmap = remember(bitmap) { bitmap?.takeIf { !it.isRecycled }?.asImageBitmap() }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(palette.cardElevated)
            .border(
                width = if (isActive) 1.5.dp else 1.dp,
                color = if (isActive) palette.selectionBorder else palette.borderSubtle.copy(alpha = 0.6f),
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(5.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(SampleCardSurfaceBrush),
            contentAlignment = Alignment.Center
        ) {
            if (imageBitmap != null) {
                Image(
                    bitmap = imageBitmap,
                    contentDescription = label,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(2.dp)
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = label,
                    tint = Color(0xFF64748B),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            color = if (isActive) palette.textPrimary else palette.textSecondary,
            fontFamily = InterFont,
            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
            fontSize = 11.sp
        )
    }
}

@Composable
private fun EffectSampleCard(
    label: String,
    thumbnail: Bitmap?,
    isSelected: Boolean,
    isSaved: Boolean,
    isLoading: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val palette = LocalS5Palette.current
    val borderColor = if (isSelected) palette.selectionBorder else palette.borderSubtle.copy(alpha = 0.7f)
    val borderWidth = if (isSelected) 2.dp else 1.dp
    val imageBitmap = remember(thumbnail) { thumbnail?.takeIf { !it.isRecycled }?.asImageBitmap() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isSelected) palette.cardElevated else palette.cardSurface)
            .border(borderWidth, borderColor, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(6.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.18f)
                .clip(RoundedCornerShape(8.dp))
                .background(SampleCardSurfaceBrush),
            contentAlignment = Alignment.Center
        ) {
            if (imageBitmap != null) {
                Image(
                    bitmap = imageBitmap,
                    contentDescription = label,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (isLoading) {
                CircularProgressIndicator(
                    color = Color(0xFF475569),
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(20.dp)
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = label,
                    tint = Color(0xFF64748B),
                    modifier = Modifier.size(24.dp)
                )
            }

            if (isSaved) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF111827)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Applied",
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        Text(
            text = label,
            color = if (isSelected) palette.textPrimary else palette.textSecondary,
            fontFamily = InterFont,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            fontSize = 11.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
