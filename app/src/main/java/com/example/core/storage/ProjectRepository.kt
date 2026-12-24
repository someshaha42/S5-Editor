package com.example.core.storage

import android.content.Context
import com.example.core.model.AspectRatioPreset
import com.example.core.model.EditorLayer
import com.example.core.model.EditorProject
import com.example.core.model.EditorSettings
import com.example.core.model.ExportHistoryEntry
import com.example.core.model.LayerType
import com.example.core.model.TransformState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Offline-first native JSON persistence repository using Kotlin Serialization.
 * Stores projects, export history, and user settings inside app-private filesDir.
 */
class ProjectRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = false
        encodeDefaults = true
    }

    private val projectsFile: File get() = File(context.filesDir, "s5_projects.json")
    private val settingsFile: File get() = File(context.filesDir, "s5_settings.json")
    private val exportsFile: File get() = File(context.filesDir, "s5_exports.json")

    suspend fun loadProjects(): List<EditorProject> = withContext(Dispatchers.IO) {
        if (!projectsFile.exists()) {
            val starter = createStarterProjects()
            saveProjects(starter)
            return@withContext starter
        }
        runCatching {
            val parsed = json.decodeFromString<List<EditorProject>>(projectsFile.readText())
            parsed.ifEmpty { createStarterProjects() }
                .map { it.copy(exportConfig = it.exportConfig.normalizedAudio()) }
        }.getOrElse { createStarterProjects() }
    }

    suspend fun saveProjects(projects: List<EditorProject>) = withContext(Dispatchers.IO) {
        runCatching {
            projectsFile.writeText(json.encodeToString(projects))
        }
    }

    suspend fun loadSettings(): EditorSettings = withContext(Dispatchers.IO) {
        if (!settingsFile.exists()) return@withContext EditorSettings()
        runCatching {
            json.decodeFromString<EditorSettings>(settingsFile.readText())
        }.getOrDefault(EditorSettings())
    }

    suspend fun saveSettings(settings: EditorSettings) = withContext(Dispatchers.IO) {
        runCatching {
            settingsFile.writeText(json.encodeToString(settings))
        }
    }

    suspend fun loadExports(): List<ExportHistoryEntry> = withContext(Dispatchers.IO) {
        if (!exportsFile.exists()) return@withContext emptyList()
        runCatching {
            json.decodeFromString<List<ExportHistoryEntry>>(exportsFile.readText())
        }.getOrDefault(emptyList())
    }

    suspend fun saveExports(entries: List<ExportHistoryEntry>) = withContext(Dispatchers.IO) {
        runCatching {
            exportsFile.writeText(json.encodeToString(entries))
        }
    }

    fun createNewProject(
        name: String? = null,
        includeDemoClip: Boolean = false,
        aspectRatio: AspectRatioPreset = AspectRatioPreset.RATIO_9_16,
        customAspectWidth: Int = 1080,
        customAspectHeight: Int = 1920,
        canvasBackground: com.example.core.model.CanvasBackgroundSettings =
            com.example.core.model.CanvasBackgroundSettings.defaultLightGrey(),
        exportConfig: com.example.core.model.ProjectExportConfig =
            com.example.core.model.ProjectExportConfig()
    ): EditorProject {
        val now = System.currentTimeMillis()
        val dateStamp = SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date(now))
        val layers = if (includeDemoClip) {
            listOf(
                EditorLayer(
                    id = UUID.randomUUID().toString(),
                    name = "Scene_01.jpg",
                    type = LayerType.PHOTO,
                    useDemoArt = true,
                    startTimeUs = 0L,
                    durationUs = 4_500_000L,
                    trackIndex = 0,
                    isBaseLayer = true,
                    baseTransform = TransformState(),
                    accentColorHex = 0xFF9CA3AF
                )
            )
        } else {
            emptyList()
        }
        return EditorProject(
            id = UUID.randomUUID().toString(),
            name = name ?: dateStamp,
            createdAtMillis = now,
            modifiedAtMillis = now,
            aspectRatio = aspectRatio,
            customAspectWidth = customAspectWidth,
            customAspectHeight = customAspectHeight,
            layers = layers,
            canvasBackground = canvasBackground,
            exportConfig = exportConfig,
            sizeKb = if (includeDemoClip) 12.4 else 1.8
        )
    }

    private fun createStarterProjects(): List<EditorProject> {
        val now = System.currentTimeMillis()
        val dateStamp = SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date(now))
        return listOf(
            EditorProject(
                id = UUID.randomUUID().toString(),
                name = dateStamp,
                createdAtMillis = now,
                modifiedAtMillis = now,
                aspectRatio = AspectRatioPreset.RATIO_9_16,
                layers = listOf(
                    EditorLayer(
                        id = UUID.randomUUID().toString(),
                        name = "GoldenValley.jpg",
                        type = LayerType.PHOTO,
                        useDemoArt = true,
                        startTimeUs = 0L,
                        durationUs = 4_500_000L,
                        trackIndex = 0,
                        isBaseLayer = true,
                        baseTransform = TransformState(),
                        accentColorHex = 0xFFB0B3B8
                    )
                ),
                sizeKb = 1.8
            )
        )
    }
}
