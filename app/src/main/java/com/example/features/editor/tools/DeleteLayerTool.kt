package com.example.features.editor.tools

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.LocalS5Palette

/**
 * Dedicated Delete Layer tool button & icon for the editor Control Bar.
 */
@Composable
fun DeleteLayerToolButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
    IconButton(
        onClick = onClick,
        modifier = modifier.testTag("control_delete_button")
    ) {
        Icon(
            imageVector = Icons.Outlined.Delete,
            contentDescription = stringResource(R.string.cd_delete_layer),
            tint = palette.textPrimary,
            modifier = Modifier.size(25.dp)
        )
    }
}
