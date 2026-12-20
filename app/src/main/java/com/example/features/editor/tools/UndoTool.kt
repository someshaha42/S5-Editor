package com.example.features.editor.tools

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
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
 * Dedicated Undo tool button & icon for the editor Control Bar.
 */
@Composable
fun UndoToolButton(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.testTag("control_undo_button")
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.Undo,
            contentDescription = stringResource(R.string.cd_undo),
            tint = if (enabled) palette.textPrimary else palette.textMuted,
            modifier = Modifier.size(25.dp)
        )
    }
}
