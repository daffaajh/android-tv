package com.anyfilm.app

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable

/** Android's predictive/system back is delegated to the shared navigation shell. */
@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    BackHandler(enabled = enabled, onBack = onBack)
}
