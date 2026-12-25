package com.anyfilm.app

import androidx.compose.runtime.Composable

/**
 * Locks the host Activity into landscape fullscreen (system bars hidden) while
 * [enabled] is true, and restores the previous orientation/bars on exit.
 */
@Composable
expect fun PlayerFullscreenEffect(enabled: Boolean)
