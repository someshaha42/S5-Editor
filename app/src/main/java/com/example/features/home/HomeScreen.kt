package com.example.features.home

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.export.ExportState
import com.example.core.model.EditorProject
import com.example.features.editor.S5UiState
import com.example.features.editor.SortOrder
import com.example.features.home.tools.CreateNewProjectCard
import com.example.features.home.tools.HomeSettingsButton
import com.example.features.home.tools.ProjectCardItem
import com.example.features.home.tools.RenameProjectDialog
import com.example.features.home.tools.SelectProjectsControl
import com.example.features.home.tools.SortProjectsControl
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette
import kotlin.math.roundToInt

/**
 * Home Screen orchestrating dedicated per-tool files under features/home/tools/:
 * - SettingsButtonTool.kt
 * - CreateNewProjectTool.kt
 * - SortProjectsTool.kt
 * - SelectProjectsTool.kt
 * - ProjectCardTool.kt
 * - RenameProjectDialogTool.kt
 */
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
    onDeleteSelected: () -> Unit,
    onOpenActiveExport: () -> Unit = {}
) {
    val palette = LocalS5Palette.current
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
            // Header: "Video Editor" + Settings tool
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
                HomeSettingsButton(onClick = onOpenSettings)
            }

            // Live background export status banner (visible when returning to Home while exporting)
            val activeExport = state.exportState
            if (activeExport is ExportState.Running || activeExport is ExportState.Success) {
                val pct = (state.exportProgress * 100f).roundToInt().coerceIn(0, 100)
                val title = when (activeExport) {
                    is ExportState.Running -> "Exporting ${state.activeExportProjectName ?: "video"} · $pct%"
                    is ExportState.Success -> "Export complete · ${activeExport.displayName}"
                    else -> ""
                }
                Surface(
                    onClick = onOpenActiveExport,
                    shape = RoundedCornerShape(14.dp),
                    color = palette.cardElevated,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("home_active_export_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = title,
                                color = palette.textPrimary,
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "View",
                                color = palette.effectAccent,
                                fontFamily = JetBrainsMonoFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                        if (activeExport is ExportState.Running) {
                            LinearProgressIndicator(
                                progress = { state.exportProgress.coerceIn(0f, 1f) },
                                color = palette.effectAccent,
                                trackColor = palette.cardSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            // Create New Project card tool
            CreateNewProjectCard(onClick = onCreateProject)

            Spacer(Modifier.height(22.dp))

            // Sort dropdown + Select / Delete tools row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                SortProjectsControl(
                    sortOrder = state.sortOrder,
                    onChangeSort = onChangeSort
                )
                SelectProjectsControl(
                    isSelectionMode = state.isSelectionModeHome,
                    hasSelectedItems = state.selectedHomeProjectIds.isNotEmpty(),
                    onToggleSelectMode = onToggleSelectMode,
                    onDeleteSelected = onDeleteSelected
                )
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
        RenameProjectDialog(
            name = renameText,
            onNameChange = { renameText = it },
            onConfirm = {
                renamingProject?.let { onRenameProject(it.id, renameText) }
                renamingProject = null
            },
            onDismiss = { renamingProject = null }
        )
    }
}
