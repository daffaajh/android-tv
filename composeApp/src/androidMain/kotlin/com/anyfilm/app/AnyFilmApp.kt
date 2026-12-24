package com.anyfilm.app

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.anyfilm.app.data.ensureNotificationChannels
import java.lang.ref.WeakReference

/**
 * Process-wide Android host. Holds the application context for the common
 * platform actuals (storage, files, DoH, downloads), creates notification
 * channels once, and tracks the resumed Activity for window brightness and
 * runtime permission requests.
 */
class AnyFilmApp : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
        ensureNotificationChannels(this)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityResumed(activity: Activity) {
                resumedActivity = WeakReference(activity)
            }

            override fun onActivityPaused(activity: Activity) {
                if (resumedActivity?.get() === activity) resumedActivity = null
            }

            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) {
                if (resumedActivity?.get() === activity) resumedActivity = null
            }
        })
    }

    companion object {
        @Volatile
        private var instance: AnyFilmApp? = null

        /** Application instance; only valid after [onCreate]. */
        val app: AnyFilmApp get() = instance ?: error("AnyFilmApp belum dibuat")

        val appOrNull: AnyFilmApp? get() = instance

        @Volatile
        private var resumedActivity: WeakReference<Activity>? = null

        /** Activity currently in the foreground (window brightness, permissions). */
        val currentActivity: Activity? get() = resumedActivity?.get()
    }
}
