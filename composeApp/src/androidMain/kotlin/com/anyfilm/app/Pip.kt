package com.anyfilm.app

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.pm.PackageManager
import android.os.Build
import android.util.Rational

/**
 * Playback snapshot used to move a running video into Picture-in-Picture when
 * the user leaves the app (Home / Recents), mirroring the PiP behaviour of
 * `AVPlayerViewController` on iOS.
 *
 * Updated from [AndroidPlayerController] on the main thread; read from the
 * Activity's `onUserLeaveHint`.
 */
internal object PipState {
    @Volatile
    var playing: Boolean = false

    @Volatile
    var width: Int = 16

    @Volatile
    var height: Int = 9

    fun update(isPlaying: Boolean, videoWidth: Int, videoHeight: Int) {
        playing = isPlaying
        if (videoWidth > 0 && videoHeight > 0) {
            width = videoWidth
            height = videoHeight
        }
    }

    fun clear() {
        playing = false
    }
}

/**
 * Enters PiP when a video is playing and the device supports it. Never throws:
 * a rejected PiP request (e.g. the system is in a state that does not allow it)
 * simply leaves the app going to the background as usual.
 */
internal fun Activity.enterPipIfPlaying(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
    if (!PipState.playing || isInPictureInPictureMode) return false
    if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return false
    return runCatching {
        val ratio = (PipState.width.toFloat() / PipState.height.toFloat()).coerceIn(0.5f, 2.39f)
        val rational = if (ratio >= 1f) {
            Rational(1000, (1000f / ratio).toInt().coerceAtLeast(1))
        } else {
            Rational((1000f * ratio).toInt().coerceAtLeast(1), 1000)
        }
        enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(rational).build())
    }.getOrDefault(false)
}
