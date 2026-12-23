package com.example.features.panels.tools

import android.graphics.Bitmap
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.emboss.EmbossDepthController
import com.example.core.emboss.EmbossEffectData
import com.example.core.emboss.EmbossStyle
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalS5Palette

/**
 * Effect Option Panel with strict two-step flow:
 * 1. Vertical scrolling sample-image gallery of all 8 CPU-generated Emboss/Deboss effects.
 *    Each card shows the rendered sample preview image with the effect name below it.
 *    Tapping an effect previews it live on the canvas object and opens Step 2.
 * 2. Settings panel containing ONLY the single Depth Slider (0..100, default 50).
 *    Tapping the header checkmark (✓) saves & renders the final full-resolution CPU effect.
 */
@Composable
fun EffectPanelBody(
    draftEffect: EmbossEffectData,
    savedEffect: EmbossEffectData?,
    isShowingSettings: Boolean,
    thumbnails: Map<EmbossStyle, Bitmap>,
    isGeneratingThumbnails: Boolean,
    isProcessingPreview: Boolean,
    isRenderingFinal: Boolean,
    errorMessage: String?,
    onSelectEffect: (EmbossStyle) -> Unit,
    onDepthChange: (Float) -> Unit,
    onBackToGallery: () -> Unit,
    onClearEffect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        if (!isShowingSettings) {
            // STEP 1: Vertically scrollable sample preview gallery
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Tap an effect to preview",
                    color = palette.textSecondary,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp
                )
                if (draftEffect.style != null || savedEffect?.style != null) {
                    Row(
                        modifier = Modifier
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

            if (errorMessage != null) {
                Text(
                    text = errorMessage,
                    color = Color(0xFFFF8A80),
                    fontFamily = InterFont,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                )
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(top = 6.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("effect_gallery_grid")
            ) {
                items(
                    items = EmbossStyle.entries,
                    key = { it.name }
                ) { style ->
                    val isSelected = draftEffect.style == style
                    val isSaved = savedEffect?.style == style && draftEffect.style == style
                    val thumbnail = thumbnails[style]

                    EffectSampleCard(
                        style = style,
                        thumbnail = thumbnail,
                        isSelected = isSelected,
                        isSaved = isSaved,
                        isLoading = thumbnail == null && isGeneratingThumbnails,
                        onClick = { onSelectEffect(style) }
                    )
                }
            }
        } else {
            // STEP 2: Settings panel for the chosen effect — ONLY the single Depth Slider
            val activeStyle = draftEffect.style ?: EmbossStyle.CLASSIC_DIRECTIONAL_EMBOSS
            val thumb = thumbnails[activeStyle]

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
                if (thumb != null && !thumb.isRecycled) {
                    Image(
                        bitmap = thumb.asImageBitmap(),
                        contentDescription = activeStyle.shortName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, palette.borderSubtle, RoundedCornerShape(8.dp))
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeStyle.shortName,
                        color = palette.textPrimary,
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = activeStyle.description,
                        color = palette.textSecondary,
                        fontFamily = InterFont,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (isProcessingPreview || isRenderingFinal) {
                    CircularProgressIndicator(
                        color = palette.textPrimary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // STRICT REQUIREMENT: ONLY ONE USER CONTROLLER — DEPTH (0..100, default 50)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.cardSurface)
                    .border(1.dp, palette.borderSubtle.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 10.dp, vertical = 14.dp)
            ) {
                EmbossDepthController(
                    depth = draftEffect.depth,
                    onDepthChange = onDepthChange
                )
            }

            Spacer(Modifier.height(10.dp))

            Text(
                text = "Tap ✓ above to apply this effect at full resolution.",
                color = palette.textMuted,
                fontFamily = InterFont,
                fontSize = 11.5.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            if (errorMessage != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = errorMessage,
                    color = Color(0xFFFF8A80),
                    fontFamily = InterFont,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun EffectSampleCard(
    style: EmbossStyle,
    thumbnail: Bitmap?,
    isSelected: Boolean,
    isSaved: Boolean,
    isLoading: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalS5Palette.current
    val borderColor = if (isSelected) palette.selectionBorder else palette.borderSubtle.copy(alpha = 0.7f)
    val borderWidth = if (isSelected) 2.dp else 1.dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isSelected) palette.cardElevated else palette.cardSurface)
            .border(borderWidth, borderColor, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(6.dp)
            .testTag("effect_card_${style.name.lowercase()}"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.18f)
                .clip(RoundedCornerShape(8.dp))
                .background(palette.canvasCheckerDark),
            contentAlignment = Alignment.Center
        ) {
            if (thumbnail != null && !thumbnail.isRecycled) {
                Image(
                    bitmap = thumbnail.asImageBitmap(),
                    contentDescription = style.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (isLoading) {
                CircularProgressIndicator(
                    color = palette.textSecondary,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(20.dp)
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = style.displayName,
                    tint = palette.textMuted,
                    modifier = Modifier.size(26.dp)
                )
            }

            if (isSaved) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(palette.textPrimary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Applied",
                        tint = palette.onPrimaryAction,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        Text(
            text = style.shortName,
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
