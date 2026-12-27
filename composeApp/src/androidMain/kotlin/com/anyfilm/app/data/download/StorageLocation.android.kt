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

    private const val ROOT_EXT4_CACHE_TTL_MS = 5_000L
    private const val ROOT_EXT4_TIMEOUT_MS = 3_000L

    actual val isSupported: Boolean = true

    private data class RootExt4Volume(
        val mountPoint: String,
        val targetDir: String,
        val uuid: String,
        val displayIdentity: String,
        val freeBytes: Long,
        val totalBytes: Long,
    )

    @Volatile
    private var cachedRootExt4Volumes: List<RootExt4Volume> = emptyList()

    @Volatile
    private var cachedRootExt4AtMs: Long = 0L

    private val suBinaryPath: String? by lazy {
        val candidates = listOf(
            "/system/xbin/su",
            "/system/bin/su",
            "/sbin/su",
            "/su/bin/su",
            "/vendor/bin/su",
        )
        candidates.firstOrNull { path ->
            runCatching { File(path).let { it.exists() && it.canExecute() } }.getOrDefault(false)
        } ?: runCatching {
            val out = runProcessWithTimeout(listOf("which", "su"), 1_000L)?.trim().orEmpty()
            out.takeIf { it.startsWith("/") && File(it).exists() }
        }.getOrNull()
    }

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
        val isRootExt4: Boolean = false,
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

        // 1b. Additive root ext4 USB fallback (silent no-op on non-root devices).
        // Runs before the unmounted StorageManager pass so any ext4 volume we
        // mount/prepare here deduplicates against StorageManager's "unready"
        // entry for the same UUID and appears as ready & selectable.
        detectAndPrepareRootExt4Volumes().forEach { ext4 ->
            val targetDir = File(ext4.targetDir)
            val canonicalTarget = canonicalPathOrNull(targetDir) ?: targetDir.absolutePath
            val canonicalMount = canonicalPathOrNull(File(ext4.mountPoint))
            if (!seenCanonicalPaths.add(canonicalTarget)) return@forEach
            if (canonicalMount != null) seenCanonicalPaths.add(canonicalMount)

            val uuidKey = ext4.uuid.trim().uppercase()
            if (uuidKey.isNotEmpty() && !seenUuids.add(uuidKey)) return@forEach

            val id = if (uuidKey.isNotEmpty()) {
                "root_ext4:$uuidKey"
            } else {
                "root_ext4:${canonicalTarget.hashCode().toUInt().toString(16)}"
            }
            candidates.add(
                RemovableCandidate(
                    id = id,
                    isUsb = true,
                    description = ext4.displayIdentity,
                    uuid = ext4.uuid.takeIf { it.isNotBlank() },
                    path = targetDir.absolutePath,
                    freeBytes = ext4.freeBytes,
                    totalBytes = ext4.totalBytes,
                    isWritable = true,
                    statusNote = null,
                    isRootExt4 = true,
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
                if (candidate.isRootExt4) "Flashdisk $usbIndex (ext4)" else "Flashdisk $usbIndex"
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

        cachedOrDetectRootExt4Volumes().forEach { ext4 ->
            val dir = File(ext4.targetDir)
            if (dir.exists() && dir.isDirectory) {
                addDir(dir)
            }
        }

        return paths
    }

    private fun cachedOrDetectRootExt4Volumes(): List<RootExt4Volume> {
        if (suBinaryPath == null) return emptyList()
        val now = System.currentTimeMillis()
        if (now - cachedRootExt4AtMs <= ROOT_EXT4_CACHE_TTL_MS) {
            return cachedRootExt4Volumes
        }
        return detectAndPrepareRootExt4Volumes()
    }

    /**
     * Additive root-only fallback for ext4 USB flash drives (commonly used on
     * rooted Android TV STBs where vold refuses to mount ext4 as public storage).
     *
     * Immediately returns [emptyList] on non-rooted devices without spawning any
     * shell or touching standard FAT32/exFAT/NTFS/SD/Internal storage.
     */
    private fun detectAndPrepareRootExt4Volumes(): List<RootExt4Volume> {
        val su = suBinaryPath ?: return emptyList()
        val script = """
            idx=0
            seen_mnt=""
            seen_uuid=""
            emit_mount() {
              mnt="${'$'}1"
              dev="${'$'}2"
              case "${'$'}mnt" in
                /mnt/media_rw/*|/mnt/anyfilm_usb_*) ;;
                *) return ;;
              esac
              case "${'$'}seen_mnt" in
                *"|${'$'}mnt|"*) return ;;
              esac
              seen_mnt="${'$'}seen_mnt|${'$'}mnt|"
              case "${'$'}mnt" in
                /mnt/media_rw/*) chmod o+x /mnt/media_rw 2>/dev/null || true ;;
              esac
              target="${'$'}mnt/AnyFilm"
              mkdir -p "${'$'}target" 2>/dev/null || return
              chmod 0755 "${'$'}mnt" 2>/dev/null || chmod 0711 "${'$'}mnt" 2>/dev/null || true
              chmod 0777 "${'$'}target" 2>/dev/null || true
              uuid=""
              label=""
              if [ -n "${'$'}dev" ] && command -v blkid >/dev/null 2>&1; then
                info=${'$'}(blkid "${'$'}dev" 2>/dev/null)
                uuid=${'$'}(printf '%s\n' "${'$'}info" | sed -n 's/.*UUID="\([^"]*\)".*/\1/p')
                label=${'$'}(printf '%s\n' "${'$'}info" | sed -n 's/.*LABEL="\([^"]*\)".*/\1/p')
              fi
              if [ -z "${'$'}uuid" ]; then
                uuid="${'$'}{mnt##*/}"
              fi
              seen_uuid="${'$'}seen_uuid|${'$'}uuid|"
              ident="${'$'}label"
              if [ -z "${'$'}ident" ]; then
                ident="USB ext4"
              fi
              printf '%s|%s|%s|%s\n' "${'$'}mnt" "${'$'}target" "${'$'}uuid" "${'$'}ident"
            }
            while read -r dev mnt fstype rest; do
              if [ "${'$'}fstype" = "ext4" ]; then
                emit_mount "${'$'}mnt" "${'$'}dev"
              fi
            done < /proc/mounts
            for dev in /dev/block/vold/public:* /dev/block/sd*[0-9] /dev/block/sd[a-z]; do
              [ -b "${'$'}dev" ] || continue
              already=""
              while read -r mdev mmnt mfstype mrest; do
                if [ "${'$'}mdev" = "${'$'}dev" ]; then
                  already="${'$'}mmnt"
                  break
                fi
              done < /proc/mounts
              [ -n "${'$'}already" ] && continue
              info=${'$'}(blkid "${'$'}dev" 2>/dev/null)
              case "${'$'}info" in
                *'TYPE="ext4"'*) ;;
                *) continue ;;
              esac
              duuid=${'$'}(printf '%s\n' "${'$'}info" | sed -n 's/.*UUID="\([^"]*\)".*/\1/p')
              if [ -n "${'$'}duuid" ]; then
                case "${'$'}seen_uuid" in
                  *"|${'$'}duuid|"*) continue ;;
                esac
              fi
              idx=${'$'}((idx + 1))
              mnt="/mnt/anyfilm_usb_${'$'}idx"
              while grep -q " ${'$'}mnt " /proc/mounts 2>/dev/null; do
                idx=${'$'}((idx + 1))
                mnt="/mnt/anyfilm_usb_${'$'}idx"
              done
              mkdir -p "${'$'}mnt" 2>/dev/null || continue
              if mount -t ext4 "${'$'}dev" "${'$'}mnt" 2>/dev/null; then
                emit_mount "${'$'}mnt" "${'$'}dev"
              fi
            done
        """.trimIndent()

        val output = runProcessWithTimeout(listOf(su, "-c", script), ROOT_EXT4_TIMEOUT_MS)
        if (output.isNullOrBlank()) {
            cachedRootExt4Volumes = emptyList()
            cachedRootExt4AtMs = System.currentTimeMillis()
            return emptyList()
        }

        val results = mutableListOf<RootExt4Volume>()
        val seenTargets = mutableSetOf<String>()
        output.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach
            val parts = line.split('|')
            if (parts.size < 3) return@forEach
            val mountPoint = parts[0].trim()
            val targetDir = parts[1].trim()
            val uuid = parts[2].trim()
            val identity = parts.getOrNull(3)?.trim().orEmpty().ifEmpty { "USB ext4" }
            if (mountPoint.isEmpty() || targetDir.isEmpty()) return@forEach
            if (!mountPoint.startsWith("/mnt/media_rw/") && !mountPoint.startsWith("/mnt/anyfilm_usb_")) {
                return@forEach
            }
            val targetFile = File(targetDir)
            val writable = runCatching {
                targetFile.exists() && targetFile.isDirectory && targetFile.canWrite()
            }.getOrDefault(false)
            if (!writable) return@forEach
            val canonical = canonicalPathOrNull(targetFile) ?: targetFile.absolutePath
            if (!seenTargets.add(canonical)) return@forEach
            val (free, total) = statBytes(targetFile, File(mountPoint))
            results.add(
                RootExt4Volume(
                    mountPoint = mountPoint,
                    targetDir = targetFile.absolutePath,
                    uuid = uuid.ifEmpty { File(mountPoint).name },
                    displayIdentity = identity,
                    freeBytes = free,
                    totalBytes = total,
                ),
            )
        }
        cachedRootExt4Volumes = results
        cachedRootExt4AtMs = System.currentTimeMillis()
        return results
    }

    /**
     * Runs a short-lived process with a hard timeout compatible with API 24+.
     */
    private fun runProcessWithTimeout(command: List<String>, timeoutMs: Long): String? =
        runCatching {
            val process = ProcessBuilder(command)
                .redirectErrorStream(false)
                .start()
            val output = StringBuilder()
            val reader = Thread {
                runCatching {
                    process.inputStream.bufferedReader().use { br ->
                        output.append(br.readText())
                    }
                }
            }.apply {
                isDaemon = true
                start()
            }
            val waiter = Thread {
                runCatching { process.waitFor() }
            }.apply {
                isDaemon = true
                start()
            }
            waiter.join(timeoutMs)
            if (waiter.isAlive) {
                runCatching { process.destroy() }
                return null
            }
            reader.join(500L)
            output.toString()
        }.getOrNull()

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
