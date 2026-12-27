package com.anyfilm.app

import android.content.pm.ActivityInfo
import android.os.Build
import android.view.View
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

internal var isFullscreenActive by mutableStateOf(false)

private fun applyImmersive(window: Window, enabled: Boolean) {
    val decorView = window.decorView
    val controller = WindowCompat.getInsetsController(window, decorView)
    if (enabled) {
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            @Suppress("DEPRECATION")
            decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                )
        }
    } else {
        controller.show(WindowInsetsCompat.Type.systemBars())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
            }
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            @Suppress("DEPRECATION")
            decorView.systemUiVisibility = decorView.systemUiVisibility and (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                ).inv()
        }
    }
}

@Composable
actual fun PlayerFullscreenEffect(enabled: Boolean) {
    val context = LocalContext.current
    DisposableEffect(context, enabled) {
        val activity = context.findActivity()
        val window = activity?.window
        val decorView = window?.decorView
        isFullscreenActive = enabled

        var focusListener: ViewTreeObserver.OnWindowFocusChangeListener? = null
        var hasLegacyVisListener = false

        if (enabled) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            if (window != null && decorView != null) {
                applyImmersive(window, true)
                focusListener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
                    if (hasFocus && isFullscreenActive) {
                        decorView.post { applyImmersive(window, true) }
                    }
                }
                decorView.viewTreeObserver.addOnWindowFocusChangeListener(focusListener)
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                    @Suppress("DEPRECATION")
                    decorView.setOnSystemUiVisibilityChangeListener { visibility ->
                        if (isFullscreenActive && (visibility and View.SYSTEM_UI_FLAG_FULLSCREEN) == 0) {
                            decorView.post { applyImmersive(window, true) }
                        }
                    }
                    hasLegacyVisListener = true
                }
            }
        } else {
            if (window != null) applyImmersive(window, false)
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }

        onDispose {
            if (decorView != null) {
                if (focusListener != null && decorView.viewTreeObserver.isAlive) {
                    decorView.viewTreeObserver.removeOnWindowFocusChangeListener(focusListener)
                }
                if (hasLegacyVisListener && Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                    @Suppress("DEPRECATION")
                    decorView.setOnSystemUiVisibilityChangeListener(null)
                }
            }
            isFullscreenActive = false
            if (window != null) applyImmersive(window, false)
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
}
