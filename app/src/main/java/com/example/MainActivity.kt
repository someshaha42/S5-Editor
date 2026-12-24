package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.export.intelligence.EngineInitializationDialog
import com.example.core.export.intelligence.InitializationState
import com.example.core.model.ProjectPanelMode
import com.example.features.editor.AppRoute
import com.example.features.editor.EditorScreen
import com.example.features.editor.EditorViewModel
import com.example.features.home.HomeScreen
import com.example.features.panels.ProjectSettingsExportPanel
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
            val context = LocalContext.current

            val notifPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) {
                // Start initialization regardless of whether notification permission was granted or denied
                viewModel.startHardwareInitialization()
            }

            val launchEngineInit: () -> Unit = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    viewModel.startHardwareInitialization()
                }
            }

            S5EditorTheme(themeMode = state.settings.themeMode) {
                when (state.route) {
                    AppRoute.HOME -> {
                        BackHandler(enabled = state.showCreateProjectSheet) {
                            viewModel.dismissCreateProjectPanel()
                        }
                        Box(modifier = Modifier.fillMaxSize()) {
                            HomeScreen(
                                state = state,
                                onCreateProject = { viewModel.openCreateProjectPanel() },
                                onOpenProject = { viewModel.openProject(it) },
                                onRenameProject = { id, name -> viewModel.renameProject(id, name) },
                                onDuplicateProject = { viewModel.duplicateProject(it) },
                                onDeleteProject = { viewModel.deleteProject(it) },
                                onOpenSettings = { viewModel.openSettings() },
                                onChangeSort = { viewModel.setSortOrder(it) },
                                onToggleSelectMode = { viewModel.toggleHomeSelectionMode() },
                                onToggleSelectProject = { viewModel.toggleHomeProjectSelection(it) },
                                onDeleteSelected = { viewModel.deleteSelectedHomeProjects() },
                                onRetryHardwareInit = launchEngineInit
                            )
                            if (state.showHardwareInitDialog && !state.showCreateProjectSheet) {
                                EngineInitializationDialog(
                                    isRefreshNeeded = state.hardwareInitState is InitializationState.NeedsRefresh,
                                    onStartEngineTest = launchEngineInit,
                                    onDismiss = { viewModel.dismissHardwareInitDialog() }
                                )
                            }
                            AnimatedVisibility(
                                visible = state.showCreateProjectSheet,
                                enter = slideInVertically(tween(260)) { it / 6 } + fadeIn(tween(220)),
                                exit = slideOutVertically(tween(220)) { it / 6 } + fadeOut(tween(180))
                            ) {
                                ProjectSettingsExportPanel(
                                    mode = ProjectPanelMode.CREATE_PROJECT,
                                    config = state.createProjectConfig,
                                    aspectRatio = state.createProjectAspectRatio,
                                    customWidth = state.createProjectCustomWidth,
                                    customHeight = state.createProjectCustomHeight,
                                    canvasBackground = state.createProjectBackground,
                                    onUpdateConfig = { viewModel.updateCreateProjectConfig(it) },
                                    onSelectAspectRatio = { viewModel.setCreateProjectAspectRatio(it) },
                                    onApplyCustomAspectRatio = { w, h -> viewModel.setCreateProjectCustomAspectRatio(w, h) },
                                    onUpdateCanvasBackground = { viewModel.updateCreateProjectBackground(it) },
                                    onCreateProjectClick = { viewModel.confirmCreateProject(includeDemoClip = true) },
                                    onDismiss = { viewModel.dismissCreateProjectPanel() }
                                )
                            }
                        }
                    }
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
