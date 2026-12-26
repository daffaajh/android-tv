package com.anyfilm.app.data.download

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.anyfilm.app.R
import com.anyfilm.app.data.CHANNEL_ONGOING
import com.anyfilm.app.data.ensureNotificationChannels
import com.anyfilm.app.data.network.buildDownloadHttpClient
import com.anyfilm.app.data.openAppPendingIntent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Foreground service that performs one plain (non-HLS) MP4 transfer per
 * [platform background transfer][PlatformTransfer] job. It keeps running when
 * the Activity is backgrounded or removed from recents, writes to
 * `<documents>/<fileName>.part`, and reports progress/completion through
 * [PlatformTransferEvents] exactly like the iOS background URLSession.
 *
 * A download job id is reused by the shared store (pause → resume), so every
 * start request is tracked as its own [Attempt]:
 *
 * - a newer attempt for the same id supersedes the old one: the old call is
 *   cancelled, it waits for the old coroutine to release the partial file, and
 *   the old attempt never emits another event (so a late `Cancelled` can never
 *   fail the new waiter);
 * - a pause/cancel from the UI stops the attempt and stays silent, because the
 *   store already updated the job locally; a cancel that arrives before the
 *   start request is remembered for the stale start, which is dropped;
 * - only the system (service destroyed / foreground time limit) reports a
 *   terminal event for an attempt nobody superseded.
 */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val client: OkHttpClient by lazy { buildDownloadHttpClient() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannels(this)
        instance = this
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val jobId = intent?.getStringExtra(EXTRA_JOB_ID)
        val url = intent?.getStringExtra(EXTRA_URL)
        if (jobId.isNullOrBlank() || url.isNullOrBlank()) {
            stopIfIdle()
            return START_NOT_STICKY
        }
        val keys = intent.getStringArrayListExtra(EXTRA_HEADER_KEYS).orEmpty()
        val values = intent.getStringArrayListExtra(EXTRA_HEADER_VALUES).orEmpty()
        val headers = keys.zip(values).toMap()

        // Every startForegroundService call must be answered by startForeground,
        // even when this job is already being transferred or the request is stale.
        runCatching {
            ServiceCompat.startForeground(
                this,
                ONGOING_NOTIFICATION_ID,
                buildOngoingNotification(),
                foregroundType(),
            )
        }.onFailure { Log.w(TAG, "startForeground failed: ${it.message}") }

        // Defence in depth: the service is not exported, but only https URLs
        // may ever carry provider headers to the network.
        if (!isHttpsUrl(url)) {
            stopIfIdle()
            return START_NOT_STICKY
        }

        // A pause/cancel can arrive before this start request reaches the
        // service (startForegroundService is asynchronous). This stale start
        // must not download anything; a later resume sends its own start
        // request and proceeds normally.
        if (consumePendingCancel(jobId)) {
            stopIfIdle()
            return START_NOT_STICKY
        }

        val attempt = Attempt(jobId)
        val previous = attempts.put(jobId, attempt)
        // A newer request for the same job id wins (pause → resume / retry).
        previous?.supersede()

        val job = scope.launch(start = CoroutineStart.LAZY) {
            // Let the superseded attempt release its call and the .part file
            // before this attempt starts writing to the same path.
            previous?.job?.join()
            runTransfer(jobId, url, headers, attempt)
        }
        attempt.job = job
        job.invokeOnCompletion {
            if (attempts.remove(jobId, attempt)) {
                mainHandler.post { stopServiceIfIdle(this@DownloadService) }
            }
        }
        job.start()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        // System teardown: stop every live transfer and tell the store, so no
        // job stays "Running" without a service behind it.
        attempts.values.forEach { attempt ->
            attempt.markSystemStopped {
                PlatformTransferEvents.cancelled(attempt.jobId)
            }
        }
        scope.cancel()
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        super.onDestroy()
    }

    /** Android 15+ dataSync foreground service time limit. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        attempts.values.forEach { attempt ->
            attempt.markSystemStopped {
                PlatformTransferEvents.failed(attempt.jobId, "Waktu layanan latar belakang habis")
            }
        }
        stopSelf()
    }

    private fun foregroundType(): Int =
        if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0

    private fun buildOngoingNotification() =
        NotificationCompat.Builder(this, CHANNEL_ONGOING)
            .setSmallIcon(R.drawable.ic_stat_anyfilm)
            .setContentTitle("AnyFilm")
            .setContentText("Mengunduh film di latar belakang…")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(openAppPendingIntent(this))
            .build()

    private suspend fun runTransfer(jobId: String, url: String, headers: Map<String, String>, attempt: Attempt) {
        try {
            if (attempt.stopped) return
            // The shared store knows which file this job owns; without it the
            // job is already gone (deleted while the service was starting).
            val fileName = DownloadStore.fileNameForBackgroundJob(jobId)
            if (fileName == null) {
                attempt.emit { PlatformTransferEvents.failed(jobId, "Job unduhan tidak aktif") }
                return
            }
            // The file name comes from persisted job state; never let it escape
            // the private documents directory.
            if (!isSafeDocumentName(fileName)) {
                attempt.emit { PlatformTransferEvents.failed(jobId, "Nama berkas unduhan tidak valid") }
                return
            }
            val docs = File(PlatformFiles.documentsDir())
            docs.mkdirs()
            val partFile = File(docs, fileName + ".part")
            // A stale partial from an earlier attempt must not corrupt this run.
            partFile.delete()

            val requestBuilder = Request.Builder().url(url).get()
            headers.forEach { (name, value) ->
                if (name.isNotBlank() && value.isNotBlank()) requestBuilder.header(name, value)
            }
            val newCall = client.newCall(requestBuilder.build())
            attempt.call = newCall
            if (attempt.stopped) {
                newCall.cancel()
                return
            }

            newCall.execute().use { response ->
                if (attempt.stopped) return
                if (!response.isSuccessful) {
                    attempt.emit { PlatformTransferEvents.failed(jobId, "HTTP ${response.code} dari server") }
                    return@use
                }
                val body = response.body
                if (body == null) {
                    attempt.emit { PlatformTransferEvents.failed(jobId, "Respon kosong dari server") }
                    return@use
                }
                val total = body.contentLength()
                var written = 0L
                var lastReportedBytes = 0L
                var lastReportedAt = 0L
                FileOutputStream(partFile, false).use { out ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            if (attempt.stopped) return
                            val read = input.read(buffer)
                            if (read < 0) break
                            out.write(buffer, 0, read)
                            written += read
                            if (attempt.stopped) return
                            val now = SystemClock.elapsedRealtime()
                            if (written - lastReportedBytes >= 64 * 1024 || now - lastReportedAt >= 250) {
                                lastReportedBytes = written
                                lastReportedAt = now
                                val bytes = written
                                val length = if (total > 0) total else -1L
                                attempt.emit { PlatformTransferEvents.progress(jobId, bytes, length) }
                            }
                        }
                    }
                    out.flush()
                    runCatching { out.fd.sync() }
                }
                if (attempt.stopped) return
                attempt.emit {
                    PlatformTransferEvents.progress(jobId, written, if (total > 0) total else written)
                    PlatformTransferEvents.completed(jobId)
                }
            }
        } catch (e: CancellationException) {
            // Only the service itself cancels this job (supersede, UI cancel
            // or teardown); those paths already settled the job state.
            throw e
        } catch (e: IOException) {
            attempt.emit {
                PlatformTransferEvents.failed(
                    jobId,
                    e.message?.takeIf { it.isNotBlank() } ?: "Koneksi terputus",
                )
            }
        } catch (e: Exception) {
            attempt.emit {
                PlatformTransferEvents.failed(
                    jobId,
                    e.message?.takeIf { it.isNotBlank() } ?: "Transfer background gagal",
                )
            }
        }
    }

    private fun stopIfIdle() {
        if (attempts.isEmpty()) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    /**
     * One start request for a job id. Events are emitted while holding [gate],
     * and [supersede] / [cancelFromUi] / [markSystemStopped] flip the flags
     * under the same lock, so once a newer attempt or a UI cancel owns the id
     * the old attempt can never emit again.
     */
    private class Attempt(val jobId: String) {
        private val gate = Any()

        @Volatile
        var stopped: Boolean = false
            private set

        @Volatile
        private var superseded: Boolean = false

        @Volatile
        private var silent: Boolean = false

        @Volatile
        var call: Call? = null

        @Volatile
        var job: Job? = null

        /** Runs [block] only while this attempt may still speak for its job id. */
        fun emit(block: () -> Unit) {
            synchronized(gate) {
                if (!stopped && !superseded && !silent) block()
            }
        }

        /** UI pause/cancel: stop now and stay silent (the store knows already). */
        fun cancelFromUi() {
            synchronized(gate) {
                stopped = true
                silent = true
            }
            job?.cancel()
            call?.cancel()
        }

        /** A newer start request for the same job id takes over. */
        fun supersede() {
            synchronized(gate) {
                stopped = true
                superseded = true
            }
            job?.cancel()
            call?.cancel()
        }

        /**
         * Service destroyed or out of foreground time. Reports [event] unless a
         * newer attempt owns the id or the UI already cancelled this one.
         */
        fun markSystemStopped(event: () -> Unit) {
            synchronized(gate) {
                val owned = !superseded && !silent
                superseded = true
                stopped = true
                if (owned) event()
            }
            job?.cancel()
            call?.cancel()
        }
    }

    companion object {
        private const val TAG = "DownloadService"
        private const val ONGOING_NOTIFICATION_ID = 9001

        /** How long a cancel that beat the start request stays valid. */
        private const val PENDING_CANCEL_TTL_MS = 15_000L

        const val EXTRA_JOB_ID = "jobId"
        const val EXTRA_URL = "url"
        const val EXTRA_HEADER_KEYS = "headerKeys"
        const val EXTRA_HEADER_VALUES = "headerValues"

        /** Latest transfer attempt per job id (a job id is reused on resume). */
        private val attempts = ConcurrentHashMap<String, Attempt>()

        /** Cancel requests that arrived before onStartCommand; jobId → count + time. */
        private val pendingCancels = ConcurrentHashMap<String, PendingCancel>()

        private class PendingCancel(val count: AtomicInteger, val createdAt: Long)

        @Volatile
        private var instance: DownloadService? = null

        /**
         * Cancels the running transfer of [jobId]. Safe to call before the
         * service received its start request; the cancel is then consumed by
         * the first matching onStartCommand.
         */
        fun cancel(jobId: String) {
            val running = attempts[jobId]
            if (running != null) {
                running.cancelFromUi()
                return
            }
            val now = SystemClock.elapsedRealtime()
            prunePendingCancels(now)
            pendingCancels.compute(jobId) { _, existing ->
                if (existing != null && now - existing.createdAt <= PENDING_CANCEL_TTL_MS) {
                    existing.count.incrementAndGet()
                    existing
                } else {
                    PendingCancel(AtomicInteger(1), now)
                }
            }
            // The start request may have registered its attempt while we were
            // recording the cancel: take that attempt down and drop our record
            // so it cannot abort the next resume.
            val raced = attempts[jobId]
            if (raced != null) {
                dropPendingCancel(jobId)
                raced.cancelFromUi()
            }
        }

        private fun dropPendingCancel(jobId: String) {
            val pending = pendingCancels[jobId] ?: return
            if (pending.count.decrementAndGet() <= 0) pendingCancels.remove(jobId, pending)
        }

        private fun prunePendingCancels(now: Long) {
            if (pendingCancels.size < 16) return
            pendingCancels.forEach { (id, pending) ->
                if (now - pending.createdAt > PENDING_CANCEL_TTL_MS) pendingCancels.remove(id, pending)
            }
        }

        private fun consumePendingCancel(jobId: String): Boolean {
            val pending = pendingCancels[jobId] ?: return false
            if (SystemClock.elapsedRealtime() - pending.createdAt > PENDING_CANCEL_TTL_MS) {
                pendingCancels.remove(jobId, pending)
                return false
            }
            if (pending.count.decrementAndGet() <= 0) pendingCancels.remove(jobId, pending)
            return true
        }

        private fun stopServiceIfIdle(service: DownloadService) {
            if (instance === service && attempts.isEmpty()) {
                ServiceCompat.stopForeground(service, ServiceCompat.STOP_FOREGROUND_REMOVE)
                service.stopSelf()
            }
        }
    }
}
