package com.example.features.home.tools

import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalS5Palette

/**
 * Dedicated Select / Done and bulk Delete Selected controls for the Home Screen.
 */
@Composable
fun SelectProjectsControl(
    isSelectionMode: Boolean,
    hasSelectedItems: Boolean,
    onToggleSelectMode: () -> Unit,
    onDeleteSelected: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isSelectionMode && hasSelectedItems) {
            IconButton(
                onClick = onDeleteSelected,
                modifier = Modifier.testTag("home_delete_selected_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = "Delete selected projects",
                    tint = palette.textPrimary
                )
            }
        }
        TextButton(
            onClick = onToggleSelectMode,
            modifier = Modifier.testTag("home_select_toggle_button")
        ) {
            Text(
                text = if (isSelectionMode) stringResource(R.string.done_action)
                else stringResource(R.string.select_action),
                color = palette.textPrimary,
                fontFamily = InterFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp
            )
        }
    }
}
