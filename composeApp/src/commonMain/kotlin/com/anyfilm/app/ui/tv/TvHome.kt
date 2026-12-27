package com.anyfilm.app.ui.tv

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anyfilm.app.data.Movie
import com.anyfilm.app.data.Provider
import com.anyfilm.app.data.WatchEntry
import com.anyfilm.app.data.provider.MovieBoxSection
import com.anyfilm.app.theme.AppFontFamily
import com.anyfilm.app.theme.EditorialType
import com.anyfilm.app.theme.JazeeraOrange
import com.anyfilm.app.theme.Slate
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
import com.anyfilm.app.ui.components.NetworkImage
import com.anyfilm.app.ui.components.PlayMark
import com.anyfilm.app.ui.components.friendlyErrorMessage
import com.anyfilm.app.ui.screens.HomeBlockKind
import com.anyfilm.app.ui.screens.homeBlocks
import com.anyfilm.app.ui.screens.prioritized
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Lives for one Home composition. LazyColumn disposes items that scroll out
 * and recomposes them when they peek back in; without this gate the billboard
 * would re-request focus every time it peeks above the first rail and steal the
 * remote from the card the user is actually on.
 */
private class HeroFocusGate {
    var requested: Boolean = false
}

// 10-foot measures for a 1280x720dp STB canvas (720p at mdpi, no density shrink).
// Tuned for a Netflix-style cinema billboard + generous artwork rails.
private val HomePadding = 40.dp
private val RailGap = 20.dp
private val PosterWidth = 166.dp
private val PosterHeight = 249.dp
private val HeroHeight = 336.dp
private val RailVerticalPadding = 16.dp
private val GridGap = 18.dp

/**
 * Vertical peek kept above an anchored rail, so the row above stays reachable
 * with D-pad Up. 80dp covers the hero's bottom action pills (with room for
 * their focus halo) and the artwork bottom of the rail above.
 */
private val AnchorPeek = 80.dp

private const val RankedLimit = 10
private const val ResumeLimit = 10
private const val EpisodeLimit = 6
private const val GridColumns = 7

private val PosterShape = RoundedCornerShape(12.dp)
private val TileShape = RoundedCornerShape(10.dp)
private val RowShape = RoundedCornerShape(14.dp)

/** Block after hero filtering and limit resolution, ready for the lazy list. */
private data class TvPreparedBlock(
    val key: String,
    val title: String,
    val kind: HomeBlockKind,
    val movies: List<Movie>,
    val railLimit: Int,
)

private fun providerLabel(provider: Provider): String = when (provider) {
    Provider.MovieBox -> "MovieBox"
    Provider.AniFam -> "AniFam"
    Provider.Archive -> "Internet Archive"
}

/**
 * TV home feed: one [LazyColumn] of sections where every artwork rail is a
 * [LazyRow] (no nested vertical scrollables, no pull-to-refresh, no animation
 * loops, no per-frame recomposition).
 *
 * Focus model:
 * - The hero's primary "Tonton" pill takes the initial focus via
 *   [TvRequestInitialFocus].
 * - Every focusable element reports a vertical *anchor*: the LazyColumn item
 *   that should sit just below the top of the viewport. A single
 *   `snapshotFlow` collector animates the LazyColumn to that anchor, keeping a
 *   [AnchorPeek] slice of the row above visible (so D-pad Up always finds it)
 *   and exposing the next row below (so D-pad Down always finds it). Because
 *   the anchor only changes when focus enters another rail/row, horizontal
 *   browsing inside a rail never scrolls the page.
 * - Inside a rail, the focused card is scrolled fully into view horizontally
 *   with `animateScrollBy`, so edge cards never sit half under the padding.
 */
@Composable
internal fun TvHomeContent(
    archive: List<Movie>,
    sections: List<MovieBoxSection>,
    aniFamSections: List<MovieBoxSection>,
    loading: Boolean,
    error: String?,
    archiveError: String?,
    movieBoxError: String?,
    aniFamError: String?,
    preferredProvider: Provider?,
    history: List<WatchEntry>,
    expandedBlocks: Set<String>,
    onToggleExpanded: (String) -> Unit,
    onOpen: (Movie) -> Unit,
    onResume: (WatchEntry) -> Unit,
    onReload: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Same derivation as the phone column, memoised so scrolling or a focus
    // change never re-filters the feed.
    val hero = remember(sections, aniFamSections, archive) {
        sections.firstOrNull()?.movies?.firstOrNull()
            ?: aniFamSections.firstOrNull()?.movies?.firstOrNull()
            ?: archive.firstOrNull()
    }
    val blocks = remember(sections, aniFamSections, archive, preferredProvider, hero) {
        homeBlocks(sections, aniFamSections, archive, hero).prioritized(preferredProvider)
    }
    val prepared = remember(blocks, hero) {
        val featuredProvider = hero?.provider
        val featuredId = hero?.id
        blocks.map { block ->
            val visible = if (featuredProvider == null || featuredId == null) {
                block.movies
            } else {
                block.movies.filterNot { it.provider == featuredProvider && it.id == featuredId }
            }
            TvPreparedBlock(
                key = block.key,
                title = block.title,
                kind = block.kind,
                movies = visible,
                railLimit = block.railLimit ?: Int.MAX_VALUE,
            )
        }
    }
    val notices = remember(archiveError, movieBoxError, aniFamError, sections.isEmpty()) {
        listOfNotNull(
            archiveError?.let { "Internet Archive gagal dimuat" },
            movieBoxError?.let {
                if (sections.isEmpty()) "MovieBox gagal dimuat" else "Sebagian MovieBox gagal dimuat"
            },
            aniFamError?.let { "AniFam gagal dimuat" },
        )
    }
    // Read the snapshot-backed history list during composition (not inside
    // remember) so new watch entries show up the next time Home is composed.
    val resumeItems = history.take(ResumeLimit)
    val heroMeta = remember(hero) {
        hero?.let { listOfNotNull(it.year, providerLabel(it.provider)).joinToString(" · ") }.orEmpty()
    }
    val hasRails = prepared.any { it.movies.isNotEmpty() }

    val listState = rememberLazyListState()
    val heroFocusGate = remember { HeroFocusGate() }
    val peekPx = with(LocalDensity.current) { AnchorPeek.roundToPx() }
    // Anchor = LazyColumn item index to pin under the top of the viewport.
    // 0 means "show the top of the page" (hero). Pair(index, tick) lets hero
    // re-snap to offset 0 if focus-bring-into-view nudged the list, without
    // triggering redundant scrolls during horizontal rail browsing.
    val focusedAnchor = remember { mutableStateOf(0 to 0) }
    val requestAnchor: (Int) -> Unit = { target ->
        val (curTarget, curTick) = focusedAnchor.value
        if (target != curTarget) {
            focusedAnchor.value = target to (curTick + 1)
        } else if (target <= 0 && (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0)) {
            focusedAnchor.value = 0 to (curTick + 1)
        }
    }
    LaunchedEffect(listState, peekPx) {
        snapshotFlow { focusedAnchor.value }.collectLatest { (target, _) ->
            if (target <= 0) {
                listState.animateScrollToItem(0, scrollOffset = 0)
            } else {
                listState.animateScrollToItem(target, scrollOffset = -peekPx)
            }
        }
    }

    var nextIndex = 0
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize().background(TvCinemaSurface),
        contentPadding = PaddingValues(bottom = 44.dp),
    ) {
        // The DSL lambda can be re-invoked by LazyColumn after the first pass;
        // restart the counter so every pass derives the same item indices.
        nextIndex = 0
        when {
            loading -> {
                item(key = "tv:loading", contentType = "tv-loading") {
                    TvHomeSkeleton()
                }
                nextIndex += 1
            }
            error != null -> {
                item(key = "tv:error", contentType = "tv-error") {
                    TvHomeError(message = error.orEmpty(), onRetry = onReload)
                }
                nextIndex += 1
            }
            else -> {
                hero?.let { featured ->
                    item(key = "tv:hero", contentType = "tv-hero") {
                        TvHeroBanner(
                            hero = featured,
                            meta = heroMeta,
                            focusGate = heroFocusGate,
                            onClick = { onOpen(featured) },
                            onFocused = { requestAnchor(0) },
                        )
                    }
                    nextIndex += 1
                }
                notices.forEachIndexed { noticeIndex, message ->
                    val noticeAnchor = nextIndex
                    item(key = "tv:notice:$noticeIndex", contentType = "tv-notice") {
                        TvProviderNotice(
                            message = message,
                            onRetry = onReload,
                            onFocused = { requestAnchor(noticeAnchor) },
                        )
                    }
                    nextIndex += 1
                }
            }
        }

        if (resumeItems.isNotEmpty()) {
            val resumeHeaderAnchor = nextIndex
            item(key = "tv:continue:header", contentType = "tv-header") {
                TvRailHeader(title = "Lanjutkan menonton", count = null, expanded = false, onToggle = null)
            }
            nextIndex += 1
            item(key = "tv:continue:rail", contentType = "tv-rail") {
                TvResumeRail(
                    items = resumeItems,
                    anchorIndex = resumeHeaderAnchor,
                    onAnchor = requestAnchor,
                    onResume = onResume,
                )
            }
            nextIndex += 1
        }

        if (!loading && error == null) {
            if (hero == null && !hasRails) {
                item(key = "tv:empty", contentType = "tv-empty") {
                    TvHomeEmpty(onRetry = onReload)
                }
                nextIndex += 1
            }
            prepared.forEachIndexed { blockIndex, block ->
                val prefix = "tv:block:$blockIndex:${block.key}"
                val expanded = block.key in expandedBlocks
                when (block.kind) {
                    HomeBlockKind.Rail -> {
                        if (block.movies.isEmpty()) return@forEachIndexed
                        val headerAnchor = nextIndex
                        item(key = "$prefix:header", contentType = "tv-header") {
                            TvRailHeader(
                                title = block.title,
                                count = block.movies.size,
                                expanded = expanded,
                                onToggle = { onToggleExpanded(block.key) },
                                onFocused = { requestAnchor(headerAnchor) },
                            )
                        }
                        nextIndex += 1
                        if (expanded) {
                            nextIndex += tvGrid(
                                prefix = prefix,
                                movies = block.movies,
                                startIndex = nextIndex,
                                onOpen = onOpen,
                                onAnchor = requestAnchor,
                            )
                            val closeAnchor = nextIndex
                            item(key = "$prefix:close", contentType = "tv-close") {
                                Box(Modifier.padding(horizontal = HomePadding).padding(top = 12.dp)) {
                                    HeaderPill(
                                        text = "Tutup",
                                        onFocused = { requestAnchor(closeAnchor) },
                                        onClick = { onToggleExpanded(block.key) },
                                    )
                                }
                            }
                            nextIndex += 1
                        } else {
                            item(key = "$prefix:rail", contentType = "tv-rail") {
                                TvPosterRail(
                                    movies = block.movies.take(block.railLimit),
                                    anchorIndex = headerAnchor,
                                    onAnchor = requestAnchor,
                                    onOpen = onOpen,
                                )
                            }
                            nextIndex += 1
                        }
                    }

                    HomeBlockKind.Ranked -> {
                        if (block.movies.isEmpty()) return@forEachIndexed
                        val headerAnchor = nextIndex
                        item(key = "$prefix:header", contentType = "tv-header") {
                            TvRailHeader(
                                title = block.title,
                                count = block.movies.size,
                                expanded = expanded,
                                onToggle = { onToggleExpanded(block.key) },
                                onFocused = { requestAnchor(headerAnchor) },
                            )
                        }
                        nextIndex += 1
                        if (expanded) {
                            nextIndex += tvGrid(
                                prefix = prefix,
                                movies = block.movies,
                                startIndex = nextIndex,
                                onOpen = onOpen,
                                onAnchor = requestAnchor,
                            )
                            val closeAnchor = nextIndex
                            item(key = "$prefix:close", contentType = "tv-close") {
                                Box(Modifier.padding(horizontal = HomePadding).padding(top = 12.dp)) {
                                    HeaderPill(
                                        text = "Tutup",
                                        onFocused = { requestAnchor(closeAnchor) },
                                        onClick = { onToggleExpanded(block.key) },
                                    )
                                }
                            }
                            nextIndex += 1
                        } else {
                            item(key = "$prefix:ranked-rail", contentType = "tv-ranked-rail") {
                                TvRankedRail(
                                    movies = block.movies.take(RankedLimit),
                                    anchorIndex = headerAnchor,
                                    onAnchor = requestAnchor,
                                    onOpen = onOpen,
                                )
                            }
                            nextIndex += 1
                        }
                    }

                    HomeBlockKind.Episodes -> {
                        if (block.movies.isEmpty()) return@forEachIndexed
                        val headerAnchor = nextIndex
                        item(key = "$prefix:header", contentType = "tv-header") {
                            TvRailHeader(
                                title = block.title,
                                count = null,
                                expanded = false,
                                onToggle = null,
                            )
                        }
                        nextIndex += 1
                        block.movies.take(EpisodeLimit).forEachIndexed { epIndex, movie ->
                            val rowAnchor = nextIndex
                            item(key = "$prefix:ep:$epIndex:${movie.provider}-${movie.id}", contentType = "tv-episode") {
                                TvEpisodeRow(
                                    title = movie.title,
                                    meta = listOfNotNull(movie.year, "AniFam").joinToString(" · "),
                                    thumbUrl = movie.posterUrl,
                                    onClick = { onOpen(movie) },
                                    onFocused = { requestAnchor(rowAnchor) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = HomePadding),
                                )
                            }
                            nextIndex += 1
                        }
                    }
                }
            }
        }
    }
}

/**
 * Expanded "Lihat semua": lazy grid rows of seven artwork tiles replacing the
 * rail in place. Returns the number of LazyColumn items emitted so the caller
 * keeps its anchor indices exact.
 */
private fun LazyListScope.tvGrid(
    prefix: String,
    movies: List<Movie>,
    startIndex: Int,
    onOpen: (Movie) -> Unit,
    onAnchor: (Int) -> Unit,
): Int {
    var rowIndex = 0
    movies.chunked(GridColumns).forEach { row ->
        val anchor = startIndex + rowIndex
        item(key = "$prefix:row:$rowIndex", contentType = "tv-grid-row") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = HomePadding)
                    .padding(vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(GridGap),
            ) {
                row.forEach { movie ->
                    TvGridTile(
                        movie = movie,
                        onClick = { onOpen(movie) },
                        onFocused = { onAnchor(anchor) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(GridColumns - row.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
        rowIndex += 1
    }
    return rowIndex
}

/**
 * Full-bleed cinematic billboard (~290dp): darkened poster backdrop with a left
 * and bottom gradient scrim, bold title, meta, and two focusable pills.
 * "Tonton" is the primary remote target and owns the initial focus.
 */
@Composable
private fun TvHeroBanner(
    hero: Movie,
    meta: String,
    focusGate: HeroFocusGate,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val primaryFocus = remember { FocusRequester() }
    // Claim the one-shot initial focus for this Home composition. Once claimed
    // (including after the billboard is disposed and peeks back in) no request
    // is issued again, so navigation never gets its focus stolen.
    val initialFocusKey = remember(primaryFocus) {
        if (focusGate.requested) {
            null
        } else {
            focusGate.requested = true
            "tv-hero-initial-focus"
        }
    }
    if (initialFocusKey != null) {
        TvRequestInitialFocus(primaryFocus, key = initialFocusKey)
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = HeroHeight)
            .background(TvCinemaInk),
    ) {
        // Low-res poster art upscaled across the billboard reads as a soft,
        // cinematic backdrop on a weak TV box (no blur pass needed on API 28).
        if (hero.posterUrl.isNotBlank()) {
            NetworkImage(
                url = hero.posterUrl,
                modifier = Modifier.matchParentSize(),
                contentDescription = null,
                maxDimension = 720,
            )
        }
        // Left-to-right cinema scrim: deep obsidian behind copy, revealing artwork right.
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.horizontalGradient(
                        0f to TvCinemaInk.copy(alpha = 0.98f),
                        0.28f to TvCinemaInk.copy(alpha = 0.92f),
                        0.52f to TvCinemaInk.copy(alpha = 0.64f),
                        0.78f to TvCinemaInk.copy(alpha = 0.24f),
                        1f to TvCinemaInk.copy(alpha = 0.12f),
                    ),
                ),
        )
        // Top-down vignette for seamless transition beneath the translucent top bar.
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        0f to TvCinemaInk.copy(alpha = 0.45f),
                        0.28f to Color.Transparent,
                        0.55f to Color.Transparent,
                        0.84f to TvCinemaSurface.copy(alpha = 0.84f),
                        1f to TvCinemaSurface,
                    ),
                ),
        )
        // Subtle cinema crimson glow anchoring the hero copy.
        Box(
            modifier = Modifier
                .matchParentSize()
                .drawBehind {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(TvCinemaCrimson.copy(alpha = 0.14f), Color.Transparent),
                            center = Offset(size.width * 0.12f, size.height * 0.72f),
                            radius = size.width * 0.42f,
                        ),
                    )
                },
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(0.62f)
                .padding(start = HomePadding, end = 24.dp, top = 28.dp, bottom = 24.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .background(TvCinemaCrimson, RoundedCornerShape(4.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = "PILIHAN UTAMA",
                        style = EditorialType.labelBlack.copy(fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 1.4.sp),
                        color = TvFocusWhite,
                        maxLines = 1,
                    )
                }
                Text(
                    text = providerLabel(hero.provider).uppercase(),
                    style = EditorialType.labelBlack.copy(fontSize = 12.sp, lineHeight = 15.sp, letterSpacing = 1.3.sp),
                    color = TvCinemaMuted,
                    maxLines = 1,
                )
                hero.year?.takeIf { it.isNotBlank() }?.let { year ->
                    Box(
                        modifier = Modifier
                            .background(TvCinemaGlassLight, RoundedCornerShape(4.dp))
                            .border(1.dp, TvCinemaStroke, RoundedCornerShape(4.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = year,
                            style = EditorialType.caption.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold),
                            color = TvFocusWhite,
                            maxLines = 1,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .background(TvCinemaGlassLight, RoundedCornerShape(4.dp))
                        .border(1.dp, TvCinemaStroke, RoundedCornerShape(4.dp))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "HD",
                        style = EditorialType.caption.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Black),
                        color = TvFocusWhite,
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = hero.title,
                style = EditorialType.headlineLg.copy(fontSize = 38.sp, lineHeight = 44.sp, fontWeight = FontWeight.Black),
                color = TvFocusWhite,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = meta,
                    style = EditorialType.body.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
                    color = TvCinemaMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(20.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                HeroActionPill(
                    text = "Putar",
                    primary = true,
                    focusRequester = primaryFocus,
                    onFocused = onFocused,
                    onClick = onClick,
                )
                HeroActionPill(
                    text = "Info",
                    primary = false,
                    focusRequester = null,
                    onFocused = onFocused,
                    onClick = onClick,
                )
            }
        }
    }
}

/** Hero action pill: Netflix-style pure white primary ("Putar") or frosted glass secondary ("Info"). */
@Composable
private fun HeroActionPill(
    text: String,
    primary: Boolean,
    focusRequester: FocusRequester?,
    onFocused: () -> Unit,
    onClick: () -> Unit,
) {
    val shape = TvPillShape
    val pillColor = if (primary) TvFocusWhite else TvCinemaGlassLight
    val foreground = if (primary) TvCinemaInk else TvFocusWhite
    Row(
        modifier = Modifier
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .tvClickable(
                shape = shape,
                focusScale = 1.07f,
                glowColor = TvFocusWhite,
                onClickLabel = text,
                role = Role.Button,
                onClick = onClick,
            )
            .background(pillColor, shape)
            .then(if (!primary) Modifier.border(1.dp, TvCinemaStrokeMed, shape) else Modifier)
            .padding(horizontal = 28.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (primary) {
            PlayMark(Modifier.size(14.dp), tint = TvCinemaInk)
            Spacer(Modifier.width(10.dp))
        }
        Text(
            text = text,
            color = foreground,
            fontFamily = AppFontFamily,
            fontWeight = FontWeight.Black,
            fontSize = 18.sp,
            lineHeight = 22.sp,
            maxLines = 1,
        )
    }
}

/** Section title row: crimson accent bar, 22sp bold white title, count, and focusable toggle pill. */
@Composable
private fun TvRailHeader(
    title: String,
    count: Int?,
    expanded: Boolean,
    onToggle: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onFocused: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = HomePadding)
            .padding(top = 22.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(20.dp)
                .background(TvCinemaCrimson, RoundedCornerShape(2.dp)),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = title,
            style = EditorialType.headlineSm.copy(fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
            color = TvFocusWhite,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (count != null && count > 0) {
            Spacer(Modifier.width(12.dp))
            Text(
                text = "$count judul",
                style = EditorialType.bodySm.copy(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium),
                color = TvCinemaMuted,
                maxLines = 1,
            )
        }
        if (onToggle != null && count != null) {
            Spacer(Modifier.width(16.dp))
            HeaderPill(
                text = if (expanded) "Tutup" else "Lihat semua",
                onFocused = onFocused,
                onClick = onToggle,
            )
        }
    }
}

/** Small focusable header pill ("Lihat semua" / "Tutup") with obsidian glass & TV focus visual. */
@Composable
private fun HeaderPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocused: (() -> Unit)? = null,
) {
    Box(
        modifier = modifier
            .then(if (onFocused != null) Modifier.onFocusChanged { if (it.isFocused) onFocused() } else Modifier)
            .tvClickable(
                shape = TvPillShape,
                focusScale = 1.07f,
                glowColor = TvFocusWhite,
                role = Role.Button,
                onClick = onClick,
            )
            .background(TvCinemaCardRaised, TvPillShape)
            .border(1.dp, TvCinemaStroke, TvPillShape)
            .padding(horizontal = 16.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = EditorialType.caption.copy(fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold),
            color = TvFocusWhite,
            maxLines = 1,
        )
    }
}

/** Horizontal rail of artwork-only poster cards (168x252, 2:3) with D-pad focus scrolling. */
@Composable
private fun TvPosterRail(
    movies: List<Movie>,
    anchorIndex: Int,
    onAnchor: (Int) -> Unit,
    onOpen: (Movie) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rowState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val edgePadPx = with(LocalDensity.current) { HomePadding.roundToPx() }
    LazyRow(
        state = rowState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = HomePadding, vertical = RailVerticalPadding),
        horizontalArrangement = Arrangement.spacedBy(RailGap),
    ) {
        itemsIndexed(
            items = movies,
            key = { index, movie -> "poster:$index:${movie.provider}-${movie.id}" },
            contentType = { _, _ -> "tv-poster" },
        ) { index, movie ->
            TvPosterCard(
                movie = movie,
                onClick = { onOpen(movie) },
                onFocused = {
                    onAnchor(anchorIndex)
                    scope.launch { rowState.keepInView(index, edgePadPx) }
                },
            )
        }
    }
}

/** Poster card: 166dp wide, 2:3, crisp title/meta gradient scrim + unmistakable 1.07x D-pad focus. */
@Composable
private fun TvPosterCard(
    movie: Movie,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .width(PosterWidth)
            .aspectRatio(2f / 3f)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .tvClickable(
                shape = PosterShape,
                focusScale = 1.07f,
                glowColor = TvFocusWhite,
                onClickLabel = movie.title,
                role = Role.Button,
                onClick = onClick,
            )
            .clip(PosterShape)
            .background(TvCinemaCard)
            .border(1.dp, TvCinemaStroke, PosterShape),
        contentAlignment = Alignment.Center,
    ) {
        if (movie.posterUrl.isNotBlank()) {
            NetworkImage(
                url = movie.posterUrl,
                modifier = Modifier.fillMaxSize(),
                contentDescription = movie.title,
            )
        } else {
            PlayMark(Modifier.size(34.dp), tint = Slate)
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.45f to TvCinemaInk.copy(alpha = 0.72f),
                        1f to TvCinemaInk.copy(alpha = 0.94f),
                    ),
                )
                .padding(horizontal = 10.dp, vertical = 9.dp),
        ) {
            Column {
                Text(
                    text = movie.title,
                    style = EditorialType.bodySm.copy(
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                        fontWeight = if (focused) FontWeight.Bold else FontWeight.SemiBold,
                    ),
                    color = TvFocusWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val sub = movie.year ?: providerLabel(movie.provider)
                if (sub.isNotBlank()) {
                    Text(
                        text = sub,
                        style = EditorialType.caption.copy(fontSize = 11.sp, lineHeight = 14.sp),
                        color = TvCinemaMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Netflix-style Top 10 horizontal rail: bold rank numeral paired with 2:3 poster card. */
@Composable
private fun TvRankedRail(
    movies: List<Movie>,
    anchorIndex: Int,
    onAnchor: (Int) -> Unit,
    onOpen: (Movie) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rowState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val edgePadPx = with(LocalDensity.current) { HomePadding.roundToPx() }
    LazyRow(
        state = rowState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = HomePadding, vertical = RailVerticalPadding),
        horizontalArrangement = Arrangement.spacedBy(RailGap),
    ) {
        itemsIndexed(
            items = movies,
            key = { index, movie -> "ranked:$index:${movie.provider}-${movie.id}" },
            contentType = { _, _ -> "tv-ranked-card" },
        ) { index, movie ->
            TvRankedCard(
                rank = index + 1,
                movie = movie,
                onClick = { onOpen(movie) },
                onFocused = {
                    onAnchor(anchorIndex)
                    scope.launch { rowState.keepInView(index, edgePadPx) }
                },
            )
        }
    }
}

@Composable
private fun TvRankedCard(
    rank: Int,
    movie: Movie,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(
            text = rank.toString(),
            color = if (rank <= 3) TvCinemaCrimson else TvFocusWhite.copy(alpha = 0.28f),
            fontFamily = AppFontFamily,
            fontWeight = FontWeight.Black,
            fontSize = 72.sp,
            lineHeight = 68.sp,
            modifier = Modifier.padding(end = 4.dp),
        )
        TvPosterCard(
            movie = movie,
            onClick = onClick,
            onFocused = onFocused,
        )
    }
}

/** Horizontal "Lanjutkan menonton" rail of 2:3 portrait poster cards with progress bars. */
@Composable
private fun TvResumeRail(
    items: List<WatchEntry>,
    anchorIndex: Int,
    onAnchor: (Int) -> Unit,
    onResume: (WatchEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rowState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val edgePadPx = with(LocalDensity.current) { HomePadding.roundToPx() }
    LazyRow(
        state = rowState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = HomePadding, vertical = RailVerticalPadding),
        horizontalArrangement = Arrangement.spacedBy(RailGap),
    ) {
        itemsIndexed(
            items = items,
            key = { index, entry -> "resume:$index:${entry.key}" },
            contentType = { _, _ -> "tv-resume" },
        ) { index, entry ->
            TvResumeCard(
                entry = entry,
                onClick = { onResume(entry) },
                onFocused = {
                    onAnchor(anchorIndex)
                    scope.launch { rowState.keepInView(index, edgePadPx) }
                },
            )
        }
    }
}

/**
 * Continue-watching card: 166dp wide 2:3 portrait poster matching [TvPosterCard],
 * with a subtle top-right episode/remaining badge, crisp bottom gradient scrim,
 * title + subtitle, and a vivid crimson progress bar along the bottom edge.
 */
@Composable
private fun TvResumeCard(
    entry: WatchEntry,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val progress = entry.progress.coerceIn(0f, 1f)
    val badgeText = remember(entry.isSeries, entry.se, entry.ep, entry.durationMs, entry.positionMs) {
        when {
            entry.isSeries -> "S${entry.se} E${entry.ep}"
            entry.durationMs > entry.positionMs -> {
                val minsLeft = ((entry.durationMs - entry.positionMs) / 60_000L).coerceAtLeast(1L)
                "${minsLeft}m lagi"
            }
            else -> "FILM"
        }
    }
    val subText = remember(entry.isSeries, entry.se, entry.ep, entry.positionLabel) {
        if (entry.isSeries) {
            "S${entry.se} E${entry.ep} · ${entry.positionLabel}"
        } else {
            "Film · ${entry.positionLabel}"
        }
    }
    Box(
        modifier = modifier
            .width(PosterWidth)
            .aspectRatio(2f / 3f)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .tvClickable(
                shape = PosterShape,
                focusScale = 1.07f,
                glowColor = TvFocusWhite,
                onClickLabel = "${entry.title}, $subText",
                role = Role.Button,
                onClick = onClick,
            )
            .clip(PosterShape)
            .background(TvCinemaCard)
            .border(1.dp, TvCinemaStroke, PosterShape),
        contentAlignment = Alignment.Center,
    ) {
        if (entry.posterUrl.isNotBlank()) {
            NetworkImage(
                url = entry.posterUrl,
                modifier = Modifier.fillMaxSize(),
                contentDescription = entry.title,
                contentScale = ContentScale.Crop,
            )
        } else {
            PlayMark(Modifier.size(34.dp), tint = Slate)
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .background(TvCinemaInk.copy(alpha = 0.78f), RoundedCornerShape(6.dp))
                .border(1.dp, TvCinemaStroke, RoundedCornerShape(6.dp))
                .padding(horizontal = 7.dp, vertical = 3.dp),
        ) {
            Text(
                text = badgeText,
                style = EditorialType.caption.copy(
                    fontSize = 10.sp,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.4.sp,
                ),
                color = TvFocusWhite,
                maxLines = 1,
            )
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.38f to TvCinemaInk.copy(alpha = 0.76f),
                        1f to TvCinemaInk.copy(alpha = 0.96f),
                    ),
                ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 10.dp, top = 22.dp, bottom = 8.dp),
            ) {
                Text(
                    text = entry.title.ifBlank { "Lanjutkan menonton" },
                    style = EditorialType.bodySm.copy(
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                        fontWeight = if (focused) FontWeight.Bold else FontWeight.SemiBold,
                    ),
                    color = TvFocusWhite,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subText,
                    style = EditorialType.caption.copy(fontSize = 11.sp, lineHeight = 14.sp),
                    color = TvCinemaMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(TvFocusWhite.copy(alpha = 0.22f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(if (progress > 0f) progress.coerceAtLeast(0.04f) else 0f)
                        .height(4.dp)
                        .background(TvCinemaCrimson),
                )
            }
        }
    }
}

/** Grid tile used by an expanded section: artwork plus title/meta under it. */
@Composable
private fun TvGridTile(
    movie: Movie,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .onFocusChanged { if (it.isFocused) onFocused() }
                .tvClickable(
                    shape = TileShape,
                    focusScale = 1.07f,
                    glowColor = TvFocusWhite,
                    onClickLabel = movie.title,
                    role = Role.Button,
                    onClick = onClick,
                )
                .clip(TileShape)
                .background(TvCinemaCard)
                .border(1.dp, TvCinemaStroke, TileShape),
            contentAlignment = Alignment.Center,
        ) {
            if (movie.posterUrl.isNotBlank()) {
                NetworkImage(
                    url = movie.posterUrl,
                    modifier = Modifier.fillMaxSize(),
                    contentDescription = movie.title,
                )
            } else {
                PlayMark(Modifier.size(30.dp), tint = Slate)
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = movie.title,
            style = EditorialType.bodySm.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
            color = TvFocusWhite,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = movie.year ?: providerLabel(movie.provider),
            style = EditorialType.caption.copy(fontSize = 13.sp, lineHeight = 17.sp),
            color = TvCinemaMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Latest-episode row card: landscape thumb, title, meta and a crimson play badge. */
@Composable
private fun TvEpisodeRow(
    title: String,
    meta: String,
    thumbUrl: String,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .padding(vertical = 5.dp)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .tvClickable(
                shape = RowShape,
                focusScale = 1.025f,
                glowColor = TvFocusWhite,
                onClickLabel = title,
                role = Role.Button,
                onClick = onClick,
            )
            .background(TvCinemaCard, RowShape)
            .border(1.dp, TvCinemaStroke, RowShape)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(164.dp)
                .aspectRatio(16f / 9f)
                .clip(TileShape)
                .background(TvCinemaCardRaised),
            contentAlignment = Alignment.Center,
        ) {
            if (thumbUrl.isNotBlank()) {
                NetworkImage(
                    url = thumbUrl,
                    modifier = Modifier.fillMaxSize(),
                    contentDescription = null,
                    maxDimension = 720,
                )
            } else {
                PlayMark(Modifier.size(22.dp), tint = Slate)
            }
        }
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = EditorialType.bodySm.copy(fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold),
                color = TvFocusWhite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = meta,
                style = EditorialType.caption.copy(fontSize = 14.sp, lineHeight = 19.sp),
                color = TvCinemaMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(14.dp))
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(TvCinemaCrimsonSoft, CircleShape)
                .border(1.dp, TvCinemaCrimson.copy(alpha = 0.5f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            PlayMark(Modifier.size(14.dp), tint = TvFocusWhite)
        }
    }
}

/** Single-line provider notice; the whole row is focusable and retries on OK. */
@Composable
private fun TvProviderNotice(
    message: String,
    onRetry: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = HomePadding)
            .padding(top = 8.dp)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .tvClickable(
                shape = shape,
                focusScale = 1.015f,
                glowColor = TvFocusWhite,
                onClickLabel = "Coba lagi",
                role = Role.Button,
                onClick = onRetry,
            )
            .background(TvCinemaCardRaised, shape)
            .border(1.dp, TvCinemaStroke, shape)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(3.dp).height(16.dp).background(TvCinemaCrimson))
        Spacer(Modifier.width(12.dp))
        Text(
            text = message,
            style = EditorialType.caption.copy(fontSize = 14.sp, lineHeight = 19.sp),
            color = TvCinemaMuted,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = "Coba lagi",
            style = EditorialType.caption.copy(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold),
            color = JazeeraOrange,
            maxLines = 1,
        )
    }
}

/** Static skeleton: flat blocks only, no shimmer or infinite animation on TV. */
@Composable
private fun TvHomeSkeleton(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(HeroHeight)
                .background(TvCinemaCard),
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = HomePadding, bottom = 22.dp),
            ) {
                Box(Modifier.width(120.dp).height(14.dp).background(TvCinemaCardRaised, RoundedCornerShape(4.dp)))
                Spacer(Modifier.height(12.dp))
                Box(Modifier.width(420.dp).height(40.dp).background(TvCinemaCardRaised, RoundedCornerShape(6.dp)))
                Spacer(Modifier.height(12.dp))
                Box(Modifier.width(220.dp).height(16.dp).background(TvCinemaCardRaised, RoundedCornerShape(4.dp)))
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(Modifier.width(140.dp).height(46.dp).background(TvCinemaCardRaised, TvPillShape))
                    Box(Modifier.width(112.dp).height(46.dp).background(TvCinemaCardRaised, TvPillShape))
                }
            }
        }
        Spacer(Modifier.height(22.dp))
        Box(
            modifier = Modifier
                .padding(horizontal = HomePadding)
                .width(240.dp)
                .height(24.dp)
                .background(TvCinemaCardRaised, RoundedCornerShape(5.dp)),
        )
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.padding(horizontal = HomePadding),
            horizontalArrangement = Arrangement.spacedBy(RailGap),
        ) {
            repeat(6) {
                Box(
                    modifier = Modifier
                        .width(PosterWidth)
                        .height(PosterHeight)
                        .background(TvCinemaCard, PosterShape),
                )
            }
        }
    }
}

/** Error state with a glowing retry pill that takes focus so the remote always has a target. */
@Composable
private fun TvHomeError(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val retryFocus = remember { FocusRequester() }
    TvRequestInitialFocus(retryFocus, key = "tv-home-error")
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = HomePadding, vertical = 72.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Gagal memuat beranda",
            style = EditorialType.headlineMd.copy(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold),
            color = TvFocusWhite,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = friendlyErrorMessage(message),
            style = EditorialType.body.copy(fontSize = 16.sp, lineHeight = 23.sp),
            color = TvCinemaMuted,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        RetryPill(text = "Coba lagi", focusRequester = retryFocus, onClick = onRetry)
    }
}

/** Empty feed with a glowing reload pill that takes focus. */
@Composable
private fun TvHomeEmpty(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val retryFocus = remember { FocusRequester() }
    TvRequestInitialFocus(retryFocus, key = "tv-home-empty")
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = HomePadding, vertical = 72.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Belum ada tayangan",
            style = EditorialType.headlineMd.copy(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold),
            color = TvFocusWhite,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Feed sedang kosong. Coba muat ulang beberapa saat lagi.",
            style = EditorialType.body.copy(fontSize = 16.sp, lineHeight = 23.sp),
            color = TvCinemaMuted,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        RetryPill(text = "Muat ulang", focusRequester = retryFocus, onClick = onRetry)
    }
}

/** High-contrast primary pill used by the error/empty states. */
@Composable
private fun RetryPill(
    text: String,
    focusRequester: FocusRequester,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .focusRequester(focusRequester)
            .tvClickable(
                shape = TvPillShape,
                focusScale = 1.07f,
                glowColor = TvFocusWhite,
                onClickLabel = text,
                role = Role.Button,
                onClick = onClick,
            )
            .background(TvFocusWhite, TvPillShape)
            .padding(horizontal = 32.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = TvCinemaInk,
            fontFamily = AppFontFamily,
            fontWeight = FontWeight.Black,
            fontSize = 17.sp,
            lineHeight = 22.sp,
            maxLines = 1,
        )
    }
}

/**
 * Scrolls a horizontal rail just enough to bring card [index] fully inside the
 * horizontal padding. Positive deltas scroll forward (content moves left).
 * Cheap: only runs when focus lands on an edge card.
 */
private suspend fun LazyListState.keepInView(index: Int, edgePaddingPx: Int) {
    val info = layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return
    val startEdge = info.viewportStartOffset + edgePaddingPx
    val endEdge = info.viewportEndOffset - edgePaddingPx
    val itemStart = item.offset
    val itemEnd = item.offset + item.size
    val delta = when {
        itemStart < startEdge -> itemStart - startEdge
        itemEnd > endEdge -> itemEnd - endEdge
        else -> 0
    }
    if (delta != 0) {
        animateScrollBy(delta.toFloat(), tween(durationMillis = 180, easing = FastOutSlowInEasing))
    }
}
