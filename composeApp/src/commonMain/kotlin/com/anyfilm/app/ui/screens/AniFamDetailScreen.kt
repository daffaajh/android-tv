package com.anyfilm.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import com.anyfilm.app.ui.tv.TvAniFamDetailContent
import com.anyfilm.app.ui.tv.isTvUi
import com.anyfilm.app.ui.tv.tvClickable
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.anyfilm.app.data.AppStorage
import com.anyfilm.app.data.Movie
import com.anyfilm.app.data.PlaybackRequest
import com.anyfilm.app.data.PlaybackSubtitle
import com.anyfilm.app.data.Provider
import com.anyfilm.app.data.WatchEntry
import com.anyfilm.app.data.WatchHistory
import com.anyfilm.app.data.backend.SharedBackendClient
import com.anyfilm.app.data.provider.AniFamEpisode
import com.anyfilm.app.data.provider.AniFamInfo
import com.anyfilm.app.data.provider.AniFamRelated
import com.anyfilm.app.data.provider.SharedAniFamClient
import com.anyfilm.app.theme.EditorialType
import com.anyfilm.app.theme.Ink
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
import com.anyfilm.app.ui.components.ErrorBlock
import com.anyfilm.app.ui.components.friendlyErrorMessage
import com.anyfilm.app.ui.components.LoadingBlock
import com.anyfilm.app.ui.components.NetworkImage
import com.anyfilm.app.ui.components.PlayMark
import com.anyfilm.app.ui.components.PosterCard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Per-anime key for the last sub/dub choice. */
private fun aniFamTrackKey(animeId: String): String = "anifam_track_$animeId"

private fun savedAniFamTrack(animeId: String): String =
    AppStorage.getString(aniFamTrackKey(animeId))
        ?.takeIf { it == "sub" || it == "dub" }
        ?: "sub"

/**
 * AniFam anime detail: track (sub/dub) + titled episode list, last-track memory,
 * local continue-watching and related/recommended rows. Self-contained.
 */
@Composable
fun AniFamDetailScreen(
    movie: Movie,
    onBack: () -> Unit,
    onPlay: (PlaybackRequest) -> Unit,
    modifier: Modifier = Modifier,
) {
    // The screen can open a related title without leaving the detail route.
    var activeMovie by remember(movie.id) { mutableStateOf(movie) }
    var backStack by remember(movie.id) { mutableStateOf<List<Movie>>(emptyList()) }
    var info by remember(activeMovie.id) { mutableStateOf<AniFamInfo?>(null) }
    var episodes by remember(activeMovie.id) { mutableStateOf<List<AniFamEpisode>>(emptyList()) }
    var track by remember(activeMovie.id) { mutableStateOf(savedAniFamTrack(activeMovie.id)) }
    var loading by remember(activeMovie.id) { mutableStateOf(true) }
    var error by remember(activeMovie.id) { mutableStateOf<String?>(null) }
    var reload by remember(activeMovie.id) { mutableStateOf(0) }
    var playError by remember(activeMovie.id) { mutableStateOf<String?>(null) }
    var selectedEpisode by remember(activeMovie.id) { mutableStateOf(1) }
    var busyEpisode by remember(activeMovie.id) { mutableStateOf<Int?>(null) }
    var watchlistSaved by remember(activeMovie.id) { mutableStateOf(false) }
    var watchlistBusy by remember(activeMovie.id) { mutableStateOf(false) }
    var watchlistMessage by remember(activeMovie.id) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    fun selectTrack(value: String) {
        track = value
        AppStorage.putString(aniFamTrackKey(activeMovie.id), value)
    }

    fun resetScroll() {
        scope.launch { runCatching { listState.scrollToItem(0) } }
    }

    fun goBack() {
        val previous = backStack.lastOrNull()
        if (previous == null) {
            onBack()
        } else {
            backStack = backStack.dropLast(1)
            activeMovie = previous
            resetScroll()
        }
    }

    fun openRelated(item: AniFamRelated) {
        val target = item.asMovie()
        if (target.id == activeMovie.id) return
        backStack = backStack + activeMovie
        activeMovie = target
        resetScroll()
    }

    LaunchedEffect(activeMovie.id, reload) {
        loading = true
        error = null
        playError = null
        info = null
        episodes = emptyList()
        try {
            val id = activeMovie.id.toIntOrNull() ?: error("ID AniFam tidak valid")
            val detail = SharedAniFamClient.detail(id) ?: error("Detail AniFam tidak ditemukan")
            val list = SharedAniFamClient.episodes(id).sortedBy { it.number }
            info = detail
            episodes = list
            selectedEpisode = list.firstOrNull()?.number ?: 1
            // Keep the remembered track only while the title still provides it.
            if (track == "dub" && detail.dubCount == 0) selectTrack("sub")
            if (track == "sub" && detail.subCount == 0 && detail.dubCount > 0) selectTrack("dub")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            error = e.message ?: "Network error"
        }
        loading = false
    }

    // Initial bookmark label for the title currently open (also when it changes via Related).
    LaunchedEffect(activeMovie.id) {
        if (!SharedBackendClient.isLoggedIn) return@LaunchedEffect
        val targetId = activeMovie.id
        try {
            val (watchlist, _) = SharedBackendClient.getLibrary()
            watchlistSaved = watchlist.any { it.id == targetId }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Keep the "Simpan" label; the toggle itself reports real errors.
        }
    }

    fun toggleWatchlist() {
        if (watchlistBusy) return
        if (!SharedBackendClient.isLoggedIn) {
            watchlistMessage = "Masuk dulu di Profile"
            return
        }
        val target = activeMovie
        scope.launch {
            watchlistBusy = true
            watchlistMessage = null
            try {
                val ok = if (watchlistSaved) {
                    SharedBackendClient.removeWatchlist(target.id)
                } else {
                    SharedBackendClient.putWatchlist(
                        id = target.id,
                        title = target.title,
                        posterUrl = target.posterUrl,
                        provider = target.provider.name,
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

    fun playEpisode(episode: AniFamEpisode) {
        val useTrack = when {
            track == "dub" && episode.hasDub -> "dub"
            track == "sub" && episode.hasSub -> "sub"
            episode.hasSub -> "sub"
            episode.hasDub -> "dub"
            else -> track
        }
        if (useTrack != track) selectTrack(useTrack)
        selectedEpisode = episode.number
        val targetMovie = activeMovie
        val episodeNumbers = episodes.map { it.number }
        val episodeIds = episodes.associate { it.number to it.id }
        scope.launch {
            busyEpisode = episode.number
            playError = null
            try {
                val play = SharedAniFamClient.play(episode.id, useTrack)
                    ?: error("Stream tidak tersedia untuk E${episode.number}")
                val source = play.sources.firstOrNull { it.url.isNotBlank() }
                    ?: error("Server tidak memberi stream")
                if (activeMovie.id != targetMovie.id || busyEpisode != episode.number) return@launch
                onPlay(
                    PlaybackRequest(
                        title = "${targetMovie.title} · E${episode.number}",
                        streamUrl = source.url,
                        provider = Provider.AniFam,
                        subjectId = targetMovie.id,
                        se = 1,
                        ep = episode.number,
                        isSeries = true,
                        cookie = source.headers.entries.joinToString("; ") { "${it.key}=${it.value}" },
                        posterUrl = targetMovie.posterUrl,
                        initialSubtitles = source.subtitles.map { PlaybackSubtitle(it.label, it.url) },
                        introStartSec = source.skipIntro?.first,
                        introEndSec = source.skipIntro?.second,
                        episodeNumbers = episodeNumbers,
                        aniFamEpisodeIds = episodeIds,
                        aniFamTrack = useTrack,
                    ),
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                if (busyEpisode == episode.number) playError = e.message ?: "Gagal memutar episode"
            } finally {
                if (busyEpisode == episode.number) busyEpisode = null
            }
        }
    }

    val lastWatched: WatchEntry? = WatchHistory.entries
        .filter { it.subjectId == activeMovie.id || it.key.startsWith("${activeMovie.id}:") }
        .maxByOrNull { it.updatedAt }
    val continueEpisode = lastWatched?.let { entry ->
        episodes.firstOrNull { it.number == entry.ep }
            ?: episodes.minByOrNull { abs(it.number - entry.ep) }
    }

    // TV: 10-foot detail page (hero, seasonless episode rail, sub/dub pills,
    // continue-watching shortcut, related rail). Phone layout below is untouched.
    if (isTvUi()) {
        val detail = info
        val tvRelated = detail?.let { d ->
            (d.related + d.recommended).distinctBy { it.id }.filter { it.id != d.id }
        }.orEmpty()
        val continueItem = continueEpisode
        TvAniFamDetailContent(
            movie = activeMovie,
            info = detail,
            episodes = episodes,
            track = track,
            selectedEpisode = selectedEpisode,
            busyEpisode = busyEpisode,
            continueEpisodeNumber = continueItem?.number,
            continueNote = lastWatched?.let { entry ->
                buildString {
                    append("Terakhir ditonton: E${entry.ep}")
                    if (entry.positionMs > 0) {
                        append(" · ${entry.positionLabel} · ${(entry.progress * 100).toInt()}% ditonton")
                    }
                }
            },
            loading = loading,
            error = error,
            playError = playError,
            related = tvRelated,
            watchlistSaved = watchlistSaved,
            watchlistBusy = watchlistBusy,
            watchlistNote = watchlistMessage
                ?: if (!SharedBackendClient.isLoggedIn) "Masuk dulu di Profile" else null,
            onSelectTrack = { value -> if (value != track) selectTrack(value) },
            onPlaySelected = {
                (episodes.firstOrNull { it.number == selectedEpisode } ?: episodes.firstOrNull())
                    ?.let { playEpisode(it) }
            },
            onPlayEpisode = { number ->
                episodes.firstOrNull { it.number == number }?.let { playEpisode(it) }
            },
            onContinue = { continueItem?.let { playEpisode(it) } },
            onOpenRelated = { item -> openRelated(item) },
            onToggleWatchlist = { toggleWatchlist() },
            onBack = { goBack() },
            onRetry = { reload++ },
            modifier = modifier,
        )
        return
    }

    val episodeProgress = remember(WatchHistory.entries, activeMovie.id) {
        WatchHistory.entries
            .filter { it.subjectId == activeMovie.id || it.key.startsWith("${activeMovie.id}:") }
            .associate { it.ep to it.progress }
    }

    Box(
        modifier
            .fillMaxSize()
            .background(TvCinemaSurface),
    ) {
        when {
            loading -> Column(Modifier.fillMaxSize()) {
                AniFamTopBackBar(onBack = { goBack() })
                LoadingBlock()
            }
            error != null -> Column(Modifier.fillMaxSize()) {
                AniFamTopBackBar(onBack = { goBack() })
                ErrorBlock(error!!) { reload++ }
            }
            info == null -> Column(Modifier.fillMaxSize()) {
                AniFamTopBackBar(onBack = { goBack() })
                LoadingBlock(label = "No details")
            }
            else -> {
                val detail = info!!
                val related = (detail.related + detail.recommended)
                    .distinctBy { it.id }
                    .filter { it.id != detail.id }
                val primaryEpisode = continueEpisode
                    ?: episodes.firstOrNull { it.number == selectedEpisode }
                    ?: episodes.firstOrNull()

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    state = listState,
                ) {
                    // Full-bleed cinema hero header with poster + layered scrim
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(310.dp)
                                .background(TvCinemaInk),
                        ) {
                            if (detail.posterUrl.isNotBlank()) {
                                NetworkImage(
                                    url = detail.posterUrl,
                                    modifier = Modifier.fillMaxSize(),
                                    contentDescription = detail.title,
                                )
                            }
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            0.0f to TvCinemaInk.copy(alpha = 0.5f),
                                            0.4f to TvCinemaInk.copy(alpha = 0.58f),
                                            0.82f to TvCinemaSurface.copy(alpha = 0.94f),
                                            1.0f to TvCinemaSurface,
                                        ),
                                    ),
                            )
                            // Floating translucent back button
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(Spacing.lg)
                                    .clip(RoundedCornerShape(percent = 50))
                                    .background(TvCinemaInk.copy(alpha = 0.65f))
                                    .border(1.dp, TvCinemaStrokeMed, RoundedCornerShape(percent = 50))
                                    .tvClickable(focusScale = 1.06f) { goBack() }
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
                                        .width(106.dp)
                                        .aspectRatio(2f / 3f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(TvCinemaCard)
                                        .border(1.dp, TvCinemaStrokeMed, RoundedCornerShape(12.dp)),
                                ) {
                                    NetworkImage(
                                        url = detail.posterUrl,
                                        modifier = Modifier.fillMaxSize(),
                                        contentDescription = detail.title,
                                    )
                                }
                                Spacer(Modifier.width(Spacing.md))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = detail.title,
                                        style = EditorialType.headlineMd.copy(fontWeight = FontWeight.ExtraBold),
                                        color = TvFocusWhite,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(Spacing.xs))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        detail.score.takeIf { it > 0 }?.let { AniFamMetaChip("★ $it", highlight = true) }
                                        detail.type.takeIf { it.isNotBlank() }?.let { AniFamMetaChip(it) }
                                        detail.status.takeIf { it.isNotBlank() }?.let { AniFamMetaChip(it) }
                                        detail.duration.takeIf { it.isNotBlank() }?.let { AniFamMetaChip(it) }
                                        episodes.size.takeIf { it > 0 }?.let { AniFamMetaChip("$it eps") }
                                    }
                                    if (detail.genres.isNotEmpty()) {
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = detail.genres.take(4).joinToString(" · "),
                                            style = EditorialType.caption,
                                            color = TvCinemaMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Primary Play + Watchlist CTA row
                    item {
                        Column(Modifier.padding(horizontal = Spacing.lg)) {
                            Spacer(Modifier.height(Spacing.sm))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                            ) {
                                if (primaryEpisode != null) {
                                    val isPrimaryBusy = busyEpisode == primaryEpisode.number
                                    Row(
                                        modifier = Modifier
                                            .weight(1.4f)
                                            .height(46.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(TvFocusWhite)
                                            .clickable(enabled = busyEpisode == null) { playEpisode(primaryEpisode) },
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        if (!isPrimaryBusy) {
                                            PlayMark(Modifier.size(13.dp), tint = Ink)
                                            Spacer(Modifier.width(8.dp))
                                        }
                                        Text(
                                            text = when {
                                                isPrimaryBusy -> "Memuat E${primaryEpisode.number}…"
                                                continueEpisode != null -> "Lanjutkan E${primaryEpisode.number}"
                                                else -> "Putar E${primaryEpisode.number}"
                                            },
                                            style = EditorialType.button.copy(fontWeight = FontWeight.Bold),
                                            color = Ink,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(46.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (watchlistSaved) TvCinemaCrimsonSoft else TvCinemaGlassLight)
                                        .border(
                                            1.dp,
                                            if (watchlistSaved) TvCinemaCrimson.copy(alpha = 0.6f) else TvCinemaStrokeMed,
                                            RoundedCornerShape(12.dp),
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
                                        style = EditorialType.button.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (watchlistSaved) TvCinemaCrimson else TvFocusWhite,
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

                            // Prominent playback error banner right below CTAs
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
                                        text = friendlyErrorMessage(message),
                                        style = EditorialType.caption,
                                        color = TvFocusWhite,
                                    )
                                }
                            }
                        }
                    }

                    if (detail.subCount > 0 || detail.dubCount > 0) {
                        item {
                            Spacer(Modifier.height(Spacing.md))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = Spacing.lg),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                            ) {
                                if (detail.subCount > 0) {
                                    ChoicePill("Sub", selected = track == "sub") { selectTrack("sub") }
                                }
                                if (detail.dubCount > 0) {
                                    ChoicePill("Dub", selected = track == "dub") { selectTrack("dub") }
                                }
                                Spacer(Modifier.weight(1f))
                                Text(
                                    text = listOfNotNull(
                                        detail.subCount.takeIf { it > 0 }?.let { "$it sub" },
                                        detail.dubCount.takeIf { it > 0 }?.let { "$it dub" },
                                    ).joinToString(" · "),
                                    style = EditorialType.caption,
                                    color = TvCinemaMuted,
                                )
                            }
                        }
                    }

                    if (lastWatched != null && continueEpisode != null) {
                        item {
                            Spacer(Modifier.height(Spacing.md))
                            val bannerShape = RoundedCornerShape(14.dp)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = Spacing.lg)
                                    .clip(bannerShape)
                                    .background(TvCinemaCard)
                                    .border(1.dp, TvCinemaStroke, bannerShape)
                                    .tvClickable(focusScale = 1.02f) { playEpisode(continueEpisode) },
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(Spacing.md),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = "LANJUTKAN MENONTON",
                                            style = EditorialType.caption.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 10.sp,
                                            ),
                                            color = TvCinemaCrimson,
                                        )
                                        Spacer(Modifier.height(3.dp))
                                        Text(
                                            text = "E${continueEpisode.number} · ${continueEpisode.title.ifBlank { "Episode ${continueEpisode.number}" }}",
                                            style = EditorialType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                                            color = TvFocusWhite,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (lastWatched.positionMs > 0) {
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = "${lastWatched.positionLabel} · ${(lastWatched.progress * 100).toInt()}% ditonton",
                                                style = EditorialType.caption,
                                                color = TvCinemaMuted,
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(Spacing.md))
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(TvFocusWhite),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (busyEpisode == continueEpisode.number) {
                                            Text("…", style = EditorialType.headlineSm, color = Ink)
                                        } else {
                                            PlayMark(Modifier.size(13.dp), tint = Ink)
                                        }
                                    }
                                }
                                Box(Modifier.fillMaxWidth().height(3.dp).background(TvCinemaStroke)) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth(lastWatched.progress.coerceIn(0.03f, 1f))
                                            .height(3.dp)
                                            .background(TvCinemaCrimson),
                                    )
                                }
                            }
                        }
                    }

                    if (detail.synopsis.isNotBlank()) {
                        item {
                            Spacer(Modifier.height(Spacing.lg))
                            Column(Modifier.padding(horizontal = Spacing.lg)) {
                                AniFamSectionHeading("Sinopsis")
                                Spacer(Modifier.height(Spacing.sm))
                                Text(
                                    text = detail.synopsis,
                                    style = EditorialType.bodySm,
                                    color = TvCinemaMuted,
                                    maxLines = 8,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    if (episodes.isNotEmpty()) {
                        item {
                            Spacer(Modifier.height(Spacing.xl))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = Spacing.lg),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AniFamSectionHeading("Episode")
                                Spacer(Modifier.width(Spacing.sm))
                                Text(
                                    text = "${episodes.size} episode",
                                    style = EditorialType.caption,
                                    color = TvCinemaMuted,
                                )
                            }
                            Spacer(Modifier.height(Spacing.sm))
                        }
                        items(episodes, key = { it.id }) { episode ->
                            EpisodeRow(
                                episode = episode,
                                track = track,
                                busy = busyEpisode == episode.number,
                                selected = episode.number == selectedEpisode,
                                progress = episodeProgress[episode.number] ?: 0f,
                                onClick = { playEpisode(episode) },
                            )
                        }
                    }

                    if (related.isNotEmpty()) {
                        item {
                            Spacer(Modifier.height(Spacing.xl))
                            Column(Modifier.padding(horizontal = Spacing.lg)) {
                                AniFamSectionHeading("Terkait")
                                Spacer(Modifier.height(Spacing.md))
                            }
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                                contentPadding = PaddingValues(horizontal = Spacing.lg),
                            ) {
                                items(related, key = { it.id }) { item ->
                                    PosterCard(
                                        title = item.title,
                                        meta = listOfNotNull(
                                            item.type.takeIf { it.isNotBlank() },
                                            item.episodeCount.takeIf { it > 0 }?.let { "$it eps" },
                                        ).joinToString(" · "),
                                        badge = item.relation
                                            .takeIf { it.isNotBlank() }
                                            ?.replace('_', ' ')
                                            ?.uppercase(),
                                        posterUrl = item.posterUrl.takeIf { it.isNotBlank() },
                                        onClick = { openRelated(item) },
                                    )
                                }
                            }
                        }
                    }

                    item { Spacer(Modifier.height(Spacing.xxl)) }
                }
            }
        }
    }
}

@Composable
private fun AniFamTopBackBar(onBack: () -> Unit) {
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
            modifier = Modifier.tvClickable(focusScale = 1.06f, onClick = onBack),
        )
    }
}

@Composable
private fun AniFamSectionHeading(title: String) {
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
private fun AniFamMetaChip(text: String, highlight: Boolean = false) {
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

/**
 * Obsidian cinema episode card: number badge, title, per-episode SUB/DUB tags,
 * crimson watch-progress bar, and play/loading indicator.
 */
@Composable
private fun EpisodeRow(
    episode: AniFamEpisode,
    track: String,
    busy: Boolean,
    selected: Boolean,
    progress: Float,
    onClick: () -> Unit,
) {
    val cardShape = RoundedCornerShape(12.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = 4.dp)
            .clip(cardShape)
            .background(if (selected) TvCinemaCardRaised else TvCinemaCard)
            .border(
                1.dp,
                if (selected) TvCinemaStrokeMed else TvCinemaStroke,
                cardShape,
            )
            .tvClickable(focusScale = 1.02f, onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.md, vertical = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(38.dp)
                    .height(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selected) TvCinemaCrimsonSoft else TvCinemaInk.copy(alpha = 0.6f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = episode.number.toString().padStart(2, '0'),
                    style = EditorialType.bodySm.copy(fontWeight = FontWeight.Bold),
                    color = if (selected) TvCinemaCrimson else TvCinemaMuted,
                )
            }
            Spacer(Modifier.width(Spacing.md))
            Column(Modifier.weight(1f)) {
                Text(
                    text = episode.title.ifBlank { "Episode ${episode.number}" },
                    style = EditorialType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                    color = TvFocusWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    if (episode.hasSub) TrackBadge("SUB", active = track == "sub")
                    if (episode.hasDub) TrackBadge("DUB", active = track == "dub")
                    if (!episode.hasSub && !episode.hasDub) {
                        Text("Belum ada track", style = EditorialType.caption, color = TvCinemaMuted)
                    }
                }
            }
            Spacer(Modifier.width(Spacing.sm))
            if (busy) {
                Text("…", style = EditorialType.headlineSm, color = TvFocusWhite)
            } else {
                PlayMark(Modifier.size(12.dp), tint = if (selected) TvFocusWhite else TvCinemaMuted)
            }
        }
        if (progress > 0.01f) {
            Box(Modifier.fillMaxWidth().height(2.5.dp).background(TvCinemaStroke)) {
                Box(
                    Modifier
                        .fillMaxWidth(progress.coerceIn(0.03f, 1f))
                        .height(2.5.dp)
                        .background(TvCinemaCrimson),
                )
            }
        }
    }
}

@Composable
private fun TrackBadge(label: String, active: Boolean) {
    Text(
        text = label,
        style = EditorialType.caption.copy(fontWeight = FontWeight.Bold, fontSize = 10.sp),
        color = if (active) Ink else TvCinemaMuted,
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(if (active) TvFocusWhite else TvCinemaInk.copy(alpha = 0.7f))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}
