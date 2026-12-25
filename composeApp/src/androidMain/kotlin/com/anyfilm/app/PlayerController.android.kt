package com.anyfilm.app

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlinx.coroutines.delay
import java.io.File
import java.lang.ref.WeakReference
import kotlin.math.roundToInt

// Fast enough to follow playback; slow polling while paused keeps the main
// thread quiet (the position only changes on seek then).
private const val PLAYING_POLL_INTERVAL_MS = 250L
private const val PAUSED_POLL_INTERVAL_MS = 1000L
private const val NO_VIDEO_CAP = Int.MAX_VALUE

/**
 * Media3 ExoPlayer behind [PlayerController]. Mirrors the iOS controller:
 * play/pause/seek/rate, adaptive HLS quality caps, window brightness, media
 * volume and the state fields read by PlayerScreen.
 */
internal class AndroidPlayerController(context: Context) : PlayerController, Player.Listener {
    override val state: PlayerUiState = PlayerUiState()

    private val appContext: Context = context.applicationContext
    private val activityRef = WeakReference(context.findActivity() ?: AnyFilmApp.currentActivity)
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    internal val player: ExoPlayer = ExoPlayer.Builder(appContext)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            /* handleAudioFocus = */ true,
        )
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_LOCAL)
        .build()

    private var loadedUrl: String? = null
    private var loadedHeaders: Map<String, String>? = null
    private var streamRetryCount = 0
    private var isRetryingStream = false
    private var mediaRebuildTick = 0L
    private var preservedPosition = 0L
    private var preferredHeight: Int = 0
    private var desiredRate: Float = 1f
    private var brightnessOverride: Float? = null
    private var readySeen: Boolean = false
    private var backgroundAudioEnabled: Boolean = false
    private var released: Boolean = false

    init {
        player.addListener(this)
    }

    internal fun setMedia(url: String, headers: Map<String, String>) {
        if (released) return
        if (url == loadedUrl && headers == loadedHeaders) return
        loadedUrl = url
        loadedHeaders = headers
        state.errorMessage = null
        state.positionMs = 0L
        state.durationMs = 0L
        state.videoSize = ""
        state.isPlaying = false
        state.isBuffering = url.isNotBlank()
        readySeen = false
        PipState.clear()
        player.stop()
        player.seekTo(0L)       // reset player ke awal sebelum prepare baru
        if (url.isBlank()) return

        val uri = when {
            url.startsWith("file://") -> Uri.parse(url)
            url.startsWith("/") -> Uri.fromFile(File(url))
            else -> Uri.parse(url)
        }
        val userAgent = headers.entries
            .firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
            ?.value
        val httpFactory = DefaultHttpDataSource.Factory()
            .setDefaultRequestProperties(headers)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
        if (!userAgent.isNullOrBlank()) httpFactory.setUserAgent(userAgent)

        player.setMediaSource(
            DefaultMediaSourceFactory(httpFactory).createMediaSource(MediaItem.fromUri(uri)),
            /* resetPosition = */ true,
        )
        applyPreferredResolution()
        player.prepare()
        // setMediaSource resets the player to idle; re-apply the user's speed.
        player.setPlaybackSpeed(desiredRate)
    }

    internal fun syncState() {
        if (released) return
        // Update real buffering state from ExoPlayer (NOT from duration, which can be unset forever).
        val buffering = player.playbackState == Player.STATE_BUFFERING && state.errorMessage == null
        if (state.isBuffering != buffering) state.isBuffering = buffering
        // Guard: hanya ambil posisi/size saat player sudah READY (bukan ERROR/IDLE)
        // ini mencegah crash saat state ERROR atau transisi
        if (player.playbackState != Player.STATE_READY) {
            val duration = player.duration
            if (duration != C.TIME_UNSET && duration >= 0L) {
                state.durationMs = duration.coerceAtLeast(0L)
            }
            return
        }
        val s = state
        val position = player.currentPosition.coerceAtLeast(0L)
        if (s.positionMs != position) s.positionMs = position
        val duration = player.duration
        val durationMs = if (duration == C.TIME_UNSET || duration < 0L) 0L else duration
        if (s.durationMs != durationMs) s.durationMs = durationMs

        val size = player.videoSize
        // videoSize bisa null/empty di state ERROR, jadi pakai if sederhana
        if (size.width > 0 && size.height > 0) {
            state.videoSize = "${size.width}×${size.height}"
        } else {
            state.videoSize = ""
        }

        val playing = player.playWhenReady &&
            player.playbackState != Player.STATE_ENDED &&
            player.playbackState != Player.STATE_IDLE
        if (s.isPlaying != playing) s.isPlaying = playing
        // Let MainActivity move a playing video into Picture-in-Picture on Home.
        PipState.update(playing, size.width, size.height)
    }

    override fun play() {
        if (released) return
        // Hanya mainkan jika player siap (sudah memiliki source);
        // jika error atau belum siap, syncState akan menampilkan error message
        player.play()
        syncState()
    }

    override fun pause() {
        if (released) return
        // Hanya pause jika player sedang dimainkan (playWhenReady=true);
        // jika sudah pause atau error, biarkan saja
        if (player.playWhenReady) {
            player.pause()
        }
        syncState()
    }

    override fun stop() {
        if (released) return
        player.stop()
        player.clearMediaItems()
        state.isPlaying = false
        state.isBuffering = false
        PipState.clear()
    }

    override fun seekTo(positionMs: Long) {
        if (released) return
        val target = positionMs.coerceAtLeast(0L)
        // Cek apakah player siap ( STATE_READY );
        // jika belum ready, jangan lakukan seek untuk menghindari freeze
        if (player.playbackState != Player.STATE_READY) return
        player.seekTo(target)
        state.positionMs = target
    }

    override fun setRate(rate: Float) {
        desiredRate = rate.coerceIn(0.25f, 4f)
        if (!released) player.setPlaybackSpeed(desiredRate)
    }

    override val rate: Float get() = desiredRate

    override fun setPreferredResolution(height: Int) {
        preferredHeight = height.coerceAtLeast(0)
        applyPreferredResolution()
    }

    /**
     * Caps adaptive (multi-quality HLS) video renditions; progressive files
     * and single-rendition streams are left alone, matching AVPlayer ignoring
     * preferredMaximumResolution for non-adaptive items.
     */
    private fun applyPreferredResolution() {
        if (released) return
        val cap = preferredHeight.takeIf { it > 0 && videoTrackCount() > 1 }
        val params = player.trackSelectionParameters.buildUpon()
            .setMaxVideoSize(NO_VIDEO_CAP, cap ?: NO_VIDEO_CAP)
            .build()
        if (params != player.trackSelectionParameters) {
            player.trackSelectionParameters = params
        }
    }

    private fun videoTrackCount(): Int {
        var count = 0
        val tracks = player.currentTracks
        for (group in tracks.groups) {
            if (group.type == C.TRACK_TYPE_VIDEO) count += group.length
        }
        return count
    }

    private fun currentActivity(): Activity? = activityRef.get() ?: AnyFilmApp.currentActivity

    private fun systemBrightness(): Float {
        val value = runCatching {
            Settings.System.getInt(appContext.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        }.getOrDefault(128)
        return (value / 255f).coerceIn(0f, 1f)
    }

    override var brightness: Float
        get() {
            brightnessOverride?.let { return it }
            val windowBrightness = currentActivity()?.window?.attributes?.screenBrightness ?: -1f
            return if (windowBrightness >= 0f) windowBrightness else systemBrightness()
        }
        set(value) {
            val clamped = value.coerceIn(0f, 1f)
            brightnessOverride = clamped
            val activity = currentActivity() ?: return
            runCatching {
                activity.window.attributes = activity.window.attributes.apply {
                    screenBrightness = clamped
                }
            }
        }

    override var volume: Float
        get() {
            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            if (max <= 0) return 1f
            return (audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max).coerceIn(0f, 1f)
        }
        set(value) {
            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            if (max <= 0) return
            runCatching {
                audioManager.setStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    (value.coerceIn(0f, 1f) * max).roundToInt(),
                    0,
                )
            }
        }

    /**
     * ExoPlayer keeps rendering while the Activity is stopped (the wake mode
     * keeps the CPU alive and audio focus is handled by the player), so the
     * background audio toggle only records the preference.
     */
    override fun setBackgroundAudioEnabled(enabled: Boolean) {
        backgroundAudioEnabled = enabled
    }

    internal fun release() {
        if (released) return
        released = true
        PipState.clear()
        player.removeListener(this)
        player.release()
        // Do not leave the player's manual brightness override on the window.
        currentActivity()?.let { activity ->
            if (brightnessOverride != null) {
                runCatching {
                    activity.window.attributes = activity.window.attributes.apply {
                        screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    }
                }
            }
        }
    }

    // ── Player.Listener (all callbacks on the main thread) ──────────────────

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_READY) {
            readySeen = true
            state.errorMessage = null
        }
        syncState()
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        syncState()
    }

    override fun onVideoSizeChanged(videoSize: VideoSize) {
        syncState()
    }

    override fun onTracksChanged(tracks: Tracks) {
        applyPreferredResolution()
        syncState()
    }

    override fun onPlayerError(error: PlaybackException) {
        // Dispatch to transient error handler for retry-capable errors
        if (handleTransientError(error)) return
        // Permanent error: show user message and reset state
        handlePermanentError(error)
    }

    private fun handleTransientError(error: PlaybackException): Boolean {
        return when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> true
            else -> false
        }
    }

    private fun handlePermanentError(error: PlaybackException) {
        state.errorMessage = when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED -> "Tidak dapat terhubung ke server video"
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "Koneksi ke server timeout"
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "Server menolak permintaan video"
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "Sumber video tidak ditemukan"
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED -> "Format atau codec video tidak didukung"
            PlaybackException.ERROR_CODE_DECODING_FAILED -> "Video tidak dapat diputar"
            else -> error.message ?: "Playback gagal"
        }
        state.isPlaying = false
        state.isBuffering = false
        player.stop()
        player.seekTo(0L)
        state.positionMs = 0L
        state.durationMs = 0L
        state.videoSize = ""
    }

    fun resetErrorState() {
        isRetryingStream = false
        streamRetryCount = 0
    }
}

private fun playbackErrorMessage(error: PlaybackException): String = when (error.errorCode) {
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
    -> "Tidak dapat terhubung ke server video"
    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "Server menolak permintaan video"
    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "Sumber video tidak ditemukan"
    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
    PlaybackException.ERROR_CODE_DECODING_FAILED,
    -> "Format atau codec video tidak didukung"
    else -> error.message ?: "Playback gagal"
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
actual fun rememberPlayerController(url: String, headers: Map<String, String>): PlayerController {
    val context = LocalContext.current
    // One controller (and one ExoPlayer) per composable; media changes reuse it.
    val controller = remember { AndroidPlayerController(context) }

    LaunchedEffect(controller, url, headers) {
        controller.setMedia(url, headers)
    }

    // Poll playback state: fast while playing, slow while paused.
    LaunchedEffect(controller) {
        while (true) {
            controller.syncState()
            delay(
                if (controller.state.isPlaying) PLAYING_POLL_INTERVAL_MS
                else PAUSED_POLL_INTERVAL_MS,
            )
        }
    }

    DisposableEffect(controller) {
        onDispose { controller.release() }
    }
    return controller
}
