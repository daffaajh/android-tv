package com.anyfilm.app

import androidx.compose.runtime.Composable

/**
 * Routes the system back gesture/button (Android) to [onBack] while [enabled].
 * iOS and desktop have no system back affordance, so their actual is a no-op
 * and navigation keeps using the in-app back controls.
 */
@Composable
expect fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit)
