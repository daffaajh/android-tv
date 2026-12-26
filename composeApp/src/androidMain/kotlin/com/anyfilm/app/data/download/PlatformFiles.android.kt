package com.anyfilm.app.data.download

import android.os.StatFs
import com.anyfilm.app.AnyFilmApp
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * Offline library storage inside the app's private files directory
 * (`files/documents`), the Android equivalent of the iOS Documents folder.
 *
 * Every name is validated as a single plain path segment ([isSafeDocumentName])
 * and resolved strictly inside that directory, so persisted metadata (for
 * example a tampered downloads-jobs.json) cannot read, overwrite or delete
 * files outside the app sandbox.
 */
actual object PlatformFiles {
    actual fun documentsDir(): String {
        val dir = File(AnyFilmApp.app.filesDir, "documents")
        if (!dir.exists()) dir.mkdirs()
        return dir.absolutePath
    }

    /** Resolves a plain document name inside the documents dir, or null when unsafe. */
    private fun resolve(name: String): File? {
        if (!isSafeDocumentName(name)) return null
        val dir = File(documentsDir())
        val target = File(dir, name)
        return if (target.parentFile?.absolutePath == dir.absolutePath) target else null
    }

    private fun requireFile(name: String): File =
        resolve(name) ?: throw IllegalArgumentException("Nama berkas tidak valid")

    actual fun readText(name: String): String? {
        val target = resolve(name) ?: return null
        return runCatching {
            if (target.isFile) target.readText(Charsets.UTF_8) else null
        }.getOrNull()
    }

    actual fun writeText(name: String, text: String) {
        val sink = FileSink(requireFile(name).absolutePath, append = false)
        try {
            val bytes = text.encodeToByteArray()
            sink.write(bytes, 0, bytes.size)
        } finally {
            sink.close()
        }
    }

    actual fun writeTextAtomic(name: String, text: String) {
        val target = requireFile(name)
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
        val target = resolve(name) ?: return false
        return runCatching { target.delete() }.getOrDefault(false)
    }

    actual fun move(fromName: String, toName: String): Boolean = runCatching {
        val from = resolve(fromName) ?: return@runCatching false
        val to = resolve(toName) ?: return@runCatching false
        if (!from.exists()) return@runCatching false
        replace(from, to)
    }.getOrDefault(false)

    actual fun exists(name: String): Boolean = resolve(name)?.exists() ?: false

    actual fun size(name: String): Long {
        val target = resolve(name) ?: return -1L
        return if (target.isFile) target.length() else -1L
    }

    actual fun list(): List<String> = File(documentsDir()).list()?.toList() ?: emptyList()

    actual fun freeSpace(): Long = runCatching { StatFs(documentsDir()).availableBytes }.getOrDefault(-1L)
}

actual class FileSink actual constructor(path: String, append: Boolean) {
    private val out: FileOutputStream

    init {
        // Only files directly inside the private documents directory may be
        // opened for streaming writes; canonical paths also defeat symlinks.
        val docs = File(PlatformFiles.documentsDir()).canonicalFile
        val target = File(path).canonicalFile
        require(target.parentFile == docs) { "Path di luar direktori dokumen" }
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
