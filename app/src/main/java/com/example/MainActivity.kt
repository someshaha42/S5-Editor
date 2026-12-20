package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.features.editor.AppRoute
import com.example.features.editor.EditorScreen
import com.example.features.editor.EditorViewModel
import com.example.features.home.HomeScreen
import com.example.features.settings.SettingsScreen
import com.example.ui.theme.S5EditorTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            val viewModel: EditorViewModel = viewModel()
            val state by viewModel.uiState.collectAsStateWithLifecycle()

            S5EditorTheme(themeMode = state.settings.themeMode) {
                when (state.route) {
                    AppRoute.HOME -> HomeScreen(
                        state = state,
                        onCreateProject = { viewModel.createAndOpenProject(includeDemoClip = true) },
                        onOpenProject = { viewModel.openProject(it) },
                        onRenameProject = { id, name -> viewModel.renameProject(id, name) },
                        onDuplicateProject = { viewModel.duplicateProject(it) },
                        onDeleteProject = { viewModel.deleteProject(it) },
                        onOpenSettings = { viewModel.openSettings() },
                        onChangeSort = { viewModel.setSortOrder(it) },
                        onToggleSelectMode = { viewModel.toggleHomeSelectionMode() },
                        onToggleSelectProject = { viewModel.toggleHomeProjectSelection(it) },
                        onDeleteSelected = { viewModel.deleteSelectedHomeProjects() }
                    )
                    AppRoute.EDITOR -> EditorScreen(
                        state = state,
                        viewModel = viewModel
                    )
                    AppRoute.SETTINGS -> SettingsScreen(
                        settings = state.settings,
                        onUpdateSettings = { viewModel.updateSettings(it) },
                        onResetSettings = { viewModel.resetSettings() },
                        onBack = { viewModel.closeSettings() }
                    )
                }
            }
        }
    }
}
