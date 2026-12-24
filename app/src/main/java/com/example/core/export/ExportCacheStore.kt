package com.example.core.export

import android.content.Context
import com.example.core.model.EditorProject
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

@Serializable
data class CachedExportMetadata(
    val projectId: String,
    val fingerprint: String,
    val specSummary: String,
    val durationUs: Long,
    val updatedAtMillis: Long
)

data class CachedExportEntry(
    val mp4File: File,
    val specSummary: String,
    val durationUs: Long
)

/**
 * Stores a copy of the latest completed MP4 export per project alongside a deterministic
 * content SHA-256 fingerprint of all visual, audio, keyframe, background, aspect ratio,
 * and export settings.
 *
 * When a user hits Export again without changing anything in the project, the exporter
 * detects the exact fingerprint match and copies the previous MP4 directly to Gallery
 * instead of re-encoding from scratch.
 */
object ExportCacheStore {

    private const val CACHE_DIR_NAME = "s5_export_cache"
    private const val MAX_CACHED_PROJECTS = 3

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
            keyframeTracks = project.keyframeTracks.toSortedMap()
        )
        val payload = json.encodeToString(canonical)
        val digest = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun findMatchingCachedFile(
        context: Context,
        projectId: String,
        fingerprint: String
    ): CachedExportEntry? {
        return runCatching {
            val dir = cacheDir(context)
            val safeId = sanitizeId(projectId)
            val metaFile = File(dir, "$safeId.meta")
            val mp4File = File(dir, "$safeId.mp4")
            if (!metaFile.exists() || !mp4File.exists() || mp4File.length() <= 0L) {
                return null
            }
            val meta = json.decodeFromString<CachedExportMetadata>(metaFile.readText())
            if (meta.fingerprint == fingerprint) {
                CachedExportEntry(
                    mp4File = mp4File,
                    specSummary = meta.specSummary,
                    durationUs = meta.durationUs
                )
            } else {
                null
            }
        }.getOrNull()
    }

    fun saveCachedExport(
        context: Context,
        projectId: String,
        fingerprint: String,
        sourceMp4: File,
        specSummary: String,
        durationUs: Long
    ) {
        if (!sourceMp4.exists() || sourceMp4.length() <= 0L) return
        runCatching {
            val dir = cacheDir(context)
            val safeId = sanitizeId(projectId)
            val tmpMp4 = File(dir, "$safeId.mp4.tmp")
            val finalMp4 = File(dir, "$safeId.mp4")
            val metaFile = File(dir, "$safeId.meta")

            sourceMp4.inputStream().use { input ->
                tmpMp4.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 256 * 1024)
                    output.flush()
                }
            }
            if (finalMp4.exists()) finalMp4.delete()
            if (!tmpMp4.renameTo(finalMp4)) {
                tmpMp4.copyTo(finalMp4, overwrite = true)
                tmpMp4.delete()
            }
            val meta = CachedExportMetadata(
                projectId = projectId,
                fingerprint = fingerprint,
                specSummary = specSummary,
                durationUs = durationUs,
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

    private fun pruneOldEntries(dir: File, keepId: String) {
        val metas = dir.listFiles { f -> f.extension == "meta" }?.toList().orEmpty()
        if (metas.size <= MAX_CACHED_PROJECTS) return
        val sortedOldestFirst = metas
            .filter { it.nameWithoutExtension != keepId }
            .sortedBy { it.lastModified() }
        val excess = metas.size - MAX_CACHED_PROJECTS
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
