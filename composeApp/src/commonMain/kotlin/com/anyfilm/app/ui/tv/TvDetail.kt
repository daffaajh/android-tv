package com.anyfilm.app.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anyfilm.app.PlatformBackHandler
import com.anyfilm.app.data.Movie
import com.anyfilm.app.data.Provider
import com.anyfilm.app.data.WatchHistory
import com.anyfilm.app.data.provider.AniFamEpisode
import com.anyfilm.app.data.provider.AniFamInfo
import com.anyfilm.app.data.provider.AniFamRelated
import com.anyfilm.app.data.provider.MovieBoxSeason
import com.anyfilm.app.theme.EditorialType
import com.anyfilm.app.theme.FullShape
import com.anyfilm.app.theme.JazeeraOrange
import com.anyfilm.app.theme.LiveRed
import com.anyfilm.app.theme.OnErrorContainer
import com.anyfilm.app.theme.Slate
import com.anyfilm.app.theme.TvCinemaCard
import com.anyfilm.app.theme.TvCinemaCardRaised
import com.anyfilm.app.theme.TvCinemaCrimson
import com.anyfilm.app.theme.TvCinemaCrimsonSoft
import com.anyfilm.app.theme.TvCinemaGlass
import com.anyfilm.app.theme.TvCinemaGlassLight
import com.anyfilm.app.theme.TvCinemaInk
import com.anyfilm.app.theme.TvCinemaMuted
import com.anyfilm.app.theme.TvCinemaStroke
import com.anyfilm.app.theme.TvCinemaStrokeMed
import com.anyfilm.app.theme.TvCinemaSurface
import com.anyfilm.app.theme.TvFocusWhite
import com.anyfilm.app.ui.components.NetworkImage
import com.anyfilm.app.ui.components.PlayMark
import com.anyfilm.app.ui.components.friendlyErrorMessage
import com.anyfilm.app.ui.screens.EditorialMeta

// ── 10-foot measures for a 1280x720dp STB canvas (no density shrink) ─────

private val TvDetailPad = 40.dp
private val TvDetailTopInset = 78.dp
private val TvHeroPosterWidth = 196.dp
private val TvHeroGap = 32.dp
private val TvEpisodeCardWidth = 216.dp
private val TvEpisodeCardHeight = 124.dp
private val TvRelatedCardWidth = 156.dp

private val TvDetailPosterShape = RoundedCornerShape(14.dp)
private val TvDetailCardShape = RoundedCornerShape(12.dp)

private val TvDetailEyebrowStyle =
    EditorialType.labelBlack.copy(fontSize = 12.sp, lineHeight = 14.sp, letterSpacing = 1.5.sp)
private val TvDetailTitleStyle =
    EditorialType.headlineLg.copy(fontSize = 38.sp, lineHeight = 44.sp, fontWeight = FontWeight.Black)
private val TvDetailSectionTitleStyle =
    EditorialType.headlineSm.copy(fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
private val TvDetailMetaSmallStyle = EditorialType.bodySm.copy(fontSize = 14.sp, lineHeight = 20.sp)
private val TvDetailBodyStyle = EditorialType.body.copy(fontSize = 15.sp, lineHeight = 22.sp)
private val TvDetailButtonStyle =
    EditorialType.headlineSm.copy(fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Black)

/**
 * Netflix/Disney-style 10-foot detail page for MovieBox and Internet Archive
 * titles. State and business logic stay in the caller; this composable only
 * renders and reports the user's intent.
 *
 * Remote model:
 * - Initial focus lands on the orange "Tonton" pill ([TvRequestInitialFocus]).
 * - D-pad Down walks: Tonton → Season pills → Episode cards → Judul lainnya.
 * - Left/Right moves inside each row; the season row and episode rail are
 *   [LazyRow]s, so the focused card is scrolled into view automatically.
 * - OK on an episode card selects that episode and starts playback (same as
 *   the phone); OK on "Tonton" plays the current season/episode selection.
 * - "← Kembali" is always reachable with Up/Left and by the hardware Back key.
 */
@Composable
internal fun TvDetailContent(
    movie: Movie,
    description: String,
    editorial: EditorialMeta,
    serverCount: Int,
    isSeries: Boolean,
    seasons: List<MovieBoxSeason>,
    activeSeason: Int,
    selectedEpisode: Int,
    episodeCount: Int,
    onSelectSeason: (Int) -> Unit,
    onSelectEpisode: (Int) -> Unit,
    onPlaySelected: () -> Unit,
    onPlayEpisode: (se: Int, ep: Int) -> Unit,
    onBack: () -> Unit,
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    playError: String?,
    related: List<Movie>,
    onOpen: (Movie) -> Unit,
    watchlistSaved: Boolean,
    watchlistBusy: Boolean,
    watchlistNote: String?,
    onToggleWatchlist: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val playFocus = remember { FocusRequester() }
    val backFocus = remember { FocusRequester() }
    // Remote/Back key leaves the detail route (same action as the Back chip).
    PlatformBackHandler(enabled = true, onBack = onBack)

    Box(modifier.fillMaxSize().background(TvCinemaSurface)) {
        TvDetailBackdrop(posterUrl = movie.posterUrl)

        when {
            loading -> {
                // While loading there is nothing to play yet: keep the remote on Back.
                TvRequestInitialFocus(backFocus, key = "tv-detail-loading:${movie.id}")
                TvDetailLoading(Modifier.fillMaxSize().padding(top = TvDetailTopInset))
            }

            error != null -> TvDetailError(
                message = error,
                onRetry = onRetry,
                modifier = Modifier.fillMaxSize().padding(top = TvDetailTopInset),
            )

            else -> {
                val title = movie.title.ifBlank { "Tanpa judul" }
                val metaParts = buildList {
                    movie.year?.takeIf { it.isNotBlank() }?.let { add(it) }
                    editorial.rating?.let { add("★ $it") }
                    editorial.duration?.let { add(it) }
                    editorial.country?.takeIf { it.isNotBlank() }?.let { add(it) }
                    if (isSeries) {
                        if (seasons.size > 1) add("${seasons.size} season")
                        val totalEpisodes = seasons.sumOf { it.maxEp }
                        if (totalEpisodes > 0) add("$totalEpisodes episode")
                    }
                    if (serverCount > 1) add("$serverCount server")
                }
                val eyebrow = buildString {
                    append(if (isSeries) "SERIES" else "FILM")
                    append(" · ")
                    append(
                        when (movie.provider) {
                            Provider.MovieBox -> "MOVIEBOX"
                            Provider.AniFam -> "ANIFAM"
                            Provider.Archive -> "INTERNET ARCHIVE"
                        },
                    )
                }
                val hasSelectedProgress = if (isSeries && episodeCount > 0) {
                    WatchHistory.resumeFor(movie.id, activeSeason, selectedEpisode) != null
                } else {
                    WatchHistory.resumeFor(movie.id, 1, 1) != null
                }
                val playLabel = when {
                    isSeries && episodeCount > 0 && hasSelectedProgress -> "Lanjutkan S${activeSeason}E$selectedEpisode"
                    isSeries && episodeCount > 0 -> "Putar S${activeSeason}E$selectedEpisode"
                    hasSelectedProgress -> "Lanjutkan"
                    else -> "Putar"
                }
                val watchLabel = when {
                    watchlistBusy -> "Memproses…"
                    watchlistSaved -> "Tersimpan ✓"
                    else -> "Simpan"
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(top = TvDetailTopInset, bottom = 44.dp),
                ) {
                    // ── Hero: poster left, metadata + description + CTA right ──
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = TvDetailPad),
                        verticalAlignment = Alignment.Top,
                    ) {
                        TvHeroPoster(posterUrl = movie.posterUrl, title = title)
                        Spacer(Modifier.width(TvHeroGap))
                        Column(Modifier.weight(1f)) {
                            Box(
                                modifier = Modifier
                                    .background(TvCinemaCrimsonSoft, RoundedCornerShape(4.dp))
                                    .border(1.dp, TvCinemaCrimson.copy(alpha = 0.45f), RoundedCornerShape(4.dp))
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            ) {
                                Text(text = eyebrow, style = TvDetailEyebrowStyle, color = TvFocusWhite)
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = title,
                                style = TvDetailTitleStyle,
                                color = TvFocusWhite,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (metaParts.isNotEmpty()) {
                                Spacer(Modifier.height(10.dp))
                                TvMetaChips(items = metaParts)
                            }
                            if (editorial.genres.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                TvGenrePills(genres = editorial.genres.take(6))
                            }
                            if (description.isNotBlank()) {
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = description,
                                    style = TvDetailBodyStyle,
                                    color = TvCinemaMuted,
                                    maxLines = 6,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.height(18.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TvPrimaryAction(
                                    text = playLabel,
                                    onClick = onPlaySelected,
                                    modifier = Modifier.focusRequester(playFocus),
                                )
                                TvSecondaryAction(text = watchLabel, onClick = onToggleWatchlist)
                                if (!watchlistNote.isNullOrBlank()) {
                                    Text(
                                        text = watchlistNote,
                                        style = EditorialType.caption.copy(fontSize = 13.sp, lineHeight = 18.sp),
                                        color = TvCinemaMuted,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                            if (!playError.isNullOrBlank()) {
                                Spacer(Modifier.height(8.dp))
                                TvPlayError(playError)
                            }
                        }
                    }

                    // ── Season pills (only when the series has more than one) ──
                    if (seasons.size > 1) {
                        Spacer(Modifier.height(22.dp))
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = TvDetailPad),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            item {
                                TvSectionHeader(text = "Season", modifier = Modifier.padding(end = 8.dp))
                            }
                            // Position keys: a malformed season payload must never
                            // crash the rail with a duplicate key.
                            items(seasons) { season ->
                                TvChoicePill(
                                    label = "Season ${season.se}",
                                    selected = season.se == activeSeason,
                                    onClick = { if (season.se != activeSeason) onSelectSeason(season.se) },
                                )
                            }
                        }
                    }

                    // ── Episode rail: one card per episode, OK selects + plays ──
                    if (episodeCount > 0) {
                        Spacer(Modifier.height(if (seasons.size > 1) 16.dp else 22.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = TvDetailPad),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TvSectionHeader(text = "Episode")
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = "S$activeSeason · $episodeCount episode",
                                style = TvDetailMetaSmallStyle,
                                color = TvCinemaMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = "Dipilih E$selectedEpisode",
                                style = TvDetailMetaSmallStyle.copy(fontWeight = FontWeight.Bold),
                                color = TvCinemaCrimson,
                                maxLines = 1,
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        val episodeListState = rememberLazyListState()
                        LaunchedEffect(activeSeason) {
                            // A new season always restarts the selection at E1.
                            runCatching { episodeListState.scrollToItem(0) }
                        }
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            state = episodeListState,
                            contentPadding = PaddingValues(horizontal = TvDetailPad, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            items((1..episodeCount).toList(), key = { it }) { episode ->
                                val progress = WatchHistory.resumeFor(movie.id, activeSeason, episode)?.progress ?: 0f
                                TvEpisodeCard(
                                    number = episode,
                                    title = "Episode $episode",
                                    selected = episode == selectedEpisode,
                                    progress = progress,
                                    onClick = {
                                        onSelectEpisode(episode)
                                        onPlayEpisode(activeSeason, episode)
                                    },
                                )
                            }
                        }
                    }

                    // ── Related rail ──
                    if (related.isNotEmpty()) {
                        Spacer(Modifier.height(26.dp))
                        TvSectionHeader(
                            text = "Judul lainnya",
                            modifier = Modifier.padding(horizontal = TvDetailPad),
                        )
                        Spacer(Modifier.height(12.dp))
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = TvDetailPad, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            // Index keys: related cards come straight from the catalog
                            // and a duplicate id must never crash the rail.
                            items(related) { item ->
                                TvRelatedCard(
                                    title = item.title,
                                    meta = item.year.orEmpty(),
                                    posterUrl = item.posterUrl,
                                    onClick = { onOpen(item) },
                                )
                            }
                        }
                    }
                }

                // Initial focus: the primary play pill for this title.
                TvRequestInitialFocus(playFocus, key = movie.id)
            }
        }

        // Fades scrolled content under the pinned Back chip (no effect at rest:
        // the scrolling body starts below the chip at TvDetailTopInset).
        TvDetailTopScrim()
        TvBackChip(
            onBack = onBack,
            focusRequester = backFocus,
            modifier = Modifier.align(Alignment.TopStart).padding(start = TvDetailPad, top = 20.dp),
        )
    }
}

/**
 * 10-foot detail page for AniFam anime: same hero/episode/related layout as
 * [TvDetailContent], plus the sub/dub track pills and a "Lanjut E…" shortcut.
 * All state (track, episodes, playback, internal back stack) lives in
 * `AniFamDetailScreen`.
 */
@Composable
internal fun TvAniFamDetailContent(
    movie: Movie,
    info: AniFamInfo?,
    episodes: List<AniFamEpisode>,
    track: String,
    selectedEpisode: Int,
    busyEpisode: Int?,
    continueEpisodeNumber: Int?,
    continueNote: String?,
    loading: Boolean,
    error: String?,
    playError: String?,
    related: List<AniFamRelated>,
    watchlistSaved: Boolean,
    watchlistBusy: Boolean,
    watchlistNote: String?,
    onSelectTrack: (String) -> Unit,
    onPlaySelected: () -> Unit,
    onPlayEpisode: (episodeNumber: Int) -> Unit,
    onContinue: () -> Unit,
    onOpenRelated: (AniFamRelated) -> Unit,
    onToggleWatchlist: () -> Unit,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val playFocus = remember { FocusRequester() }
    val backFocus = remember { FocusRequester() }
    // Remote/Back key pops the internal related-title stack first, then leaves.
    PlatformBackHandler(enabled = true, onBack = onBack)

    Box(modifier.fillMaxSize().background(TvCinemaSurface)) {
        TvDetailBackdrop(posterUrl = info?.posterUrl?.takeIf { it.isNotBlank() } ?: movie.posterUrl)

        when {
            error != null -> TvDetailError(
                message = error,
                onRetry = onRetry,
                modifier = Modifier.fillMaxSize().padding(top = TvDetailTopInset),
            )

            // Still fetching, or finished with nothing to show: static skeleton,
            // remote focus rests on the Back chip.
            loading || info == null -> {
                TvRequestInitialFocus(backFocus, key = "tv-anifam-loading:${movie.id}")
                TvDetailLoading(Modifier.fillMaxSize().padding(top = TvDetailTopInset))
            }

            else -> {
                // Branch guard above is `loading || info == null`; be explicit
                // so this never depends on the compiler's smart-cast analysis.
                val detail = requireNotNull(info)
                val title = detail.title.ifBlank { movie.title }
                val posterUrl = detail.posterUrl.takeIf { it.isNotBlank() } ?: movie.posterUrl
                val selectedEpisodeItem = episodes.firstOrNull { it.number == selectedEpisode } ?: episodes.firstOrNull()
                val metaParts = buildList {
                    detail.type.takeIf { it.isNotBlank() }?.let { add(it) }
                    detail.status.takeIf { it.isNotBlank() }?.let { add(it) }
                    if (detail.score > 0) add("★ ${detail.score}")
                    detail.duration.takeIf { it.isNotBlank() }?.let { add(it) }
                    if (episodes.isNotEmpty()) add("${episodes.size} episode")
                    if (detail.subCount > 0) add("Sub ${detail.subCount}")
                    if (detail.dubCount > 0) add("Dub ${detail.dubCount}")
                }
                val playLabel = selectedEpisodeItem?.let { "Putar E${it.number}" } ?: "Putar"
                val watchLabel = when {
                    watchlistBusy -> "Memproses…"
                    watchlistSaved -> "Tersimpan ✓"
                    else -> "Simpan"
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(top = TvDetailTopInset, bottom = 44.dp),
                ) {
                    // ── Hero ──
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = TvDetailPad),
                        verticalAlignment = Alignment.Top,
                    ) {
                        TvHeroPoster(posterUrl = posterUrl, title = title)
                        Spacer(Modifier.width(TvHeroGap))
                        Column(Modifier.weight(1f)) {
                            Box(
                                modifier = Modifier
                                    .background(TvCinemaCrimsonSoft, RoundedCornerShape(4.dp))
                                    .border(1.dp, TvCinemaCrimson.copy(alpha = 0.45f), RoundedCornerShape(4.dp))
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            ) {
                                Text(text = "ANIME · ANIFAM", style = TvDetailEyebrowStyle, color = TvFocusWhite)
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = title,
                                style = TvDetailTitleStyle,
                                color = TvFocusWhite,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (metaParts.isNotEmpty()) {
                                Spacer(Modifier.height(10.dp))
                                TvMetaChips(items = metaParts)
                            }
                            if (detail.genres.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                TvGenrePills(genres = detail.genres.take(6))
                            }
                            if (detail.synopsis.isNotBlank()) {
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = detail.synopsis,
                                    style = TvDetailBodyStyle,
                                    color = TvCinemaMuted,
                                    maxLines = 6,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.height(18.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TvPrimaryAction(
                                    text = playLabel,
                                    onClick = onPlaySelected,
                                    modifier = Modifier.focusRequester(playFocus),
                                )
                                if (continueEpisodeNumber != null) {
                                    TvSecondaryAction(
                                        text = "Lanjutkan E$continueEpisodeNumber",
                                        onClick = onContinue,
                                    )
                                }
                                TvSecondaryAction(text = watchLabel, onClick = onToggleWatchlist)
                                if (detail.subCount > 0) {
                                    TvChoicePill(
                                        label = "Sub",
                                        selected = track == "sub",
                                        onClick = { onSelectTrack("sub") },
                                    )
                                }
                                if (detail.dubCount > 0) {
                                    TvChoicePill(
                                        label = "Dub",
                                        selected = track == "dub",
                                        onClick = { onSelectTrack("dub") },
                                    )
                                }
                                if (!watchlistNote.isNullOrBlank()) {
                                    Text(
                                        text = watchlistNote,
                                        style = EditorialType.caption.copy(fontSize = 13.sp, lineHeight = 18.sp),
                                        color = TvCinemaMuted,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                            if (!playError.isNullOrBlank()) {
                                Spacer(Modifier.height(8.dp))
                                TvPlayError(playError)
                            }
                            if (!continueNote.isNullOrBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = continueNote,
                                    style = EditorialType.caption.copy(fontSize = 13.sp, lineHeight = 18.sp),
                                    color = TvCinemaMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (episodes.isEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "Belum ada episode tersedia.",
                                    style = EditorialType.caption.copy(fontSize = 13.sp, lineHeight = 18.sp),
                                    color = TvCinemaMuted,
                                )
                            }
                        }
                    }

                    // ── Episode rail ──
                    if (episodes.isNotEmpty()) {
                        Spacer(Modifier.height(22.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = TvDetailPad),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TvSectionHeader(text = "Episode")
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = "${episodes.size} episode · track ${if (track == "dub") "Dub" else "Sub"}",
                                style = TvDetailMetaSmallStyle,
                                color = TvCinemaMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = "Dipilih E$selectedEpisode",
                                style = TvDetailMetaSmallStyle.copy(fontWeight = FontWeight.Bold),
                                color = TvCinemaCrimson,
                                maxLines = 1,
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = TvDetailPad, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            // Position keys: the list is already sorted/unique, and
                            // a malformed API row must never crash the rail.
                            items(episodes) { episode ->
                                val badges = buildList {
                                    if (episode.hasSub) add("SUB")
                                    if (episode.hasDub) add("DUB")
                                }
                                val progress = WatchHistory.resumeFor(movie.id, 1, episode.number)?.progress ?: 0f
                                TvEpisodeCard(
                                    number = episode.number,
                                    title = episode.title.ifBlank { "Episode ${episode.number}" },
                                    badge = badges.joinToString(" · ").takeIf { it.isNotBlank() },
                                    selected = episode.number == selectedEpisode,
                                    busy = busyEpisode == episode.number,
                                    progress = progress,
                                    onClick = { onPlayEpisode(episode.number) },
                                )
                            }
                        }
                    }

                    // ── Related / recommended rail ──
                    if (related.isNotEmpty()) {
                        Spacer(Modifier.height(26.dp))
                        TvSectionHeader(
                            text = "Judul lainnya",
                            modifier = Modifier.padding(horizontal = TvDetailPad),
                        )
                        Spacer(Modifier.height(12.dp))
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = TvDetailPad, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            items(related) { item ->
                                TvRelatedCard(
                                    title = item.title,
                                    meta = listOfNotNull(
                                        item.type.takeIf { it.isNotBlank() },
                                        item.episodeCount.takeIf { it > 0 }?.let { "$it episode" },
                                    ).joinToString(" · "),
                                    posterUrl = item.posterUrl.takeIf { it.isNotBlank() },
                                    badge = item.relation
                                        .takeIf { it.isNotBlank() }
                                        ?.replace('_', ' ')
                                        ?.uppercase(),
                                    onClick = { onOpenRelated(item) },
                                )
                            }
                        }
                    }
                }

                // Initial focus: Play. Keyed by the anime id so opening a related
                // title or returning through the internal back stack refocuses Play.
                TvRequestInitialFocus(playFocus, key = movie.id)
            }
        }

        TvDetailTopScrim()
        TvBackChip(
            onBack = onBack,
            focusRequester = backFocus,
            modifier = Modifier.align(Alignment.TopStart).padding(start = TvDetailPad, top = 20.dp),
        )
    }
}

// ── Shared building blocks ───────────────────────────────────────────────

/** Soft dark fade along the top edge so scrolled content passes under the Back chip. */
@Composable
private fun TvDetailTopScrim() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(76.dp)
            .background(
                Brush.verticalGradient(
                    colors = listOf(TvCinemaInk.copy(alpha = 0.94f), Color.Transparent),
                ),
            ),
    )
}

/**
 * Full-bleed cinema backdrop: poster art veiled with layered obsidian scrims
 * and a subtle crimson radial glow behind the hero poster.
 */
@Composable
private fun TvDetailBackdrop(posterUrl: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(TvCinemaSurface)) {
        if (posterUrl.isNotBlank()) {
            NetworkImage(
                url = posterUrl,
                modifier = Modifier.fillMaxSize().alpha(0.36f),
                contentDescription = null,
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to TvCinemaInk.copy(alpha = 0.42f),
                    0.48f to TvCinemaSurface.copy(alpha = 0.62f),
                    1f to TvCinemaSurface.copy(alpha = 0.98f),
                ),
            ),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    0f to TvCinemaInk.copy(alpha = 0.92f),
                    0.46f to TvCinemaInk.copy(alpha = 0.34f),
                    1f to TvCinemaInk.copy(alpha = 0.72f),
                ),
            ),
        )
        Box(
            Modifier.fillMaxSize().drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(TvCinemaCrimson.copy(alpha = 0.16f), Color.Transparent),
                        center = Offset(size.width * 0.16f, size.height * 0.30f),
                        radius = size.width * 0.48f,
                    ),
                )
            },
        )
    }
}

/** Focusable "← Kembali" chip pinned to the top-left of the detail page. */
@Composable
private fun TvBackChip(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
) {
    val base = if (focusRequester != null) modifier.focusRequester(focusRequester) else modifier
    Box(
        modifier = base
            .tvClickable(
                shape = FullShape,
                focusScale = 1.07f,
                glowColor = TvFocusWhite,
                onClickLabel = "Kembali",
                role = Role.Button,
                onClick = onBack,
            )
            .clip(FullShape)
            .background(TvCinemaGlass)
            .border(1.dp, TvCinemaStrokeMed, FullShape)
            .padding(horizontal = 18.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "← Kembali",
            style = EditorialType.bodySm.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold),
            color = TvFocusWhite,
            maxLines = 1,
        )
    }
}

/** Large 2:3 hero poster with a deep cinema shadow and crisp hairline edge. */
@Composable
private fun TvHeroPoster(posterUrl: String, title: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .width(TvHeroPosterWidth)
            .aspectRatio(2f / 3f)
            .shadow(
                elevation = 28.dp,
                shape = TvDetailPosterShape,
                clip = false,
                ambientColor = Color.Black,
                spotColor = Color.Black,
            )
            .clip(TvDetailPosterShape)
            .background(TvCinemaCard)
            .border(1.dp, TvCinemaStrokeMed, TvDetailPosterShape),
        contentAlignment = Alignment.Center,
    ) {
        if (posterUrl.isNotBlank()) {
            NetworkImage(
                url = posterUrl,
                modifier = Modifier.fillMaxSize(),
                contentDescription = title,
                maxDimension = 720,
            )
        } else {
            PlayMark(Modifier.size(40.dp), tint = Slate)
        }
    }
}

/** Static section header: crimson accent bar + 21sp bold white label. */
@Composable
private fun TvSectionHeader(text: String, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(4.dp).height(20.dp).background(TvCinemaCrimson, RoundedCornerShape(2.dp)))
        Spacer(Modifier.width(10.dp))
        Text(text = text, style = TvDetailSectionTitleStyle, color = TvFocusWhite, maxLines = 1)
    }
}

/** Crisp obsidian metadata chips (year, rating, duration, country, episode count). */
@Composable
private fun TvMetaChips(items: List<String>, modifier: Modifier = Modifier) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items.forEach { item ->
            val isRating = item.startsWith("★")
            Text(
                text = item,
                style = EditorialType.caption.copy(
                    fontSize = 13.sp,
                    lineHeight = 16.sp,
                    fontWeight = if (isRating) FontWeight.Black else FontWeight.SemiBold,
                ),
                color = if (isRating) JazeeraOrange else TvFocusWhite,
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(TvCinemaCardRaised.copy(alpha = 0.90f))
                    .border(1.dp, TvCinemaStroke, RoundedCornerShape(6.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun TvGenrePills(genres: List<String>, modifier: Modifier = Modifier) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        genres.forEach { genre ->
            Text(
                text = genre,
                style = EditorialType.caption.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
                color = TvCinemaMuted,
                maxLines = 1,
                modifier = Modifier
                    .clip(FullShape)
                    .background(TvCinemaCard.copy(alpha = 0.85f))
                    .border(1.dp, TvCinemaStroke, FullShape)
                    .padding(horizontal = 11.dp, vertical = 4.dp),
            )
        }
    }
}

/** Primary CTA: Netflix-style pure white pill with dark play mark ("Putar" / "Lanjutkan"). */
@Composable
private fun TvPrimaryAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .tvClickable(
                shape = FullShape,
                focusScale = 1.07f,
                glowColor = TvFocusWhite,
                onClickLabel = text,
                role = Role.Button,
                onClick = onClick,
            )
            .clip(FullShape)
            .background(TvFocusWhite)
            .padding(horizontal = 28.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlayMark(Modifier.size(14.dp), tint = TvCinemaInk)
        Spacer(Modifier.width(10.dp))
        Text(text = text, style = TvDetailButtonStyle, color = TvCinemaInk, maxLines = 1)
    }
}

/** Secondary pill action (watchlist, continue watching) in frosted cinema glass. */
@Composable
private fun TvSecondaryAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .tvClickable(
                shape = FullShape,
                focusScale = 1.07f,
                glowColor = TvFocusWhite,
                onClickLabel = text,
                role = Role.Button,
                onClick = onClick,
            )
            .clip(FullShape)
            .background(TvCinemaGlassLight)
            .border(1.dp, TvCinemaStrokeMed, FullShape)
            .padding(horizontal = 22.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = EditorialType.body.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold),
            color = TvFocusWhite,
            maxLines = 1,
        )
    }
}

/** Selectable pill used for seasons and the AniFam sub/dub track. */
@Composable
private fun TvChoicePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .tvSelectable(
                selected = selected,
                shape = FullShape,
                focusScale = 1.07f,
                glowColor = TvFocusWhite,
                role = Role.Tab,
                onClick = onClick,
            )
            .clip(FullShape)
            .background(if (selected) TvFocusWhite else TvCinemaCardRaised)
            .border(1.dp, if (selected) Color.Transparent else TvCinemaStrokeMed, FullShape)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = EditorialType.body.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold),
            color = if (selected) TvCinemaInk else TvFocusWhite,
            maxLines = 1,
        )
    }
}

/**
 * Episode card for the horizontal rail: obsidian card with episode number,
 * title, optional SUB/DUB badge, selected indicator, and watch-progress bar.
 */
@Composable
private fun TvEpisodeCard(
    number: Int,
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
    busy: Boolean = false,
    progress: Float = 0f,
) {
    val clampedProgress = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .width(TvEpisodeCardWidth)
            .height(TvEpisodeCardHeight)
            .tvClickable(
                shape = TvDetailCardShape,
                focusScale = 1.07f,
                glowColor = TvFocusWhite,
                onClickLabel = "Putar E$number",
                role = Role.Button,
                onClick = onClick,
            )
            .clip(TvDetailCardShape)
            .background(if (selected) TvCinemaCardRaised else TvCinemaCard)
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) TvCinemaCrimson else TvCinemaStroke,
                TvDetailCardShape,
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = if (clampedProgress > 0f) 14.dp else 12.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "E$number",
                    style = EditorialType.headlineMd.copy(fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.Black),
                    color = if (selected) TvCinemaCrimson else TvFocusWhite,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                when {
                    busy -> Text("…", style = EditorialType.headlineSm, color = TvCinemaMuted)
                    selected -> Box(
                        modifier = Modifier
                            .size(28.dp)
                            .background(TvCinemaCrimsonSoft, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        PlayMark(Modifier.size(11.dp), tint = TvFocusWhite)
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = title,
                style = EditorialType.bodySm.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
                color = if (selected) TvFocusWhite else TvFocusWhite.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!badge.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = badge,
                    style = EditorialType.caption.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold),
                    color = TvCinemaMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (clampedProgress > 0f) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(TvFocusWhite.copy(alpha = 0.16f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(clampedProgress)
                        .height(4.dp)
                        .background(TvCinemaCrimson),
                )
            }
        }
    }
}

/** Poster card for the "Judul lainnya" rail. */
@Composable
private fun TvRelatedCard(
    title: String,
    meta: String,
    posterUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
) {
    Column(
        modifier = modifier
            .width(TvRelatedCardWidth)
            .tvClickable(
                shape = TvDetailCardShape,
                focusScale = 1.07f,
                glowColor = TvFocusWhite,
                onClickLabel = title,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(TvDetailCardShape)
                .background(TvCinemaCard)
                .border(1.dp, TvCinemaStroke, TvDetailCardShape),
            contentAlignment = Alignment.Center,
        ) {
            if (!posterUrl.isNullOrBlank()) {
                NetworkImage(
                    url = posterUrl,
                    modifier = Modifier.fillMaxSize(),
                    contentDescription = title,
                )
            } else {
                PlayMark(Modifier.size(28.dp), tint = Slate)
            }
            if (!badge.isNullOrBlank()) {
                Text(
                    text = badge,
                    style = EditorialType.caption.copy(fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Black),
                    color = TvFocusWhite,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(TvCinemaCrimson)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = title,
            style = EditorialType.bodySm.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
            color = TvFocusWhite,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (meta.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = meta,
                style = EditorialType.caption,
                color = TvCinemaMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Playback failure line shown directly under the action buttons. */
@Composable
private fun TvPlayError(message: String, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 6.dp).size(8.dp).background(LiveRed, CircleShape))
        Spacer(Modifier.width(8.dp))
        Text(
            text = message,
            style = EditorialType.bodySm.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
            color = OnErrorContainer,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Static loading skeleton (flat blocks, no shimmer/infinite animation on TV). */
@Composable
private fun TvDetailLoading(modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = TvDetailPad)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Box(
                Modifier
                    .width(TvHeroPosterWidth)
                    .aspectRatio(2f / 3f)
                    .clip(TvDetailPosterShape)
                    .background(TvCinemaCard),
            )
            Spacer(Modifier.width(TvHeroGap))
            Column(Modifier.weight(1f).padding(top = 8.dp)) {
                Box(Modifier.width(140.dp).height(12.dp).background(TvCinemaCardRaised, RoundedCornerShape(4.dp)))
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth(0.62f).height(36.dp).background(TvCinemaCardRaised, RoundedCornerShape(6.dp)))
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth(0.42f).height(14.dp).background(TvCinemaCard, RoundedCornerShape(4.dp)))
                Spacer(Modifier.height(16.dp))
                Box(Modifier.fillMaxWidth(0.92f).height(12.dp).background(TvCinemaCard, RoundedCornerShape(4.dp)))
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth(0.86f).height(12.dp).background(TvCinemaCard, RoundedCornerShape(4.dp)))
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth(0.60f).height(12.dp).background(TvCinemaCard, RoundedCornerShape(4.dp)))
                Spacer(Modifier.height(20.dp))
                Box(Modifier.width(188.dp).height(48.dp).background(TvCinemaCardRaised, FullShape))
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = "Memuat detail…",
            style = EditorialType.body.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
            color = TvCinemaMuted,
        )
    }
}

/** Full-page error with a focused "Coba lagi" pill; Back stays reachable. */
@Composable
private fun TvDetailError(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val retryFocus = remember { FocusRequester() }
    TvRequestInitialFocus(retryFocus, key = message)
    val friendly = friendlyErrorMessage(message)
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.padding(horizontal = 80.dp).widthIn(max = 720.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "Gagal memuat detail",
                style = EditorialType.headlineMd.copy(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold),
                color = TvFocusWhite,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = friendly,
                style = EditorialType.body.copy(fontSize = 16.sp, lineHeight = 22.sp),
                color = TvCinemaMuted,
                textAlign = TextAlign.Center,
            )
            if (friendly != message && message.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = message,
                    style = EditorialType.caption,
                    color = Slate,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(20.dp))
            Box(
                modifier = Modifier
                    .focusRequester(retryFocus)
                    .tvClickable(
                        shape = FullShape,
                        focusScale = 1.07f,
                        glowColor = TvFocusWhite,
                        onClickLabel = "Coba lagi",
                        role = Role.Button,
                        onClick = onRetry,
                    )
                    .clip(FullShape)
                    .background(TvFocusWhite)
                    .padding(horizontal = 28.dp, vertical = 13.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "Coba lagi", style = TvDetailButtonStyle, color = TvCinemaInk, maxLines = 1)
            }
        }
    }
}
