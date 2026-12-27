package com.anyfilm.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.anyfilm.app.PlatformBackHandler
import com.anyfilm.app.PlayerPrefs
import com.anyfilm.app.VideoPlayer
import com.anyfilm.app.data.DubOption
import com.anyfilm.app.data.PlaybackRequest
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import com.anyfilm.app.data.Provider
import com.anyfilm.app.data.RealtimeEvent
import com.anyfilm.app.data.RealtimeHub
import com.anyfilm.app.data.SubtitleColor
import com.anyfilm.app.data.SubtitleStyleStore
import com.anyfilm.app.data.WatchEntry
import com.anyfilm.app.data.WatchHistory
import com.anyfilm.app.data.backend.BackendDevice
import com.anyfilm.app.data.backend.BackendException
import com.anyfilm.app.data.backend.BackendHistoryItem
import com.anyfilm.app.data.backend.SharedBackendClient
import com.anyfilm.app.data.download.PlatformFiles
import com.anyfilm.app.data.mediaHeaders
import com.anyfilm.app.data.network.isCellularNetwork
import com.anyfilm.app.data.provider.HlsVariant
import com.anyfilm.app.data.provider.MovieBoxDetailExtras
import com.anyfilm.app.data.provider.MovieBoxWebClient
import com.anyfilm.app.data.provider.SharedAniFamClient
import com.anyfilm.app.data.provider.MovieBoxDub
import com.anyfilm.app.data.provider.MovieBoxSeason
import com.anyfilm.app.data.provider.MovieBoxSubtitle
import com.anyfilm.app.data.provider.PlayStream
import com.anyfilm.app.data.provider.SharedMovieBoxClient
import com.anyfilm.app.data.provider.parseSeasons
import com.anyfilm.app.data.provider.SharedMovieBoxWebClient
import com.anyfilm.app.data.provider.autoStream
import com.anyfilm.app.data.provider.dedupeSubtitles
import com.anyfilm.app.data.provider.parseCaptions
import com.anyfilm.app.data.provider.parseHlsVariants
import com.anyfilm.app.data.provider.parsePlayInfo
import com.anyfilm.app.data.provider.parsePlaySubtitles
import com.anyfilm.app.data.provider.playableStreams
import com.anyfilm.app.data.provider.resolveMovieBoxPlayback
import com.anyfilm.app.data.provider.toPlayStream
import com.anyfilm.app.data.subtitle.SubtitleCue
import com.anyfilm.app.data.subtitle.cueAt
import com.anyfilm.app.data.subtitle.parseSubtitleCues
import com.anyfilm.app.PlayerFullscreenEffect
import com.anyfilm.app.rememberPlayerController
import com.anyfilm.app.seekBy
import com.anyfilm.app.theme.CanvasDark
import com.anyfilm.app.theme.EditorialType
import com.anyfilm.app.theme.Graphite
import com.anyfilm.app.theme.HairlineDark
import com.anyfilm.app.theme.Ink
import com.anyfilm.app.theme.JazeeraOrange
import com.anyfilm.app.theme.LiveRed
import com.anyfilm.app.theme.PillShape
import com.anyfilm.app.theme.Spacing
import com.anyfilm.app.theme.SurfaceDark
import com.anyfilm.app.theme.TextHeadline
import com.anyfilm.app.theme.TextPrimary
import com.anyfilm.app.theme.TextSecondary
import com.anyfilm.app.toggle
import com.anyfilm.app.ui.components.ChoicePill
import com.anyfilm.app.ui.components.DarkPill
import com.anyfilm.app.ui.components.ErrorBlock
import com.anyfilm.app.ui.components.SectionEyebrow
import com.anyfilm.app.ui.components.friendlyErrorMessage
import com.anyfilm.app.ui.tv.TvRequestInitialFocus
import com.anyfilm.app.ui.tv.isTvUi
import com.anyfilm.app.ui.tv.tvClickable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Cached subtitle scans per subject/season/episode so dub switches stay fast. */
private val subtitleCache = mutableMapOf<String, List<MovieBoxSubtitle>>()

@Composable
fun PlayerScreen(
    request: PlaybackRequest,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var streamUrl by remember(request) { mutableStateOf(request.streamUrl) }
    var streamCookie by remember(request) { mutableStateOf(request.cookie) }
    val streamHeaders = remember(streamCookie, streamUrl) { mediaHeaders(streamCookie, streamUrl) }
    val controller = rememberPlayerController(streamUrl, streamHeaders)
    var streams by remember(request) { mutableStateOf<List<PlayStream>>(emptyList()) }
    var subtitleStreamIds by remember(request) { mutableStateOf<List<String>>(emptyList()) }
    var subtitles by remember(request) { mutableStateOf<List<MovieBoxSubtitle>>(emptyList()) }
    var selectedSubtitle by remember(request) { mutableStateOf<MovieBoxSubtitle?>(null) }
    val localSubtitleCues = remember(request) {
        request.localSubtitleFile
            .takeIf { it.isNotBlank() }
            ?.let { PlatformFiles.readText(it) }
            ?.let { parseSubtitleCues(it) }
            .orEmpty()
    }
    var cues by remember(request) { mutableStateOf(localSubtitleCues) }
    var activeProvider by remember(request) { mutableStateOf(request.provider) }
    var activeSubjectId by remember(request) { mutableStateOf(request.subjectId) }
    var activeResourceId by remember(request) { mutableStateOf(request.resourceId) }
    var dubs by remember(request) { mutableStateOf(request.dubs) }
    var status by remember(request) { mutableStateOf<String?>(null) }
    var loadError by remember(request) { mutableStateOf<String?>(null) }
    val historyId = request.subjectId ?: request.streamUrl
    var currentSe by remember(request) { mutableStateOf(request.se) }
    var currentEp by remember(request) { mutableStateOf(request.ep) }
    var isSeriesResolved by remember(request) {
        mutableStateOf(
            request.isSeries ||
                request.episodeNumbers.isNotEmpty() ||
                request.aniFamEpisodeIds.isNotEmpty() ||
                request.se > 1 ||
                request.ep > 1,
        )
    }
    var seasons by remember(request) { mutableStateOf<List<MovieBoxSeason>>(emptyList()) }
    var episodeNumbers by remember(request) { mutableStateOf(request.episodeNumbers) }
    var seasonResolutions by remember(request) { mutableStateOf<List<Int>>(emptyList()) }
    var autoNext by remember(request) { mutableStateOf(true) }
    var autoAdvanceArmed by remember(request) { mutableStateOf(true) }
    var dismissedNextCardEp by remember(request) { mutableStateOf<Int?>(null) }
    var pendingSeekMs by remember(request) {
        mutableStateOf(
            WatchHistory.resumeFor(historyId, currentSe, currentEp)?.positionMs
                ?: WatchHistory.entries
                    .firstOrNull { it.key == WatchHistory.keyOf(historyId, currentSe, currentEp) && it.positionMs > 0L }
                    ?.positionMs
                ?: 0L,
        )
    }
    var reload by remember(request) { mutableStateOf(0) }
    var autoQuality by remember(request) { mutableStateOf(true) }
    var hlsVariants by remember(request) { mutableStateOf<List<HlsVariant>>(emptyList()) }
    var preferredHeight by remember(request) { mutableStateOf(0) }
    var subtitleStyle by remember { mutableStateOf(SubtitleStyleStore.load()) }
    var speed by remember { mutableStateOf(PlayerPrefs.loadSpeed()) }
    var locked by remember(request) { mutableStateOf(false) }
    var subtitleOffsetMs by remember(request) { mutableStateOf(0L) }
    var showEpisodes by remember(request) { mutableStateOf(false) }
    var playbackSettingsOpen by remember(request) { mutableStateOf(false) }
    var fullscreen by remember(request) { mutableStateOf(false) }
    PlayerFullscreenEffect(fullscreen)
    val episodeListState = rememberLazyListState()
    val cellular = remember { isCellularNetwork() }
    val scope = rememberCoroutineScope()
    // TV: the player is always a full-screen video surface driven by the remote.
    val tvUi = isTvUi()
    val tvFullscreen = fullscreen || tvUi
    val playFocus = remember { FocusRequester() }
    val settingsCloseFocus = remember { FocusRequester() }
    val settingsButtonFocus = remember { FocusRequester() }
    val errorRetryFocus = remember { FocusRequester() }
    val conflictTakeoverFocus = remember { FocusRequester() }
    val nextCardPlayFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    // TV remote state: whether any HUD control owns focus, a key-activity tick
    // that resets the HUD auto-hide timer, and where focus returns after settings.
    var hudFocused by remember { mutableStateOf(false) }
    var hudActivityTick by remember { mutableStateOf(0) }
    var returnFocusToSettings by remember { mutableStateOf(false) }
    // Stream resolution / recovery state (mobile & TV overlays + guarded auto-fallback).
    var resolving by remember(request) {
        mutableStateOf(
            (activeProvider == Provider.MovieBox && activeSubjectId != null && streamUrl.isBlank()) ||
                (activeSubjectId == null && streamUrl.isBlank() && request.title.isNotBlank()),
        )
    }
    var forcingReload by remember(request) { mutableStateOf(false) }
    var triedStreamUrls by remember(request) { mutableStateOf<Set<String>>(emptySet()) }
    var lastPositionMs by remember(request) { mutableStateOf(0L) }
    var slowBuffering by remember(request) { mutableStateOf(false) }
    // Backend session: true once this screen owns the account's active stream.
    var backendSessionActive by remember(request) { mutableStateOf(false) }
    // 409 from start: another device is streaming, offer to move it here.
    var busyDeviceName by remember(request) { mutableStateOf<String?>(null) }
    var handoffBusy by remember(request) { mutableStateOf(false) }
    var handoffError by remember(request) { mutableStateOf<String?>(null) }
    var exited by remember(request) { mutableStateOf(false) }
    // "Pindah perangkat" (replaces the old AirPlay route picker): devices that
    // are online and support TV playback can receive the running session.
    var pickerOpen by remember(request) { mutableStateOf(false) }
    var pickerDevices by remember(request) { mutableStateOf<List<BackendDevice>>(emptyList()) }
    var pickerLoading by remember(request) { mutableStateOf(false) }
    var pickerError by remember(request) { mutableStateOf<String?>(null) }
    var switchBusy by remember(request) { mutableStateOf(false) }
    var switchError by remember(request) { mutableStateOf<String?>(null) }
    // Only realtime events newer than the moment this player opened count.
    val playerOpenSeq = remember(request) { RealtimeHub.lastEvent?.seq ?: 0L }

    // Keep playback hard-stopped for as long as the conflict card is visible.
    LaunchedEffect(busyDeviceName) {
        if (busyDeviceName != null) controller.stop()
    }

    /** Pauses and pops this player exactly once (conflict, handoff, takeover exit). */
    fun leavePlayer() {
        if (exited) return
        exited = true
        controller.pause()
        onBack()
    }

    val se = if (isSeriesResolved) currentSe else 0
    val ep = if (isSeriesResolved) currentEp else 0
    val nextEpisode = episodeNumbers.filter { it > currentEp }.minOrNull()
    val prevEpisode = episodeNumbers.filter { it < currentEp }.maxOrNull()
    // Real buffering state from the native player (duration may be indefinite on HLS).
    val buffering = controller.state.isBuffering && controller.state.errorMessage == null

    // Playback overlays: neither TV nor mobile should ever sit on a silent black screen.
    val playbackError = controller.state.errorMessage
    val hasUntriedFallback = streams.any { it.url != streamUrl && it.url !in triedStreamUrls } &&
        triedStreamUrls.size < 3
    val autoFallbackPending = playbackError != null && !forcingReload &&
        busyDeviceName == null && hasUntriedFallback
    val tvConflictVisible = tvUi && busyDeviceName != null
    // Only a missing URL blocks: a background resolution failure (loadError)
    // never covers a stream that is already playing; real playback failures
    // surface through controller.state.errorMessage instead.
    val streamFailure = !resolving && streamUrl.isBlank()
    val tvPrepareVisible = tvUi && !tvConflictVisible && !forcingReload &&
        playbackError == null && streamUrl.isBlank() && resolving
    val tvErrorVisible = tvUi && !tvConflictVisible && !forcingReload && !tvPrepareVisible &&
        !autoFallbackPending && (playbackError != null || streamFailure)
    val tvOverlayVisible = tvConflictVisible || tvPrepareVisible || tvErrorVisible
    val mobileConflictVisible = !tvUi && busyDeviceName != null
    val mobilePrepareVisible = !tvUi && !mobileConflictVisible && !forcingReload &&
        playbackError == null && streamUrl.isBlank() && resolving
    val mobileErrorVisible = !tvUi && !mobileConflictVisible && !forcingReload && !mobilePrepareVisible &&
        !autoFallbackPending && (playbackError != null || streamFailure)

    LaunchedEffect(tvUi) {
        if (tvUi) controller.state.controlsVisible = true
    }
    // TV focus landing: settings sheet -> Close, HUD -> Settings (when coming
    // back from the sheet) or Play. Overlays request their own primary action.
    LaunchedEffect(tvUi, controller.state.controlsVisible, playbackSettingsOpen, tvOverlayVisible) {
        if (!tvUi) return@LaunchedEffect
        when {
            playbackSettingsOpen && !tvOverlayVisible -> {
                delay(100)
                runCatching { settingsCloseFocus.requestFocus() }
            }
            !playbackSettingsOpen && controller.state.controlsVisible && !tvOverlayVisible -> {
                delay(100)
                val preferred = if (returnFocusToSettings) settingsButtonFocus else playFocus
                val ok = runCatching { preferred.requestFocus() }.isSuccess
                if (!ok && returnFocusToSettings) runCatching { playFocus.requestFocus() }
                returnFocusToSettings = false
            }
        }
    }
    // A blocking TV overlay (conflict/error/preparing) replaces the settings sheet;
    // once it clears, focus lands on Play rather than jumping back to Settings.
    LaunchedEffect(tvUi, tvOverlayVisible) {
        if (tvUi && tvOverlayVisible) {
            playbackSettingsOpen = false
            returnFocusToSettings = false
        }
    }
    // TV HUD auto-hide: 6s of remote inactivity; paused while the settings sheet
    // or an overlay is open, and reset by every D-pad / Center key press.
    LaunchedEffect(tvUi, controller.state.controlsVisible, playbackSettingsOpen, tvOverlayVisible, hudActivityTick) {
        if (!tvUi) return@LaunchedEffect
        if (!controller.state.controlsVisible || playbackSettingsOpen || tvOverlayVisible) return@LaunchedEffect
        delay(6_000)
        controller.state.controlsVisible = false
    }
    // "Masih memuat…" hint when buffering drags on (TV only; phone label unchanged).
    LaunchedEffect(tvUi, buffering, streamUrl, reload) {
        slowBuffering = false
        if (!tvUi || !buffering) return@LaunchedEffect
        delay(8_000)
        slowBuffering = true
    }

    // Resolve streams and subtitle tracks for the active subject/resource.
    LaunchedEffect(activeSubjectId, activeProvider, currentSe, currentEp, reload) {
        val subjectId = activeSubjectId ?: return@LaunchedEffect
        if (activeProvider != Provider.MovieBox) return@LaunchedEffect
        resolving = true
        status = "Memuat stream…"
        loadError = null
        runCatchingCancellable {
            val client = SharedMovieBoxClient
            var rid = activeResourceId
            var ex: MovieBoxDetailExtras? = null
            // Also inspect detailExtras when coming from Continue Watching/Handoff
            // (streamUrl blank) so S1E1 of a series is detected as isSeriesResolved=true.
            if (rid == null || dubs.isEmpty() || (!isSeriesResolved && streamUrl.isBlank())) {
                ex = client.detailExtras(subjectId)
                if (rid == null) {
                    rid = ex.resourceId
                    activeResourceId = rid
                }
                if (ex.isTvShow || ex.seNum > 0) isSeriesResolved = true
                dubs = mergeDubOptions(dubs, ex.dubs)
            }
            if (rid == null) {
                loadError = "Resource tidak ditemukan untuk judul ini."
                status = null
                return@runCatchingCancellable
            }
            val resolveSe = if (isSeriesResolved) currentSe else 0
            val resolveEp = if (isSeriesResolved) currentEp else 0
            // Mobile → TV BFF → web → resource mirrors, invariant regardless of
            // which contract finally yields a playable H.264 MP4.
            val resolved = resolveMovieBoxPlayback(
                client = client,
                subjectId = subjectId,
                resourceId = rid,
                title = request.title,
                se = resolveSe,
                ep = resolveEp,
                detailUrl = ex?.detailUrl,
            )
            var ordered = resolved.streams.playableStreams()
            streams = ordered
            subtitleStreamIds = resolved.subtitleStreamIds
            val auto = ordered.autoStream(cellular)
            // Keep the URL already playing when it is one of the resolved streams
            // (avoids double-prepare flicker when DetailScreen already handed a fresh URL).
            val chosen = when {
                streamUrl.isNotBlank() && ordered.any { it.url == streamUrl } ->
                    ordered.firstOrNull { it.url == streamUrl }
                autoQuality -> auto ?: ordered.firstOrNull()
                else -> ordered.firstOrNull { it.url == streamUrl } ?: auto ?: ordered.firstOrNull()
            }
            if (chosen != null) {
                if (chosen.url.isNotBlank() && chosen.url != streamUrl) streamUrl = chosen.url
                streamCookie = chosen.signCookie.ifBlank { request.cookie }
                // Cap adaptive (HLS) playback to the Auto network budget.
                controller.setPreferredResolution(if (autoQuality) (if (cellular) 480 else 720) else chosen.resolution)
                if (chosen.isAdaptive) {
                    val playlist = runCatchingCancellable {
                        client.fetchText(
                            chosen.url,
                            mediaHeaders(chosen.signCookie.ifBlank { request.cookie }, chosen.url),
                        )
                    }.getOrNull()
                    hlsVariants = playlist?.let { parseHlsVariants(it, chosen.url) } ?: emptyList()
                } else {
                    hlsVariants = emptyList()
                }
            }

            // Full resolution discovery: merge streams from BFF playInfo, web resolvePlay,
            // and resourceMirrors whenever higher resolutions (up to 4K/2160p) are missing,
            // without delaying initial playback.
            if (ordered.none { it.resolution >= 2160 }) {
                val extraWeb = runCatchingCancellable {
                    SharedMovieBoxWebClient.resolvePlay(
                        subjectId = subjectId,
                        title = request.title,
                        detailUrl = ex?.detailUrl,
                        se = resolveSe,
                        ep = resolveEp,
                    )?.streams?.map { s ->
                        PlayStream(
                            format = "MP4",
                            url = s.url,
                            resolutions = s.resolution.toString(),
                            size = s.size,
                            id = s.id,
                            codecName = s.codecName,
                            signCookie = MovieBoxWebClient.WEB_MEDIA_COOKIE,
                        )
                    }.orEmpty()
                }.getOrDefault(emptyList())
                val extraMirrors = runCatchingCancellable {
                    client.resourceMirrors(subjectId, se = resolveSe, ep = resolveEp)
                        .map { it.toPlayStream() }
                }.getOrDefault(emptyList())
                if (extraWeb.isNotEmpty() || extraMirrors.isNotEmpty()) {
                    val mergedStreams = (ordered + extraWeb + extraMirrors).playableStreams()
                    if (mergedStreams.isNotEmpty()) {
                        ordered = mergedStreams
                        streams = mergedStreams
                        if (streamUrl.isBlank()) {
                            val fallbackChoice = mergedStreams.autoStream(cellular) ?: mergedStreams.firstOrNull()
                            if (fallbackChoice != null && fallbackChoice.url.isNotBlank()) {
                                streamUrl = fallbackChoice.url
                                streamCookie = fallbackChoice.signCookie.ifBlank { request.cookie }
                            }
                        }
                    }
                }
            }

            if (streamUrl.isBlank() && ordered.isEmpty()) {
                loadError = "Tidak ada stream HTTPS yang tersedia untuk judul ini. Coba server atau judul lain."
            }
            val seeded = request.initialSubtitles.map { MovieBoxSubtitle(lanName = it.label, url = it.url) }
            // Captions hang off the mobile play-info streamId (even though that
            // stream is DASH) and/or the TV resourceId, not the chosen mirror key.
            val subtitleIds = resolved.subtitleStreamIds
            var merged = dedupeSubtitles(
                seeded + client.subtitleTracks(
                    subjectId = subjectId,
                    resourceId = rid,
                    streamId = subtitleIds.firstOrNull() ?: chosen?.streamKey,
                    playInfoRaw = resolved.mobilePlayInfoRaw.takeIf { it.isNotBlank() },
                    se = resolveSe,
                    ep = resolveEp,
                    extraStreamIds = subtitleIds.drop(1),
                ) + (ex?.subtitles ?: emptyList()),
            )
            subtitles = merged
            // Captions often live on the dub subjects' streams (English/Indonesian/…).
            val dubTargets = dubs
                .filter { it.subjectId != subjectId }
                .sortedByDescending { dub -> listOf("sub", "eng", "indo").count { dub.label.contains(it, true) } }
                .take(4)
            dubTargets.forEach { dub ->
                val key = "${dub.subjectId}:$currentSe:$currentEp"
                val found = subtitleCache[key] ?: runCatchingCancellable {
                    val de = client.detailExtras(dub.subjectId)
                    val dRid = de.resourceId ?: return@runCatchingCancellable emptyList()
                    val dRaw = client.playInfo(dub.subjectId, dRid, se = resolveSe, ep = resolveEp)
                    val dInfo = parsePlayInfo(dRaw)
                    val dStreamId = dInfo?.streams?.firstOrNull()?.streamKey
                    val captions = if (dStreamId != null) {
                        parseCaptions(client.streamCaptions(dub.subjectId, dStreamId))
                    } else {
                        emptyList()
                    }
                    parsePlaySubtitles(dRaw) + de.subtitles + captions
                }.getOrDefault(emptyList())
                subtitleCache[key] = found
                merged = merged + found
                subtitles = dedupeSubtitles(merged)
            }
            // Nothing found: try the public web contract's captions as a last resort.
            if (merged.isEmpty()) {
                val webKey = "web:$subjectId:$resolveSe:$resolveEp"
                val webCaptions = subtitleCache[webKey] ?: runCatchingCancellable {
                    SharedMovieBoxWebClient.resolvePlay(
                        subjectId = subjectId,
                        title = request.title,
                        se = resolveSe,
                        ep = resolveEp,
                    )?.captions.orEmpty()
                }.getOrDefault(emptyList())
                subtitleCache[webKey] = webCaptions
                if (webCaptions.isNotEmpty()) {
                    merged = merged + webCaptions
                    subtitles = dedupeSubtitles(merged)
                }
            }
            status = null
        }.onFailure {
            loadError = it.message ?: "Gagal memuat stream"
            status = null
        }
        resolving = false
    }

    // Stale signed URLs or missing subjectId saved by "Lanjutkan menonton" /
    // synced history can fail or arrive blank; recover by searching MovieBox
    // once and switching activeProvider to MovieBox so the resolver runs.
    var recoveredResume by remember(request) { mutableStateOf(false) }
    LaunchedEffect(controller.state.errorMessage, streamUrl, activeSubjectId) {
        if (recoveredResume || activeSubjectId != null || request.title.isBlank()) return@LaunchedEffect
        val error = controller.state.errorMessage
        val needsRecovery = streamUrl.isBlank() || (
            error != null && (
                error.contains("404", ignoreCase = true) ||
                    error.contains("403", ignoreCase = true) ||
                    error.contains("410", ignoreCase = true) ||
                    error.contains("server", ignoreCase = true) ||
                    error.contains("tidak", ignoreCase = true)
                )
            )
        if (!needsRecovery) return@LaunchedEffect
        recoveredResume = true
        resolving = true
        status = "Mencari sumber stream…"
        try {
            val results = SharedMovieBoxClient.searchMovies(request.title)
            val match = results.firstOrNull { it.title.equals(request.title, ignoreCase = true) }
                ?: results.firstOrNull()
            if (match != null) {
                activeProvider = Provider.MovieBox
                activeSubjectId = match.id
                activeResourceId = null
                streamUrl = ""
            } else {
                resolving = false
                if (streamUrl.isBlank()) {
                    loadError = "Judul tidak ditemukan untuk dilanjutkan. Buka dari beranda atau pencarian."
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            resolving = false
        }
    }

    // Always resolve seasons & episodes for series so the Season + Episode picker
    // works on both Mobile and TV, even when only S1 episodes were passed in.
    LaunchedEffect(activeSubjectId, isSeriesResolved, activeProvider, reload) {
        if (activeProvider != Provider.MovieBox) return@LaunchedEffect
        if (!isSeriesResolved && !request.isSeries && episodeNumbers.isEmpty()) return@LaunchedEffect
        val sid = activeSubjectId?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        try {
            val parsed = parseSeasons(SharedMovieBoxClient.seasonInfo(sid))
            if (parsed.isNotEmpty()) {
                seasons = parsed
                isSeriesResolved = true
                val season = parsed.firstOrNull { it.se == currentSe } ?: parsed.firstOrNull()
                if (season != null) {
                    if (season.se != currentSe && episodeNumbers.isEmpty()) currentSe = season.se
                    if (episodeNumbers.isEmpty() && season.maxEp > 0) {
                        episodeNumbers = (1..season.maxEp).toList()
                    }
                    if (season.resolutions.isNotEmpty()) seasonResolutions = season.resolutions
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Leave existing list if the provider cannot resolve seasons.
        }
    }

    // Some streams decode audio but no video: advance to the next candidate.
    LaunchedEffect(controller.state.videoSize) {
        if (controller.state.videoSize != "audio-only") return@LaunchedEffect
        val index = streams.indexOfFirst { it.url == streamUrl }
        val next = streams.getOrNull(index + 1)
        if (next != null) {
            pendingSeekMs = controller.state.positionMs
            streamUrl = next.url
            streamCookie = next.signCookie.ifBlank { request.cookie }
            status = "Stream audio-only · pindah ke ${next.label}"
        } else {
            status = "Stream ini audio-only dan tidak ada alternatif."
        }
    }

    // Load the selected subtitle file and turn it into timed cues.
    LaunchedEffect(selectedSubtitle) {
        val sub = selectedSubtitle ?: return@LaunchedEffect
        cues = emptyList()
        val raw = runCatchingCancellable {
            SharedMovieBoxClient.fetchText(sub.url, mediaHeaders(streamCookie, sub.url))
        }.getOrNull()
        cues = raw?.let { parseSubtitleCues(it) } ?: emptyList()
        if (cues.isEmpty()) status = "Subtitle ${sub.label} tidak bisa dimuat"
    }

    LaunchedEffect(controller.state.gestureLabel, controller.state.hudProgress) {
        val label = controller.state.gestureLabel ?: return@LaunchedEffect
        delay(800)
        if (controller.state.gestureLabel == label) {
            controller.state.gestureLabel = null
            controller.state.hudProgress = null
        }
    }

    // Restore the last chosen speed once per controller (it survives stream switches).
    LaunchedEffect(controller) { controller.setRate(speed) }

    // Opening the episode list should land on the episode being played.
    LaunchedEffect(showEpisodes) {
        if (!showEpisodes) return@LaunchedEffect
        val index = episodeNumbers.indexOf(currentEp)
        if (index in episodeNumbers.indices) {
            runCatchingCancellable { episodeListState.scrollToItem(index) }
        }
    }

    // Switching quality (or resuming from history/handoff) waits until the media
    // item is actually ready before seeking, so slow mobile/TV connections never
    // lose pendingSeekMs on a blind 1s timer.
    LaunchedEffect(streamUrl) {
        if (streamUrl.isBlank()) return@LaunchedEffect
        val resumeAt = pendingSeekMs
        if (resumeAt <= 0L) return@LaunchedEffect
        val ready = withTimeoutOrNull(10_000L) {
            snapshotFlow {
                controller.state.durationMs > 0L ||
                    (controller.state.isPlaying && !controller.state.isBuffering) ||
                    controller.state.errorMessage != null
            }.first { it }
        }
        if (ready == true && controller.state.errorMessage == null) {
            controller.seekTo(resumeAt)
            if (pendingSeekMs == resumeAt) pendingSeekMs = 0L
        }
    }

    // Persist the playback position for resume / continue watching.
    fun saveProgress(position: Long, duration: Long) {
        if (position <= 0) return
        val effectiveHistoryId = activeSubjectId?.takeIf { it.isNotBlank() } ?: historyId
        WatchHistory.save(
            WatchEntry(
                key = WatchHistory.keyOf(effectiveHistoryId, currentSe, currentEp),
                title = request.title,
                subjectId = activeSubjectId.orEmpty(),
                resourceId = activeResourceId,
                se = currentSe,
                ep = currentEp,
                isSeries = isSeriesResolved,
                positionMs = position,
                durationMs = duration,
                posterUrl = request.posterUrl,
                streamUrl = streamUrl,
                cookie = streamCookie,
            ),
        )
    }

    fun selectSeason(targetSe: Int) {
        if (targetSe == currentSe) return
        val season = seasons.firstOrNull { it.se == targetSe } ?: return
        autoNext = false
        autoAdvanceArmed = false
        dismissedNextCardEp = null
        currentSe = targetSe
        currentEp = 1
        episodeNumbers = if (season.maxEp > 0) (1..season.maxEp).toList() else emptyList()
        seasonResolutions = season.resolutions
        pendingSeekMs = WatchHistory.resumeFor(historyId, targetSe, 1)?.positionMs ?: 0L
        selectedSubtitle = null
        cues = emptyList()
        loadError = null
    }

    fun goToEpisode(target: Int) {
        if (target == currentEp) return
        val aniFamEpisodeId = if (request.provider == Provider.AniFam) {
            request.aniFamEpisodeIds[target] ?: return
        } else {
            null
        }
        autoNext = false
        autoAdvanceArmed = false
        dismissedNextCardEp = null
        currentEp = target
        pendingSeekMs = 0L
        selectedSubtitle = null
        cues = emptyList()
        loadError = null
        if (request.provider == Provider.AniFam && aniFamEpisodeId != null) {
            scope.launch {
                try {
                    val play = SharedAniFamClient.play(aniFamEpisodeId, request.aniFamTrack)
                        ?: error("Stream tidak tersedia untuk E$target")
                    val source = play.sources.firstOrNull { it.url.isNotBlank() }
                        ?: error("Server tidak memberi stream")
                    if (currentEp != target) return@launch
                    streamUrl = source.url
                    streamCookie = source.headers.entries.joinToString("; ") { "${it.key}=${it.value}" }
                    subtitles = source.subtitles.map { MovieBoxSubtitle(lanName = it.label, url = it.url) }
                    selectedSubtitle = null
                    cues = emptyList()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    if (currentEp == target) loadError = e.message ?: "Gagal memuat episode"
                }
            }
        }
    }

    /** Playback failed: hop to the next untried resolved stream candidate. */
    fun tryNextStream() {
        val current = streamUrl
        val updatedTried = if (current.isNotBlank()) triedStreamUrls + current else triedStreamUrls
        triedStreamUrls = updatedTried
        val untried = streams.firstOrNull { it.url != current && it.url !in updatedTried }
        val next = untried ?: run {
            val index = streams.indexOfFirst { it.url == current }
            when {
                streams.isEmpty() -> null
                index < 0 -> streams.firstOrNull()
                else -> streams.getOrNull((index + 1) % streams.size)
            }
        }
        if (next == null || next.url == current) {
            reload++
            return
        }
        autoQuality = false
        if (next.resolution > 0) controller.setPreferredResolution(next.resolution)
        val resumeAt = controller.state.positionMs.takeIf { it > 0L }
            ?: lastPositionMs.takeIf { it > 0L }
            ?: pendingSeekMs
        if (resumeAt > 0L) pendingSeekMs = resumeAt
        streamUrl = next.url
        streamCookie = next.signCookie.ifBlank { request.cookie }
        status = "Mencoba stream ${next.label}…"
    }

    // Watchdog: if playback stays buffered for 12s, hop to the next stream or reload
    // so a stalled stream never leaves the spinner stuck forever.
    LaunchedEffect(streamUrl, reload) {
        var stuckMs = 0L
        var attempts = 0
        while (attempts < 2) {
            delay(1_000L)
            if (controller.state.isBuffering && controller.state.errorMessage == null) {
                stuckMs += 1_000L
                if (stuckMs >= 12_000L) {
                    attempts++
                    stuckMs = 0L
                    tryNextStream()
                    break
                }
            } else {
                stuckMs = 0L
            }
        }
    }

    // Auto-fallback (BOTH mobile and TV): when a stream fails to play and another
    // untried resolved stream exists, hop to it automatically (up to 3 hops).
    LaunchedEffect(controller.state.errorMessage, streamUrl, streams, forcingReload) {
        if (forcingReload) return@LaunchedEffect
        if (controller.state.errorMessage == null) return@LaunchedEffect
        if (busyDeviceName != null) return@LaunchedEffect
        if (triedStreamUrls.size >= 3) return@LaunchedEffect
        val current = streamUrl
        val next = streams.firstOrNull { it.url != current && it.url !in triedStreamUrls }
            ?: return@LaunchedEffect
        if (current.isNotBlank()) triedStreamUrls = triedStreamUrls + current
        val resumeAt = lastPositionMs.takeIf { it > 0L } ?: pendingSeekMs
        autoQuality = false
        if (next.resolution > 0) controller.setPreferredResolution(next.resolution)
        if (resumeAt > 0L) pendingSeekMs = resumeAt
        streamUrl = next.url
        streamCookie = next.signCookie.ifBlank { request.cookie }
        status = "Stream gagal · mencoba ${next.label}…"
    }

    /**
     * "Coba lagi": re-resolve streams (reload++) and, when playback itself
     * failed, bounce the URL through the controller so it re-prepares the media
     * (setMedia clears the error and starts buffering again).
     */
    fun retryFromTop() {
        triedStreamUrls = emptySet()
        loadError = null
        reload++
        if (controller.state.errorMessage == null || streamUrl.isBlank()) return
        val url = streamUrl
        val cookie = streamCookie
        val savedPosition = lastPositionMs.takeIf { it > 0 } ?: pendingSeekMs
        forcingReload = true
        scope.launch {
            streamUrl = ""
            delay(60)
            if (streamUrl.isBlank()) {
                streamCookie = cookie
                streamUrl = url
            }
            if (savedPosition > 0) pendingSeekMs = savedPosition
            forcingReload = false
        }
    }

    LaunchedEffect(currentSe, currentEp) {
        autoNext = true
        autoAdvanceArmed = true
        triedStreamUrls = emptySet()
    }

    // Auto-next a couple of seconds before the episode ends.
    LaunchedEffect(controller) {
        snapshotFlow { controller.state.positionMs to controller.state.durationMs }
            .collect { (position, duration) ->
                if (duration <= 0) return@collect
                if (position < duration - 3_000) {
                    autoAdvanceArmed = true
                    return@collect
                }
                if (!autoNext || !autoAdvanceArmed || dismissedNextCardEp == currentEp) return@collect
                if (position >= duration - 2_000) {
                    val next = episodeNumbers.filter { it > currentEp }.minOrNull() ?: return@collect
                    autoAdvanceArmed = false
                    goToEpisode(next)
                }
            }
    }

    LaunchedEffect(controller) {
        var lastSaved = -1L
        while (true) {
            delay(5_000)
            val position = controller.state.positionMs
            if (position > 0) lastPositionMs = position
            if (position > 0 && kotlin.math.abs(position - lastSaved) > 2_000) {
                lastSaved = position
                saveProgress(position, controller.state.durationMs)
            }
        }
    }

    DisposableEffect(controller) {
        onDispose { saveProgress(controller.state.positionMs, controller.state.durationMs) }
    }

    // Backend session (best effort): one stream per account. Failures are logged
    // and never stop local playback.
    LaunchedEffect(request) {
        if (!SharedBackendClient.isLoggedIn) return@LaunchedEffect
        val startPosition = if (pendingSeekMs > 0) pendingSeekMs else controller.state.positionMs
        try {
            SharedBackendClient.startPlayback(
                title = request.title,
                positionMs = startPosition,
                durationMs = controller.state.durationMs,
                posterUrl = request.posterUrl,
            )
            backendSessionActive = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = e.message.orEmpty()
            if (isDeviceBusyError(e)) {
                val busyError = e as? BackendException
                busyDeviceName = busyError?.activeDeviceName?.takeIf { it.isNotBlank() }
                    ?: activeDeviceName(message)
                handoffError = null
                // The account is already watching elsewhere (any title): hard-stop
                // local playback so two devices can never stream at the same time.
                controller.stop()
            }
            logBackendFailure("start", e)
        }
    }

    // Keep the backend session alive while the player stays open. A 5s beat
    // makes a takeover by another device show up quickly.
    LaunchedEffect(request, backendSessionActive) {
        if (!backendSessionActive) return@LaunchedEffect
        while (true) {
            delay(5_000)
            try {
                SharedBackendClient.heartbeat(controller.state.positionMs, controller.state.durationMs)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = e.message.orEmpty()
                // Session moved to another device: stop heartbeating and never
                // stop that device's stream on dispose.
                if (isSessionLostError(e)) {
                    backendSessionActive = false
                    val busyError = e as? BackendException
                    val ownerId = busyError?.activeDeviceId
                    if (busyError?.code == "device_busy" && !ownerId.isNullOrBlank()) {
                        // The server also pushes playback-conflict over the
                        // socket; this is the HTTP fallback when it is down.
                        val owner = busyError.activeDeviceName.ifBlank { activeDeviceName(message) }
                        RealtimeHub.reportPlaybackConflict(
                            deviceId = ownerId,
                            deviceName = owner,
                            message = "$owner sedang menonton, silahkan keluar",
                        )
                    }
                    break
                }
                logBackendFailure("heartbeat", e)
            }
        }
    }

    // Realtime: another device took over the stream -> the app banner shows
    // "<device> sedang menonton, silahkan keluar" and this player must exit.
    // `handoff-sent` after our own "pindah perangkat" also unwinds this player;
    // a takeover (target == this device) never asks us to leave.
    LaunchedEffect(RealtimeHub.lastEvent) {
        val event = RealtimeHub.lastEvent ?: return@LaunchedEffect
        if (event.seq <= playerOpenSeq) return@LaunchedEffect
        val currentId = SharedBackendClient.currentDevice?.id
        val movedToOther = event.targetDeviceId.isNotBlank() && event.targetDeviceId != currentId
        if (event.type == RealtimeEvent.Type.PlaybackConflict ||
            (event.type == RealtimeEvent.Type.HandoffSent && movedToOther)
        ) {
            backendSessionActive = false
            busyDeviceName = null
            handoffError = null
            switchError = null
            pickerOpen = false
            leavePlayer()
        }
    }

    DisposableEffect(request) {
        onDispose {
            // Only release a session this screen owns: after a 409 the stream
            // belongs to another device and must not be stopped from here.
            if (!backendSessionActive) return@onDispose
            // The composition scope is cancelled by now: fire and forget.
            GlobalScope.launch {
                try {
                    SharedBackendClient.stopPlayback()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logBackendFailure("stop", e)
                }
            }
        }
    }

    // 409 on start: take over the account's running stream onto this device.
    fun moveSessionHere() {
        val targetDeviceId = SharedBackendClient.currentDevice?.id
        if (targetDeviceId.isNullOrBlank()) {
            handoffError = "Perangkat ini belum terdaftar di akun. Coba login ulang."
            return
        }
        handoffBusy = true
        handoffError = null
        val position = if (pendingSeekMs > 0) pendingSeekMs else controller.state.positionMs
        scope.launch {
            try {
                SharedBackendClient.handoffTo(
                    targetDeviceId = targetDeviceId,
                    title = request.title,
                    positionMs = position,
                    posterUrl = request.posterUrl,
                    durationMs = controller.state.durationMs,
                    subjectId = activeSubjectId,
                    se = se.takeIf { isSeriesResolved },
                    ep = ep.takeIf { isSeriesResolved },
                    isSeries = isSeriesResolved,
                    provider = activeProvider.name,
                )
                busyDeviceName = null
                handoffError = null
                backendSessionActive = true
                if (streamUrl.isNotBlank()) {
                    controller.play()
                } else {
                    reload++
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val code = (e as? BackendException)?.code.orEmpty()
                if (code.equals("same_device", ignoreCase = true)) {
                    // The other device already stopped; claim the session normally.
                    try {
                        SharedBackendClient.startPlayback(
                            title = request.title,
                            positionMs = position,
                            durationMs = controller.state.durationMs,
                            posterUrl = request.posterUrl,
                        )
                        busyDeviceName = null
                        handoffError = null
                        backendSessionActive = true
                        if (streamUrl.isNotBlank()) controller.play() else reload++
                    } catch (retryErr: CancellationException) {
                        throw retryErr
                    } catch (retryErr: Exception) {
                        handoffError = friendlyHandoffError(retryErr.message)
                    }
                } else if (code.equals("target_not_supported", ignoreCase = true)) {
                    handoffError = "Server belum mengizinkan ambil alih ke HP saat TV masih aktif. " +
                        "Tutup pemutar di TV lalu ketuk Ambil alih lagi."
                } else {
                    handoffError = friendlyHandoffError(e.message)
                }
                logBackendFailure("handoff", e)
            } finally {
                handoffBusy = false
            }
        }
    }

    /** Loads the account's devices for the "Pindah perangkat" picker. */
    fun openDevicePicker() {
        if (switchBusy) return
        pickerOpen = true
        switchError = null
        pickerError = null
        pickerLoading = true
        scope.launch {
            try {
                if (!SharedBackendClient.isLoggedIn) {
                    pickerDevices = emptyList()
                    pickerError = "Masuk ke akun untuk memindahkan tontonan ke perangkat lain."
                } else {
                    pickerDevices = SharedBackendClient.listDevices()
                    pickerError = null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                pickerError = friendlyErrorMessage(e.message.orEmpty())
                logBackendFailure("devices", e)
            } finally {
                pickerLoading = false
            }
        }
    }

    /** Hands the running session to [target] (online + supportsTv) and leaves here. */
    fun switchToDevice(target: BackendDevice) {
        if (switchBusy) return
        switchBusy = true
        switchError = null
        val position = controller.state.positionMs.takeIf { it > 0L }
            ?: lastPositionMs.takeIf { it > 0L }
            ?: pendingSeekMs
        val duration = controller.state.durationMs
        saveProgress(position, duration)
        scope.launch {
            try {
                // Best-effort sync exact subjectId/se/ep to backend history first so the
                // receiving device can resolve the exact title & episode immediately.
                val effectiveHistoryId = activeSubjectId?.takeIf { it.isNotBlank() } ?: historyId
                runCatchingCancellable {
                    SharedBackendClient.putHistory(
                        BackendHistoryItem(
                            key = WatchHistory.keyOf(effectiveHistoryId, currentSe, currentEp),
                            title = request.title,
                            subjectId = activeSubjectId.orEmpty(),
                            season = currentSe,
                            episode = currentEp,
                            positionMs = position,
                            durationMs = duration,
                            posterUrl = request.posterUrl,
                        ),
                    )
                }
                SharedBackendClient.handoffTo(
                    targetDeviceId = target.id,
                    title = request.title,
                    positionMs = position,
                    posterUrl = request.posterUrl,
                    durationMs = duration,
                    subjectId = activeSubjectId,
                    se = se.takeIf { isSeriesResolved },
                    ep = ep.takeIf { isSeriesResolved },
                    isSeries = isSeriesResolved,
                    provider = activeProvider.name,
                )
                backendSessionActive = false
                pickerOpen = false
                controller.stop()
                leavePlayer()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                switchError = friendlyHandoffError(e.message)
                logBackendFailure("handoff", e)
            } finally {
                switchBusy = false
            }
        }
    }

    val nextCardDurationMs = controller.state.durationMs
    val nextCardRemainingMs = nextCardDurationMs - controller.state.positionMs
    val showNextEpisodeCard = isSeriesResolved &&
        nextEpisode != null &&
        nextCardDurationMs > 30_000L &&
        nextCardRemainingMs in 1L..10_000L &&
        dismissedNextCardEp != currentEp &&
        !playbackSettingsOpen &&
        !tvOverlayVisible &&
        !mobileConflictVisible &&
        !mobileErrorVisible

    // TV Back: closes settings first, then next-episode card, then the HUD,
    // and only then leaves the player. System/remote Back is routed here; phone
    // keeps the shell handler.
    fun handleTvBack() {
        when {
            playbackSettingsOpen -> playbackSettingsOpen = false
            showNextEpisodeCard -> {
                dismissedNextCardEp = currentEp
                autoNext = false
            }
            controller.state.controlsVisible && !tvOverlayVisible -> controller.state.controlsVisible = false
            else -> leavePlayer()
        }
    }
    PlatformBackHandler(enabled = tvUi) { handleTvBack() }

    // TV remote key routing. D-pad drives real Compose focus:
    //  - settings sheet / full-card overlays / next-episode card (when HUD is hidden):
    //    keys pass straight through to the focus graph (Compose focus traversal +
    //    focused tvClickable click);
    //  - HUD hidden: any D-pad/Center press just brings the HUD back (consumed);
    //  - HUD visible: directions call focusManager.moveFocus. Only when no HUD
    //    control exists Left/Right does it fall back to ∓10s seek; Center/Enter
    //    is never consumed so the focused control's click handles it.
    fun handleTvKey(event: KeyEvent): Boolean {
        if (!tvUi || event.type != KeyEventType.KeyDown) return false
        val key = event.key
        if (key == Key.Escape) {
            handleTvBack()
            return true
        }
        val direction = when (key) {
            Key.DirectionLeft -> FocusDirection.Left
            Key.DirectionRight -> FocusDirection.Right
            Key.DirectionUp -> FocusDirection.Up
            Key.DirectionDown -> FocusDirection.Down
            else -> null
        }
        val center = key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter
        if (direction == null && !center) return false
        if (playbackSettingsOpen || tvOverlayVisible || (showNextEpisodeCard && !controller.state.controlsVisible)) {
            return false
        }

        if (!controller.state.controlsVisible) {
            hudActivityTick++
            controller.state.controlsVisible = true
            return true
        }

        hudActivityTick++
        if (direction != null) {
            if (focusManager.moveFocus(direction)) return true
            if (!hudFocused) {
                // Focus was dropped (e.g. the focused control left the tree):
                // put it back on Play instead of treating this as a seek/scroll.
                runCatching { playFocus.requestFocus() }
                return true
            }
            // No control in that direction: Left/Right scrub the timeline.
            when (direction) {
                FocusDirection.Left -> {
                    controller.seekBy(-10_000L)
                    controller.state.gestureLabel = "-10s"
                }
                FocusDirection.Right -> {
                    controller.seekBy(10_000L)
                    controller.state.gestureLabel = "+10s"
                }
                else -> Unit
            }
            return true
        }
        // Center/Enter is never consumed: the focused HUD control's tvClickable
        // (clickable) handles OK/Enter itself.
        return false
    }

    Column(
        modifier
            .fillMaxSize()
            .background(CanvasDark)
            .then(
                if (tvUi) {
                    Modifier
                        .onFocusChanged { hudFocused = it.hasFocus }
                        .onPreviewKeyEvent { handleTvKey(it) }
                } else {
                    Modifier
                },
            ),
    ) {
        if (!tvFullscreen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "< Back",
                    style = EditorialType.bodySm,
                    color = TextSecondary,
                    modifier = Modifier.clickable(onClick = onBack),
                )
            }
            HorizontalDivider(color = HairlineDark)
        }

        Box(
            Modifier
                .fillMaxWidth()
                .then(if (tvFullscreen) Modifier.weight(1f) else Modifier.aspectRatio(16f / 9f)),
        ) {
            VideoPlayer(
                url = streamUrl,
                modifier = Modifier.fillMaxSize(),
                controller = controller,
                subtitleText = cues.cueAt((controller.state.positionMs - subtitleOffsetMs).coerceAtLeast(0L))?.text,
                subtitleStyle = subtitleStyle,
            )
            if (buffering) {
                BufferingIndicator(Modifier.align(Alignment.Center), slow = slowBuffering)
            }
            controller.state.gestureLabel?.let { label ->
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                        .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(text = label, style = EditorialType.headlineSm, color = Color.White)
                    controller.state.hudProgress?.let { progress ->
                        Spacer(Modifier.height(Spacing.xxs))
                        Box(
                            Modifier
                                .width(120.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.25f)),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                                    .height(4.dp)
                                    .background(Color.White),
                            )
                        }
                    }
                }
            }

            // Playback UI: semua kontrol & pengaturan ada di atas video
            if (playbackSettingsOpen && !tvOverlayVisible) {
                Column(
                    modifier = Modifier
                        .matchParentSize()
                        .background(Color.Black.copy(alpha = 0.92f))
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Pengaturan", style = EditorialType.headlineSm, color = Color.White)
                        Spacer(Modifier.weight(1f))
                        PlayerOverlayButton(
                            onClick = { playbackSettingsOpen = false },
                            modifier = Modifier.focusRequester(settingsCloseFocus),
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Tutup", tint = Color.White)
                        }
                    }
                    Spacer(Modifier.height(Spacing.sm))
                    // Tampilan / Aspect ratio: Sesuai (Fit), Penuhi (Zoom), Regang (Fill)
                    SectionEyebrow("Tampilan")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        items(listOf("Sesuai" to 0, "Penuhi" to 1, "Regang" to 2)) { (label, mode) ->
                            ChoicePill(label, selected = controller.state.resizeMode == mode) {
                                controller.state.resizeMode = mode
                            }
                        }
                    }
                    Spacer(Modifier.height(Spacing.sm))
            Spacer(Modifier.height(Spacing.lg))
            Text(request.title, style = EditorialType.headlineMd, color = TextHeadline)
            Spacer(Modifier.height(Spacing.xxs))
            val streamInfo = streams.firstOrNull { it.url == streamUrl }
            Text(
                text = listOfNotNull(
                    "S${currentSe}E${currentEp}",
                    streamInfo?.label,
                    streamInfo?.codecName?.takeIf { it.isNotBlank() }?.uppercase(),
                    controller.state.videoSize.takeIf { it.isNotBlank() },
                    selectedSubtitle?.let { "Sub ${it.label}" }
                        ?: "Sub Offline".takeIf { request.localSubtitleFile.isNotBlank() },
                ).joinToString(" · "),
                style = EditorialType.caption,
                color = TextSecondary,
            )
            val playbackError = controller.state.errorMessage
            when {
                playbackError != null -> {
                    Spacer(Modifier.height(Spacing.xxs))
                    Text(playbackError, style = EditorialType.caption, color = LiveRed)
                    Spacer(Modifier.height(Spacing.sm))
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        // Re-resolve AND bounce the URL through the controller so a
                        // failed playback actually re-prepares even if the resolved
                        // link is identical (reload++ alone would not restart it).
                        DarkPill("Coba lagi") { retryFromTop() }
                        if (streams.size > 1) {
                            DarkPill("Coba stream lain") { tryNextStream() }
                        }
                    }
                }
                status != null -> {
                    Spacer(Modifier.height(Spacing.xxs))
                    Text(status.orEmpty(), style = EditorialType.caption, color = TextSecondary)
                }
                else -> {
                    Spacer(Modifier.height(Spacing.xxs))
                    Text(
                        text = "Double-tap kiri/kanan: −10s/+10s · geser kiri/kanan: brightness/volume · tahan: 2x",
                        style = EditorialType.caption,
                        color = TextSecondary,
                    )
                }
            }
            Spacer(Modifier.height(Spacing.md))

            loadError?.let { message ->
                ErrorBlock(message) { reload++ }
                Spacer(Modifier.height(Spacing.md))
            }

            // Row 1: transport controls with 44pt tap targets.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TransportButton("−10s") { controller.seekBy(-10_000) }
                TransportButton(
                    label = if (controller.state.isPlaying) "Pause" else "Play",
                    emphasized = true,
                ) { controller.toggle() }
                TransportButton("+10s") { controller.seekBy(10_000) }
            }
            Spacer(Modifier.height(Spacing.xs))
            // Row 2: timeline and output route.
            val duration = controller.state.durationMs
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${formatTime(controller.state.positionMs)} / ${formatTime(duration)}",
                    style = EditorialType.caption,
                    color = TextSecondary,
                )
                if (duration > 0) {
                    Slider(
                        value = (controller.state.positionMs.toFloat() / duration).coerceIn(0f, 1f),
                        onValueChange = { fraction ->
                            controller.seekTo((fraction.coerceIn(0f, 1f) * duration).toLong().coerceIn(0L, duration))
                        },
                        modifier = Modifier.weight(1f).padding(horizontal = Spacing.sm),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                // Pindah perangkat: replaces the old AirPlay route picker.
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clickable(onClickLabel = "Pindah perangkat") { openDevicePicker() },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("⇄", style = EditorialType.headlineSm, color = TextHeadline)
                }
            }

            Spacer(Modifier.height(Spacing.md))
            val introStart = request.introStartSec
            val introEnd = request.introEndSec
            val inIntro = introStart != null && introEnd != null &&
                controller.state.positionMs in (introStart * 1000L)..(introEnd * 1000L)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                item {
                    DarkPill("Lock") {
                        locked = true
                        controller.state.gesturesEnabled = false
                    }
                }
                if (prevEpisode != null) {
                    item { DarkPill("‹ Prev") { goToEpisode(prevEpisode) } }
                }
                if (nextEpisode != null) {
                    item { DarkPill("Next ›") { goToEpisode(nextEpisode) } }
                    item {
                        ChoicePill("Auto next", selected = autoNext) { autoNext = !autoNext }
                    }
                }
                if (inIntro && introEnd != null) {
                    item { DarkPill("Lewati intro") { controller.seekTo(introEnd * 1000L) } }
                }
                if (isSeriesResolved || seasons.isNotEmpty() || episodeNumbers.isNotEmpty()) {
                    item {
                        ChoicePill("Episode", selected = showEpisodes) { showEpisodes = !showEpisodes }
                    }
                }
            }

            if (showEpisodes && (seasons.isNotEmpty() || episodeNumbers.isNotEmpty())) {
                if (seasons.isNotEmpty()) {
                    Spacer(Modifier.height(Spacing.md))
                    SectionEyebrow("Season")
                    Spacer(Modifier.height(Spacing.xs))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        items(seasons, key = { it.se }) { season ->
                            ChoicePill("Season ${season.se}", selected = season.se == currentSe) {
                                selectSeason(season.se)
                            }
                        }
                    }
                }
                if (episodeNumbers.isNotEmpty()) {
                    Spacer(Modifier.height(Spacing.md))
                    SectionEyebrow(if (seasons.size > 1) "Daftar episode · Season $currentSe" else "Daftar episode")
                    Spacer(Modifier.height(Spacing.xs))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        items(episodeNumbers, key = { it }) { number ->
                            ChoicePill("Ep $number", selected = number == currentEp) {
                                goToEpisode(number)
                                playbackSettingsOpen = false
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(Spacing.md))
            Text("Speed", style = EditorialType.labelBlack, color = TextSecondary)
            Spacer(Modifier.height(Spacing.xs))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                items(listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)) { value ->
                    ChoicePill(
                        text = if (value == 1f) "1x" else "${value}x",
                        selected = speed == value,
                    ) {
                        speed = value
                        controller.setRate(value)
                        PlayerPrefs.saveSpeed(value)
                    }
                }
            }

            if (streams.isNotEmpty()) {
                val explicitStreams = streams
                    .filterNot { it.format.equals("Auto", ignoreCase = true) }
                    .distinctBy { it.url }
                val adaptiveAutoStream = streams.firstOrNull { it.format.equals("Auto", ignoreCase = true) }
                Spacer(Modifier.height(Spacing.lg))
                SectionEyebrow("Quality")
                Spacer(Modifier.height(Spacing.md))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    if (streams.size > 1 || adaptiveAutoStream != null) item(key = "quality_auto") {
                        ChoicePill("Auto", selected = autoQuality) {
                            autoQuality = true
                            preferredHeight = 0
                            controller.setPreferredResolution(if (cellular) 480 else 720)
                            val target = adaptiveAutoStream ?: streams.autoStream(cellular)
                            if (target != null && target.url != streamUrl) {
                                val resumePos = controller.state.positionMs.takeIf { it > 0L }
                                    ?: lastPositionMs.takeIf { it > 0L }
                                    ?: pendingSeekMs
                                if (resumePos > 0L) pendingSeekMs = resumePos
                                streamUrl = target.url
                                streamCookie = target.signCookie.ifBlank { request.cookie }
                            }
                        }
                    }
                    items(explicitStreams, key = { it.url }) { stream ->
                        val label = stream.label + if (!stream.isH264 && stream.codecName.isNotBlank()) {
                            " ${stream.codecName.uppercase()}"
                        } else {
                            ""
                        }
                        ChoicePill(label, selected = !autoQuality && stream.url == streamUrl) {
                            if (stream.url != streamUrl) {
                                autoQuality = false
                                preferredHeight = stream.resolution
                                controller.setPreferredResolution(stream.resolution)
                                val resumePos = controller.state.positionMs.takeIf { it > 0L }
                                    ?: lastPositionMs.takeIf { it > 0L }
                                    ?: pendingSeekMs
                                if (resumePos > 0L) pendingSeekMs = resumePos
                                streamUrl = stream.url
                                streamCookie = stream.signCookie.ifBlank { request.cookie }
                                val subjectId = activeSubjectId
                                scope.launch {
                                    if (subjectId != null) {
                                        val extra = runCatchingCancellable {
                                            SharedMovieBoxClient.subtitleTracks(
                                                subjectId = subjectId,
                                                resourceId = activeResourceId,
                                                streamId = subtitleStreamIds.firstOrNull() ?: stream.streamKey,
                                                extraStreamIds = subtitleStreamIds.drop(1),
                                            )
                                        }.getOrDefault(emptyList())
                                        subtitles = dedupeSubtitles(subtitles + extra)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val discoveredHeights = (
                seasonResolutions +
                    hlsVariants.map { it.height } +
                    streams.mapNotNull { it.resolution.takeIf { r -> r > 0 } }
                ).filter { it > 0 }.distinct().sortedDescending()
            val availableHeights = discoveredHeights.ifEmpty { listOf(1080, 720, 480, 360) }
            Spacer(Modifier.height(Spacing.lg))
            SectionEyebrow("Resolusi")
            Spacer(Modifier.height(Spacing.md))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                item(key = "res_auto") {
                    ChoicePill("Auto", selected = preferredHeight == 0) {
                        preferredHeight = 0
                        autoQuality = true
                        controller.setPreferredResolution(if (cellular) 480 else 720)
                        val target = streams.firstOrNull { it.format.equals("Auto", ignoreCase = true) }
                            ?: streams.autoStream(cellular)
                        if (target != null && target.url != streamUrl) {
                            val resumePos = controller.state.positionMs.takeIf { it > 0L }
                                ?: lastPositionMs.takeIf { it > 0L }
                                ?: pendingSeekMs
                            if (resumePos > 0L) pendingSeekMs = resumePos
                            streamUrl = target.url
                            streamCookie = target.signCookie.ifBlank { request.cookie }
                        }
                    }
                }
                items(availableHeights, key = { it }) { height ->
                    ChoicePill(formatResolutionLabel(height), selected = preferredHeight == height) {
                        preferredHeight = height
                        autoQuality = false
                        controller.setPreferredResolution(height)
                        // Prefer a progressive stream matching the selected resolution,
                        // or an explicit HLS variant URL when adaptive.
                        val matchingStream = streams.firstOrNull { it.resolution == height && it.url != streamUrl }
                        val matchingVariant = hlsVariants.firstOrNull { it.height == height && it.url != streamUrl }
                        val resumePos = controller.state.positionMs.takeIf { it > 0L }
                            ?: lastPositionMs.takeIf { it > 0L }
                            ?: pendingSeekMs
                        when {
                            matchingStream != null -> {
                                if (resumePos > 0L) pendingSeekMs = resumePos
                                streamUrl = matchingStream.url
                                streamCookie = matchingStream.signCookie.ifBlank { request.cookie }
                            }
                            matchingVariant != null -> {
                                if (resumePos > 0L) pendingSeekMs = resumePos
                                streamUrl = matchingVariant.url
                            }
                        }
                    }
                }
            }

            if (subtitles.isNotEmpty()) {
                Spacer(Modifier.height(Spacing.lg))
                SectionEyebrow("Subtitle")
                Spacer(Modifier.height(Spacing.md))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    item {
                        ChoicePill("Off", selected = selectedSubtitle == null) {
                            selectedSubtitle = null
                            cues = emptyList()
                        }
                    }
                    items(subtitles, key = { it.url }) { sub ->
                        ChoicePill(sub.label, selected = selectedSubtitle?.url == sub.url) {
                            selectedSubtitle = sub
                        }
                    }
                }
            } else if (request.provider == Provider.MovieBox && streams.isNotEmpty()) {
                Spacer(Modifier.height(Spacing.md))
                Text(
                    text = "Subtitle tidak tersedia untuk judul ini.",
                    style = EditorialType.caption,
                    color = TextSecondary,
                )
            }

            Spacer(Modifier.height(Spacing.lg))
            SectionEyebrow("Subtitle style")
            Spacer(Modifier.height(Spacing.md))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                item {
                    ChoicePill("A−", selected = false) {
                        subtitleStyle = subtitleStyle.copy(fontSize = (subtitleStyle.fontSize - 2).coerceAtLeast(10))
                        SubtitleStyleStore.save(subtitleStyle)
                    }
                }
                item {
                    ChoicePill("A+", selected = false) {
                        subtitleStyle = subtitleStyle.copy(fontSize = (subtitleStyle.fontSize + 2).coerceAtMost(32))
                        SubtitleStyleStore.save(subtitleStyle)
                    }
                }
                item {
                    ChoicePill("Bold", selected = subtitleStyle.bold) {
                        subtitleStyle = subtitleStyle.copy(bold = !subtitleStyle.bold)
                        SubtitleStyleStore.save(subtitleStyle)
                    }
                }
                item {
                    ChoicePill("Bg−", selected = false) {
                        subtitleStyle = subtitleStyle.copy(
                            backgroundAlpha = (subtitleStyle.backgroundAlpha - 0.15f).coerceAtLeast(0f),
                        )
                        SubtitleStyleStore.save(subtitleStyle)
                    }
                }
                item {
                    ChoicePill("Bg+", selected = false) {
                        subtitleStyle = subtitleStyle.copy(
                            backgroundAlpha = (subtitleStyle.backgroundAlpha + 0.15f).coerceAtMost(0.9f),
                        )
                        SubtitleStyleStore.save(subtitleStyle)
                    }
                }
                items(SubtitleColor.entries.toList()) { color ->
                    ChoicePill(color.name, selected = subtitleStyle.color == color) {
                        subtitleStyle = subtitleStyle.copy(color = color)
                        SubtitleStyleStore.save(subtitleStyle)
                    }
                }
            }
            Spacer(Modifier.height(Spacing.xs))
            Text(
                text = "${subtitleStyle.fontSize}pt · ${(subtitleStyle.backgroundAlpha * 100).toInt()}% background · " +
                    "posisi ${subtitleStyle.bottomPaddingDp} dp · offset ${subtitleOffsetMs / 1000.0}s",
                style = EditorialType.caption,
                color = TextSecondary,
            )
            Spacer(Modifier.height(Spacing.sm))
            Text("Posisi Subtitle", style = EditorialType.labelBlack, color = TextSecondary)
            Spacer(Modifier.height(Spacing.xs))
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChoicePill("↓ Turun", selected = false) {
                    subtitleStyle = subtitleStyle.copy(
                        bottomPaddingDp = (subtitleStyle.bottomPaddingDp - 8).coerceIn(4, 140),
                    )
                    SubtitleStyleStore.save(subtitleStyle)
                }
                Text(
                    text = "${subtitleStyle.bottomPaddingDp} dp",
                    style = EditorialType.bodySm,
                    color = TextHeadline,
                )
                ChoicePill("↑ Naik", selected = false) {
                    subtitleStyle = subtitleStyle.copy(
                        bottomPaddingDp = (subtitleStyle.bottomPaddingDp + 8).coerceIn(4, 140),
                    )
                    SubtitleStyleStore.save(subtitleStyle)
                }
                ChoicePill("Reset", selected = false) {
                    subtitleStyle = subtitleStyle.copy(bottomPaddingDp = 16)
                    SubtitleStyleStore.save(subtitleStyle)
                }
            }
            Spacer(Modifier.height(Spacing.sm))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                DarkPill("−0.5s") { subtitleOffsetMs -= 500 }
                DarkPill("+0.5s") { subtitleOffsetMs += 500 }
                DarkPill("Reset") { subtitleOffsetMs = 0 }
            }

            if (dubs.isNotEmpty()) {
                val distinctDubs = dubs.distinctBy { it.subjectId }
                Spacer(Modifier.height(Spacing.lg))
                SectionEyebrow("Audio / Dubbing")
                Spacer(Modifier.height(Spacing.md))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    items(distinctDubs, key = { it.subjectId }) { dub ->
                        ChoicePill(dub.label, selected = dub.subjectId == activeSubjectId) {
                            if (dub.subjectId != activeSubjectId) {
                                activeSubjectId = dub.subjectId
                                activeResourceId = null
                                streams = emptyList()
                                subtitles = emptyList()
                                selectedSubtitle = null
                                cues = emptyList()
                            }
                        }
                    }
                }
            }
                }
            } else if (!tvOverlayVisible) {
                // HUD tampil/hilang dengan 1 ketukan pada video (lihat VideoPlayer.android.kt).
                if (controller.state.controlsVisible) {
                    // Top-right: Settings. TV hides Cast ("Pindah perangkat") and QR
                    // pairing here: TV-to-TV handoff is phone-only and pairing lives
                    // in TV onboarding / the account menu.
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(if (tvUi) Spacing.lg else Spacing.sm),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        PlayerOverlayButton(
                            onClick = {
                                returnFocusToSettings = true
                                playbackSettingsOpen = true
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Settings,
                                contentDescription = "Pengaturan",
                                tint = Color.White,
                            )
                        }
                        if (!tvUi) {
                            PlayerOverlayButton(onClick = { openDevicePicker() }) {
                                Icon(
                                    imageVector = Icons.Filled.Cast,
                                    contentDescription = "Pindah perangkat",
                                    tint = Color.White,
                                )
                            }
                        }
                    }

                    // Compact transport bar over the video.
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.65f))
                            .padding(horizontal = Spacing.sm, vertical = if (tvUi) Spacing.sm else Spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PlayerTransportButton(onClick = { controller.seekBy(-10_000L) }) {
                            Icon(Icons.Filled.Replay10, contentDescription = "Mundur 10 detik", tint = Color.White)
                        }
                        PlayerTransportButton(
                            onClick = { controller.toggle() },
                            modifier = Modifier.focusRequester(playFocus),
                        ) {
                            Icon(
                                imageVector = if (controller.state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (controller.state.isPlaying) "Jeda" else "Putar",
                                tint = Color.White,
                            )
                        }
                        PlayerTransportButton(onClick = { controller.seekBy(10_000L) }) {
                            Icon(Icons.Filled.Forward10, contentDescription = "Maju 10 detik", tint = Color.White)
                        }
                        if (tvUi) {
                            // TV: Settings sits right after +10s so Left/Right on the
                            // remote always reaches it without relying on Up navigation.
                            PlayerTransportButton(
                                onClick = {
                                    returnFocusToSettings = true
                                    playbackSettingsOpen = true
                                },
                                modifier = Modifier.focusRequester(settingsButtonFocus),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Settings,
                                    contentDescription = "Pengaturan",
                                    tint = Color.White,
                                )
                            }
                        }
                        val duration = controller.state.durationMs
                        Text(
                            text = "${formatTime(controller.state.positionMs)} / ${formatTime(duration)}",
                            style = EditorialType.caption,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = Spacing.xs),
                        )
                        if (duration > 0) {
                            val fraction = (controller.state.positionMs.toFloat() / duration).coerceIn(0f, 1f)
                            var barWidthPx by remember { mutableStateOf(1f) }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(20.dp)
                                    .padding(horizontal = Spacing.xs)
                                    .onGloballyPositioned { barWidthPx = it.size.width.toFloat().coerceAtLeast(1f) }
                                    .pointerInput(duration) {
                                        detectTapGestures { offset ->
                                            controller.seekTo(((offset.x / barWidthPx).coerceIn(0f, 1f) * duration).toLong())
                                        }
                                    },
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(3.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.30f)),
                                )
                                Box(
                                    Modifier
                                        .fillMaxWidth(fraction)
                                        .height(3.dp)
                                        .clip(CircleShape)
                                        .background(Color.White),
                                )
                            }
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        if (!tvUi) {
                            PlayerTransportButton(onClick = { fullscreen = !fullscreen }) {
                                Icon(
                                    imageVector = if (fullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                                    contentDescription = "Layar penuh",
                                    tint = Color.White,
                                )
                            }
                        }
                    }
                }
            }

            // Netflix-style "Episode Berikutnya" floating card in the last 10 seconds.
            if (showNextEpisodeCard && nextEpisode != null) {
                val remainingSec = ((nextCardRemainingMs + 999L) / 1000L).coerceIn(1L, 10L)
                val episodeHeading = if (currentSe > 0) "S${currentSe} E${nextEpisode}" else "Episode $nextEpisode"
                if (tvUi) {
                    TvRequestInitialFocus(nextCardPlayFocus, "next_${currentSe}_${nextEpisode}")
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(
                            end = if (tvUi) Spacing.xl else Spacing.md,
                            bottom = if (controller.state.controlsVisible) 60.dp else if (tvUi) Spacing.xl else Spacing.md,
                        )
                        .widthIn(min = 210.dp, max = if (tvUi) 320.dp else 260.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xE8111318))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                        .padding(horizontal = Spacing.md, vertical = Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    Text(
                        text = "EPISODE BERIKUTNYA",
                        style = EditorialType.labelBlack,
                        color = JazeeraOrange,
                    )
                    Text(
                        text = episodeHeading,
                        style = EditorialType.headlineSm,
                        color = Color.White,
                        maxLines = 1,
                    )
                    Text(
                        text = "Otomatis dalam ${remainingSec} dtk",
                        style = EditorialType.caption,
                        color = TextSecondary,
                    )
                    Spacer(Modifier.height(Spacing.xxs))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .focusRequester(nextCardPlayFocus)
                                .heightIn(min = 36.dp)
                                .tvClickable(shape = PillShape, focusScale = 1.06f) {
                                    goToEpisode(nextEpisode)
                                }
                                .background(Color.White, PillShape)
                                .padding(horizontal = Spacing.md, vertical = Spacing.xs),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Putar sekarang",
                                style = EditorialType.button,
                                color = Ink,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .heightIn(min = 36.dp)
                                .tvClickable(shape = PillShape, focusScale = 1.06f) {
                                    dismissedNextCardEp = currentEp
                                    autoNext = false
                                }
                                .background(Color.White.copy(alpha = 0.16f), PillShape)
                                .padding(horizontal = Spacing.md, vertical = Spacing.xs),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Batal",
                                style = EditorialType.button,
                                color = Color.White,
                            )
                        }
                    }
                }
            }

            // Mobile overlays over the video surface: conflict, preparing, or error.
            // Without this, mobile users saw an unresponsive black box because errors
            // only lived inside the hidden Settings sheet.
            if (!tvUi && !playbackSettingsOpen) {
                when {
                    mobileConflictVisible && busyDeviceName != null -> {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(Color.Black.copy(alpha = 0.82f))
                                .padding(Spacing.md),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                            ) {
                                Text(
                                    text = "${busyDeviceName.orEmpty()} sedang menonton",
                                    style = EditorialType.headlineSm,
                                    color = Color.White,
                                    textAlign = TextAlign.Center,
                                )
                                handoffError?.let { msg ->
                                    Text(
                                        text = msg,
                                        style = EditorialType.caption,
                                        color = LiveRed,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                                Spacer(Modifier.height(Spacing.xxs))
                                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                                    DarkPill(if (handoffBusy) "Memindahkan…" else "Ambil alih & putar di sini") {
                                        if (!handoffBusy) moveSessionHere()
                                    }
                                    DarkPill("Keluar") {
                                        busyDeviceName = null
                                        handoffError = null
                                        leavePlayer()
                                    }
                                }
                            }
                        }
                    }
                    mobilePrepareVisible -> {
                        Row(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .background(Color.Black.copy(alpha = 0.72f), CircleShape)
                                .padding(horizontal = Spacing.md, vertical = Spacing.sm),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = JazeeraOrange,
                                strokeWidth = 2.dp,
                            )
                            Text("Menyiapkan stream…", style = EditorialType.caption, color = Color.White)
                        }
                    }
                    mobileErrorVisible -> {
                        val errMsg = (loadError ?: playbackError)
                            ?.let { friendlyErrorMessage(it) }
                            ?: "Tidak dapat memutar video untuk judul ini."
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(Color.Black.copy(alpha = 0.82f))
                                .padding(Spacing.md),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                            ) {
                                Text(
                                    text = "Gagal memutar video",
                                    style = EditorialType.headlineSm,
                                    color = Color.White,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = errMsg,
                                    style = EditorialType.caption,
                                    color = TextSecondary,
                                    textAlign = TextAlign.Center,
                                    maxLines = 3,
                                )
                                Spacer(Modifier.height(Spacing.xxs))
                                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                                    DarkPill("Coba lagi") { retryFromTop() }
                                    if (streams.size > 1) {
                                        DarkPill("Stream lain") { tryNextStream() }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // TV full-card overlays: conflict (409), stream/playback failure, and
            // the initial "Menyiapkan stream…" cover. Drawn above video + HUD so a
            // TV never shows an unresponsive black screen.
            if (tvUi && tvOverlayVisible) {
                val conflictDevice = busyDeviceName
                when {
                    tvConflictVisible && conflictDevice != null -> {
                        TvPlayerOverlayCard(
                            title = "$conflictDevice sedang menonton, silahkan keluar",
                            message = "Hanya satu perangkat yang bisa menonton dalam satu akun. " +
                                "Pindahkan tontonan ke TV ini untuk melanjutkan, atau keluar dari pemutar.",
                            detail = handoffError,
                        ) {
                            TvRequestInitialFocus(conflictTakeoverFocus, conflictDevice)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TvOverlayPillButton(
                                    label = if (handoffBusy) "Memindahkan…" else "Ambil alih & putar di sini",
                                    primary = true,
                                    modifier = Modifier.focusRequester(conflictTakeoverFocus),
                                ) {
                                    if (!handoffBusy) moveSessionHere()
                                }
                                TvOverlayPillButton(label = "Keluar") {
                                    busyDeviceName = null
                                    handoffError = null
                                    leavePlayer()
                                }
                            }
                        }
                    }
                    tvPrepareVisible -> {
                        TvPlayerOverlayCard(
                            title = "Menyiapkan stream…",
                            message = request.title.takeIf { it.isNotBlank() }
                                ?: "Sedang menyiapkan sumber video.",
                            showSpinner = true,
                        )
                    }
                    else -> {
                        val errorDetail = loadError ?: playbackError
                        val errorTitle = when {
                            playbackError != null && loadError == null -> "Tidak dapat memutar video"
                            else -> "Stream tidak tersedia"
                        }
                        val errorMessage = errorDetail
                            ?.let { friendlyErrorMessage(it) }
                            ?: "Tidak ada sumber video yang bisa diputar untuk judul ini."
                        TvPlayerOverlayCard(
                            title = errorTitle,
                            message = errorMessage,
                            detail = if (playbackError != null && loadError != null) {
                                friendlyErrorMessage(playbackError)
                            } else {
                                null
                            },
                        ) {
                            TvRequestInitialFocus(errorRetryFocus, errorTitle + "|" + streamUrl)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TvOverlayPillButton(
                                    label = "Coba lagi",
                                    primary = true,
                                    modifier = Modifier.focusRequester(errorRetryFocus),
                                ) { retryFromTop() }
                                if (streams.size > 1) {
                                    TvOverlayPillButton(label = "Coba stream lain") {
                                        val resumeAt = lastPositionMs.takeIf { it > 0 }
                                        tryNextStream()
                                        if (resumeAt != null) pendingSeekMs = resumeAt
                                    }
                                }
                                TvOverlayPillButton(label = "Kembali") { leavePlayer() }
                            }
                        }
                    }
                }
            }
        }

        // Halaman bawah: hanya Back, Next/Prev, dan Daftar Episode (kali serial)
        if (!tvFullscreen) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.lg),
        ) {
            busyDeviceName?.let { deviceName ->
                Spacer(Modifier.height(Spacing.lg))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(Graphite, RoundedCornerShape(Spacing.md))
                        .padding(Spacing.md),
                ) {
                    Text(
                        text = "$deviceName sedang menonton, silahkan keluar",
                        style = EditorialType.bodySm,
                        color = TextHeadline,
                    )
                    Spacer(Modifier.height(Spacing.xxs))
                    Text(
                        text = "Hanya satu perangkat yang bisa menonton dalam satu akun. " +
                            "Pindahkan sesi ke perangkat ini atau keluar dari pemutar.",
                        style = EditorialType.caption,
                        color = TextSecondary,
                    )
                    handoffError?.let { message ->
                        Spacer(Modifier.height(Spacing.xs))
                        Text(message, style = EditorialType.caption, color = LiveRed)
                    }
                    Spacer(Modifier.height(Spacing.sm))
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        DarkPill(if (handoffBusy) "Memindahkan..." else "Ambil alih & putar di sini") {
                            if (!handoffBusy) moveSessionHere()
                        }
                        DarkPill("Keluar") {
                            busyDeviceName = null
                            handoffError = null
                            leavePlayer()
                        }
                    }
                }
            }
            if (locked) {
                Spacer(Modifier.height(Spacing.lg))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Player terkunci", style = EditorialType.bodySm, color = TextSecondary)
                    Spacer(Modifier.weight(1f))
                    DarkPill("Buka kunci") {
                        locked = false
                        controller.state.gesturesEnabled = true
                    }
                }
            }
            Spacer(Modifier.height(Spacing.lg))
            Text(request.title, style = EditorialType.headlineMd, color = TextHeadline)
            Spacer(Modifier.height(Spacing.md))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                if (prevEpisode != null) {
                    DarkPill("< Prev") { goToEpisode(prevEpisode) }
                }
                if (nextEpisode != null) {
                    DarkPill("Next >") { goToEpisode(nextEpisode) }
                }
                DarkPill("< Back") { onBack() }
            }
            if (seasons.isNotEmpty()) {
                Spacer(Modifier.height(Spacing.lg))
                SectionEyebrow("Season")
                Spacer(Modifier.height(Spacing.xs))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    items(seasons, key = { it.se }) { season ->
                        ChoicePill("Season ${season.se}", selected = season.se == currentSe) {
                            selectSeason(season.se)
                        }
                    }
                }
            }
            if (episodeNumbers.isNotEmpty()) {
                Spacer(Modifier.height(Spacing.lg))
                SectionEyebrow(if (seasons.size > 1) "Daftar episode · Season $currentSe" else "Daftar episode")
                Spacer(Modifier.height(Spacing.xs))
                LazyColumn(
                    state = episodeListState,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp),
                ) {
                    items(episodeNumbers) { number ->
                        EpisodeRow(number = number, current = number == currentEp) {
                            goToEpisode(number)
                        }
                    }
                }
            }
            Spacer(Modifier.height(Spacing.xl))
            DarkPill("Back to detail") { onBack() }
            Spacer(Modifier.height(Spacing.huge))
        }
        }
    }

        if (pickerOpen) {
            val currentId = SharedBackendClient.currentDevice?.id
            val otherDevices = pickerDevices.filter { it.id != currentId }
            val onlineTargets = otherDevices.filter { it.online && it.supportsTv }
            val offlineTargets = otherDevices.filter { !it.online && it.supportsTv }
            AlertDialog(
                onDismissRequest = { if (!switchBusy) pickerOpen = false },
                containerColor = SurfaceDark,
                title = {
                    Text("Pindah perangkat", style = EditorialType.headlineSm, color = TextHeadline)
                },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text(
                            text = "Pilih TV yang sedang online untuk melanjutkan tontonan dari " +
                                formatTime(controller.state.positionMs.takeIf { it > 0L } ?: lastPositionMs) + ".",
                            style = EditorialType.caption,
                            color = TextSecondary,
                        )
                        Spacer(Modifier.height(Spacing.md))
                        when {
                            pickerLoading -> {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        color = JazeeraOrange,
                                        strokeWidth = 2.dp,
                                    )
                                    Text("Memuat perangkat…", style = EditorialType.caption, color = TextSecondary)
                                }
                            }
                            pickerError != null -> {
                                Text(
                                    text = pickerError.orEmpty(),
                                    style = EditorialType.caption,
                                    color = LiveRed,
                                )
                            }
                            onlineTargets.isEmpty() && offlineTargets.isEmpty() -> {
                                Text(
                                    text = "Belum ada perangkat TV yang terhubung ke akun ini. " +
                                        "Pindai QR di TV untuk menghubungkan.",
                                    style = EditorialType.caption,
                                    color = TextSecondary,
                                )
                            }
                            else -> {
                                if (onlineTargets.isEmpty()) {
                                    Text(
                                        text = "Tidak ada TV yang online saat ini. Buka aplikasi AnyFilm di TV lalu muat ulang.",
                                        style = EditorialType.caption,
                                        color = TextSecondary,
                                    )
                                    Spacer(Modifier.height(Spacing.sm))
                                } else {
                                    onlineTargets.forEach { device ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable(enabled = !switchBusy) { switchToDevice(device) }
                                                .padding(vertical = Spacing.sm),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    text = device.name.ifBlank { "TV" },
                                                    style = EditorialType.headlineSm,
                                                    color = TextHeadline,
                                                    maxLines = 1,
                                                )
                                                Text(
                                                    text = buildString {
                                                        append("TV")
                                                        if (device.platform.isNotBlank()) {
                                                            append(" · ")
                                                            append(device.platform)
                                                        }
                                                        append(" · Online")
                                                    },
                                                    style = EditorialType.caption,
                                                    color = JazeeraOrange,
                                                )
                                            }
                                            Text(
                                                text = if (switchBusy) "…" else "Pindah ›",
                                                style = EditorialType.button,
                                                color = TextHeadline,
                                            )
                                        }
                                        HorizontalDivider(color = HairlineDark)
                                    }
                                }
                                if (offlineTargets.isNotEmpty()) {
                                    Spacer(Modifier.height(Spacing.sm))
                                    Text(
                                        text = "TV OFFLINE",
                                        style = EditorialType.labelBlack,
                                        color = TextSecondary,
                                    )
                                    offlineTargets.forEach { device ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = Spacing.xs),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    text = device.name.ifBlank { "TV" },
                                                    style = EditorialType.bodySm,
                                                    color = TextSecondary,
                                                    maxLines = 1,
                                                )
                                                Text(
                                                    text = "Offline · Buka aplikasi di TV",
                                                    style = EditorialType.caption,
                                                    color = TextSecondary.copy(alpha = 0.7f),
                                                )
                                            }
                                        }
                                        HorizontalDivider(color = HairlineDark)
                                    }
                                }
                            }
                        }
                        switchError?.let { message ->
                            Spacer(Modifier.height(Spacing.sm))
                            Text(message, style = EditorialType.caption, color = LiveRed)
                        }
                        if (switchBusy) {
                            Spacer(Modifier.height(Spacing.md))
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth().height(Spacing.xxs),
                                color = JazeeraOrange,
                                trackColor = Graphite,
                            )
                        }
                    }
                },
                dismissButton = {
                    Text(
                        text = "Muat ulang",
                        style = EditorialType.button,
                        color = JazeeraOrange,
                        modifier = Modifier
                            .clickable(enabled = !switchBusy && !pickerLoading) { openDevicePicker() }
                            .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                    )
                },
                confirmButton = {
                    Text(
                        text = "Tutup",
                        style = EditorialType.button,
                        color = TextSecondary,
                        modifier = Modifier
                            .clickable(enabled = !switchBusy) { pickerOpen = false }
                            .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                    )
                },
            )
        }
    }

/**
 * Overlay control on the video surface (settings, cast, QR, close). Uses
 * [tvClickable] so it renders a focus glow ring on TV and stays a plain
 * 44pt target on phones.
 */
@Composable
private fun PlayerOverlayButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .size(44.dp)
            .tvClickable(shape = CircleShape, focusScale = 1.12f, onClick = onClick)
            .background(Color.Black.copy(alpha = 0.65f)),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/** Transport-bar button (seek, play/pause, fullscreen) with the TV glow ring. */
@Composable
private fun PlayerTransportButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .size(44.dp)
            .tvClickable(shape = CircleShape, focusScale = 1.14f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/** Transport control with a 44pt tap target (Apple HIG minimum). */
@Composable
private fun TransportButton(
    label: String,
    emphasized: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .height(44.dp)
            .widthIn(min = 64.dp)
            .clip(PillShape)
            .background(if (emphasized) TextPrimary else Graphite)
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.lg),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = EditorialType.button,
            color = if (emphasized) Ink else TextPrimary,
        )
    }
}

/** Shown over the video while the item's duration is not known yet. */
@Composable
private fun BufferingIndicator(modifier: Modifier = Modifier, slow: Boolean = false) {
    Row(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.55f), CircleShape)
            .padding(horizontal = Spacing.md, vertical = Spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(14.dp),
            color = Color.White,
            strokeWidth = 2.dp,
        )
        if (slow) {
            Column {
                Text("Masih memuat…", style = EditorialType.caption, color = Color.White)
                Text(
                    "Koneksi mungkin lambat",
                    style = EditorialType.caption,
                    color = Color.White.copy(alpha = 0.75f),
                )
            }
        } else {
            Text("Buffering…", style = EditorialType.caption, color = Color.White)
        }
    }
}

/**
 * TV-only full-card overlay: dark scrim + centered rounded card with a title,
 * body copy, optional red detail line (device/stream error) and action row.
 * Composed above video, HUD and the settings sheet.
 */
@Composable
private fun TvPlayerOverlayCard(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    showSpinner: Boolean = false,
    content: @Composable () -> Unit = {},
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f))
            .padding(horizontal = 32.dp, vertical = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .background(SurfaceDark, RoundedCornerShape(20.dp))
                .padding(horizontal = 28.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (showSpinner) {
                CircularProgressIndicator(
                    modifier = Modifier.size(36.dp),
                    color = JazeeraOrange,
                    strokeWidth = 3.dp,
                )
                Spacer(Modifier.height(Spacing.md))
            }
            Text(
                text = title,
                style = EditorialType.headlineMd,
                color = TextHeadline,
                textAlign = TextAlign.Center,
            )
            if (message.isNotBlank()) {
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    text = message,
                    style = EditorialType.body,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                )
            }
            if (!detail.isNullOrBlank()) {
                Spacer(Modifier.height(Spacing.xs))
                Text(
                    text = detail,
                    style = EditorialType.bodySm,
                    color = LiveRed,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(Spacing.lg))
            content()
        }
    }
}

/** Primary/secondary pill button for the TV overlay cards (remote-focusable). */
@Composable
private fun TvOverlayPillButton(
    label: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .tvClickable(shape = PillShape, focusScale = 1.05f, onClick = onClick)
            .background(if (primary) JazeeraOrange else Graphite, PillShape)
            .padding(horizontal = 24.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = EditorialType.button,
            color = if (primary) Ink else TextPrimary,
        )
    }
}

/** One entry of the expandable episode playlist. */
@Composable
private fun EpisodeRow(number: Int, current: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.sm, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Episode $number",
            style = EditorialType.bodySm,
            color = if (current) TextHeadline else TextPrimary,
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = if (current) "Sedang diputar" else "Putar",
            style = EditorialType.caption,
            color = if (current) LiveRed else TextSecondary,
        )
    }
    HorizontalDivider(color = HairlineDark)
}

private fun mergeDubOptions(current: List<DubOption>, extrasDubs: List<MovieBoxDub>): List<DubOption> {
    val result = current.toMutableList()
    extrasDubs.forEach { dub ->
        if (dub.subjectId.isNotBlank() && result.none { it.subjectId == dub.subjectId }) {
            result.add(
                DubOption(
                    subjectId = dub.subjectId,
                    label = dub.lanName.ifBlank { if (dub.original) "Original" else "Dub" },
                    original = dub.original,
                ),
            )
        }
    }
    return result
}

/**
 * True only when the backend rejected playback because another device owns the
 * active stream (`device_busy`). Other 409 codes such as `source_not_supported`
 * must never block local playback or show a fake conflict card.
 */
private fun isDeviceBusyError(error: Throwable): Boolean {
    val backend = error as? BackendException
    if (backend != null) {
        if (backend.code.equals("device_busy", ignoreCase = true)) return true
        if (backend.code.isNotBlank() && !backend.code.startsWith("http_")) return false
    }
    val message = error.message.orEmpty()
    return message.contains("sedang menonton", ignoreCase = true) ||
        message.contains("device_busy", ignoreCase = true)
}

/** Heartbeat 409: this device no longer owns the account's session. */
private fun isSessionLostError(error: Throwable): Boolean {
    val backend = error as? BackendException
    if (backend != null) {
        if (backend.code.equals("source_not_supported", ignoreCase = true)) return false
        if (backend.code.equals("device_busy", ignoreCase = true)) return true
    }
    val message = error.message.orEmpty()
    return message.contains("Tidak ada sesi aktif", ignoreCase = true) ||
        message.contains("sedang menonton", ignoreCase = true) ||
        message.contains("device_busy", ignoreCase = true)
}

/** Pull the device name out of "Akun ini sedang menonton di <device>. ...". */
private fun activeDeviceName(message: String): String {
    val marker = "menonton di "
    val index = message.indexOf(marker, ignoreCase = true)
    if (index < 0) return "perangkat lain"
    return message.substring(index + marker.length)
        .substringBefore('.')
        .substringBefore(", ")
        .trim()
        .ifBlank { "perangkat lain" }
}

/** Handoff needs an online, TV-capable target that is not this device: say it plainly. */
private fun friendlyHandoffError(message: String?): String {
    val raw = message.orEmpty()
    return when {
        raw.contains("TV", ignoreCase = true) || raw.contains("tidak mendukung", ignoreCase = true) ->
            "Perangkat tujuan tidak mendukung pemutaran TV."
        raw.contains("online", ignoreCase = true) || raw.contains("websocket", ignoreCase = true) ->
            "Perangkat tujuan harus online (terhubung lewat WebSocket) untuk menerima sesi."
        raw.contains("perangkat yang sama", ignoreCase = true) ->
            "Pilih perangkat lain untuk menerima tontonan."
        raw.isNotBlank() -> raw
        else -> "Gagal memindahkan sesi. Coba lagi."
    }
}

private fun logBackendFailure(action: String, error: Throwable) {
    println("AnyFilm backend $action gagal: ${error.message}")
}

private suspend fun <T> runCatchingCancellable(block: suspend () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        Result.failure(error)
    }

private fun formatResolutionLabel(height: Int): String = when {
    height >= 2160 -> "4K / ${height}p"
    height > 0 -> "${height}p"
    else -> "Auto"
}

private fun formatTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val seconds = total % 60
    return if (hours > 0) {
        "$hours:${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
    } else {
        "$minutes:${seconds.toString().padStart(2, '0')}"
    }
}
