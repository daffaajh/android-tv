package com.anyfilm.app.data.download

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import com.anyfilm.app.AnyFilmApp
import com.anyfilm.app.data.AppStorage
import com.anyfilm.app.data.backend.deviceSupportsTv
import java.io.File

/**
 * Android implementation of [DownloadStorageManager].
 *
 * Always exposes the app's private internal documents directory
 * (`filesDir/documents`) plus any mounted removable volumes reported by
 * [Context.getExternalFilesDirs] (MicroSD cards on phones, USB flash drives on
 * Android TV STBs). Removable volumes visible to [StorageManager] that are not
 * yet mounted/writable are also listed with `isWritable = false` so the user
 * can see why a drive cannot be selected yet.
 */
actual object DownloadStorageManager {
    private const val STORAGE_PREF_KEY = "download_storage_id"
    private const val INTERNAL_ID = "internal"
    private const val DOCUMENTS_DIR_NAME = "documents"

    actual val isSupported: Boolean = true

    private data class RemovableCandidate(
        val id: String,
        val isUsb: Boolean,
        val description: String,
        val uuid: String?,
        val path: String,
        val freeBytes: Long,
        val totalBytes: Long,
        val isWritable: Boolean,
        val statusNote: String?,
    )

    actual fun listOptions(): List<StorageOption> {
        val app = AnyFilmApp.app
        val storageManager = app.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
        val isTvDevice = runCatching { deviceSupportsTv() }.getOrDefault(false)

        val internalDocs = File(app.filesDir, DOCUMENTS_DIR_NAME).apply { mkdirs() }
        val (internalFree, internalTotal) = statBytes(internalDocs, app.filesDir)
        val internalOption = StorageOption(
            id = INTERNAL_ID,
            label = "Penyimpanan Utama",
            subtitle = "Memori internal perangkat",
            path = internalDocs.absolutePath,
            freeBytes = internalFree,
            totalBytes = internalTotal,
            isPrimary = true,
            isRemovable = false,
            isWritable = true,
        )

        val seenCanonicalPaths = mutableSetOf<String>()
        val seenUuids = mutableSetOf<String>()
        canonicalPathOrNull(internalDocs)?.let { seenCanonicalPaths.add(it) }

        val candidates = mutableListOf<RemovableCandidate>()

        // 1. Scan app-private external directories (index 0 is primary emulated storage).
        val externalDirs = runCatching { app.getExternalFilesDirs(null) }.getOrNull().orEmpty()
        externalDirs.drop(1).filterNotNull().forEach { externalDir ->
            val volume = runCatching { storageManager?.getStorageVolume(externalDir) }.getOrNull()
            if (volume?.isPrimary == true) return@forEach

            val docsDir = File(externalDir, DOCUMENTS_DIR_NAME)
            val canonical = canonicalPathOrNull(docsDir) ?: docsDir.absolutePath
            if (!seenCanonicalPaths.add(canonical)) return@forEach

            val uuid = volume?.uuid?.trim()?.takeIf { it.isNotEmpty() }
            if (uuid != null && !seenUuids.add(uuid.uppercase())) return@forEach

            val state = runCatching {
                volume?.state ?: Environment.getExternalStorageState(externalDir)
            }.getOrDefault(Environment.MEDIA_UNKNOWN)

            val mounted = state == Environment.MEDIA_MOUNTED
            val writable = mounted && runCatching {
                if (!docsDir.exists()) docsDir.mkdirs()
                docsDir.exists() && docsDir.isDirectory && docsDir.canWrite()
            }.getOrDefault(false)

            val description = runCatching { volume?.getDescription(app) }.getOrNull().orEmpty().trim()
            val isUsb = isUsbVolume(isTvDevice, description)
            val (free, total) = if (mounted) statBytes(docsDir, externalDir) else (-1L to -1L)
            val id = if (uuid != null) {
                "ext:${uuid.uppercase()}"
            } else {
                "ext:${canonical.hashCode().toUInt().toString(16)}"
            }

            candidates.add(
                RemovableCandidate(
                    id = id,
                    isUsb = isUsb,
                    description = description,
                    uuid = uuid,
                    path = docsDir.absolutePath,
                    freeBytes = free,
                    totalBytes = total,
                    isWritable = writable,
                    statusNote = if (writable) null else stateSubtitle(state),
                ),
            )
        }

        // 2. Also surface removable volumes known to StorageManager that did not
        // produce a writable app external directory (e.g. unmounted, read-only,
        // or unsupported filesystem on a second USB port).
        val volumes = runCatching { storageManager?.storageVolumes }.getOrNull().orEmpty()
        volumes.forEachIndexed { index, volume ->
            if (volume.isPrimary || !volume.isRemovable) return@forEachIndexed
            val state = runCatching { volume.state }.getOrDefault(Environment.MEDIA_UNKNOWN)
            if (state == Environment.MEDIA_REMOVED || state == Environment.MEDIA_BAD_REMOVAL) {
                return@forEachIndexed
            }

            val uuid = volume.uuid?.trim()?.takeIf { it.isNotEmpty() }
            if (uuid != null && uuid.uppercase() in seenUuids) return@forEachIndexed

            val volumeDir = volumeDirectoryOrNull(volume)
            val volumeCanonical = volumeDir?.let { canonicalPathOrNull(it) }
            if (volumeCanonical != null && seenCanonicalPaths.any { it.startsWith(volumeCanonical) }) {
                return@forEachIndexed
            }
            if (uuid != null) seenUuids.add(uuid.uppercase())

            val description = runCatching { volume.getDescription(app) }.getOrNull().orEmpty().trim()
            val isUsb = isUsbVolume(isTvDevice, description)
            val (free, total) = if (volumeDir != null && state == Environment.MEDIA_MOUNTED_READ_ONLY) {
                statBytes(volumeDir, volumeDir)
            } else {
                -1L to -1L
            }
            val id = if (uuid != null) {
                "unready:${uuid.uppercase()}"
            } else {
                "unready:$index:${description.hashCode().toUInt().toString(16)}"
            }

            candidates.add(
                RemovableCandidate(
                    id = id,
                    isUsb = isUsb,
                    description = description,
                    uuid = uuid,
                    path = "",
                    freeBytes = free,
                    totalBytes = total,
                    isWritable = false,
                    statusNote = stateSubtitle(state),
                ),
            )
        }

        val sdCount = candidates.count { !it.isUsb }
        var usbIndex = 0
        var sdIndex = 0

        val removableOptions = candidates.map { candidate ->
            val label = if (candidate.isUsb) {
                usbIndex += 1
                "Flashdisk $usbIndex"
            } else {
                sdIndex += 1
                if (sdCount == 1) "Kartu SD" else "Kartu SD $sdIndex"
            }
            val identity = buildVolumeIdentity(candidate.description, candidate.uuid, candidate.isUsb)
            val subtitle = if (candidate.statusNote != null) {
                if (identity.isNotEmpty()) "$identity · ${candidate.statusNote}" else candidate.statusNote
            } else {
                identity
            }
            StorageOption(
                id = candidate.id,
                label = label,
                subtitle = subtitle,
                path = candidate.path,
                freeBytes = candidate.freeBytes,
                totalBytes = candidate.totalBytes,
                isPrimary = false,
                isRemovable = true,
                isWritable = candidate.isWritable,
            )
        }

        return listOf(internalOption) + removableOptions
    }

    actual fun selectedId(): String {
        val saved = AppStorage.getString(STORAGE_PREF_KEY)?.trim().orEmpty()
        if (saved.isEmpty() || saved == INTERNAL_ID) return INTERNAL_ID
        val options = listOptions()
        return options.firstOrNull { it.id == saved && it.isWritable }?.id ?: INTERNAL_ID
    }

    actual fun select(id: String): Boolean {
        val target = listOptions().firstOrNull { it.id == id && it.isWritable && it.path.isNotBlank() }
            ?: return false
        val ensured = runCatching {
            val dir = File(target.path)
            if (!dir.exists()) dir.mkdirs()
            dir.exists() && dir.isDirectory && dir.canWrite()
        }.getOrDefault(false)
        if (!ensured) return false
        AppStorage.putString(STORAGE_PREF_KEY, target.id)
        return true
    }

    actual fun activeDocumentsDirPath(): String {
        val saved = AppStorage.getString(STORAGE_PREF_KEY)?.trim().orEmpty()
        if (saved.isNotEmpty() && saved != INTERNAL_ID) {
            val chosen = listOptions().firstOrNull { it.id == saved && it.isWritable && it.path.isNotBlank() }
            if (chosen != null) {
                val dir = File(chosen.path)
                if (runCatching { dir.mkdirs(); dir.exists() && dir.canWrite() }.getOrDefault(false)) {
                    return dir.absolutePath
                }
            }
        }
        val fallback = File(AnyFilmApp.app.filesDir, DOCUMENTS_DIR_NAME).apply { mkdirs() }
        return fallback.absolutePath
    }

    actual fun allDocumentsDirPaths(): List<String> {
        val app = AnyFilmApp.app
        val storageManager = app.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
        val paths = mutableListOf<String>()
        val seen = mutableSetOf<String>()

        fun addDir(dir: File) {
            val key = canonicalPathOrNull(dir) ?: dir.absolutePath
            if (seen.add(key)) paths.add(dir.absolutePath)
        }

        addDir(File(app.filesDir, DOCUMENTS_DIR_NAME))

        val externalDirs = runCatching { app.getExternalFilesDirs(null) }.getOrNull().orEmpty()
        externalDirs.drop(1).filterNotNull().forEach { externalDir ->
            val volume = runCatching { storageManager?.getStorageVolume(externalDir) }.getOrNull()
            if (volume?.isPrimary == true) return@forEach
            val state = runCatching {
                volume?.state ?: Environment.getExternalStorageState(externalDir)
            }.getOrDefault(Environment.MEDIA_UNKNOWN)
            if (state == Environment.MEDIA_MOUNTED || state == Environment.MEDIA_MOUNTED_READ_ONLY) {
                addDir(File(externalDir, DOCUMENTS_DIR_NAME))
            }
        }

        return paths
    }

    private fun isUsbVolume(isTvDevice: Boolean, description: String): Boolean =
        isTvDevice ||
            description.contains("usb", ignoreCase = true) ||
            description.contains("flash", ignoreCase = true) ||
            description.contains("mass storage", ignoreCase = true)

    private fun buildVolumeIdentity(description: String, uuid: String?, isUsb: Boolean): String {
        val parts = mutableListOf<String>()
        if (description.isNotBlank()) parts.add(description)
        if (!uuid.isNullOrBlank() && !description.contains(uuid, ignoreCase = true)) {
            parts.add(uuid)
        }
        if (parts.isEmpty()) {
            return if (isUsb) "Penyimpanan USB" else "Penyimpanan eksternal"
        }
        return parts.joinToString(" · ")
    }

    private fun stateSubtitle(state: String): String = when (state) {
        Environment.MEDIA_MOUNTED_READ_ONLY -> "Hanya-baca (read-only) · tidak bisa menyimpan unduhan"
        Environment.MEDIA_CHECKING -> "Sedang memeriksa media penyimpanan…"
        else -> "Terdeteksi tapi belum siap dipakai / perlu format FAT32/exFAT"
    }

    private fun statBytes(primary: File, fallback: File): Pair<Long, Long> {
        val target = when {
            primary.exists() -> primary
            fallback.exists() -> fallback
            else -> return -1L to -1L
        }
        return runCatching {
            val stat = StatFs(target.absolutePath)
            stat.availableBytes to stat.totalBytes
        }.getOrDefault(-1L to -1L)
    }

    private fun volumeDirectoryOrNull(volume: StorageVolume): File? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { volume.directory }.getOrNull()
        } else {
            null
        }

    private fun canonicalPathOrNull(file: File): String? =
        runCatching { file.canonicalPath }.getOrNull()
}
