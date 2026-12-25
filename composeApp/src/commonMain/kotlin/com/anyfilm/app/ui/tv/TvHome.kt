package com.anyfilm.app.ui.tv

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anyfilm.app.data.Movie
import com.anyfilm.app.data.Provider
import com.anyfilm.app.data.WatchEntry
import com.anyfilm.app.data.provider.MovieBoxSection
import com.anyfilm.app.theme.CanvasDark
import com.anyfilm.app.theme.EditorialType
import com.anyfilm.app.theme.Graphite
import com.anyfilm.app.theme.HairlineDark
import com.anyfilm.app.theme.Ink
import com.anyfilm.app.theme.JazeeraOrange
import com.anyfilm.app.theme.PillShape
import com.anyfilm.app.theme.Slate
import com.anyfilm.app.theme.SurfaceDark
import com.anyfilm.app.theme.SurfaceHigher
import com.anyfilm.app.theme.TextHeadline
import com.anyfilm.app.theme.TextSecondary
import com.anyfilm.app.ui.components.DarkPill
import com.anyfilm.app.ui.components.MostPopularRow
import com.anyfilm.app.ui.components.NetworkImage
import com.anyfilm.app.ui.components.PlayMark
import com.anyfilm.app.ui.components.friendlyErrorMessage
import com.anyfilm.app.ui.screens.HomeBlockKind
import com.anyfilm.app.ui.screens.homeBlocks
import com.anyfilm.app.ui.screens.prioritized

// 10-foot measures for a 1280x720dp STB canvas (720p at mdpi, no density shrink).
private val HomePadding = 32.dp
private val RailGap = 14.dp
private val PosterWidth = 156.dp
private val ResumeWidth = 224.dp
private const val RankedLimit = 6
private const val ResumeLimit = 10
private const val EpisodeLimit = 6
private const val GridColumns = 6

private val CardShape10 = RoundedCornerShape(10.dp)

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
 * TV home feed: one [LazyColumn] of sections where every rail is a [LazyRow]
 * (no nested vertical scrollables, no pull-to-refresh, no animation loops).
 *
 * D-pad focus moves between the top bar and the first focusable item here, then
 * between cards inside a rail and between rows through normal Compose focus
 * traversal; focused cards get the warm glow from [tvClickable].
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

    val listState = rememberLazyListState()
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize().background(CanvasDark),
        contentPadding = PaddingValues(top = 16.dp, bottom = 36.dp),
    ) {
        when {
            loading -> item(key = "tv:loading", contentType = "tv-loading") {
                TvHomeSkeleton()
            }
            error != null -> item(key = "tv:error", contentType = "tv-error") {
                TvHomeError(message = error.orEmpty(), onRetry = onReload)
            }
            else -> {
                hero?.let { featured ->
                    item(key = "tv:hero", contentType = "tv-hero") {
                        TvHeroBanner(
                            hero = featured,
                            meta = heroMeta,
                            onClick = { onOpen(featured) },
                        )
                    }
                }
                if (notices.isNotEmpty()) {
                    item(key = "tv:notices", contentType = "tv-notices") {
                        Column(Modifier.padding(top = 12.dp)) {
                            notices.forEach { message ->
                                TvProviderNotice(message = message, onRetry = onReload)
                            }
                        }
                    }
                }
            }
        }

        if (resumeItems.isNotEmpty()) {
            item(key = "tv:continue:header", contentType = "tv-header") {
                TvRailHeader(title = "Lanjutkan menonton", count = null, expanded = false, onToggle = null)
            }
            item(key = "tv:continue:rail", contentType = "tv-rail") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = HomePadding),
                    horizontalArrangement = Arrangement.spacedBy(RailGap),
                ) {
                    items(
                        items = resumeItems,
                        key = { "resume:${it.key}" },
                        contentType = { "tv-resume" },
                    ) { entry ->
                        TvResumeCard(entry = entry, onClick = { onResume(entry) })
                    }
                }
            }
        }

        if (!loading && error == null) {
            if (hero == null && prepared.isEmpty()) {
                item(key = "tv:empty", contentType = "tv-empty") {
                    TvHomeEmpty(onRetry = onReload)
                }
            }
            prepared.forEachIndexed { blockIndex, block ->
                val prefix = "tv:block:$blockIndex:${block.key}"
                val expanded = block.key in expandedBlocks
                when (block.kind) {
                    HomeBlockKind.Rail -> {
                        if (block.movies.isEmpty()) return@forEachIndexed
                        item(key = "$prefix:header", contentType = "tv-header") {
                            TvRailHeader(
                                title = block.title,
                                count = block.movies.size,
                                expanded = expanded,
                                onToggle = { onToggleExpanded(block.key) },
                            )
                        }
                        if (expanded) {
                            tvGrid(prefix = prefix, movies = block.movies, onOpen = onOpen)
                            item(key = "$prefix:close", contentType = "tv-close") {
                                Box(Modifier.padding(horizontal = HomePadding).padding(top = 12.dp)) {
                                    DarkPill("Tutup", onClick = { onToggleExpanded(block.key) })
                                }
                            }
                        } else {
                            item(key = "$prefix:rail", contentType = "tv-rail") {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = HomePadding),
                                    horizontalArrangement = Arrangement.spacedBy(RailGap),
                                ) {
                                    val shown = block.movies.take(block.railLimit)
                                    items(
                                        items = shown,
                                        key = { "${it.provider}-${it.id}" },
                                        contentType = { "tv-poster" },
                                    ) { movie ->
                                        TvPosterCard(movie = movie, onClick = { onOpen(movie) })
                                    }
                                }
                            }
                        }
                    }

                    HomeBlockKind.Ranked -> {
                        if (block.movies.isEmpty()) return@forEachIndexed
                        item(key = "$prefix:header", contentType = "tv-header") {
                            TvRailHeader(
                                title = block.title,
                                count = block.movies.size,
                                expanded = expanded,
                                onToggle = { onToggleExpanded(block.key) },
                            )
                        }
                        if (expanded) {
                            tvGrid(prefix = prefix, movies = block.movies, onOpen = onOpen)
                            item(key = "$prefix:close", contentType = "tv-close") {
                                Box(Modifier.padding(horizontal = HomePadding).padding(top = 12.dp)) {
                                    DarkPill("Tutup", onClick = { onToggleExpanded(block.key) })
                                }
                            }
                        } else {
                            item(key = "$prefix:ranked", contentType = "tv-ranked") {
                                Column(Modifier.padding(horizontal = HomePadding)) {
                                    block.movies.take(RankedLimit).forEachIndexed { rank, movie ->
                                        MostPopularRow(
                                            rank = rank + 1,
                                            title = movie.title,
                                            meta = movie.year ?: providerLabel(movie.provider),
                                            onClick = { onOpen(movie) },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HomeBlockKind.Episodes -> {
                        if (block.movies.isEmpty()) return@forEachIndexed
                        item(key = "$prefix:header", contentType = "tv-header") {
                            TvRailHeader(title = block.title, count = null, expanded = false, onToggle = null)
                        }
                        item(key = "$prefix:episodes", contentType = "tv-episodes") {
                            Column(Modifier.padding(horizontal = HomePadding)) {
                                block.movies.take(EpisodeLimit).forEach { movie ->
                                    TvEpisodeRow(
                                        title = movie.title,
                                        meta = listOfNotNull(movie.year, "AniFam").joinToString(" · "),
                                        thumbUrl = movie.posterUrl,
                                        onClick = { onOpen(movie) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Expanded "See All": lazy grid rows of six tiles, replacing the rail in place. */
private fun LazyListScope.tvGrid(
    prefix: String,
    movies: List<Movie>,
    onOpen: (Movie) -> Unit,
) {
    movies.chunked(GridColumns).forEachIndexed { rowIndex, row ->
        item(key = "$prefix:row:$rowIndex", contentType = "tv-grid-row") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = HomePadding)
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(RailGap),
            ) {
                row.forEach { movie ->
                    TvGridTile(
                        movie = movie,
                        onClick = { onOpen(movie) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(GridColumns - row.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/** Compact horizontal hero: 16:9 thumb on the left, title/meta/action on the right. */
@Composable
private fun TvHeroBanner(
    hero: Movie,
    meta: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = HomePadding)
            .tvClickable(shape = shape, focusScale = 1.012f, onClick = onClick)
            .background(SurfaceDark, shape)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .height(156.dp)
                .aspectRatio(16f / 9f)
                .clip(CardShape10)
                .background(SurfaceHigher),
            contentAlignment = Alignment.Center,
        ) {
            if (hero.posterUrl.isNotBlank()) {
                NetworkImage(
                    url = hero.posterUrl,
                    modifier = Modifier.fillMaxSize(),
                    contentDescription = hero.title,
                    maxDimension = 720,
                )
            } else {
                PlayMark(Modifier.size(36.dp), tint = Slate)
            }
        }
        Spacer(Modifier.width(22.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = "FILM UTAMA",
                style = EditorialType.labelBlack.copy(fontSize = 12.sp, lineHeight = 14.sp, letterSpacing = 1.5.sp),
                color = JazeeraOrange,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = hero.title,
                style = EditorialType.headlineMd,
                color = TextHeadline,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = meta,
                    style = EditorialType.bodySm,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(14.dp))
            // Visual affordance only: the whole banner is the focus/click target.
            Row(
                modifier = Modifier
                    .clip(PillShape)
                    .background(TextHeadline)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlayMark(Modifier.size(11.dp), tint = Ink)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Tonton sekarang",
                    style = EditorialType.caption.copy(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold),
                    color = Ink,
                )
            }
        }
    }
}

/** Section title row: ~19sp bold title on the left, focusable See All/Tutup pill right. */
@Composable
private fun TvRailHeader(
    title: String,
    count: Int?,
    expanded: Boolean,
    onToggle: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = HomePadding)
            .padding(top = 22.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = EditorialType.headlineSm.copy(fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold),
            color = TextHeadline,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (onToggle != null && count != null) {
            Spacer(Modifier.width(12.dp))
            HomeHeaderPill(
                text = if (expanded) "Tutup" else "See All · $count",
                onClick = onToggle,
            )
        }
    }
}

/** Small focusable header pill ("See All · N" / "Tutup") with the TV glow ring. */
@Composable
private fun HomeHeaderPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .tvClickable(shape = PillShape, focusScale = 1.08f, onClick = onClick)
            .clip(PillShape)
            .background(Graphite)
            .padding(horizontal = 13.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = EditorialType.caption.copy(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold),
            color = TextHeadline,
            maxLines = 1,
        )
    }
}

/** Rail poster card: 156dp wide (7 per row at 1280dp), glow ring via [tvClickable]. */
@Composable
private fun TvPosterCard(
    movie: Movie,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .width(PosterWidth)
            .tvClickable(shape = CardShape10, focusScale = 1.06f, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(CardShape10)
                .background(SurfaceHigher),
            contentAlignment = Alignment.Center,
        ) {
            if (movie.posterUrl.isNotBlank()) {
                NetworkImage(
                    url = movie.posterUrl,
                    modifier = Modifier.fillMaxSize(),
                    contentDescription = movie.title,
                )
            } else {
                PlayMark(Modifier.size(28.dp), tint = Slate)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = movie.title,
            style = EditorialType.bodySm.copy(fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold),
            color = TextHeadline,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = movie.year ?: providerLabel(movie.provider),
            style = EditorialType.caption,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Continue-watching card: 16:9 thumb with progress line, title and position. */
@Composable
private fun TvResumeCard(
    entry: WatchEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .width(ResumeWidth)
            .tvClickable(shape = CardShape10, focusScale = 1.05f, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(CardShape10)
                .background(SurfaceHigher),
            contentAlignment = Alignment.Center,
        ) {
            if (entry.posterUrl.isNotBlank()) {
                NetworkImage(
                    url = entry.posterUrl,
                    modifier = Modifier.fillMaxSize(),
                    contentDescription = entry.title,
                    maxDimension = 720,
                )
            } else {
                PlayMark(Modifier.size(26.dp), tint = Slate)
            }
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(Graphite),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(entry.progress.coerceIn(0f, 1f))
                        .height(4.dp)
                        .background(JazeeraOrange),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = entry.title,
            style = EditorialType.bodySm.copy(fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold),
            color = TextHeadline,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = "${entry.episodeLabel} · ${entry.positionLabel}",
            style = EditorialType.caption,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Grid cell used by an expanded section; one sixth of the content width. */
@Composable
private fun TvGridTile(
    movie: Movie,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.tvClickable(shape = CardShape10, focusScale = 1.05f, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(CardShape10)
                .background(SurfaceHigher),
            contentAlignment = Alignment.Center,
        ) {
            if (movie.posterUrl.isNotBlank()) {
                NetworkImage(
                    url = movie.posterUrl,
                    modifier = Modifier.fillMaxSize(),
                    contentDescription = movie.title,
                )
            } else {
                PlayMark(Modifier.size(28.dp), tint = Slate)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = movie.title,
            style = EditorialType.bodySm.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
            color = TextHeadline,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = movie.year ?: providerLabel(movie.provider),
            style = EditorialType.caption,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Compact latest-episode row: small 16:9 thumb, title and meta. */
@Composable
private fun TvEpisodeRow(
    title: String,
    meta: String,
    thumbUrl: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .tvClickable(shape = CardShape10, focusScale = 1.01f, onClick = onClick)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(152.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(SurfaceHigher),
                contentAlignment = Alignment.Center,
            ) {
                if (thumbUrl.isNotBlank()) {
                    NetworkImage(
                        url = thumbUrl,
                        modifier = Modifier.fillMaxSize(),
                        contentDescription = title,
                        maxDimension = 720,
                    )
                } else {
                    PlayMark(Modifier.size(20.dp), tint = Slate)
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = EditorialType.bodySm.copy(fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold),
                    color = TextHeadline,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = meta,
                    style = EditorialType.caption,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        HorizontalDivider(color = HairlineDark)
    }
}

/** Single-line provider notice; the whole row is focusable and retries on OK. */
@Composable
private fun TvProviderNotice(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = HomePadding)
            .padding(bottom = 8.dp)
            .tvClickable(shape = RoundedCornerShape(8.dp), focusScale = 1.01f, onClick = onRetry)
            .background(SurfaceHigher, RoundedCornerShape(8.dp))
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(3.dp).height(14.dp).background(Slate))
        Spacer(Modifier.width(10.dp))
        Text(
            text = message,
            style = EditorialType.caption.copy(fontSize = 13.sp, lineHeight = 18.sp),
            color = TextSecondary,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = "Coba lagi",
            style = EditorialType.caption.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold),
            color = TextHeadline,
        )
    }
}

/** Static skeleton: flat blocks only, no shimmer or infinite animation on TV. */
@Composable
private fun TvHomeSkeleton(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = HomePadding)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp)
                .background(SurfaceDark, RoundedCornerShape(14.dp))
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .height(156.dp)
                    .aspectRatio(16f / 9f)
                    .background(SurfaceHigher, CardShape10),
            )
            Spacer(Modifier.width(22.dp))
            Column(Modifier.weight(1f)) {
                Box(Modifier.fillMaxWidth(0.22f).height(12.dp).background(Graphite))
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth(0.55f).height(26.dp).background(SurfaceHigher))
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth(0.32f).height(12.dp).background(Graphite))
                Spacer(Modifier.height(20.dp))
                Box(Modifier.width(140.dp).height(32.dp).background(SurfaceHigher, PillShape))
            }
        }
        Spacer(Modifier.height(28.dp))
        Box(Modifier.fillMaxWidth(0.24f).height(22.dp).background(SurfaceHigher))
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(RailGap)) {
            repeat(7) {
                Column(Modifier.width(PosterWidth)) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(2f / 3f)
                            .background(SurfaceHigher, CardShape10),
                    )
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth(0.85f).height(12.dp).background(Graphite))
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.fillMaxWidth(0.5f).height(10.dp).background(Graphite))
                }
            }
        }
    }
}

/** Compact error with a glowing retry pill. */
@Composable
private fun TvHomeError(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = HomePadding, vertical = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Gagal memuat beranda",
            style = EditorialType.headlineSm,
            color = TextHeadline,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = friendlyErrorMessage(message),
            style = EditorialType.bodySm,
            color = TextSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        DarkPill("Coba lagi", onClick = onRetry)
    }
}

/** Empty feed with a glowing reload pill. */
@Composable
private fun TvHomeEmpty(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = HomePadding, vertical = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Belum ada tayangan",
            style = EditorialType.headlineSm,
            color = TextHeadline,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Feed sedang kosong. Coba muat ulang beberapa saat lagi.",
            style = EditorialType.bodySm,
            color = TextSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        DarkPill("Muat ulang", onClick = onRetry)
    }
}
