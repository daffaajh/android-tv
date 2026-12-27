package com.anyfilm.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import com.anyfilm.app.ui.tv.TvDetailContent
import com.anyfilm.app.ui.tv.isTvUi
import com.anyfilm.app.ui.tv.tvClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anyfilm.app.data.ArchiveApi
import com.anyfilm.app.data.DubOption
import com.anyfilm.app.data.Movie
import com.anyfilm.app.data.MovieDetail
import com.anyfilm.app.data.PlaybackRequest
import com.anyfilm.app.data.Provider
import com.anyfilm.app.data.WatchHistory
import com.anyfilm.app.data.backend.SharedBackendClient
import com.anyfilm.app.data.download.DownloadJob
import com.anyfilm.app.data.download.DownloadStatus
import com.anyfilm.app.data.download.DownloadStore
import com.anyfilm.app.data.download.PlatformFiles
import com.anyfilm.app.data.mediaHeaders
import com.anyfilm.app.data.provider.MovieBoxDetailExtras
import com.anyfilm.app.data.provider.MovieBoxSeason
import com.anyfilm.app.data.provider.MovieBoxSubtitle
import com.anyfilm.app.data.provider.PlayStream
import com.anyfilm.app.data.provider.ResourceItem
import com.anyfilm.app.data.provider.SharedMovieBoxClient
import com.anyfilm.app.data.provider.parseDetailExtras
import com.anyfilm.app.data.provider.parseSeasons
import com.anyfilm.app.data.provider.resolveMovieBoxPlayback
import com.anyfilm.app.theme.EditorialType
import com.anyfilm.app.theme.Ink
import com.anyfilm.app.theme.LiveRed
import com.anyfilm.app.theme.Spacing
import com.anyfilm.app.theme.TvCinemaCard
import com.anyfilm.app.theme.TvCinemaCardRaised
import com.anyfilm.app.theme.TvCinemaCrimson
import com.anyfilm.app.theme.TvCinemaCrimsonSoft
import com.anyfilm.app.theme.TvCinemaGlassLight
import com.anyfilm.app.theme.TvCinemaInk
import com.anyfilm.app.theme.TvCinemaMuted
import com.anyfilm.app.theme.TvCinemaStroke
import com.anyfilm.app.theme.TvCinemaStrokeMed
import com.anyfilm.app.theme.TvCinemaSurface
import com.anyfilm.app.theme.TvFocusWhite
import com.anyfilm.app.ui.components.ChoicePill
import com.anyfilm.app.ui.components.DarkPill
import com.anyfilm.app.ui.components.ErrorBlock
import com.anyfilm.app.ui.components.friendlyErrorMessage
import com.anyfilm.app.ui.components.LoadingBlock
import com.anyfilm.app.ui.components.NetworkImage
import com.anyfilm.app.ui.components.PlayMark
import com.anyfilm.app.ui.components.PosterCard
import com.anyfilm.app.ui.formatBytes
import com.anyfilm.app.ui.formatEta
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

@Composable
fun DetailScreen(
    movie: Movie,
    onBack: () -> Unit,
    onPlay: (PlaybackRequest) -> Unit,
    onOpen: (Movie) -> Unit,
    onGoDownloads: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    if (movie.provider == Provider.AniFam) {
        AniFamDetailScreen(movie = movie, onBack = onBack, onPlay = onPlay, modifier = modifier)
        return
    }
    var detail by remember(movie.id) { mutableStateOf<MovieDetail?>(null) }
    var related by remember(movie.id) { mutableStateOf<List<Movie>>(emptyList()) }
    var loading by remember(movie.id) { mutableStateOf(true) }
    var error by remember(movie.id) { mutableStateOf<String?>(null) }
    var reload by remember(movie.id) { mutableStateOf(0) }
    var extras by remember(movie.id) { mutableStateOf<MovieBoxDetailExtras?>(null) }
    var editorial by remember(movie.id) { mutableStateOf(EditorialMeta()) }
    var activeSubjectId by remember(movie.id) { mutableStateOf(movie.id) }
    var activeResourceId by remember(movie.id) { mutableStateOf<String?>(null) }
    var seasons by remember(movie.id) { mutableStateOf<List<MovieBoxSeason>>(emptyList()) }
    var activeSeason by remember(movie.id) { mutableStateOf(1) }
    var selectedEpisode by remember(movie.id) { mutableStateOf(1) }
    var episodePage by remember(movie.id) { mutableStateOf(0) }
    var resolvingPlay by remember(movie.id) { mutableStateOf(false) }
    var resolvingEpisode by remember(movie.id) { mutableStateOf<Int?>(null) }
    var playError by remember(movie.id) { mutableStateOf<String?>(null) }
    var downloadJob by remember(movie.id) { mutableStateOf<DownloadJob?>(null) }
    var downloadOptions by remember(movie.id) { mutableStateOf<ResolvedMedia?>(null) }
    var downloadIndex by remember(movie.id) { mutableStateOf(0) }
    var showDownloadSheet by remember(movie.id) { mutableStateOf(false) }
    var resolvingDownload by remember(movie.id) { mutableStateOf(false) }
    var downloadSeason by remember(movie.id) { mutableStateOf(1) }
    var downloadEpisode by remember(movie.id) { mutableStateOf(1) }
    var downloadSubjectId by remember(movie.id) { mutableStateOf(movie.id) }
    var downloadResourceId by remember(movie.id) { mutableStateOf<String?>(null) }
    var downloadSubtitles by remember(movie.id) { mutableStateOf<List<MovieBoxSubtitle>>(emptyList()) }
    var downloadSubtitle by remember(movie.id) { mutableStateOf<MovieBoxSubtitle?>(null) }
    var downloadError by remember(movie.id) { mutableStateOf<String?>(null) }
    var downloadSeasons by remember(movie.id) { mutableStateOf<List<MovieBoxSeason>>(emptyList()) }
    var freeSpaceBytes by remember(movie.id) { mutableStateOf(-1L) }
    var watchlistSaved by remember(movie.id) { mutableStateOf(false) }
    var watchlistBusy by remember(movie.id) { mutableStateOf(false) }
    var watchlistMessage by remember(movie.id) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    // Initial bookmark label: is this title already in the account's watchlist?
    LaunchedEffect(movie.id) {
        if (!SharedBackendClient.isLoggedIn) return@LaunchedEffect
        try {
            val (watchlist, _) = SharedBackendClient.getLibrary()
            watchlistSaved = watchlist.any { it.id == movie.id }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Keep the "Simpan" label; the toggle itself reports real errors.
        }
    }

    LaunchedEffect(movie.id, activeSubjectId, reload) {
        loading = true
        error = null
        detail = null
        seasons = emptyList()
        playError = null
        editorial = EditorialMeta()
        if (movie.provider == Provider.MovieBox) {
            runCatching {
                val client = SharedMovieBoxClient
                // One request feeds both the existing extras parser and the editorial
                // metadata (rating/genre/country/duration), which has no typed field yet.
                val rawDetail = client.detail(activeSubjectId)
                val ex = parseDetailExtras(rawDetail, fallbackSubjectId = activeSubjectId)
                extras = ex
                editorial = parseEditorialMeta(rawDetail)
                if (activeResourceId == null) activeResourceId = ex.resourceId
                val rid = activeResourceId ?: ex.resourceId
                val tv = ex.isTvShow || ex.seNum > 0
                val playStreams = if (rid != null) {
                    resolveMovieBoxPlayback(
                        client = client,
                        subjectId = activeSubjectId,
                        resourceId = rid,
                        title = movie.title,
                        se = if (tv) 1 else 0,
                        ep = if (tv) 1 else 0,
                        detailUrl = ex.detailUrl,
                    ).streams
                } else {
                    emptyList()
                }

                if (rid != null && tv) {
                    val parsed = runCatching { parseSeasons(client.seasonInfo(activeSubjectId)) }
                        .onFailure { if (it is CancellationException) throw it }
                        .getOrDefault(emptyList())
                    val fallbackEp = ex.resources.firstOrNull { it.resourceId == rid }?.totalEpisode
                        ?: ex.seNum
                    seasons = parsed.ifEmpty {
                        if (fallbackEp > 0) listOf(MovieBoxSeason(1, fallbackEp)) else emptyList()
                    }
                    // Restore last-watched season/episode from local history when available.
                    val lastEntry = WatchHistory.entries
                        .filter { it.subjectId == activeSubjectId || it.subjectId == movie.id }
                        .maxByOrNull { it.updatedAt }
                    if (lastEntry != null && seasons.any { it.se == lastEntry.se }) {
                        activeSeason = lastEntry.se
                        val maxEp = episodeCountFor(seasons, lastEntry.se)
                        selectedEpisode = lastEntry.ep.coerceIn(1, maxEp.coerceAtLeast(1))
                        episodePage = ((selectedEpisode - 1) / 50).coerceAtLeast(0)
                    } else {
                        if (seasons.none { it.se == activeSeason }) activeSeason = seasons.firstOrNull()?.se ?: 1
                        if (episodeCountFor(seasons, activeSeason) < selectedEpisode) selectedEpisode = 1
                    }
                } else {
                    seasons = emptyList()
                }

                playError = if (playStreams.isEmpty()) {
                    "Tidak ada stream untuk pilihan ini. Coba server atau audio lain."
                } else {
                    null
                }
                MovieDetail(
                    movie = movie,
                    description = ex.description,
                    streamUrl = playStreams.firstOrNull()?.url,
                    sizeHint = playStreams.firstOrNull()?.resolutions,
                )
            }.onSuccess { detail = it }.onFailure {
                if (it is CancellationException) throw it
                error = it.message ?: "Network error"
            }
        } else {
            runCatching { ArchiveApi.detail(movie.id) }
                .onSuccess { detail = it }
                .onFailure {
                    if (it is CancellationException) throw it
                    error = it.message ?: "Network error"
                }
            runCatching { ArchiveApi.home() }
                .onSuccess { list -> related = list.filter { it.id != movie.id }.take(6) }
                .onFailure { if (it is CancellationException) throw it }
        }
        loading = false
    }

    val dubChoices: List<DubOption> = buildList {
        extras?.dubs?.forEach { dub ->
            if (dub.subjectId.isNotBlank()) {
                add(
                    DubOption(
                        subjectId = dub.subjectId,
                        label = dub.lanName.ifBlank { if (dub.original) "Original" else "Dub" },
                        original = dub.original,
                    ),
                )
            }
        }
        if (none { it.subjectId == movie.id }) {
            add(DubOption(movie.id, "Original", original = true))
        }
    }.distinctBy { it.subjectId }.sortedByDescending { it.original }

    val isSeries = seasons.isNotEmpty() || extras?.isTvShow == true
    val episodeCount = seasons.firstOrNull { it.se == activeSeason }?.maxEp ?: 0
    val savedEntries = DownloadStore.entries.filter {
        it.title == movie.title || it.title.startsWith("${movie.title} S")
    }
    val downloaded = savedEntries.isNotEmpty()
    val currentJob = downloadJob ?: DownloadStore.active.firstOrNull { it.title == movie.title }

    fun request(se: Int, ep: Int, url: String, cookie: String) = PlaybackRequest(
        title = movie.title,
        streamUrl = url,
        provider = movie.provider,
        subjectId = activeSubjectId.takeIf { movie.provider == Provider.MovieBox },
        resourceId = activeResourceId,
        se = se,
        ep = ep,
        isSeries = isSeries,
        dubs = dubChoices,
        cookie = cookie,
        posterUrl = movie.posterUrl,
        episodeNumbers = (1..episodeCountFor(seasons, se)).toList(),
    )

    /**
     * Fresh streams for the exact season/episode. Order: mobile BFF → public web
     * contract → resource mirror (mirrors can be previews/audio-only).
     */
    suspend fun resolve(
        se: Int,
        ep: Int,
        subjectId: String = activeSubjectId,
        resourceId: String? = activeResourceId,
    ): ResolvedMedia? {
        if (movie.provider != Provider.MovieBox) {
            val url = detail?.streamUrl ?: return null
            return ResolvedMedia(url, "", emptyList(), null)
        }
        val rid = resourceId ?: return null
        val resolved = resolveMovieBoxPlayback(
            client = SharedMovieBoxClient,
            subjectId = subjectId,
            resourceId = rid,
            title = movie.title,
            se = if (isSeries) se else 0,
            ep = if (isSeries) ep else 0,
            detailUrl = extras?.detailUrl,
        )
        val stream = resolved.streams.firstOrNull() ?: return null
        return ResolvedMedia(
            url = stream.url,
            cookie = stream.signCookie,
            streams = resolved.streams,
            mirror = null,
            subtitleStreamIds = resolved.subtitleStreamIds,
        )
    }

    /** (Re)loads the download sheet for an exact season/episode/audio choice. */
    fun loadDownloadOptions(se: Int, ep: Int, subjectId: String, resourceId: String?) {
        scope.launch {
            resolvingDownload = true
            playError = null
            try {
                freeSpaceBytes = runCatching { PlatformFiles.freeSpace() }.getOrDefault(-1L)
                if (downloadSeasons.isEmpty() && isSeries) {
                    downloadSeasons = runCatching { parseSeasons(SharedMovieBoxClient.seasonInfo(subjectId)) }
                        .onFailure { if (it is CancellationException) throw it }
                        .getOrDefault(emptyList())
                        .ifEmpty { seasons }
                }
                var rid = resourceId
                if (rid == null) {
                    rid = runCatching { SharedMovieBoxClient.detailExtras(subjectId).resourceId }
                        .onFailure { if (it is CancellationException) throw it }
                        .getOrNull()
                }
                downloadResourceId = rid
                downloadOptions = null
                downloadError = null
                downloadSubtitles = emptyList()
                downloadSubtitle = null
                val media = if (rid != null) resolve(se, ep, subjectId, rid) else null
                downloadOptions = media
                downloadIndex = 0
                downloadSubtitles = if (rid != null) {
                    runCatching {
                        val streamIds = media?.subtitleStreamIds.orEmpty()
                        SharedMovieBoxClient.subtitleTracks(
                            subjectId = subjectId,
                            resourceId = rid,
                            se = if (isSeries) se else 0,
                            ep = if (isSeries) ep else 0,
                            streamId = streamIds.firstOrNull() ?: media?.streams?.firstOrNull()?.streamKey,
                            extraStreamIds = streamIds.drop(1),
                        )
                    }
                        .onFailure { if (it is CancellationException) throw it }
                        .getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                downloadSubtitle = null
                if (media == null) downloadError = "Tidak ada stream untuk di-download."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                downloadError = friendlyErrorMessage(e.message.orEmpty())
            }
            resolvingDownload = false
        }
    }

    fun play(se: Int, ep: Int) {
        if (resolvingPlay) return
        scope.launch {
            resolvingPlay = true
            resolvingEpisode = if (isSeries) ep else null
            playError = null
            try {
                val resolved = resolve(se, ep)
                if (resolved == null) {
                    playError = if (isSeries) {
                        "Tidak ada stream untuk S${se}E$ep. Coba server atau audio lain."
                    } else {
                        "Tidak ada stream untuk judul ini. Coba server atau audio lain."
                    }
                    return@launch
                }
                onPlay(request(se, ep, resolved.url, resolved.cookie))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                playError = friendlyErrorMessage(e.message.orEmpty())
            } finally {
                resolvingPlay = false
                resolvingEpisode = null
            }
        }
    }

    fun toggleWatchlist() {
        if (watchlistBusy) return
        if (!SharedBackendClient.isLoggedIn) {
            watchlistMessage = "Masuk dulu di Profile"
            return
        }
        val title = detail?.movie?.title ?: movie.title
        val poster = detail?.movie?.posterUrl ?: movie.posterUrl
        scope.launch {
            watchlistBusy = true
            watchlistMessage = null
            try {
                val ok = if (watchlistSaved) {
                    SharedBackendClient.removeWatchlist(movie.id)
                } else {
                    SharedBackendClient.putWatchlist(
                        id = movie.id,
                        title = title,
                        posterUrl = poster,
                        provider = movie.provider.name,
                    )
                }
                if (ok) {
                    watchlistSaved = !watchlistSaved
                } else {
                    watchlistMessage = "Server menolak perubahan watchlist."
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                watchlistMessage = friendlyErrorMessage(error.message ?: "")
            } finally {
                watchlistBusy = false
            }
        }
    }

    // TV: 10-foot Netflix/Disney-style detail. `LocalTvMode` is constant for the
    // process, so skipping the phone-only composition below is free.
    if (isTvUi()) {
        val info = detail
        TvDetailContent(
            movie = info?.movie ?: movie,
            description = info?.description.orEmpty(),
            editorial = editorial,
            serverCount = extras?.resources?.size ?: 0,
            isSeries = isSeries,
            seasons = seasons,
            activeSeason = activeSeason,
            selectedEpisode = selectedEpisode,
            episodeCount = episodeCount,
            onSelectSeason = { season ->
                if (season != activeSeason) {
                    activeSeason = season
                    selectedEpisode = 1
                    episodePage = 0
                }
            },
            onSelectEpisode = { episode -> selectedEpisode = episode },
            onPlaySelected = { play(activeSeason, selectedEpisode) },
            onPlayEpisode = { se, ep -> play(se, ep) },
            onBack = onBack,
            loading = loading || (info == null && error == null),
            error = error,
            onRetry = { reload++ },
            playError = playError,
            related = related,
            onOpen = onOpen,
            watchlistSaved = watchlistSaved,
            watchlistBusy = watchlistBusy,
            watchlistNote = watchlistMessage
                ?: if (!SharedBackendClient.isLoggedIn) "Masuk dulu di Profile" else null,
            onToggleWatchlist = { toggleWatchlist() },
            modifier = modifier,
        )
        return
    }

    val watchedProgress = remember(WatchHistory.entries, movie.id, activeSubjectId, activeSeason) {
        WatchHistory.entries
            .filter {
                (it.subjectId == activeSubjectId || it.subjectId == movie.id) &&
                    (!isSeries || it.se == activeSeason)
            }
            .associate { it.ep to it.progress }
    }
    val hasResumeProgress = remember(WatchHistory.entries, movie.id, activeSubjectId, activeSeason, selectedEpisode) {
        WatchHistory.entries.any {
            (it.subjectId == activeSubjectId || it.subjectId == movie.id) &&
                (!isSeries || (it.se == activeSeason && it.ep == selectedEpisode)) &&
                it.positionMs > 0L
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .background(TvCinemaSurface),
    ) {
        when {
            loading -> Column(Modifier.fillMaxSize()) {
                DetailTopBackBar(onBack = onBack)
                LoadingBlock()
            }
            error != null -> Column(Modifier.fillMaxSize()) {
                DetailTopBackBar(onBack = onBack)
                ErrorBlock(error!!) { reload++ }
            }
            detail == null -> Column(Modifier.fillMaxSize()) {
                DetailTopBackBar(onBack = onBack)
                LoadingBlock(label = "No details")
            }
            else -> {
                val info = detail!!
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                ) {
                    // Cinematic backdrop hero with layered dark scrim & floating back button
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp)
                            .background(TvCinemaInk),
                    ) {
                        if (info.movie.posterUrl.isNotBlank()) {
                            NetworkImage(
                                url = info.movie.posterUrl,
                                modifier = Modifier.fillMaxSize(),
                                contentDescription = info.movie.title,
                            )
                        }
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0.0f to TvCinemaInk.copy(alpha = 0.45f),
                                        0.38f to TvCinemaInk.copy(alpha = 0.52f),
                                        0.78f to TvCinemaSurface.copy(alpha = 0.92f),
                                        1.0f to TvCinemaSurface,
                                    ),
                                ),
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(Spacing.lg)
                                .clip(RoundedCornerShape(percent = 50))
                                .background(TvCinemaInk.copy(alpha = 0.65f))
                                .border(1.dp, TvCinemaStrokeMed, RoundedCornerShape(percent = 50))
                                .tvClickable(focusScale = 1.05f, onClick = onBack)
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = "‹ Kembali",
                                style = EditorialType.caption.copy(fontWeight = FontWeight.SemiBold),
                                color = TvFocusWhite,
                            )
                        }

                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .padding(horizontal = Spacing.lg, vertical = Spacing.md),
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(108.dp)
                                    .aspectRatio(2f / 3f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(TvCinemaCard)
                                    .border(1.dp, TvCinemaStrokeMed, RoundedCornerShape(12.dp)),
                            ) {
                                NetworkImage(
                                    url = info.movie.posterUrl,
                                    modifier = Modifier.fillMaxSize(),
                                    contentDescription = info.movie.title,
                                )
                            }
                            Spacer(Modifier.width(Spacing.md))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = info.movie.title,
                                    style = EditorialType.headlineMd.copy(fontWeight = FontWeight.ExtraBold),
                                    color = TvFocusWhite,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(Spacing.xs))
                                val metaLine = listOfNotNull(
                                    movie.year,
                                    extras?.resources?.size?.takeIf { it > 1 }?.let { "$it server" },
                                    if (episodeCount > 0) "S$activeSeason · $episodeCount eps" else null,
                                ).joinToString(" · ")
                                if (metaLine.isNotBlank()) {
                                    Text(
                                        text = metaLine,
                                        style = EditorialType.caption,
                                        color = TvCinemaMuted,
                                    )
                                }
                                if (!editorial.isEmpty) {
                                    Spacer(Modifier.height(Spacing.xs))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        editorial.rating?.let { DetailMetaChip("★ $it", highlight = true) }
                                        editorial.duration?.let { DetailMetaChip(it) }
                                        editorial.country?.let { DetailMetaChip(it) }
                                        editorial.genres.take(4).forEach { DetailMetaChip(it) }
                                    }
                                }
                            }
                        }
                    }

                    Column(Modifier.padding(horizontal = Spacing.lg)) {
                        Spacer(Modifier.height(Spacing.sm))

                        // Prominent white Play / Lanjutkan CTA
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(TvFocusWhite)
                                .clickable(enabled = !resolvingPlay) { play(activeSeason, selectedEpisode) },
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (!resolvingPlay) {
                                PlayMark(Modifier.size(14.dp), tint = Ink)
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(
                                text = when {
                                    resolvingPlay -> "Memuat stream…"
                                    isSeries && hasResumeProgress -> "Lanjutkan S${activeSeason}E$selectedEpisode"
                                    isSeries -> "Putar S${activeSeason}E$selectedEpisode"
                                    hasResumeProgress -> "Lanjutkan"
                                    else -> "Putar"
                                },
                                style = EditorialType.button.copy(fontWeight = FontWeight.Bold),
                                color = Ink,
                            )
                        }

                        Spacer(Modifier.height(Spacing.sm))

                        // Secondary frosted action row: Watchlist + Download
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (watchlistSaved) TvCinemaCrimsonSoft else TvCinemaGlassLight)
                                    .border(
                                        1.dp,
                                        if (watchlistSaved) TvCinemaCrimson.copy(alpha = 0.6f) else TvCinemaStrokeMed,
                                        RoundedCornerShape(10.dp),
                                    )
                                    .clickable(enabled = !watchlistBusy) { toggleWatchlist() },
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = when {
                                        watchlistBusy -> "Memproses…"
                                        watchlistSaved -> "✓ Tersimpan"
                                        else -> "+ Daftar"
                                    },
                                    style = EditorialType.caption.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (watchlistSaved) TvCinemaCrimson else TvFocusWhite,
                                    maxLines = 1,
                                )
                            }

                            val downloadLabel = when {
                                resolvingDownload -> "Menyiapkan…"
                                currentJob?.status == DownloadStatus.Running -> "Unduh ${(currentJob.progress * 100).toInt()}%"
                                currentJob?.status == DownloadStatus.Failed -> "Ulangi unduh"
                                downloaded -> "✓ Offline"
                                else -> "Download"
                            }
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(TvCinemaGlassLight)
                                    .border(1.dp, TvCinemaStrokeMed, RoundedCornerShape(10.dp))
                                    .clickable(enabled = currentJob?.status != DownloadStatus.Running && !resolvingDownload) {
                                        downloadSeason = activeSeason
                                        downloadEpisode = selectedEpisode
                                        downloadSubjectId = activeSubjectId
                                        downloadResourceId = activeResourceId
                                        downloadSeasons = seasons
                                        showDownloadSheet = true
                                        loadDownloadOptions(downloadSeason, downloadEpisode, downloadSubjectId, downloadResourceId)
                                    },
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = downloadLabel,
                                    style = EditorialType.caption.copy(fontWeight = FontWeight.SemiBold),
                                    color = TvFocusWhite,
                                    maxLines = 1,
                                )
                            }
                        }

                        val watchlistNote = watchlistMessage
                            ?: if (!SharedBackendClient.isLoggedIn) "Masuk dulu di Profile untuk simpan daftar" else null
                        watchlistNote?.let { note ->
                            Spacer(Modifier.height(Spacing.xs))
                            Text(
                                text = note,
                                style = EditorialType.caption,
                                color = TvCinemaMuted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        // Prominent playback error right below CTAs so users see it immediately
                        playError?.let { message ->
                            Spacer(Modifier.height(Spacing.sm))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(TvCinemaCrimsonSoft)
                                    .border(1.dp, TvCinemaCrimson.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                                    .padding(horizontal = Spacing.md, vertical = Spacing.sm),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(Modifier.size(7.dp).background(TvCinemaCrimson, CircleShape))
                                Spacer(Modifier.width(Spacing.sm))
                                Text(
                                    text = message,
                                    style = EditorialType.caption,
                                    color = TvFocusWhite,
                                )
                            }
                        }

                        currentJob?.let { job ->
                            Spacer(Modifier.height(Spacing.xs))
                            Text(
                                text = when (job.status) {
                                    DownloadStatus.Running ->
                                        "Mengunduh ${(job.progress * 100).toInt()}% · ${formatBytes(job.bytesReceived)}"
                                    DownloadStatus.Queued -> "Download dalam antrean…"
                                    DownloadStatus.Paused ->
                                        "Download dijeda · ${(job.progress * 100).toInt()}%"
                                    DownloadStatus.Failed -> "Download gagal: ${job.error ?: "coba lagi"}"
                                    DownloadStatus.Completed -> "Download selesai ✓"
                                },
                                style = EditorialType.caption,
                                color = if (job.status == DownloadStatus.Failed) LiveRed else TvCinemaMuted,
                            )
                        }

                        if (showDownloadSheet) {
                            Spacer(Modifier.height(Spacing.lg))
                            val sheetShape = RoundedCornerShape(14.dp)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(sheetShape)
                                    .background(TvCinemaCard)
                                    .border(1.dp, TvCinemaStroke, sheetShape)
                                    .padding(Spacing.md),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    DetailSectionHeading("Download")
                                    Spacer(Modifier.weight(1f))
                                    Text(
                                        text = "✕",
                                        style = EditorialType.bodySm,
                                        color = TvCinemaMuted,
                                        modifier = Modifier
                                            .tvClickable(focusScale = 1.08f) { showDownloadSheet = false }
                                            .padding(Spacing.xs),
                                    )
                                }
                                Spacer(Modifier.height(Spacing.sm))
                                Text(
                                    text = if (isSeries) {
                                        "${movie.title} · S${downloadSeason}E$downloadEpisode"
                                    } else {
                                        movie.title
                                    },
                                    style = EditorialType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                                    color = TvFocusWhite,
                                )

                                if (downloadSeasons.size > 1) {
                                    PickerLabel("Season")
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                                        items(downloadSeasons, key = { it.se }) { season ->
                                            ChoicePill("S${season.se}", selected = season.se == downloadSeason) {
                                                downloadSeason = season.se
                                                downloadEpisode = 1
                                                loadDownloadOptions(downloadSeason, downloadEpisode, downloadSubjectId, downloadResourceId)
                                            }
                                        }
                                    }
                                }
                                val downloadEpisodeCount = episodeCountFor(downloadSeasons, downloadSeason)
                                if (downloadEpisodeCount > 0) {
                                    PickerLabel("Episode · $downloadEpisodeCount")
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                                        items((1..downloadEpisodeCount.coerceAtMost(100)).toList(), key = { it }) { episode ->
                                            ChoicePill("E$episode", selected = episode == downloadEpisode) {
                                                downloadEpisode = episode
                                                loadDownloadOptions(downloadSeason, downloadEpisode, downloadSubjectId, downloadResourceId)
                                            }
                                        }
                                    }
                                    if (downloadEpisodeCount > 100) {
                                        Text(
                                            text = "Menampilkan 100 dari $downloadEpisodeCount episode.",
                                            style = EditorialType.caption,
                                            color = TvCinemaMuted,
                                        )
                                    }
                                }
                                if (dubChoices.size > 1) {
                                    PickerLabel("Audio")
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                                        items(dubChoices, key = { it.subjectId }) { dub ->
                                            ChoicePill(dub.label, selected = dub.subjectId == downloadSubjectId) {
                                                downloadSubjectId = dub.subjectId
                                                downloadResourceId = null
                                                loadDownloadOptions(downloadSeason, downloadEpisode, dub.subjectId, null)
                                            }
                                        }
                                    }
                                }

                                val options = downloadOptions
                                val choices = options?.let { downloadChoices(it) } ?: emptyList()
                                val selected = choices.getOrNull(downloadIndex)

                                when {
                                    resolvingDownload -> {
                                        Spacer(Modifier.height(Spacing.md))
                                        Text("Memuat pilihan…", style = EditorialType.caption, color = TvCinemaMuted)
                                    }
                                    options == null -> {
                                        Spacer(Modifier.height(Spacing.md))
                                        Text(
                                            text = "Tidak ada sumber download untuk pilihan ini.",
                                            style = EditorialType.caption,
                                            color = TvCinemaMuted,
                                        )
                                        Spacer(Modifier.height(Spacing.sm))
                                        DarkPill("Coba lagi") {
                                            loadDownloadOptions(downloadSeason, downloadEpisode, downloadSubjectId, downloadResourceId)
                                        }
                                    }
                                    else -> {
                                        if (choices.isNotEmpty()) {
                                            PickerLabel("Resolusi · ${choices.size} opsi")
                                            LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                                                itemsIndexed(choices) { index, option ->
                                                    ChoicePill(
                                                        text = option.label + if (option.sizeBytes > 0) " · ${formatBytes(option.sizeBytes)}" else "",
                                                        selected = index == downloadIndex,
                                                    ) { downloadIndex = index }
                                                }
                                            }
                                        }

                                        if (downloadSubtitles.isNotEmpty()) {
                                            PickerLabel("Subtitle")
                                            LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                                                item {
                                                    ChoicePill("None", selected = downloadSubtitle == null) {
                                                        downloadSubtitle = null
                                                    }
                                                }
                                                items(downloadSubtitles, key = { it.url }) { subtitle ->
                                                    ChoicePill(subtitle.label, selected = downloadSubtitle?.url == subtitle.url) {
                                                        downloadSubtitle = subtitle
                                                    }
                                                }
                                            }
                                        }

                                        Spacer(Modifier.height(Spacing.md))
                                        val speed = currentJob?.speedBytesPerSec?.takeIf { it > 0 } ?: DEFAULT_DOWNLOAD_SPEED
                                        Text(
                                            text = when {
                                                selected == null && options.streams.any { it.isAdaptive } ->
                                                    "HLS belum bisa di-download. Pilih server atau audio lain yang menyediakan MP4."
                                                selected == null -> "Tidak ada sumber download."
                                                selected.sizeBytes > 0 ->
                                                    "Ukuran ${formatBytes(selected.sizeBytes)} · estimasi ± ${formatEta(selected.sizeBytes / speed)} " +
                                                        "(@ ${formatBytes(speed)}/s)"
                                                else -> "Ukuran tidak diketahui · estimasi mengikuti kecepatan jaringan"
                                            },
                                            style = EditorialType.caption,
                                            color = TvCinemaMuted,
                                        )
                                        if (freeSpaceBytes > 0) {
                                            Spacer(Modifier.height(Spacing.xs))
                                            val needed = selected?.sizeBytes ?: 0L
                                            val insufficient = needed > 0 && needed > freeSpaceBytes
                                            Text(
                                                text = buildString {
                                                    append("Sisa storage: ${formatBytes(freeSpaceBytes)}")
                                                    if (needed > 0) append(" · butuh ${formatBytes(needed)}")
                                                },
                                                style = EditorialType.caption,
                                                color = if (insufficient) LiveRed else TvCinemaMuted,
                                            )
                                        }

                                        downloadError?.let { message ->
                                            Spacer(Modifier.height(Spacing.xs))
                                            Text(message, style = EditorialType.caption, color = LiveRed)
                                        }

                                        val job = currentJob
                                        if (job != null) {
                                            Spacer(Modifier.height(Spacing.md))
                                            Text(
                                                text = downloadJobLine(job),
                                                style = EditorialType.caption,
                                                color = when (job.status) {
                                                    DownloadStatus.Failed -> LiveRed
                                                    DownloadStatus.Completed -> TvFocusWhite
                                                    else -> TvCinemaMuted
                                                },
                                            )
                                            if (job.status == DownloadStatus.Running || job.status == DownloadStatus.Paused) {
                                                Spacer(Modifier.height(Spacing.xs))
                                                Box(Modifier.fillMaxWidth().height(3.dp).background(TvCinemaStroke)) {
                                                    Box(
                                                        Modifier
                                                            .fillMaxWidth(job.progress.coerceIn(0f, 1f))
                                                            .height(3.dp)
                                                            .background(TvCinemaCrimson),
                                                    )
                                                }
                                            }
                                        } else if (downloaded) {
                                            Spacer(Modifier.height(Spacing.md))
                                            Text(
                                                text = "Tersimpan offline ✓" +
                                                    if (savedEntries.size > 1) " · ${savedEntries.size} file" else "",
                                                style = EditorialType.caption,
                                                color = TvFocusWhite,
                                            )
                                        }

                                        Spacer(Modifier.height(Spacing.md))
                                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                                            if (job != null && job.status == DownloadStatus.Running) {
                                                DarkPill("Jeda") { DownloadStore.pause(job) }
                                            } else if (job != null && (job.status == DownloadStatus.Paused || job.status == DownloadStatus.Failed)) {
                                                DarkPill("Lanjutkan") { DownloadStore.resume(job) }
                                            } else {
                                                DarkPill("Download") {
                                                    val target = choices.getOrNull(downloadIndex) ?: return@DarkPill
                                                    if (freeSpaceBytes > 0 && target.sizeBytes > freeSpaceBytes) {
                                                        downloadError = "Storage tidak cukup untuk ukuran ini."
                                                        return@DarkPill
                                                    }
                                                    downloadError = null
                                                    val title = if (isSeries) {
                                                        "${movie.title} S${downloadSeason}E$downloadEpisode"
                                                    } else {
                                                        movie.title
                                                    }
                                                    downloadJob = DownloadStore.start(
                                                        title = title,
                                                        url = target.url,
                                                        headers = mediaHeaders(target.cookie, target.url),
                                                        key = "$downloadSubjectId-S${downloadSeason}E$downloadEpisode",
                                                        subtitleUrl = downloadSubtitle?.url,
                                                        preferredHeight = target.preferredHeight,
                                                    )
                                                }
                                            }
                                            if (job != null) {
                                                DarkPill("Lihat Downloads") { onGoDownloads() }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (info.description.isNotBlank()) {
                            Spacer(Modifier.height(Spacing.lg))
                            DetailSectionHeading("Sinopsis")
                            Spacer(Modifier.height(Spacing.xs))
                            Text(
                                text = info.description,
                                style = EditorialType.bodySm,
                                color = TvCinemaMuted,
                                maxLines = 10,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if (dubChoices.size > 1) {
                            Spacer(Modifier.height(Spacing.lg))
                            DetailSectionHeading("Audio")
                            Spacer(Modifier.height(Spacing.sm))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                                items(dubChoices, key = { it.subjectId }) { dub ->
                                    ChoicePill(dub.label, selected = dub.subjectId == activeSubjectId) {
                                        if (dub.subjectId != activeSubjectId) {
                                            activeSubjectId = dub.subjectId
                                            activeResourceId = null
                                            activeSeason = 1
                                            selectedEpisode = 1
                                            episodePage = 0
                                        }
                                    }
                                }
                            }
                        }

                        val resources = extras?.resources ?: emptyList()
                        if (resources.size > 1) {
                            Spacer(Modifier.height(Spacing.lg))
                            DetailSectionHeading("Server")
                            Spacer(Modifier.height(Spacing.sm))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                                items(resources, key = { it.resourceId }) { res ->
                                    ChoicePill(res.name, selected = res.resourceId == activeResourceId) {
                                        if (res.resourceId != activeResourceId) {
                                            activeResourceId = res.resourceId
                                            reload++
                                        }
                                    }
                                }
                            }
                        }

                        if (movie.provider == Provider.MovieBox && seasons.isNotEmpty()) {
                            if (seasons.size > 1) {
                                Spacer(Modifier.height(Spacing.lg))
                                DetailSectionHeading("Season")
                                Spacer(Modifier.height(Spacing.sm))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                                    items(seasons, key = { it.se }) { season ->
                                        ChoicePill("Season ${season.se}", selected = season.se == activeSeason) {
                                            if (season.se != activeSeason) {
                                                activeSeason = season.se
                                                selectedEpisode = 1
                                                episodePage = 0
                                            }
                                        }
                                    }
                                }
                            }
                            if (episodeCount > 0) {
                                val pageSize = 50
                                val pageCount = ((episodeCount + pageSize - 1) / pageSize).coerceAtLeast(1)
                                val page = episodePage.coerceIn(0, pageCount - 1)
                                val firstEp = page * pageSize + 1
                                val lastEp = (firstEp + pageSize - 1).coerceAtMost(episodeCount)
                                Spacer(Modifier.height(Spacing.lg))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    DetailSectionHeading("Episode · S$activeSeason")
                                    Spacer(Modifier.width(Spacing.sm))
                                    Text(
                                        text = "$episodeCount eps · dipilih E$selectedEpisode",
                                        style = EditorialType.caption,
                                        color = TvCinemaMuted,
                                    )
                                }
                                Spacer(Modifier.height(Spacing.md))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                                ) {
                                    (firstEp..lastEp).forEach { ep ->
                                        val isSelected = ep == selectedEpisode
                                        val isBusy = resolvingPlay && resolvingEpisode == ep
                                        val epProgress = watchedProgress[ep] ?: 0f
                                        val chipShape = RoundedCornerShape(10.dp)
                                        Column(
                                            modifier = Modifier
                                                .width(64.dp)
                                                .clip(chipShape)
                                                .background(
                                                    when {
                                                        isSelected -> TvFocusWhite
                                                        epProgress > 0.01f -> TvCinemaCardRaised
                                                        else -> TvCinemaCard
                                                    },
                                                )
                                                .border(
                                                    1.dp,
                                                    if (isSelected) TvFocusWhite else TvCinemaStroke,
                                                    chipShape,
                                                )
                                                .clickable(enabled = !resolvingPlay) {
                                                    selectedEpisode = ep
                                                    play(activeSeason, ep)
                                                },
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            Box(
                                                modifier = Modifier.height(38.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = if (isBusy) "…" else "E$ep",
                                                    style = EditorialType.caption.copy(fontWeight = FontWeight.Bold),
                                                    color = if (isSelected) Ink else TvFocusWhite,
                                                )
                                            }
                                            if (epProgress > 0.01f) {
                                                Box(Modifier.fillMaxWidth().height(3.dp).background(TvCinemaStroke)) {
                                                    Box(
                                                        Modifier
                                                            .fillMaxWidth(epProgress.coerceIn(0.05f, 1f))
                                                            .height(3.dp)
                                                            .background(TvCinemaCrimson),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                if (pageCount > 1) {
                                    Spacer(Modifier.height(Spacing.md))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        ChoicePill("‹", selected = false) {
                                            episodePage = (page - 1).coerceAtLeast(0)
                                        }
                                        Spacer(Modifier.width(Spacing.sm))
                                        Text(
                                            text = "E$firstEp–E$lastEp dari $episodeCount",
                                            style = EditorialType.caption,
                                            color = TvCinemaMuted,
                                        )
                                        Spacer(Modifier.weight(1f))
                                        ChoicePill("›", selected = false) {
                                            episodePage = (page + 1).coerceAtMost(pageCount - 1)
                                        }
                                    }
                                }
                            }
                        }

                        if (related.isNotEmpty()) {
                            Spacer(Modifier.height(Spacing.xl))
                            DetailSectionHeading("Serupa")
                            Spacer(Modifier.height(Spacing.md))
                        }
                    }

                    if (related.isNotEmpty()) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                            contentPadding = PaddingValues(horizontal = Spacing.lg),
                        ) {
                            items(related, key = { "${it.provider}:${it.id}" }) { item ->
                                PosterCard(
                                    title = item.title,
                                    meta = item.year ?: "",
                                    posterUrl = item.posterUrl,
                                    onClick = { onOpen(item) },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(Spacing.xxl))
                }
            }
        }
    }
}

@Composable
private fun DetailTopBackBar(onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "‹ Kembali",
            style = EditorialType.bodySm.copy(fontWeight = FontWeight.SemiBold),
            color = TvFocusWhite,
            modifier = Modifier.tvClickable(focusScale = 1.04f, onClick = onBack),
        )
    }
}

@Composable
private fun DetailSectionHeading(title: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .width(3.dp)
                .height(16.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(TvCinemaCrimson),
        )
        Spacer(Modifier.width(Spacing.sm))
        Text(
            text = title,
            style = EditorialType.headlineSm.copy(fontWeight = FontWeight.Bold),
            color = TvFocusWhite,
        )
    }
}

@Composable
private fun DetailMetaChip(text: String, highlight: Boolean = false) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (highlight) TvCinemaCrimsonSoft else TvCinemaGlassLight)
            .border(
                1.dp,
                if (highlight) TvCinemaCrimson.copy(alpha = 0.5f) else TvCinemaStroke,
                RoundedCornerShape(6.dp),
            )
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            style = EditorialType.caption.copy(
                fontWeight = if (highlight) FontWeight.Bold else FontWeight.Medium,
                fontSize = 11.sp,
            ),
            color = if (highlight) TvCinemaCrimson else TvFocusWhite,
        )
    }
}

/** Streams resolved for one season/episode, with the mirror fallback kept for downloads. */
private data class ResolvedMedia(
    val url: String,
    val cookie: String,
    val streams: List<PlayStream>,
    val mirror: ResourceItem?,
    val subtitleStreamIds: List<String> = emptyList(),
)

private data class DownloadOption(
    val label: String,
    val url: String,
    val cookie: String,
    val sizeBytes: Long,
    val preferredHeight: Int = 0,
)

private fun episodeCountFor(seasons: List<MovieBoxSeason>, season: Int): Int =
    seasons.firstOrNull { it.se == season }?.maxEp ?: 0

/** Small uppercase label above a picker row inside the download sheet. */
@Composable
private fun PickerLabel(text: String) {
    Spacer(Modifier.height(Spacing.md))
    Text(text.uppercase(), style = EditorialType.labelBlack, color = TvCinemaMuted)
    Spacer(Modifier.height(Spacing.xs))
}

private fun downloadChoices(media: ResolvedMedia): List<DownloadOption> {
    // Highest resolution first (a download is not bound to AVPlayer's codec limits).
    val progressive = media.streams.filterNot { it.isAdaptive }
        .sortedWith(
            compareByDescending<PlayStream> { it.resolution }
                .thenByDescending { if (it.isH264) 1 else 0 },
        )
        .map { stream ->
            DownloadOption(
                label = stream.label + if (!stream.isH264 && stream.codecName.isNotBlank()) {
                    " ${stream.codecName.uppercase()}"
                } else {
                    ""
                },
                url = stream.url,
                cookie = stream.signCookie,
                sizeBytes = stream.size.toLongOrNull() ?: 0L,
            )
        }
    // Adaptive HLS downloads the best variant the playlist offers.
    val adaptive = media.streams.filter { it.isAdaptive }.map { stream ->
        DownloadOption("HLS · terbaik", stream.url, stream.signCookie, 0L)
    }
    if (progressive.isNotEmpty() || adaptive.isNotEmpty()) return progressive + adaptive
    val mirror = media.mirror ?: return emptyList()
    return listOf(DownloadOption("Mirror", mirror.playUrl, mirror.signCookie, 0L))
}

/** Assumed throughput for the size estimate when no download is running yet. */
private const val DEFAULT_DOWNLOAD_SPEED = 2_500_000L

/** One-line progress/result summary for the download panel. */
private fun downloadJobLine(job: DownloadJob): String {
    val percent = (job.progress * 100).toInt().coerceIn(0, 100)
    return when (job.status) {
        DownloadStatus.Running -> buildString {
            append("Mengunduh $percent%")
            if (job.totalBytes > 0) {
                append(" · ${formatBytes(job.bytesReceived)} / ${formatBytes(job.totalBytes)}")
            } else if (job.bytesReceived > 0) {
                append(" · ${formatBytes(job.bytesReceived)}")
            }
            if (job.speedBytesPerSec > 0) append(" · ${formatBytes(job.speedBytesPerSec)}/s")
            if (job.etaSeconds >= 0) append(" · ± ${formatEta(job.etaSeconds)}")
        }
        DownloadStatus.Queued -> "Dalam antrean…"
        DownloadStatus.Paused -> "Dijeda · $percent% · ${formatBytes(job.bytesReceived)}"
        DownloadStatus.Failed -> "Gagal: ${job.error ?: "Download gagal"}"
        DownloadStatus.Completed -> "Selesai ✓ · ${formatBytes(job.bytesReceived)}"
    }
}

/**
 * Editorial metadata from the detail payload. The typed extras model does not
 * expose these fields, so they are read from the same raw JSON with the key
 * aliases the BFF has used across versions.
 */
internal data class EditorialMeta(
    val rating: String? = null,
    val duration: String? = null,
    val country: String? = null,
    val genres: List<String> = emptyList(),
) {
    val isEmpty: Boolean
        get() = rating == null && duration == null && country == null && genres.isEmpty()
}

private fun parseEditorialMeta(raw: String): EditorialMeta {
    val root = runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
        ?: return EditorialMeta()
    val data = root["data"] as? JsonObject ?: root

    fun scalar(element: JsonElement?): String? = when (element) {
        is JsonPrimitive -> element.content.trim().takeIf { it.isNotEmpty() && !it.equals("null", true) }
        is JsonObject -> sequenceOf("value", "text", "name", "title")
            .mapNotNull { key -> scalar(element[key]) }
            .firstOrNull()
        is JsonArray -> element.firstNotNullOfOrNull { scalar(it) }
        else -> null
    }

    fun first(vararg keys: String): String? =
        keys.firstNotNullOfOrNull { key -> scalar(data[key]) }

    fun strings(element: JsonElement?): List<String> = when (element) {
        is JsonArray -> element.flatMap { strings(it) }
        is JsonPrimitive -> element.content
            .split(',', '/', '|')
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals("null", true) }
        is JsonObject -> strings(element["name"] ?: element["title"] ?: element["text"])
        else -> emptyList()
    }

    val rating = first("imdbRatingValue", "imdbRate", "starRating", "score", "rating")
        ?.takeUnless { it == "0" || it == "0.0" }
    val duration = first("duration", "runtime", "minute", "durationMinutes")?.let(::normalizeDuration)
    val country = first("countryName", "country", "area", "region", "productionCountry")
    val genres = (
        strings(data["genres"]) + strings(data["genre"]) + strings(data["cats"]) + strings(data["category"])
        ).distinctBy { it.lowercase() }.take(6)
    return EditorialMeta(rating = rating, duration = duration, country = country, genres = genres)
}

/** "5400" seconds or "120" minutes both become a readable runtime. */
private fun normalizeDuration(value: String): String {
    val number = value.toDoubleOrNull() ?: return value
    if (number <= 0) return value
    // Values above ten hours can only be seconds; below that they are minutes.
    val minutes = if (number > 600) (number / 60.0).toInt() else number.toInt()
    return when {
        minutes <= 0 -> value
        minutes >= 60 -> {
            val hours = minutes / 60
            val rest = minutes % 60
            if (rest > 0) "${hours}j ${rest}m" else "${hours}j"
        }
        else -> "${minutes}m"
    }
}
