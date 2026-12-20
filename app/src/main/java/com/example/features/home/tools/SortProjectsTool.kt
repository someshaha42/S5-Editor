package com.example.features.home.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.features.editor.SortOrder
import com.example.ui.theme.InterFont
import com.example.ui.theme.LocalS5Palette

/**
 * Dedicated Sort Projects dropdown tool for the Home Screen.
 */
@Composable
fun SortProjectsControl(
    sortOrder: SortOrder,
    onChangeSort: (SortOrder) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalS5Palette.current
    var showSortMenu by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable { showSortMenu = true }
                .padding(vertical = 8.dp, horizontal = 4.dp)
                .testTag("home_sort_button"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = sortOrder.label,
                color = palette.textPrimary,
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 16.sp
            )
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = "Sort projects",
                tint = palette.textPrimary,
                modifier = Modifier.size(20.dp)
            )
        }
        DropdownMenu(
            expanded = showSortMenu,
            onDismissRequest = { showSortMenu = false },
            modifier = Modifier.background(palette.cardElevated)
        ) {
            SortOrder.entries.forEach { order ->
                DropdownMenuItem(
                    text = { Text(order.label, color = palette.textPrimary) },
                    onClick = {
                        onChangeSort(order)
                        showSortMenu = false
                    }
                )
            }
        }
    }
}
