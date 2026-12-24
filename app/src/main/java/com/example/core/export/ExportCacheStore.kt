package com.example.core.export

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import com.example.core.model.EditorProject
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.roundToInt

@Serializable
data class CachedExportMetadata(
    val projectId: String,
    val fingerprint: String,
    val uriString: String,
    val displayName: String,
    val galleryFolder: String,
    val specSummary: String,
    val sizeBytes: Long,
    val durationLabel: String?,
    val mimeType: String,
    val updatedAtMillis: Long
)

data class ExistingExportMatch(
    val uri: Uri,
    val displayName: String,
    val galleryFolder: String,
    val specSummary: String,
    val sizeBytes: Long,
    val durationLabel: String?,
    val mimeType: String
)

/**
 * Tracks a deterministic SHA-256 content fingerprint of each project's latest completed
 * Gallery export.
 *
 * When the user taps Export again without making any edits and the previously exported
 * Gallery item still exists, the app shows that existing export screen directly instead of
 * re-encoding or writing duplicate files into Gallery.
 */
object ExportCacheStore {

    private const val CACHE_DIR_NAME = "s5_export_cache"
    private const val MAX_TRACKED_PROJECTS = 12

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = false
        encodeDefaults = true
    }

    fun computeFingerprint(project: EditorProject): String {
        val canonical = project.copy(
            name = "",
            createdAtMillis = 0L,
            modifiedAtMillis = 0L,
            coverUri = null,
            sizeKb = 0.0,
            exportConfig = project.exportConfig.normalizedAudio(),
            keyframeTracks = project.keyframeTracks.toSortedMap()
        )
        val payload = "${json.encodeToString(canonical)}|25fps_gop5_vbr_bt709_lim_420_44khz_96kbps_stereo_hybrid_async"
        val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun findExistingExport(
        context: Context,
        project: EditorProject
    ): ExistingExportMatch? {
        return runCatching {
            val fingerprint = computeFingerprint(project)
            val dir = cacheDir(context)
            val safeId = sanitizeId(project.id)
            val metaFile = File(dir, "$safeId.meta")
            if (!metaFile.exists()) return null

            val meta = json.decodeFromString<CachedExportMetadata>(metaFile.readText())
            if (meta.fingerprint != fingerprint) return null

            val uri = Uri.parse(meta.uriString)
            if (!isExportedMediaAvailable(context, uri)) {
                metaFile.delete()
                return null
            }
            ExistingExportMatch(
                uri = uri,
                displayName = meta.displayName,
                galleryFolder = meta.galleryFolder,
                specSummary = meta.specSummary,
                sizeBytes = meta.sizeBytes,
                durationLabel = meta.durationLabel,
                mimeType = meta.mimeType
            )
        }.getOrNull()
    }

    fun saveExportMetadata(
        context: Context,
        projectId: String,
        fingerprint: String,
        uri: Uri,
        displayName: String,
        galleryFolder: String,
        specSummary: String,
        sizeBytes: Long,
        durationLabel: String?,
        mimeType: String
    ) {
        runCatching {
            val dir = cacheDir(context)
            val safeId = sanitizeId(projectId)
            // Clean up any legacy mp4 cache file if present from an older build.
            File(dir, "$safeId.mp4").delete()
            File(dir, "$safeId.mp4.tmp").delete()

            val metaFile = File(dir, "$safeId.meta")
            val meta = CachedExportMetadata(
                projectId = projectId,
                fingerprint = fingerprint,
                uriString = uri.toString(),
                displayName = displayName,
                galleryFolder = galleryFolder,
                specSummary = specSummary,
                sizeBytes = sizeBytes,
                durationLabel = durationLabel,
                mimeType = mimeType,
                updatedAtMillis = System.currentTimeMillis()
            )
            metaFile.writeText(json.encodeToString(meta))
            pruneOldEntries(dir, keepId = safeId)
        }
    }

    fun deleteProjectCache(context: Context, projectId: String) {
        runCatching {
            val dir = cacheDir(context)
            val safeId = sanitizeId(projectId)
            File(dir, "$safeId.mp4").delete()
            File(dir, "$safeId.mp4.tmp").delete()
            File(dir, "$safeId.meta").delete()
        }
    }

    fun loadThumbnailFromUri(context: Context, uri: Uri): Bitmap? {
        val mmr = MediaMetadataRetriever()
        return runCatching {
            mmr.setDataSource(context, uri)
            val frame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                mmr.getScaledFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 720, 720)
            } else {
                mmr.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
            frame?.let {
                val w = it.width.coerceAtLeast(1)
                val h = it.height.coerceAtLeast(1)
                val longest = max(w, h)
                if (longest <= 720) {
                    it
                } else {
                    val scale = 720f / longest.toFloat()
                    val scaled = Bitmap.createScaledBitmap(
                        it,
                        (w * scale).roundToInt().coerceAtLeast(1),
                        (h * scale).roundToInt().coerceAtLeast(1),
                        true
                    )
                    if (scaled !== it && !it.isRecycled) it.recycle()
                    scaled
                }
            }
        }.getOrNull().also { runCatching { mmr.release() } }
    }

    private fun isExportedMediaAvailable(context: Context, uri: Uri): Boolean {
        if (uri.scheme == "file") {
            val path = uri.path ?: return false
            val f = File(path)
            return f.exists() && f.length() > 0L
        }
        return runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                afd.length != 0L
            } ?: false
        }.getOrDefault(false)
    }

    private fun pruneOldEntries(dir: File, keepId: String) {
        val metas = dir.listFiles { f -> f.extension == "meta" }?.toList().orEmpty()
        if (metas.size <= MAX_TRACKED_PROJECTS) return
        val sortedOldestFirst = metas
            .filter { it.nameWithoutExtension != keepId }
            .sortedBy { it.lastModified() }
        val excess = metas.size - MAX_TRACKED_PROJECTS
        for (i in 0 until excess.coerceAtMost(sortedOldestFirst.size)) {
            val base = sortedOldestFirst[i].nameWithoutExtension
            File(dir, "$base.meta").delete()
            File(dir, "$base.mp4").delete()
            File(dir, "$base.mp4.tmp").delete()
        }
    }

    private fun cacheDir(context: Context): File {
        return File(context.filesDir, CACHE_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }
    }

    private fun sanitizeId(projectId: String): String {
        return projectId.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "default" }
    }
}
