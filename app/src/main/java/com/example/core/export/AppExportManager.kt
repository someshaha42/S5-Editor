package com.example.core.export

import android.app.Application
import android.graphics.Bitmap
import com.example.core.model.CanvasExportBackground
import com.example.core.model.EditorProject
import com.example.core.model.ExportFormatOption
import com.example.core.model.ExportHistoryEntry
import com.example.core.storage.ProjectRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

data class AppExportSnapshot(
    val exportState: ExportState = ExportState.Idle,
    val projectId: String? = null,
    val projectName: String? = null,
    val activeExportFormat: String? = null,
    val exportProgress: Float = 0f,
    val isExporting: Boolean = false,
    val exportMessage: String? = null,
    val latestHistory: List<ExportHistoryEntry>? = null,
    val completionEventId: Long = 0L,
    val lastSavedFolder: String? = null
)

/**
 * Application-scoped export coordinator.
 *
 * Keeps video/audio rendering and muxing alive across Back navigation, Activity backgrounding,
 * and ViewModel recreation so leaving the Export screen or backing out of the app never cancels
 * an active export or starts a duplicate job when returning.
 */
object AppExportManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Any()
    private var activeExportJob: Job? = null
    private var completionCounter: Long = 0L

    private val _state = MutableStateFlow(AppExportSnapshot())
    val state: StateFlow<AppExportSnapshot> = _state.asStateFlow()

    fun isRunning(): Boolean = synchronized(lock) {
        activeExportJob?.isActive == true || _state.value.exportState is ExportState.Running
    }

    suspend fun tryShowExistingExport(
        application: Application,
        project: EditorProject,
        fallbackPreviewBitmap: Bitmap?
    ): Boolean = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val existing = ExportCacheStore.findExistingExport(application, project) ?: return@withContext false
        val previewThumb = fallbackPreviewBitmap
            ?: ExportCacheStore.loadThumbnailFromUri(application, existing.uri)
        synchronized(lock) {
            if (activeExportJob?.isActive == true || _state.value.exportState is ExportState.Running) {
                return@withContext true
            }
            val fmt = ExportFormatOption.MP4
            val cur = _state.value
            _state.value = AppExportSnapshot(
                exportState = ExportState.Success(
                    format = fmt,
                    uri = existing.uri,
                    displayName = existing.displayName,
                    galleryFolder = existing.galleryFolder,
                    specSummary = existing.specSummary,
                    fileSizeLabel = ProjectMediaExporter.formatFileSize(existing.sizeBytes),
                    durationLabel = existing.durationLabel,
                    mimeType = existing.mimeType,
                    previewBitmap = previewThumb,
                    isAlreadyExported = true
                ),
                projectId = project.id,
                projectName = project.name,
                activeExportFormat = null,
                exportProgress = 1f,
                isExporting = false,
                exportMessage = "Already saved in ${existing.galleryFolder}",
                latestHistory = cur.latestHistory,
                completionEventId = cur.completionEventId,
                lastSavedFolder = existing.galleryFolder
            )
            true
        }
    }

    fun startExport(
        application: Application,
        project: EditorProject,
        previewFrameWidthPx: Int,
        previewFrameHeightPx: Int,
        fallbackPreviewBitmap: Bitmap?
    ) {
        synchronized(lock) {
            if (activeExportJob?.isActive == true || _state.value.exportState is ExportState.Running) {
                return
            }

            val fmt = ExportFormatOption.MP4
            val cfg = project.exportConfig.normalizedAudio()
            val startedAt = System.currentTimeMillis()

            _state.value = AppExportSnapshot(
                exportState = ExportState.Running(
                    format = fmt,
                    progress = 0.02f,
                    stageLabel = "Preparing video export...",
                    detailLabel = "${project.name} · ${fmt.label}",
                    startedAtMillis = startedAt
                ),
                projectId = project.id,
                projectName = project.name,
                activeExportFormat = fmt.historyFormat,
                exportProgress = 0.02f,
                isExporting = true,
                exportMessage = null,
                latestHistory = _state.value.latestHistory,
                completionEventId = _state.value.completionEventId,
                lastSavedFolder = _state.value.lastSavedFolder
            )

            activeExportJob = scope.launch {
                val repository = ProjectRepository(application)
                try {
                    val result = ProjectMediaExporter.exportMp4Video(
                        context = application,
                        project = project,
                        previewFrameWidthPx = previewFrameWidthPx,
                        previewFrameHeightPx = previewFrameHeightPx,
                        fallbackPreviewBitmap = fallbackPreviewBitmap,
                        onProgress = { upd ->
                            val cur = _state.value
                            if (cur.exportState is ExportState.Running) {
                                _state.value = cur.copy(
                                    exportProgress = upd.progress,
                                    exportState = ExportState.Running(
                                        format = fmt,
                                        progress = upd.progress,
                                        stageLabel = upd.stageLabel,
                                        detailLabel = upd.detailLabel,
                                        currentFrame = upd.currentFrame,
                                        totalFrames = upd.totalFrames,
                                        startedAtMillis = startedAt
                                    )
                                )
                            }
                        }
                    )

                    val bgLabel = when (project.canvasBackground.resolveForExport(fmt.historyFormat)) {
                        CanvasExportBackground.TRANSPARENT -> "Transparent"
                        CanvasExportBackground.SOLID_BLACK -> "Black"
                        CanvasExportBackground.SOLID_COLOR -> "Solid Color"
                        CanvasExportBackground.BLUR -> "Blur"
                        CanvasExportBackground.IMAGE -> "Image"
                    }
                    val entry = ExportHistoryEntry(
                        id = UUID.randomUUID().toString(),
                        projectName = project.name,
                        resolution = cfg.resolutionLabel,
                        fps = cfg.frameRate,
                        format = fmt.historyFormat,
                        exportedAtMillis = System.currentTimeMillis(),
                        sizeMb = result.sizeMb,
                        backgroundMode = bgLabel
                    )
                    val existing = repository.loadExports()
                    val nextExports = listOf(entry) + existing
                    repository.saveExports(nextExports)

                    val nextCompletionId = synchronized(lock) {
                        completionCounter += 1L
                        completionCounter
                    }
                    _state.value = AppExportSnapshot(
                        exportState = ExportState.Success(
                            format = fmt,
                            uri = result.uri,
                            displayName = result.displayName,
                            galleryFolder = result.galleryFolder,
                            specSummary = result.specSummary,
                            fileSizeLabel = result.fileSizeLabel,
                            durationLabel = result.durationLabel,
                            mimeType = result.mimeType,
                            previewBitmap = result.previewBitmap
                        ),
                        projectId = project.id,
                        projectName = project.name,
                        activeExportFormat = null,
                        exportProgress = 1f,
                        isExporting = false,
                        exportMessage = "Saved to ${result.galleryFolder}",
                        latestHistory = nextExports,
                        completionEventId = nextCompletionId,
                        lastSavedFolder = result.galleryFolder
                    )
                } catch (ce: CancellationException) {
                    val cur = _state.value
                    _state.value = AppExportSnapshot(
                        latestHistory = cur.latestHistory,
                        completionEventId = cur.completionEventId,
                        lastSavedFolder = cur.lastSavedFolder
                    )
                    throw ce
                } catch (e: Exception) {
                    val cur = _state.value
                    _state.value = AppExportSnapshot(
                        exportState = ExportState.Error(
                            format = fmt,
                            message = e.message ?: "Export failed. Please try again."
                        ),
                        projectId = project.id,
                        projectName = project.name,
                        activeExportFormat = null,
                        exportProgress = 0f,
                        isExporting = false,
                        exportMessage = e.message ?: "Export failed",
                        latestHistory = cur.latestHistory,
                        completionEventId = cur.completionEventId,
                        lastSavedFolder = cur.lastSavedFolder
                    )
                } finally {
                    synchronized(lock) {
                        activeExportJob = null
                    }
                }
            }
        }
    }

    fun cancelExport() {
        val jobToCancel = synchronized(lock) {
            val j = activeExportJob
            activeExportJob = null
            j
        }
        jobToCancel?.cancel()
        val cur = _state.value
        _state.value = AppExportSnapshot(
            latestHistory = cur.latestHistory,
            completionEventId = cur.completionEventId,
            lastSavedFolder = cur.lastSavedFolder
        )
    }

    fun resetIfNotRunning() {
        synchronized(lock) {
            if (activeExportJob?.isActive == true || _state.value.exportState is ExportState.Running) {
                return
            }
            val cur = _state.value
            _state.value = AppExportSnapshot(
                latestHistory = cur.latestHistory,
                completionEventId = cur.completionEventId,
                lastSavedFolder = cur.lastSavedFolder
            )
        }
    }
}
