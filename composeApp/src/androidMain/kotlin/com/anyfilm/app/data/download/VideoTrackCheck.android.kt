package com.anyfilm.app.data.download

import android.media.MediaMetadataRetriever
import java.io.File

/**
 * Checks that a downloaded file actually contains a video track.
 * Returns null when the file is missing or the platform could not inspect it
 * (e.g. a container MediaMetadataRetriever does not understand), so callers
 * only reject files that are positively identified as audio-only.
 */
actual fun downloadedFileHasVideo(path: String): Boolean? {
    if (!File(path).isFile) return null
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(path)
        val hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
        val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
        val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
        when {
            hasVideo == "yes" -> true
            width > 0 && height > 0 -> true
            hasVideo == "no" -> false
            else -> retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)?.startsWith("video/") == true
        }
    } catch (_: Exception) {
        null
    } finally {
        runCatching { retriever.release() }
    }
}
