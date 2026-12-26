package com.anyfilm.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Live camera preview that scans QR codes and reports each decoded payload.
 *
 * The Android side asks for the CAMERA permission when needed and renders its
 * own permission-denied / no-camera message inside [modifier], so callers only
 * need to give it a bounded size and handle [onQrScanned]. Frames are decoded
 * off the main thread; callbacks are delivered on the main thread and the same
 * payload is not repeated within a short cooldown.
 */
@Composable
expect fun QrScannerView(
    modifier: Modifier = Modifier,
    onQrScanned: (String) -> Unit,
)
