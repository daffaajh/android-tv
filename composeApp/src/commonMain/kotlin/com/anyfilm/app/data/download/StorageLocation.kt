package com.anyfilm.app.data.download

/**
 * One storage location where offline downloads can be saved (internal app
 * storage, MicroSD card, or USB flash drive on Android TV).
 */
data class StorageOption(
    val id: String,
    val label: String,
    val subtitle: String,
    val path: String,
    val freeBytes: Long,
    val totalBytes: Long,
    val isPrimary: Boolean,
    val isRemovable: Boolean,
    val isWritable: Boolean,
)

/**
 * Manages selectable download storage locations across platforms.
 * Supported on Android (internal + removable MicroSD / USB flash drives).
 */
expect object DownloadStorageManager {
    val isSupported: Boolean
    fun listOptions(): List<StorageOption>
    fun selectedId(): String
    fun select(id: String): Boolean
    fun activeDocumentsDirPath(): String
    fun allDocumentsDirPaths(): List<String>
}
