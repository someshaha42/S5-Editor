package com.example.features.home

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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.model.EditorProject
import com.example.core.model.formatShortTimeUs
import com.example.features.editor.S5UiState
import com.example.features.editor.SortOrder
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(
    state: S5UiState,
    onCreateProject: () -> Unit,
    onOpenProject: (String) -> Unit,
    onRenameProject: (String, String) -> Unit,
    onDuplicateProject: (String) -> Unit,
    onDeleteProject: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onChangeSort: (SortOrder) -> Unit,
    onToggleSelectMode: () -> Unit,
    onToggleSelectProject: (String) -> Unit,
    onDeleteSelected: () -> Unit
) {
    val palette = LocalS5Palette.current
    var showSortMenu by remember { mutableStateOf(false) }
    var renamingProject by remember { mutableStateOf<EditorProject?>(null) }
    var renameText by remember { mutableStateOf("") }

    val sortedProjects = remember(state.projects, state.sortOrder) {
        when (state.sortOrder) {
            SortOrder.DATE_MODIFIED -> state.projects.sortedByDescending { it.modifiedAtMillis }
            SortOrder.NAME_AZ -> state.projects.sortedBy { it.name.lowercase() }
            SortOrder.DURATION -> state.projects.sortedByDescending { it.endingPointUs }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.backgroundBrush)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header: "Video Editor" + puffy white Settings gear icon
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.home_title),
                    color = palette.textPrimary,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp
                )
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("home_settings_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(palette.cardElevated),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = stringResource(R.string.cd_settings),
                            tint = palette.textPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Single top "+ Create New" CTA card using centralized soft-white primary surface
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .height(112.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.textPrimary)
                    .border(1.dp, palette.borderSubtle, RoundedCornerShape(16.dp))
                    .clickable(onClick = onCreateProject)
                    .testTag("home_create_new_card"),
                contentAlignment = Alignment.Center
            ) {
                val ctaFg = palette.onPrimaryAction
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

            Spacer(Modifier.height(22.dp))

            // Sort dropdown + Select button row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showSortMenu = true }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = state.sortOrder.label,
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

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (state.isSelectionModeHome && state.selectedHomeProjectIds.isNotEmpty()) {
                        IconButton(onClick = onDeleteSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = "Delete selected projects",
                                tint = palette.textPrimary
                            )
                        }
                    }
                    TextButton(onClick = onToggleSelectMode) {
                        Text(
                            text = if (state.isSelectionModeHome) stringResource(R.string.done_action)
                            else stringResource(R.string.select_action),
                            color = palette.textPrimary,
                            fontFamily = InterFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // Project List
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(sortedProjects, key = { it.id }) { project ->
                    ProjectCardItem(
                        project = project,
                        isSelectionMode = state.isSelectionModeHome,
                        isSelected = project.id in state.selectedHomeProjectIds,
                        onClick = {
                            if (state.isSelectionModeHome) onToggleSelectProject(project.id)
                            else onOpenProject(project.id)
                        },
                        onRename = {
                            renameText = project.name
                            renamingProject = project
                        },
                        onDuplicate = { onDuplicateProject(project.id) },
                        onDelete = { onDeleteProject(project.id) }
                    )
                }
            }
        }
    }

    if (renamingProject != null) {
        AlertDialog(
            onDismissRequest = { renamingProject = null },
            containerColor = palette.cardSurface,
            title = { Text("Rename Project", color = palette.textPrimary) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    label = { Text("Project name", color = palette.textSecondary) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = palette.textPrimary,
                        unfocusedTextColor = palette.textPrimary,
                        focusedBorderColor = palette.textPrimary,
                        unfocusedBorderColor = palette.borderSubtle,
                        cursorColor = palette.textPrimary
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    renamingProject?.let { onRenameProject(it.id, renameText) }
                    renamingProject = null
                }) { Text("Save", color = palette.textPrimary) }
            },
            dismissButton = {
                TextButton(onClick = { renamingProject = null }) {
                    Text("Cancel", color = palette.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun ProjectCardItem(
    project: EditorProject,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    val palette = LocalS5Palette.current
    var showMenu by remember { mutableStateOf(false) }
    val dateFormat = remember { SimpleDateFormat("yyyy.MM.dd  a hh:mm", Locale.getDefault()) }
    val firstVisual = remember(project.layers) {
        project.layers.firstOrNull { it.mediaUri != null || it.useDemoArt }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (isSelected) palette.cardElevated else palette.cardSurface)
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = if (isSelected) palette.selectionBorder else palette.borderSubtle,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(12.dp)
            .testTag("project_item_card"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Thumbnail square (flat dark charcoal placeholder matching reference system)
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.cardElevated)
                .border(1.dp, palette.divider, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            when {
                project.coverUri != null -> AsyncImage(
                    model = project.coverUri,
                    contentDescription = project.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                firstVisual?.mediaUri != null -> AsyncImage(
                    model = firstVisual.mediaUri,
                    contentDescription = project.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                firstVisual?.useDemoArt == true -> Image(
                    painter = painterResource(R.drawable.img_demo_scene),
                    contentDescription = project.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Spacer(Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = project.name,
                color = palette.textPrimary,
                fontFamily = InterFont,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = dateFormat.format(Date(project.modifiedAtMillis)),
                color = palette.textMuted,
                fontFamily = InterFont,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Smartphone,
                    contentDescription = null,
                    tint = palette.textSecondary,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "${project.aspectRatio.label}  |  ${formatShortTimeUs(project.endingPointUs)}  |  ${"%.1f".format(project.sizeKb)} KB",
                    color = palette.textSecondary,
                    fontFamily = JetBrainsMonoFont,
                    fontSize = 11.sp
                )
            }
        }

        if (isSelectionMode) {
            Icon(
                imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = if (isSelected) "Selected" else "Not selected",
                tint = if (isSelected) palette.textPrimary else palette.textMuted,
                modifier = Modifier.size(26.dp)
            )
        } else {
            Box {
                IconButton(onClick = { showMenu = true }) {
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = "Project options",
                        tint = palette.textPrimary
                    )
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                    modifier = Modifier.background(palette.cardElevated)
                ) {
                    DropdownMenuItem(
                        text = { Text("Rename", color = palette.textPrimary) },
                        onClick = { showMenu = false; onRename() }
                    )
                    DropdownMenuItem(
                        text = { Text("Duplicate", color = palette.textPrimary) },
                        onClick = { showMenu = false; onDuplicate() }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = palette.textPrimary) },
                        onClick = { showMenu = false; onDelete() }
                    )
                }
            }
        }
    }
}
