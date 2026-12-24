package com.example.core.export.intelligence

import android.content.Context
import android.os.Build
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Versioned, atomically persisted repository for the device's one-time hardware profile
 * and initialization checkpoints. Safely recovers from corrupted or outdated files.
 *
 * Uses app-private filesDir and is completely independent of the Import Engine.
 */
class HardwareProfileRepository(
    private val storageDir: File
) {
    constructor(context: Context) : this(context.filesDir)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    private val profileFile: File get() = File(storageDir, PROFILE_FILENAME)
    private val profileTempFile: File get() = File(storageDir, "$PROFILE_FILENAME.tmp")
    private val checkpointFile: File get() = File(storageDir, CHECKPOINT_FILENAME)
    private val checkpointTempFile: File get() = File(storageDir, "$CHECKPOINT_FILENAME.tmp")

    fun loadProfile(): DeviceHardwareProfile? {
        if (!profileFile.exists()) return null
        return runCatching {
            val raw = profileFile.readText()
            if (raw.isBlank()) return null
            val parsed = json.decodeFromString<DeviceHardwareProfile>(raw)
            if (parsed.profileVersion != DeviceHardwareProfile.CURRENT_PROFILE_VERSION) null else parsed
        }.getOrNull()
    }

    fun saveProfile(profile: DeviceHardwareProfile): Boolean {
        return writeAtomically(profileTempFile, profileFile, json.encodeToString(profile))
    }

    fun clearProfile() {
        runCatching { profileFile.delete() }
        runCatching { profileTempFile.delete() }
    }

    fun loadCheckpoint(): InitializationCheckpoint? {
        if (!checkpointFile.exists()) return null
        return runCatching {
            val raw = checkpointFile.readText()
            if (raw.isBlank()) return null
            json.decodeFromString<InitializationCheckpoint>(raw)
        }.getOrNull()
    }

    fun saveCheckpoint(checkpoint: InitializationCheckpoint): Boolean {
        return writeAtomically(checkpointTempFile, checkpointFile, json.encodeToString(checkpoint))
    }

    fun clearCheckpoint() {
        runCatching { checkpointFile.delete() }
        runCatching { checkpointTempFile.delete() }
    }

    private fun writeAtomically(temp: File, target: File, content: String): Boolean {
        return runCatching {
            storageDir.mkdirs()
            temp.writeText(content)
            if (target.exists()) target.delete()
            val renamed = temp.renameTo(target)
            if (!renamed) {
                target.writeText(content)
                temp.delete()
            }
            true
        }.getOrElse {
            runCatching { temp.delete() }
            false
        }
    }

    companion object {
        const val PROFILE_FILENAME = "s5_gpu_export_profile_v1.json"
        const val CHECKPOINT_FILENAME = "s5_gpu_init_checkpoint_v1.json"

        fun currentDeviceFingerprint(): DeviceFingerprint = DeviceFingerprint(
            sdkInt = Build.VERSION.SDK_INT,
            buildFingerprint = Build.FINGERPRINT.orEmpty(),
            manufacturer = Build.MANUFACTURER.orEmpty(),
            model = Build.MODEL.orEmpty(),
            hardware = Build.HARDWARE.orEmpty(),
            board = Build.BOARD.orEmpty()
        )

        /**
         * Determines whether a saved hardware profile is still valid for the current device/OS.
         *
         * NEVER invalidates due to app restart, device reboot, project changes, new exports,
         * or changes to user export settings.
         */
        fun isProfileValid(
            profile: DeviceHardwareProfile?,
            current: DeviceFingerprint,
            currentGlRenderer: String? = null,
            currentGlVersion: String? = null
        ): Boolean {
            if (profile == null) return false
            if (profile.profileVersion != DeviceHardwareProfile.CURRENT_PROFILE_VERSION) return false
            val saved = profile.fingerprint
            if (saved.sdkInt != current.sdkInt) return false
            if (saved.buildFingerprint != current.buildFingerprint) return false
            if (saved.hardware != current.hardware) return false
            if (saved.board != current.board) return false
            if (saved.model != current.model) return false
            if (!currentGlRenderer.isNullOrBlank() && saved.glRenderer.isNotBlank() &&
                !saved.glRenderer.equals(currentGlRenderer, ignoreCase = false)
            ) {
                return false
            }
            if (!currentGlVersion.isNullOrBlank() && saved.glVersion.isNotBlank() &&
                !saved.glVersion.equals(currentGlVersion, ignoreCase = false)
            ) {
                return false
            }
            return true
        }
    }
}
