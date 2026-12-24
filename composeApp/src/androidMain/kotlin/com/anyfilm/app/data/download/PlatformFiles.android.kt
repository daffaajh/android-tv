package com.anyfilm.app.data.download

import android.os.StatFs
import com.anyfilm.app.AnyFilmApp
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * Offline library storage inside the app's private files directory
 * (`files/documents`), the Android equivalent of the iOS Documents folder.
 */
actual object PlatformFiles {
    actual fun documentsDir(): String {
        val dir = File(AnyFilmApp.app.filesDir, "documents")
        if (!dir.exists()) dir.mkdirs()
        return dir.absolutePath
    }

    private fun file(name: String): File = File(documentsDir(), name)

    actual fun readText(name: String): String? = runCatching {
        val target = file(name)
        if (target.isFile) target.readText(Charsets.UTF_8) else null
    }.getOrNull()

    actual fun writeText(name: String, text: String) {
        val sink = FileSink(file(name).absolutePath, append = false)
        try {
            val bytes = text.encodeToByteArray()
            sink.write(bytes, 0, bytes.size)
        } finally {
            sink.close()
        }
    }

    actual fun writeTextAtomic(name: String, text: String) {
        val target = file(name)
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

    actual fun delete(name: String): Boolean = runCatching { file(name).delete() }.getOrDefault(false)

    actual fun move(fromName: String, toName: String): Boolean = runCatching {
        val from = file(fromName)
        if (!from.exists()) return@runCatching false
        replace(from, file(toName))
    }.getOrDefault(false)

    actual fun exists(name: String): Boolean = file(name).exists()

    actual fun size(name: String): Long = file(name).let { if (it.isFile) it.length() else -1L }

    actual fun list(): List<String> = File(documentsDir()).list()?.toList() ?: emptyList()

    actual fun freeSpace(): Long = runCatching { StatFs(documentsDir()).availableBytes }.getOrDefault(-1L)
}

actual class FileSink actual constructor(path: String, append: Boolean) {
    private val out = FileOutputStream(path, append)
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
