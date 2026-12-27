package com.anyfilm.app.data.download

import android.os.StatFs
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * Offline library storage inside the app's private documents directories
 * (internal `filesDir/documents` and any mounted app-private external
 * `getExternalFilesDirs(null)/documents` on MicroSD or USB flash drives).
 *
 * Every name is validated as a single plain path segment ([isSafeDocumentName])
 * and resolved strictly inside app-owned documents directories, so persisted
 * metadata (for example a tampered downloads-jobs.json) cannot read, overwrite
 * or delete files outside the app sandbox.
 */
actual object PlatformFiles {
    actual fun documentsDir(): String {
        val dir = File(DownloadStorageManager.activeDocumentsDirPath())
        if (!dir.exists()) dir.mkdirs()
        return dir.absolutePath
    }

    /** Resolves a plain document name inside [dirPath], or null when unsafe. */
    private fun resolveInDir(dirPath: String, name: String): File? {
        if (!isSafeDocumentName(name)) return null
        val dir = File(dirPath)
        val target = File(dir, name)
        return if (target.parentFile?.absolutePath == dir.absolutePath) target else null
    }

    /** Resolves a plain document name inside the active documents dir for writes. */
    private fun resolveForWrite(name: String): File? = resolveInDir(documentsDir(), name)

    /**
     * Resolves an existing file by checking the active documents dir first, then
     * falling back across every mounted app-owned documents dir so existing
     * downloads and metadata remain accessible after switching storage.
     */
    private fun resolve(name: String): File? {
        if (!isSafeDocumentName(name)) return null
        val activeDir = documentsDir()
        val inActive = resolveInDir(activeDir, name)
        if (inActive != null && inActive.exists()) return inActive
        for (dirPath in DownloadStorageManager.allDocumentsDirPaths()) {
            if (dirPath == activeDir) continue
            val candidate = resolveInDir(dirPath, name)
            if (candidate != null && candidate.exists()) return candidate
        }
        return inActive
    }

    private fun requireWriteFile(name: String): File =
        resolveForWrite(name) ?: throw IllegalArgumentException("Nama berkas tidak valid")

    actual fun readText(name: String): String? {
        val target = resolve(name) ?: return null
        return runCatching {
            if (target.isFile) target.readText(Charsets.UTF_8) else null
        }.getOrNull()
    }

    actual fun writeText(name: String, text: String) {
        val sink = FileSink(requireWriteFile(name).absolutePath, append = false)
        try {
            val bytes = text.encodeToByteArray()
            sink.write(bytes, 0, bytes.size)
        } finally {
            sink.close()
        }
    }

    actual fun writeTextAtomic(name: String, text: String) {
        val target = requireWriteFile(name)
        // Unique temp name in the same directory so the final rename is atomic.
        val tmp = File(target.parentFile, name + ".tmp-" + UUID.randomUUID())
        val sink = FileSink(tmp.absolutePath, append = false)
        try {
            val bytes = text.encodeToByteArray()
            sink.write(bytes, 0, bytes.size)
            sink.sync()
        } finally {
            sink.close()
        }
        if (!replace(tmp, target)) {
            tmp.delete()
            error("Gagal menulis $name")
        }
    }

    /**
     * rename(2) inside the same directory is atomic and replaces the target.
     * Falls back to delete+rename and finally to copy for unusual volumes.
     */
    private fun replace(from: File, to: File): Boolean {
        if (from.renameTo(to)) return true
        to.delete()
        if (from.renameTo(to)) return true
        return runCatching {
            from.copyTo(to, overwrite = true)
            from.delete()
            true
        }.getOrDefault(false)
    }

    actual fun delete(name: String): Boolean {
        if (!isSafeDocumentName(name)) return false
        var deletedAny = false
        val dirs = buildList {
            add(documentsDir())
            addAll(DownloadStorageManager.allDocumentsDirPaths())
        }.distinct()
        for (dirPath in dirs) {
            val candidate = resolveInDir(dirPath, name) ?: continue
            if (candidate.exists() && runCatching { candidate.delete() }.getOrDefault(false)) {
                deletedAny = true
            }
        }
        return deletedAny
    }

    actual fun move(fromName: String, toName: String): Boolean = runCatching {
        val from = resolve(fromName) ?: return@runCatching false
        if (!from.exists()) return@runCatching false
        val parentDir = from.parentFile?.absolutePath ?: return@runCatching false
        val to = resolveInDir(parentDir, toName) ?: return@runCatching false
        replace(from, to)
    }.getOrDefault(false)

    actual fun exists(name: String): Boolean = resolve(name)?.exists() ?: false

    actual fun size(name: String): Long {
        val target = resolve(name) ?: return -1L
        return if (target.isFile) target.length() else -1L
    }

    actual fun list(): List<String> = DownloadStorageManager.allDocumentsDirPaths()
        .flatMap { dirPath -> File(dirPath).list()?.toList().orEmpty() }
        .distinct()

    actual fun freeSpace(): Long = runCatching { StatFs(documentsDir()).availableBytes }.getOrDefault(-1L)
}

actual class FileSink actual constructor(path: String, append: Boolean) {
    private val out: FileOutputStream

    init {
        // Only files directly inside an app-owned documents directory (internal
        // or app-private MicroSD/USB) may be opened for streaming writes;
        // canonical paths also defeat symlinks.
        val allowedDirs = DownloadStorageManager.allDocumentsDirPaths()
            .mapNotNull { runCatching { File(it).canonicalFile }.getOrNull() }
            .toSet()
        val target = File(path).canonicalFile
        require(target.parentFile in allowedDirs) { "Path di luar direktori dokumen" }
        target.parentFile?.mkdirs()
        out = FileOutputStream(target, append)
    }

    private var closed = false

    actual fun write(bytes: ByteArray, offset: Int, length: Int) {
        if (!closed) out.write(bytes, offset, length)
    }

    actual fun sync() {
        if (!closed) runCatching { out.fd.sync() }
    }

    actual fun close() {
        if (closed) return
        closed = true
        runCatching { out.close() }
    }
}
