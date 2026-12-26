package com.anyfilm.app.data.download

import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.anyfilm.app.AnyFilmApp

/**
 * Native background transfer for plain (non-HLS) media files, backed by
 * [DownloadService] (a `dataSync` foreground service). HLS playlists keep
 * using the shared in-process download engine.
 */
actual object PlatformTransfer {
    private const val TAG = "PlatformTransfer"

    actual fun enqueue(jobId: String, url: String, headers: Map<String, String>): Boolean {
        // HTTPS only: request headers (provider cookies / tokens) must never be
        // sent over cleartext, matching the app's network security config.
        if (!isHttpsUrl(url)) return false
        val app = AnyFilmApp.appOrNull ?: return false
        return try {
            val intent = Intent(app, DownloadService::class.java).apply {
                putExtra(DownloadService.EXTRA_JOB_ID, jobId)
                putExtra(DownloadService.EXTRA_URL, url)
                putStringArrayListExtra(DownloadService.EXTRA_HEADER_KEYS, ArrayList(headers.keys))
                putStringArrayListExtra(DownloadService.EXTRA_HEADER_VALUES, ArrayList(headers.values))
            }
            // Throws when Android refuses a foreground service start (e.g. the
            // app is already in the background); caller then falls back to the
            // in-process engine.
            ContextCompat.startForegroundService(app, intent)
            true
        } catch (error: Exception) {
            Log.w(TAG, "enqueue failed: ${error.message}")
            false
        }
    }

    actual fun cancel(jobId: String) {
        DownloadService.cancel(jobId)
    }

    actual fun supportsBackground(): Boolean = true
}
