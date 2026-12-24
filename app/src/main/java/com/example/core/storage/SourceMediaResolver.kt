package com.example.core.storage

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import com.example.core.model.EditorLayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class ResolvedSourceMedia(
    val originalUri: String,
    val resolvedUri: String?,
    val exists: Boolean,
    val isHiddenOrTrashed: Boolean = false
)

/**
 * Checks whether a project layer's source media still exists on the device.
 *
 * Behavior:
 * - Normal accessible file/URI -> exists = true, resolvedUri = originalUri.
 * - Hidden / dot-prefixed / Recycle Bin / MediaStore-trashed copy that still exists on the phone
 *   (e.g. `.video.mp4` or `.trashed-123456-video.mp4`) -> exists = true, resolvedUri = hidden URI/path.
 * - Permanently deleted / nonexistent media -> exists = false, resolvedUri = null.
 */
object SourceMediaResolver {

    private val COMMON_BIN_DIRS = listOf(
        ".trash", ".Trash", ".bin", ".Bin", ".recycle", ".RecycleBin", "Trash", ".trashed"
    )

    suspend fun resolveAll(
        context: Context,
        layers: List<EditorLayer>
    ): Map<String, ResolvedSourceMedia> = withContext(Dispatchers.IO) {
        val uriCache = HashMap<String, ResolvedSourceMedia>()
        val result = HashMap<String, ResolvedSourceMedia>(layers.size)
        for (layer in layers) {
            val uriStr = layer.mediaUri
            if (uriStr.isNullOrBlank() || layer.useDemoArt) continue
            val resolved = uriCache.getOrPut(uriStr) {
                resolveSingle(context, uriStr)
            }
            result[layer.id] = resolved
        }
        result
    }

    fun resolveSingle(context: Context, uriString: String): ResolvedSourceMedia {
        if (uriString.isBlank()) {
            return ResolvedSourceMedia(uriString, null, exists = false)
        }
        val uri = runCatching { Uri.parse(uriString) }.getOrNull()
            ?: return ResolvedSourceMedia(uriString, null, exists = false)

        val scheme = uri.scheme?.lowercase()
        return when (scheme) {
            null, "file" -> resolveFilePath(uriString, if (scheme == "file") uri.path else uriString)
            "content" -> resolveContentUri(context, uriString, uri)
            "android.resource" -> {
                val ok = isContentUriReadable(context.contentResolver, uri)
                ResolvedSourceMedia(uriString, if (ok) uriString else null, exists = ok)
            }
            else -> ResolvedSourceMedia(uriString, uriString, exists = true)
        }
    }

    private fun resolveFilePath(originalUri: String, rawPath: String?): ResolvedSourceMedia {
        if (rawPath.isNullOrBlank()) {
            return ResolvedSourceMedia(originalUri, null, exists = false)
        }
        val direct = File(rawPath)
        if (direct.exists() && direct.isFile && direct.length() > 0L) {
            val isHidden = direct.name.startsWith(".")
            return ResolvedSourceMedia(
                originalUri = originalUri,
                resolvedUri = Uri.fromFile(direct).toString(),
                exists = true,
                isHiddenOrTrashed = isHidden
            )
        }

        // Check hidden/dot-prefixed/trashed copies in the same directory or nearby bin folders.
        val hiddenMatch = findHiddenOrTrashedSibling(direct)
        if (hiddenMatch != null) {
            return ResolvedSourceMedia(
                originalUri = originalUri,
                resolvedUri = Uri.fromFile(hiddenMatch).toString(),
                exists = true,
                isHiddenOrTrashed = true
            )
        }

        return ResolvedSourceMedia(originalUri, null, exists = false)
    }

    private fun findHiddenOrTrashedSibling(original: File): File? {
        val name = original.name
        if (name.isBlank()) return null
        val parent = original.parentFile ?: return null
        val baseWithoutLeadingDot = name.removePrefix(".")

        // 1. Direct dot-prefixed file in same directory (e.g., video.mp4 -> .video.mp4)
        val dotFile = File(parent, ".$baseWithoutLeadingDot")
        if (dotFile.exists() && dotFile.isFile && dotFile.length() > 0L) {
            return dotFile
        }

        // 2. Android MediaStore / Gallery trash naming in same directory (e.g., .trashed-1700000-video.mp4)
        val candidates = runCatching { parent.listFiles() }.getOrNull()
        if (candidates != null) {
            val trashed = candidates.firstOrNull { f ->
                if (!f.isFile || f.length() <= 0L) return@firstOrNull false
                val fn = f.name
                fn.equals(".$baseWithoutLeadingDot", ignoreCase = true) ||
                    (fn.startsWith(".trashed-", ignoreCase = true) &&
                        fn.endsWith("-$baseWithoutLeadingDot", ignoreCase = true)) ||
                    (fn.startsWith(".") && fn.endsWith(baseWithoutLeadingDot, ignoreCase = true))
            }
            if (trashed != null) return trashed
        }

        // 3. Common hidden / bin subfolders inside parent or grandparent
        val dirsToCheck = buildList {
            for (bin in COMMON_BIN_DIRS) {
                add(File(parent, bin))
                parent.parentFile?.let { add(File(it, bin)) }
            }
        }
        for (binDir in dirsToCheck) {
            if (!binDir.exists() || !binDir.isDirectory) continue
            val directInBin = File(binDir, baseWithoutLeadingDot)
            if (directInBin.exists() && directInBin.isFile && directInBin.length() > 0L) {
                return directInBin
            }
            val dotInBin = File(binDir, ".$baseWithoutLeadingDot")
            if (dotInBin.exists() && dotInBin.isFile && dotInBin.length() > 0L) {
                return dotInBin
            }
            val binFiles = runCatching { binDir.listFiles() }.getOrNull() ?: continue
            val match = binFiles.firstOrNull { f ->
                if (!f.isFile || f.length() <= 0L) return@firstOrNull false
                val fn = f.name
                fn.equals(baseWithoutLeadingDot, ignoreCase = true) ||
                    fn.equals(".$baseWithoutLeadingDot", ignoreCase = true) ||
                    (fn.startsWith(".trashed-", ignoreCase = true) &&
                        fn.endsWith("-$baseWithoutLeadingDot", ignoreCase = true))
            }
            if (match != null) return match
        }

        return null
    }

    private fun resolveContentUri(
        context: Context,
        originalUri: String,
        uri: Uri
    ): ResolvedSourceMedia {
        val resolver = context.contentResolver

        // First: direct read check (works for normal files and often MediaStore-trashed items too)
        if (isContentUriReadable(resolver, uri)) {
            val isTrashed = queryIsTrashed(resolver, uri)
            val isDotName = queryDisplayName(resolver, uri)?.startsWith(".") == true
            return ResolvedSourceMedia(
                originalUri = originalUri,
                resolvedUri = originalUri,
                exists = true,
                isHiddenOrTrashed = isTrashed || isDotName
            )
        }

        // Second: query MediaStore including trashed items (API 30+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val trashedUri = queryTrashedMediaStoreMatch(resolver, uri)
            if (trashedUri != null && isContentUriReadable(resolver, trashedUri)) {
                return ResolvedSourceMedia(
                    originalUri = originalUri,
                    resolvedUri = trashedUri.toString(),
                    exists = true,
                    isHiddenOrTrashed = true
                )
            }
        }

        // Third: if the MediaStore record exposes an underlying file path, check hidden/dot siblings
        val dataPath = queryDataPath(resolver, uri)
        if (!dataPath.isNullOrBlank()) {
            val siblingCheck = resolveFilePath(originalUri, dataPath)
            if (siblingCheck.exists) {
                return siblingCheck.copy(isHiddenOrTrashed = true)
            }
        }

        return ResolvedSourceMedia(originalUri, null, exists = false)
    }

    private fun isContentUriReadable(resolver: ContentResolver, uri: Uri): Boolean {
        return runCatching {
            resolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                afd.length != 0L
            } ?: false
        }.getOrDefault(false)
    }

    private fun queryDisplayName(resolver: ContentResolver, uri: Uri): String? {
        return runCatching {
            resolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun queryDataPath(resolver: ContentResolver, uri: Uri): String? {
        return runCatching {
            resolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns.DATA),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    private fun queryIsTrashed(resolver: ContentResolver, uri: Uri): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        return runCatching {
            val queryArgs = Bundle().apply {
                putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
            }
            resolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns.IS_TRASHED),
                queryArgs,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(0) == 1 else false
            } ?: false
        }.getOrDefault(false)
    }

    private fun queryTrashedMediaStoreMatch(resolver: ContentResolver, uri: Uri): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val rowId = runCatching { ContentUris.parseId(uri) }.getOrNull()
        val collections = listOf(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        )
        val uriStr = uri.toString()
        val targetCollection = when {
            uriStr.contains("/video/") -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            uriStr.contains("/images/") -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            uriStr.contains("/audio/") -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            else -> null
        }

        // First try exact same MediaStore _ID with MATCH_INCLUDE for trashed entries
        if (rowId != null && targetCollection != null) {
            val found = runCatching {
                val args = Bundle().apply {
                    putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
                    putString(ContentResolver.QUERY_ARG_SQL_SELECTION, "${MediaStore.MediaColumns._ID} = ?")
                    putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, arrayOf(rowId.toString()))
                }
                resolver.query(
                    targetCollection,
                    arrayOf(MediaStore.MediaColumns._ID),
                    args,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        ContentUris.withAppendedId(targetCollection, cursor.getLong(0))
                    } else null
                }
            }.getOrNull()
            if (found != null) return found
        }

        // Fallback: query display name with MATCH_ONLY for trashed items
        val displayName = queryDisplayName(resolver, uri) ?: return null
        val cleanName = displayName.removePrefix(".")
        val candidates = if (targetCollection != null) listOf(targetCollection) else collections
        for (collection in candidates) {
            val found = runCatching {
                val args = Bundle().apply {
                    putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
                    putString(
                        ContentResolver.QUERY_ARG_SQL_SELECTION,
                        "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?"
                    )
                    putStringArray(
                        ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,
                        arrayOf("%$cleanName")
                    )
                }
                resolver.query(
                    collection,
                    arrayOf(MediaStore.MediaColumns._ID),
                    args,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        ContentUris.withAppendedId(collection, cursor.getLong(0))
                    } else null
                }
            }.getOrNull()
            if (found != null) return found
        }
        return null
    }
}
