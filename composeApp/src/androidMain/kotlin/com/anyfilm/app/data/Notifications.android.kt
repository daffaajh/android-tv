package com.anyfilm.app.data

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.anyfilm.app.AnyFilmApp
import com.anyfilm.app.R
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicInteger

/** Download completion/failure notifications (default importance, audible). */
internal const val CHANNEL_DOWNLOADS = "anyfilm_downloads"

/** Silent ongoing notification of the background download foreground service. */
internal const val CHANNEL_ONGOING = "anyfilm_ongoing"

private const val NOTIFICATION_PREFS = "anyfilm_notifications"
private const val KEY_REQUESTED = "post_notifications_requested"
private const val REQUEST_CODE_POST_NOTIFICATIONS = 4711

/** Creates both channels; safe to call repeatedly (Application, service, notify). */
internal fun ensureNotificationChannels(context: Context) {
    val manager = NotificationManagerCompat.from(context)
    val downloads = NotificationChannelCompat.Builder(CHANNEL_DOWNLOADS, NotificationManagerCompat.IMPORTANCE_DEFAULT)
        .setName("Unduhan")
        .setDescription("Notifikasi saat unduhan selesai atau gagal")
        .build()
    val ongoing = NotificationChannelCompat.Builder(CHANNEL_ONGOING, NotificationManagerCompat.IMPORTANCE_LOW)
        .setName("Unduhan berjalan")
        .setDescription("Menampilkan unduhan yang berjalan di latar belakang")
        .setShowBadge(false)
        .build()
    manager.createNotificationChannelsCompat(listOf(downloads, ongoing))
}

/** PendingIntent that brings the single activity back to the front. */
internal fun openAppPendingIntent(context: Context): PendingIntent? {
    val intent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
    intent.addFlags(
        Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP,
    )
    return PendingIntent.getActivity(
        context,
        0,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

@Volatile
private var attachedActivity: WeakReference<Activity>? = null

/** MainActivity registers itself so runtime permission dialogs have an Activity. */
internal fun attachNotificationActivity(activity: Activity) {
    attachedActivity = WeakReference(activity)
}

/** Local notifications: NotificationManager + channels, permission on Android 13+. */
actual object Notifications {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val counter = AtomicInteger(2000)

    private fun prefs(context: Context) =
        context.getSharedPreferences(NOTIFICATION_PREFS, Context.MODE_PRIVATE)

    private fun permissionGranted(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    actual fun requestPermission() {
        if (Build.VERSION.SDK_INT < 33) return
        val context = AnyFilmApp.appOrNull ?: return
        if (permissionGranted(context)) return
        val activity = attachedActivity?.get() ?: return
        mainHandler.post {
            if (permissionGranted(context)) return@post
            prefs(context).edit().putBoolean(KEY_REQUESTED, true).apply()
            ActivityCompat.requestPermissions(
                activity,
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                REQUEST_CODE_POST_NOTIFICATIONS,
            )
        }
    }

    actual fun notify(title: String, body: String) {
        val context = AnyFilmApp.appOrNull ?: return
        if (!permissionGranted(context)) return
        ensureNotificationChannels(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_DOWNLOADS)
            .setSmallIcon(R.drawable.ic_stat_anyfilm)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(openAppPendingIntent(context))
            .build()
        try {
            NotificationManagerCompat.from(context).notify(counter.incrementAndGet(), notification)
        } catch (error: SecurityException) {
            // Permission revoked between the check and notify.
            Log.w("Notifications", "notify skipped: ${error.message}")
        }
    }

    actual fun authorizationStatus(onResult: (String) -> Unit) {
        val context = AnyFilmApp.appOrNull
        val label = if (context == null) {
            "Belum diminta"
        } else {
            val granted = permissionGranted(context)
            val enabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
            when {
                granted && enabled -> "Diizinkan"
                Build.VERSION.SDK_INT >= 33 && !granted ->
                    if (prefs(context).getBoolean(KEY_REQUESTED, false)) "Ditolak" else "Belum diminta"
                else -> "Ditolak"
            }
        }
        // The callback feeds Compose state: always deliver on the main thread.
        mainHandler.post { onResult(label) }
    }

    /** Android uses FCM for push; there is no APNs token, so this is a no-op. */
    actual fun onApnsToken(hex: String) {
    }
}
