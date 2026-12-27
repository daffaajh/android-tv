package com.anyfilm.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.anyfilm.app.data.attachNotificationActivity
import com.anyfilm.app.theme.CanvasDark

/**
 * Single-activity Android host for the shared Compose UI.
 *
 * Edge-to-edge is mandatory on Android 15+ (targetSdk 36), so the app content
 * is inset-padded while the dark canvas paints behind the system bars. Back is
 * routed by the shared shell through [PlatformBackHandler].
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        attachNotificationActivity(this)
        setContent {
            val fullscreen = isFullscreenActive
            Box(
                Modifier
                    .fillMaxSize()
                    .background(if (fullscreen) Color.Black else CanvasDark)
                    .then(
                        if (fullscreen) Modifier
                        else Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
                    ),
            ) {
                App()
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Home / Recents while a video is playing: keep it visible in PiP.
        enterPipIfPlaying()
    }

    override fun onStart() {
        super.onStart()
        onAppForegrounded()
    }

    override fun onStop() {
        super.onStop()
        onAppBackgrounded()
    }
}
