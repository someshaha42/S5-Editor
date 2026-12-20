package com.example.features.home.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalS5Palette

/**
 * Dedicated "+ Create New" project button card for the Home Screen.
 */
@Composable
fun CreateNewProjectCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
    val ctaFg = palette.onPrimaryAction
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .height(112.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(palette.textPrimary)
            .border(1.dp, palette.borderSubtle, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("home_create_new_card"),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = stringResource(R.string.create_new),
                tint = ctaFg,
                modifier = Modifier.size(44.dp)
            )
            Text(
                text = stringResource(R.string.create_new),
                color = ctaFg,
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
        }
    }
}
