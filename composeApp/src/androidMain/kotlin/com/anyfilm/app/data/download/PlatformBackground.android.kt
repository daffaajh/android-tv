package com.anyfilm.app.data.download

import android.content.Context
import android.os.PowerManager
import android.util.Log
import com.anyfilm.app.AnyFilmApp
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Keeps the CPU awake while an in-process download (HLS or an MP4 fallback)
 * runs in the background. A partial wake lock has no UI and no fixed short
 * timeout like iOS; a 10 minute safety timeout is still applied per task so a
 * leaked task can never pin the battery forever.
 */
actual object PlatformBackground {
    private const val WAKE_LOCK_TIMEOUT_MS = 10 * 60 * 1000L

    private val ids = AtomicLong(0L)
    private val locks = ConcurrentHashMap<Long, PowerManager.WakeLock>()

    actual fun beginTask(name: String): Long {
        val id = ids.incrementAndGet()
        runCatching {
            val context = AnyFilmApp.app
            val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            val lock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AnyFilm:$name")
            lock.setReferenceCounted(false)
            lock.acquire(WAKE_LOCK_TIMEOUT_MS)
            locks[id] = lock
        }.onFailure { Log.w("PlatformBackground", "beginTask failed: ${it.message}") }
        return id
    }

    actual fun endTask(id: Long) {
        if (id == 0L) return
        val lock = locks.remove(id) ?: return
        runCatching { if (lock.isHeld) lock.release() }
    }
}
