package com.anyfilm.app

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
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
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import kotlinx.coroutines.delay
import java.io.File
import java.lang.ref.WeakReference
import kotlin.math.roundToInt

// Fast enough to follow playback; slow polling while paused keeps the main
// thread quiet (the position only changes on seek then).
private const val PLAYING_POLL_INTERVAL_MS = 250L
private const val PAUSED_POLL_INTERVAL_MS = 1000L
private const val NO_VIDEO_CAP = Int.MAX_VALUE

// Network failures (TV Wi-Fi blips, slow CDNs) are retried inside the player
// before the user sees an error. The first prepare starts quickly on modest
// TV boxes, while the max buffer stays moderate to keep memory low.
private const val MAX_AUTO_RETRIES = 3
private const val RETRY_BASE_DELAY_MS = 900L
private const val HTTP_CONNECT_TIMEOUT_MS = 15_000
private const val HTTP_READ_TIMEOUT_MS = 15_000
private const val DEFAULT_MEDIA_USER_AGENT =
    "MovieBoxPro/16.2.1 (Android 14; com.community.mbox.in)"

private fun normalizePlaybackUrl(raw: String): String {
    val trimmed = raw.trim()
    return when {
        trimmed.startsWith("//") -> "https:$trimmed"
        trimmed.startsWith("http://", ignoreCase = true) -> "https://" + trimmed.substring(7)
        else -> trimmed
    }
}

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
    private val mainHandler = Handler(Looper.getMainLooper())

    internal val player: ExoPlayer = ExoPlayer.Builder(appContext)
        .setLoadControl(
            // Fast 1.5s startup + 3s rebuffer recovery, generous 20s-60s buffer
            // for smooth playback, and 10s back-buffer for instant -10s rewind.
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ 20_000,
                    /* maxBufferMs = */ 60_000,
                    /* bufferForPlaybackMs = */ 1_500,
                    /* bufferForPlaybackAfterRebufferMs = */ 3_000,
                )
                .setPrioritizeTimeOverSizeThresholds(true)
                .setBackBuffer(
                    /* backBufferDurationMs = */ 10_000,
                    /* retainBackBufferFromKeyframe = */ true,
                )
                .build(),
        )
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
    private var preferredHeight: Int = 0
    private var desiredRate: Float = 1f
    private var brightnessOverride: Float? = null
    private var backgroundAudioEnabled: Boolean = false
    private var released: Boolean = false

    // Auto-recovery state. Kept on the main thread only (ExoPlayer callbacks
    // and every controller method are invoked from the UI thread).
    private var retryAttempt: Int = 0
    private var retryPending: Boolean = false
    private var preservedPositionMs: Long = 0L
    private var desiredPlay: Boolean = true
    private var stoppedByUser: Boolean = false
    private val retryRunnable = Runnable { retryNow() }

    init {
        player.addListener(this)
    }

    internal fun setMedia(url: String, headers: Map<String, String>) {
        if (released) return
        runCatching {
            val normalizedUrl = normalizePlaybackUrl(url)
            val sameMedia = normalizedUrl == loadedUrl && headers == loadedHeaders
            // Re-sending the same URL while it is already loaded and healthy is a
            // no-op. After an error, a stop(), or when nothing is loaded yet the
            // media must be prepared again ("Coba lagi" with the same link).
            val stillHealthy = sameMedia && normalizedUrl.isNotBlank() && !stoppedByUser &&
                state.errorMessage == null && player.mediaItemCount > 0 &&
                player.playbackState != Player.STATE_IDLE
            if (stillHealthy) return

            loadedUrl = normalizedUrl
            loadedHeaders = headers
            cancelPendingRetry()
            if (!sameMedia) retryAttempt = 0
            stoppedByUser = false
            desiredPlay = true
            state.errorMessage = null
            state.positionMs = 0L
            state.durationMs = 0L
            state.videoSize = ""
            state.isPlaying = false
            state.isBuffering = normalizedUrl.isNotBlank()
            preservedPositionMs = 0L
            PipState.clear()
            player.stop()
            if (normalizedUrl.isBlank()) return
            if (normalizedUrl.startsWith("http://", ignoreCase = true)) {
                state.isBuffering = false
                state.errorMessage =
                    "Tautan video menggunakan HTTP tidak aman yang diblokir demi keamanan. Coba stream lain."
                return
            }

            prepare(normalizedUrl, headers, startPositionMs = 0L, autoPlay = true)
        }
    }

    /**
     * Builds a fresh media source with the current headers and starts (or
     * resumes) playback. Explicit HLS selection makes signed playlists work
     * even when the URL carries no `.m3u8` path suffix ExoPlayer could infer.
     */
    private fun prepare(
        url: String,
        headers: Map<String, String>,
        startPositionMs: Long,
        autoPlay: Boolean,
    ) {
        if (released) return
        runCatching {
            val normalizedUrl = normalizePlaybackUrl(url)
            val uri = when {
                normalizedUrl.startsWith("file://") -> Uri.parse(normalizedUrl)
                normalizedUrl.startsWith("/") -> Uri.fromFile(File(normalizedUrl))
                else -> Uri.parse(normalizedUrl)
            }
            val effectiveUserAgent = headers.entries
                .firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
                ?.value
                ?.takeIf { it.isNotBlank() }
                ?: DEFAULT_MEDIA_USER_AGENT
            val effectiveHeaders = LinkedHashMap<String, String>(headers.size + 1).apply {
                putAll(headers)
                if (keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                    put("User-Agent", effectiveUserAgent)
                }
            }
            val httpFactory = DefaultHttpDataSource.Factory()
                .setUserAgent(effectiveUserAgent)
                .setDefaultRequestProperties(effectiveHeaders)
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(HTTP_CONNECT_TIMEOUT_MS)
                .setReadTimeoutMs(HTTP_READ_TIMEOUT_MS)
            val dataSourceFactory = DefaultDataSource.Factory(appContext, httpFactory)

            val item = MediaItem.fromUri(uri)
            val source: MediaSource = if (isHlsUrl(normalizedUrl)) {
                HlsMediaSource.Factory(dataSourceFactory)
                    .setAllowChunklessPreparation(true)
                    .createMediaSource(item)
            } else {
                // Progressively downloaded MP4 (and DASH manifests, should a
                // provider ever return one) are inferred from the URI by Media3.
                DefaultMediaSourceFactory(dataSourceFactory).createMediaSource(item)
            }

            player.setMediaSource(source, /* resetPosition = */ true)
            applyPreferredResolution()
            // setMediaSource resets the player to idle; re-apply the user's speed
            // before enabling playWhenReady so it takes effect from the first frame.
            player.setPlaybackSpeed(desiredRate)
            player.prepare()
            if (startPositionMs > 0L) {
                player.seekTo(startPositionMs)
                state.positionMs = startPositionMs
            }
            // ExoPlayer never autoplays on its own: without this the item buffers
            // (or sits idle) forever on a black screen with no controls pressed.
            desiredPlay = autoPlay
            player.playWhenReady = autoPlay
            state.isBuffering = autoPlay && state.errorMessage == null
        }
    }

    private fun isHlsUrl(url: String): Boolean =
        url.contains(".m3u8", ignoreCase = true) ||
            url.contains("/hls/", ignoreCase = true) ||
            url.contains("format=m3u8", ignoreCase = true)

    internal fun syncState() {
        if (released) return
        runCatching {
            val s = state
            val playbackState = player.playbackState
            val hasMedia = !loadedUrl.isNullOrBlank()
            val waitingRetry = retryPending && s.errorMessage == null && hasMedia

            // Real buffering state from ExoPlayer, plus the short backoff window
            // while an automatic network retry is waiting to fire.
            val buffering = s.errorMessage == null && hasMedia &&
                (playbackState == Player.STATE_BUFFERING || waitingRetry)
            if (s.isBuffering != buffering) s.isBuffering = buffering

            if (playbackState == Player.STATE_READY) {
                val position = player.currentPosition.coerceAtLeast(0L)
                if (s.positionMs != position) s.positionMs = position
                if (position > 0L) preservedPositionMs = position
                val duration = player.duration
                val durationMs = if (duration == C.TIME_UNSET || duration < 0L) 0L else duration
                if (s.durationMs != durationMs) s.durationMs = durationMs

                val size = player.videoSize
                val videoSize = when {
                    size.width > 0 && size.height > 0 -> "${size.width}×${size.height}"
                    // A READY stream with audio but no video track will show a
                    // black picture; PlayerScreen hops to the next candidate on
                    // this exact value.
                    hasAudioTrack() && !hasVideoTrack() -> "audio-only"
                    else -> ""
                }
                if (s.videoSize != videoSize) s.videoSize = videoSize
            } else {
                // While buffering the duration can already be known (progressive
                // MP4) which lets the seek bar render before the first frame.
                val duration = player.duration
                if (duration != C.TIME_UNSET && duration > 0L && s.durationMs != duration) {
                    s.durationMs = duration
                }
            }

            val playing = s.errorMessage == null && (
                when {
                    waitingRetry -> desiredPlay
                    playbackState == Player.STATE_ENDED || playbackState == Player.STATE_IDLE -> false
                    else -> player.playWhenReady && desiredPlay
                }
                )
            if (s.isPlaying != playing) s.isPlaying = playing
            // Let MainActivity move a playing video into Picture-in-Picture on Home.
            if (playing && playbackState == Player.STATE_READY) {
                val size = player.videoSize
                PipState.update(true, size.width, size.height)
            } else if (!playing) {
                PipState.update(false, 0, 0)
            }
        }
    }

    private fun hasAudioTrack(): Boolean {
        for (group in player.currentTracks.groups) {
            if (group.type == C.TRACK_TYPE_AUDIO && group.length > 0) return true
        }
        return false
    }

    private fun hasVideoTrack(): Boolean {
        for (group in player.currentTracks.groups) {
            if (group.type == C.TRACK_TYPE_VIDEO && group.length > 0) return true
        }
        return false
    }

    override fun play() {
        if (released) return
        runCatching {
            // Play pressed while a network retry is waiting: run it immediately.
            if (retryPending) {
                retryNow()
                return
            }
            // Play pressed after an error (or after stop()): rebuild the media
            // source from the last known position instead of calling play() on an
            // idle ExoPlayer (which would do nothing).
            val url = loadedUrl
            if (!url.isNullOrBlank() && (
                    state.errorMessage != null ||
                        (player.playbackState == Player.STATE_IDLE && player.mediaItemCount == 0)
                    )
            ) {
                stoppedByUser = false
                retryAttempt = 0
                state.errorMessage = null
                state.isBuffering = true
                desiredPlay = true
                val resumeAt = maxOf(preservedPositionMs, state.positionMs)
                prepare(url, loadedHeaders.orEmpty(), startPositionMs = resumeAt, autoPlay = true)
                syncState()
                return
            }
            if (player.playbackState == Player.STATE_ENDED) {
                player.seekTo(0L)
                state.positionMs = 0L
                preservedPositionMs = 0L
            }
            desiredPlay = true
            player.play()
            syncState()
        }
    }

    override fun pause() {
        if (released) return
        runCatching {
            // Pausing during a retry backoff cancels the pending auto-resume.
            cancelPendingRetry()
            desiredPlay = false
            if (player.playWhenReady) {
                player.pause()
            }
            state.isBuffering = false
            syncState()
        }
    }

    override fun stop() {
        if (released) return
        runCatching {
            cancelPendingRetry()
            stoppedByUser = true
            desiredPlay = false
            state.errorMessage = null
            player.stop()
            player.clearMediaItems()
            state.isPlaying = false
            state.isBuffering = false
            PipState.clear()
        }
    }

    override fun seekTo(positionMs: Long) {
        if (released) return
        runCatching {
            val duration = state.durationMs
            val target = if (duration > 0L) {
                positionMs.coerceIn(0L, duration)
            } else {
                positionMs.coerceAtLeast(0L)
            }
            preservedPositionMs = target
            state.positionMs = target
            // ExoPlayer accepts seeks while BUFFERING/READY/ENDED (it applies the
            // position as soon as the timeline is known). Only an idle player with
            // no prepared media (and the error state) is skipped; the target is
            // still remembered above so a retry/resume lands on it.
            if (player.mediaItemCount > 0 && player.playbackState != Player.STATE_IDLE) {
                player.seekTo(target)
            }
        }
    }

    override fun setRate(rate: Float) {
        if (released) return
        runCatching {
            desiredRate = rate.coerceIn(0.25f, 4f)
            player.setPlaybackSpeed(desiredRate)
        }
    }

    override val rate: Float get() = desiredRate

    override fun setPreferredResolution(height: Int) {
        if (released) return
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
        runCatching {
            val cap = preferredHeight.takeIf { it > 0 && videoTrackCount() > 1 }
            val params = player.trackSelectionParameters.buildUpon()
                .setMaxVideoSize(NO_VIDEO_CAP, cap ?: NO_VIDEO_CAP)
                .build()
            if (params != player.trackSelectionParameters) {
                player.trackSelectionParameters = params
            }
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
        runCatching {
            cancelPendingRetry()
            mainHandler.removeCallbacksAndMessages(null)
            PipState.clear()
            player.removeListener(this)
            player.release()
        }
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
        if (released) return
        if (playbackState == Player.STATE_READY) {
            // A recovered stream resets the retry budget and clears any error.
            retryAttempt = 0
            state.errorMessage = null
        }
        syncState()
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (released) return
        syncState()
    }

    override fun onVideoSizeChanged(videoSize: VideoSize) {
        if (released) return
        syncState()
    }

    override fun onTracksChanged(tracks: Tracks) {
        if (released) return
        applyPreferredResolution()
        syncState()
    }

    override fun onPlayerError(error: PlaybackException) {
        if (released) return
        val httpCode = httpStatusOf(error)
        // Remember where playback stopped so a retry or the next stream resumes
        // near the same spot instead of restarting from zero.
        if (state.positionMs > 0L) preservedPositionMs = state.positionMs

        if (isRetryable(error, httpCode) && retryAttempt < MAX_AUTO_RETRIES) {
            retryAttempt++
            retryPending = true
            state.errorMessage = null
            // Keep buffering/playing true during the backoff so the UI shows
            // the spinner instead of a dead black screen.
            state.isBuffering = true
            if (desiredPlay) state.isPlaying = true
            mainHandler.removeCallbacks(retryRunnable)
            mainHandler.postDelayed(retryRunnable, RETRY_BASE_DELAY_MS * (1L shl (retryAttempt - 1)))
            syncState()
            return
        }
        handlePermanentError(error, httpCode)
    }

    private fun isRetryable(error: PlaybackException, httpCode: Int?): Boolean = when (error.errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        PlaybackException.ERROR_CODE_TIMEOUT,
        -> true
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
            httpCode != null && (httpCode == 408 || httpCode == 425 || httpCode == 429 || httpCode >= 500)
        else -> false
    }

    private fun retryNow() {
        if (released) return
        mainHandler.removeCallbacks(retryRunnable)
        retryPending = false
        val url = loadedUrl
        if (url.isNullOrBlank()) return
        val resumeAt = maxOf(preservedPositionMs, state.positionMs)
        state.errorMessage = null
        state.isBuffering = true
        prepare(url, loadedHeaders.orEmpty(), startPositionMs = resumeAt, autoPlay = desiredPlay)
        syncState()
    }

    private fun cancelPendingRetry() {
        mainHandler.removeCallbacks(retryRunnable)
        retryPending = false
    }

    private fun handlePermanentError(error: PlaybackException, httpCode: Int?) {
        if (released) return
        runCatching {
            cancelPendingRetry()
            state.errorMessage = readablePlaybackError(error, httpCode)
            state.isPlaying = false
            state.isBuffering = false
            state.videoSize = ""
            // Keep state.positionMs/durationMs: the next candidate stream resumes
            // from the last known position. The player is idled but the URL and
            // headers stay remembered so play()/Coba lagi can rebuild it.
            desiredPlay = true
            player.stop()
        }
    }

    /** HTTP status carried by an ExoPlayer IO error, when there is one. */
    private fun httpStatusOf(error: PlaybackException): Int? {
        var cause: Throwable? = error.cause ?: error
        var depth = 0
        while (cause != null && depth < 6) {
            if (cause is HttpDataSource.InvalidResponseCodeException) return cause.responseCode
            cause = cause.cause
            depth++
        }
        return null
    }

    private fun readablePlaybackError(error: PlaybackException, httpCode: Int?): String = when (error.errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ->
            "Tidak dapat terhubung ke server video. Periksa koneksi internet lalu coba lagi."
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
            "Koneksi ke server video timeout. Coba lagi."
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> {
            val code = httpCode
            when {
                code == null -> "Server menolak permintaan video. Coba stream lain."
                code == 401 || code == 403 || code == 410 ->
                    "Server menolak tautan video (HTTP $code). Tautan mungkin sudah kedaluwarsa; coba stream lain."
                code == 404 -> "Sumber video tidak ditemukan (HTTP 404)."
                code in 500..599 -> "Server video sedang bermasalah (HTTP $code). Coba lagi sebentar."
                else -> "Server menolak permintaan video (HTTP $code)."
            }
        }
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "Sumber video tidak ditemukan."
        PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED ->
            "Tautan video menggunakan HTTP tidak aman yang diblokir demi keamanan. Coba stream lain."
        PlaybackException.ERROR_CODE_IO_UNSPECIFIED, PlaybackException.ERROR_CODE_TIMEOUT ->
            "Gagal membaca data video dari server. Coba lagi."
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        ->
            "Format atau codec video tidak didukung perangkat ini. Coba stream lain."
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
        ->
            "Format video tidak didukung perangkat ini. Coba stream lain."
        PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
        PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED,
        ->
            "Audio video tidak dapat diputar di perangkat ini. Coba stream lain."
        else -> "Playback gagal. Coba stream lain atau coba lagi."
    }

    fun resetErrorState() {
        cancelPendingRetry()
        retryAttempt = 0
        state.errorMessage = null
    }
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
