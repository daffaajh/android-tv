package com.anyfilm.app

import android.os.SystemClock
import android.view.LayoutInflater
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.anyfilm.app.data.SubtitleColor
import com.anyfilm.app.data.SubtitleStyle
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

private enum class GestureKind { Tap, Drag }

private class TapTracker {
    var lastTapTime = 0L
    var lastTapX = 0f
}

/**
 * Video surface backed by Media3 PlayerView with a TextureView (so Compose
 * subtitles and gesture layers composite on top). Built-in controls stay off:
 * PlayerScreen owns the transport controls and this layer implements the same
 * gestures as the iOS player: double-tap seek/toggle, vertical swipe for
 * brightness (left half) or volume (right half), hold for temporary 2x speed.
 */
@Composable
actual fun VideoPlayer(
    url: String,
    modifier: Modifier,
    controller: PlayerController?,
    subtitleText: String?,
    subtitleStyle: SubtitleStyle,
) {
    val context = LocalContext.current
    val androidController = controller as? AndroidPlayerController
    // Standalone preview player used only when no controller is supplied.
    val fallback = if (androidController == null) {
        remember(url) {
            AndroidPlayerController(context).also { it.setMedia(url, emptyMap()) }
        }
    } else {
        null
    }
    DisposableEffect(fallback) {
        onDispose { fallback?.release() }
    }
    val active = androidController ?: fallback ?: return

    Box(
        modifier
            .clipToBounds()
            .background(Color.Black),
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                (LayoutInflater.from(ctx).inflate(R.layout.view_player, null) as PlayerView).apply {
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    player = active.player
                }
            },
            update = { view ->
                if (view.player !== active.player) view.player = active.player
                view.resizeMode = when (active.state.resizeMode) {
                    1 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    2 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                    else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                }
            },
            onRelease = { view -> view.player = null },
        )

        // Transparent gesture layer above the video surface.
        Box(
            Modifier
                .matchParentSize()
                .pointerInput(active) { detectPlayerGestures(active) },
        )

        // Subtitle overlay: kept above the video surface and the gesture layer
        // so it stays visible while the user swipes or holds.
        if (!subtitleText.isNullOrBlank()) {
            Text(
                text = subtitleText,
                color = when (subtitleStyle.color) {
                    SubtitleColor.White -> Color.White
                    SubtitleColor.Yellow -> Color.Yellow
                    SubtitleColor.Cyan -> Color.Cyan
                },
                fontSize = subtitleStyle.fontSize.coerceAtLeast(1).sp,
                fontWeight = if (subtitleStyle.bold) FontWeight.Bold else FontWeight.Normal,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp)
                    .padding(bottom = subtitleStyle.bottomPaddingDp.coerceIn(4, 140).dp)
                    .background(Color.Black.copy(alpha = subtitleStyle.backgroundAlpha.coerceIn(0f, 1f)))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

/**
 * Single pointer-gesture detector for the player surface. Kept as one
 * awaitEachGesture loop so hold (2x), drag (brightness/volume) and double-tap
 * never steal touches from each other.
 */
private suspend fun PointerInputScope.detectPlayerGestures(controller: AndroidPlayerController) {
    val taps = TapTracker()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val width = size.width.toFloat()
        val height = size.height.toFloat()
        if (width <= 0f || height <= 0f) {
            releaseAllPointers(down.id)
            return@awaitEachGesture
        }
        val start = down.position
        if (!controller.state.gesturesEnabled) {
            waitForRelease(down.id)
            return@awaitEachGesture
        }
        val slop = viewConfiguration.touchSlop
        val longPressMs = viewConfiguration.longPressTimeoutMillis
        val doubleTapMs = viewConfiguration.doubleTapTimeoutMillis

        var dragDx = 0f
        var dragDy = 0f
        // Wait for release (tap), slop crossing (drag) or the long-press timeout (hold).
        val started = withTimeoutOrNull(longPressMs) {
            var kind: GestureKind? = null
            while (kind == null) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change == null || !change.pressed) {
                    kind = GestureKind.Tap
                    break
                }
                val dx = change.position.x - start.x
                val dy = change.position.y - start.y
                if (dx * dx + dy * dy > slop * slop) {
                    dragDx = dx
                    dragDy = dy
                    kind = GestureKind.Drag
                }
            }
            kind!!
        }
        when (started) {
            null -> {
                // Long press: temporary 2x speed while held; restored even if
                // the player gets locked during the hold.
                if (controller.state.isPlaying) {
                    val previousRate = controller.rate
                    controller.setRate(2f)
                    controller.state.hudProgress = null
                    controller.state.gestureLabel = "2x"
                    waitForRelease(down.id)
                    controller.setRate(previousRate)
                    controller.state.gestureLabel = null
                } else {
                    waitForRelease(down.id)
                }
            }

            GestureKind.Tap -> {
                val now = SystemClock.uptimeMillis()
                val isDoubleTap = taps.lastTapTime != 0L &&
                    now - taps.lastTapTime in 0L..doubleTapMs &&
                    abs(start.x - taps.lastTapX) < width * 0.25f
                if (!isDoubleTap) {
                    taps.lastTapTime = now
                    taps.lastTapX = start.x
                    // Single tap toggles the playback HUD (first tap hides, second shows).
                    controller.state.controlsVisible = !controller.state.controlsVisible
                } else {
                    taps.lastTapTime = 0L
                    controller.state.hudProgress = null
                    when {
                        start.x < width / 3f -> {
                            controller.seekBy(-10_000L)
                            controller.state.gestureLabel = "-10s"
                        }
                        start.x > width * 2f / 3f -> {
                            controller.seekBy(10_000L)
                            controller.state.gestureLabel = "+10s"
                        }
                        else -> {
                            controller.toggle()
                            controller.state.gestureLabel =
                                if (controller.state.isPlaying) "Pause" else "Play"
                        }
                    }
                }
            }

            GestureKind.Drag -> {
                if (abs(dragDx) > abs(dragDy)) {
                    // Horizontal drags are ignored (iOS behaviour).
                    waitForRelease(down.id)
                } else {
                    val adjustsBrightness = start.x < width / 2f
                    // Snapshot the starting value once; the whole drag is relative to it.
                    val startValue = if (adjustsBrightness) controller.brightness else controller.volume
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        if (!change.pressed) break
                        val dy = change.position.y - start.y
                        val value = (startValue - dy / (height * 0.75f)).coerceIn(0f, 1f)
                        if (adjustsBrightness) controller.brightness = value else controller.volume = value
                        controller.state.hudProgress = value
                        controller.state.gestureLabel =
                            (if (adjustsBrightness) "Brightness " else "Volume ") + "${(value * 100).toInt()}%"
                    }
                }
            }
        }
    }
}

private suspend fun AwaitPointerEventScope.waitForRelease(pointerId: PointerId) {
    while (true) {
        val event = awaitPointerEvent()
        var stillDown = false
        for (change in event.changes) {
            change.consume()
            if (change.id == pointerId && change.pressed) stillDown = true
        }
        if (!stillDown) break
    }
}

private suspend fun AwaitPointerEventScope.releaseAllPointers(pointerId: PointerId) {
    waitForRelease(pointerId)
}

@Suppress("unused")
private fun subtitleColor(style: SubtitleStyle): Color = when (style.color) {
    SubtitleColor.White -> Color.White
    SubtitleColor.Yellow -> Color.Yellow
    SubtitleColor.Cyan -> Color.Cyan
}
