package com.anyfilm.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.anyfilm.app.data.ArchiveApi
import com.anyfilm.app.data.Movie
import com.anyfilm.app.data.Provider
import com.anyfilm.app.data.WatchEntry
import com.anyfilm.app.data.WatchHistory
import com.anyfilm.app.data.provider.MovieBoxSection
import com.anyfilm.app.data.provider.SharedAniFamClient
import com.anyfilm.app.data.provider.SharedMovieBoxClient
import com.anyfilm.app.theme.AppFontFamily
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
import com.anyfilm.app.ui.components.DarkPill
import com.anyfilm.app.ui.components.EditorialSkeleton
import com.anyfilm.app.ui.components.ErrorBlock
import com.anyfilm.app.ui.components.NetworkImage
import com.anyfilm.app.ui.components.PlayMark
import com.anyfilm.app.ui.tv.TvHomeContent
import com.anyfilm.app.ui.tv.isTvUi
import kotlinx.coroutines.CancellationException

/** Tabs on the MovieBox BFF: 2 = film, 5 = serial, 8 = anime, 29 = Indonesia. */
private val HomeTabs = listOf(2, 5, 8, 29)

/** One block of the home feed below the hero. Shared by the phone and TV layouts. */
internal enum class HomeBlockKind { Rail, Ranked, Episodes }

internal data class HomeBlock(
    val key: String,
    val title: String,
    val movies: List<Movie>,
    val kind: HomeBlockKind = HomeBlockKind.Rail,
    /** Caps the rail strip without touching the full list shown by "See All". */
    val railLimit: Int? = null,
) {
    /** A block belongs to the provider of its first item. */
    val provider: Provider? get() = movies.firstOrNull()?.provider
}

/** Stable partition: the active provider's blocks lead, everyone else keeps their order. */
internal fun List<HomeBlock>.prioritized(provider: Provider?): List<HomeBlock> =
    if (provider == null) this else sortedWith(compareBy { if (it.provider == provider) 0 else 1 })

/**
 * Builds the feed rows below the hero: MovieBox sections (one ranked column),
 * the latest AniFam episodes, two AniFam rails and the Internet Archive rail.
 * Pure function so both the phone column and the TV lazy list derive the same
 * blocks (the TV side memoises the result with `remember`).
 */
internal fun homeBlocks(
    sections: List<MovieBoxSection>,
    aniFamSections: List<MovieBoxSection>,
    archive: List<Movie>,
    hero: Movie?,
): List<HomeBlock> {
    val latestEpisodes = aniFamSections.firstOrNull {
        it.title.contains("latest", ignoreCase = true) ||
            it.title.contains("episode", ignoreCase = true)
    }
    return buildList {
        sections.take(9).forEachIndexed { index, section ->
            add(
                HomeBlock(
                    key = "moviebox:${section.title}",
                    title = section.title,
                    movies = section.movies,
                    // Editorial break: one section becomes a ranked column.
                    kind = if (index == 1) HomeBlockKind.Ranked else HomeBlockKind.Rail,
                ),
            )
        }
        if (latestEpisodes != null) {
            val episodes = latestEpisodes.movies
                .filterNot { it.sameAs(hero) }
                .take(6)
            if (episodes.isNotEmpty()) {
                add(
                    HomeBlock(
                        key = "anifam:episodes",
                        title = "Episode terbaru · AniFam",
                        movies = episodes,
                        kind = HomeBlockKind.Episodes,
                    ),
                )
            }
        }
        aniFamSections
            .filterNot { it.title == latestEpisodes?.title }
            .take(2)
            .forEach { section ->
                add(
                    HomeBlock(
                        key = "anifam:${section.title}",
                        title = "AniFam · ${section.title}",
                        movies = section.movies,
                    ),
                )
            }
        if (archive.isNotEmpty()) {
            add(
                HomeBlock(
                    key = "archive",
                    title = "Internet Archive",
                    movies = archive,
                    railLimit = 20,
                ),
            )
        }
    }
}

private fun Set<String>.toggle(key: String): Set<String> =
    if (key in this) this - key else this + key

/** Keeps cancellation propagating: a reload must not swallow a cancelled request. */
private suspend fun <T> fetch(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (c: CancellationException) {
    throw c
} catch (t: Throwable) {
    Result.failure(t)
}

private fun Throwable?.failureMessage(fallback: String): String? =
    this?.let { it.message?.takeIf { message -> message.isNotBlank() } ?: fallback }

private fun providerLabel(provider: Provider): String = when (provider) {
    Provider.MovieBox -> "MovieBox"
    Provider.AniFam -> "AniFam"
    Provider.Archive -> "Internet Archive"
}

private fun Movie.sameAs(other: Movie?): Boolean =
    other != null && provider == other.provider && id == other.id

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onSearch: () -> Unit = {},
    onOpen: (Movie) -> Unit = {},
    onResume: (WatchEntry) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var archive by remember { mutableStateOf<List<Movie>>(emptyList()) }
    var sections by remember { mutableStateOf<List<MovieBoxSection>>(emptyList()) }
    var aniFamSections by remember { mutableStateOf<List<MovieBoxSection>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var archiveError by remember { mutableStateOf<String?>(null) }
    var movieBoxError by remember { mutableStateOf<String?>(null) }
    var aniFamError by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    // Home is personalised lightly: the provider picked in Profile leads the feed.
    var preferredProvider by remember { mutableStateOf<Provider?>(null) }
    // Sections expanded in place ("See All"), keyed by block key so a reload keeps them.
    var expandedBlocks by remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(reload) {
        preferredProvider = AppStorage.getString("pref_active_provider")
            ?.let { stored -> Provider.entries.firstOrNull { it.name == stored } }
        // A refresh keeps the current feed on screen; only the first load shows the skeleton.
        val hasContent = archive.isNotEmpty() || sections.isNotEmpty() || aniFamSections.isNotEmpty()
        if (hasContent) refreshing = true else loading = true
        error = null

        val archiveResult = fetch { ArchiveApi.home() }
        archiveError = archiveResult.exceptionOrNull().failureMessage("Internet Archive tidak merespons")
        archiveResult.onSuccess { archive = it }

        val collected = mutableListOf<MovieBoxSection>()
        var movieBoxFailure: Throwable? = null
        var failedTabs = 0
        for (tab in HomeTabs) {
            fetch { SharedMovieBoxClient.homeSections(tab) }
                .onSuccess { rows ->
                    rows.forEach { section ->
                        if (collected.none { it.title.equals(section.title, ignoreCase = true) }) {
                            collected.add(section)
                        }
                    }
                }
                .onFailure {
                    failedTabs++
                    movieBoxFailure = it
                }
        }
        movieBoxError = movieBoxFailure.failureMessage("MovieBox tidak merespons")
        // A failed refresh keeps the previous rows instead of blanking the feed.
        if (collected.isNotEmpty() || failedTabs == 0) sections = collected

        val aniFamResult = fetch { SharedAniFamClient.homeSections() }
        aniFamError = aniFamResult.exceptionOrNull().failureMessage("AniFam tidak merespons")
        aniFamResult.onSuccess { aniFamSections = it }

        if (archive.isEmpty() && sections.isEmpty() && aniFamSections.isEmpty()) {
            error = listOfNotNull(archiveError, movieBoxError, aniFamError).firstOrNull()
        }
        loading = false
        refreshing = false
    }

    if (isTvUi()) {
        // TV: one LazyColumn of sections with horizontal LazyRows inside, no
        // nested vertical scrollables, no pull-to-refresh and no animation loops.
        TvHomeContent(
            archive = archive,
            sections = sections,
            aniFamSections = aniFamSections,
            loading = loading,
            error = error,
            archiveError = archiveError,
            movieBoxError = movieBoxError,
            aniFamError = aniFamError,
            preferredProvider = preferredProvider,
            history = WatchHistory.entries,
            expandedBlocks = expandedBlocks,
            onToggleExpanded = { key -> expandedBlocks = expandedBlocks.toggle(key) },
            onOpen = onOpen,
            onResume = onResume,
            onReload = { reload++ },
            modifier = modifier,
        )
        return
    }

    val validHistory = remember(WatchHistory.entries) {
        WatchHistory.entries
            .filter { it.title.isNotBlank() && (it.subjectId.isNotBlank() || it.streamUrl.isNotBlank()) }
            .distinctBy { it.key.ifBlank { "${it.subjectId}:${it.se}:${it.ep}:${it.streamUrl}" } }
    }

    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = { if (!loading && !refreshing) reload++ },
        modifier = modifier.fillMaxSize().background(TvCinemaSurface),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            CinemaMobileTopBar(onSearch = onSearch)

            when {
                loading -> EditorialSkeleton()
                error != null -> ErrorBlock(error!!) { reload++ }
                else -> {
                    val hero = sections.firstOrNull()?.movies?.firstOrNull()
                        ?: aniFamSections.firstOrNull()?.movies?.firstOrNull()
                        ?: archive.firstOrNull()
                    val notices = listOfNotNull(
                        archiveError?.let { "Internet Archive gagal dimuat" },
                        movieBoxError?.let {
                            if (sections.isEmpty()) "MovieBox gagal dimuat" else "Sebagian MovieBox gagal dimuat"
                        },
                        aniFamError?.let { "AniFam gagal dimuat" },
                    )

                    if (hero != null) {
                        val heroResume = validHistory.firstOrNull {
                            it.subjectId == hero.id || it.title.equals(hero.title, ignoreCase = true)
                        }
                        MobileHeroBanner(
                            movie = hero,
                            hasResume = heroResume != null,
                            onPlay = {
                                if (heroResume != null) onResume(heroResume) else onOpen(hero)
                            },
                            onInfo = { onOpen(hero) },
                        )
                    }

                    if (validHistory.isNotEmpty()) {
                        Column(Modifier.padding(horizontal = Spacing.lg)) {
                            Spacer(Modifier.height(Spacing.xl))
                            CinemaSectionTitle("Lanjutkan menonton")
                            Spacer(Modifier.height(Spacing.md))
                        }
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                            contentPadding = PaddingValues(horizontal = Spacing.lg),
                        ) {
                            items(
                                items = validHistory.take(10),
                                key = { it.key.ifBlank { "${it.subjectId}:${it.se}:${it.ep}:${it.streamUrl}" } },
                            ) { entry ->
                                ResumeCard(entry) { onResume(entry) }
                            }
                        }
                    }

                    notices.forEach { message ->
                        Spacer(Modifier.height(Spacing.md))
                        ProviderNotice(message, onRetry = { reload++ })
                    }

                    if (hero == null && sections.isEmpty() && aniFamSections.isEmpty() && archive.isEmpty()) {
                        HomeEmptyState(onRetry = { reload++ })
                    } else {
                        val blocks = homeBlocks(sections, aniFamSections, archive, hero)
                            .prioritized(preferredProvider)

                        blocks.forEach { block ->
                            when (block.kind) {
                                HomeBlockKind.Episodes -> EpisodeSection(
                                    title = block.title,
                                    movies = block.movies,
                                    onOpen = onOpen,
                                )

                                HomeBlockKind.Ranked -> RankingSection(
                                    title = block.title,
                                    movies = block.movies,
                                    hero = hero,
                                    onOpen = onOpen,
                                    expanded = block.key in expandedBlocks,
                                    onToggleExpanded = {
                                        expandedBlocks = expandedBlocks.toggle(block.key)
                                    },
                                )

                                HomeBlockKind.Rail -> RailSection(
                                    title = block.title,
                                    movies = block.movies,
                                    hero = hero,
                                    onOpen = onOpen,
                                    expanded = block.key in expandedBlocks,
                                    onToggleExpanded = {
                                        expandedBlocks = expandedBlocks.toggle(block.key)
                                    },
                                    railLimit = block.railLimit ?: Int.MAX_VALUE,
                                )
                            }
                        }

                        Spacer(Modifier.height(Spacing.xxl))
                    }
                }
            }
        }
    }
}

/** Sleek obsidian cinema top bar for mobile home. */
@Composable
private fun CinemaMobileTopBar(onSearch: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(TvCinemaInk)
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(TvCinemaCrimson),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "AF",
                style = EditorialType.headlineSm.copy(
                    fontFamily = AppFontFamily,
                    fontWeight = FontWeight.Black,
                    fontSize = 13.sp,
                ),
                color = TvFocusWhite,
            )
        }
        Spacer(Modifier.width(Spacing.sm))
        Text(
            text = "ANYFILM",
            style = EditorialType.headlineSm.copy(
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.4.sp,
            ),
            color = TvFocusWhite,
        )
        Spacer(Modifier.weight(1f))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(percent = 50))
                .background(TvCinemaCard)
                .border(1.dp, TvCinemaStroke, RoundedCornerShape(percent = 50))
                .clickable(onClick = onSearch)
                .padding(horizontal = 14.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "Cari film…",
                style = EditorialType.caption.copy(fontWeight = FontWeight.SemiBold),
                color = TvCinemaMuted,
            )
        }
    }
}

/** Full-bleed Netflix-style mobile hero banner with layered scrim and dual CTAs. */
@Composable
private fun MobileHeroBanner(
    movie: Movie,
    hasResume: Boolean,
    onPlay: () -> Unit,
    onInfo: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm)
            .aspectRatio(0.76f)
            .clip(shape)
            .background(TvCinemaCard)
            .border(1.dp, TvCinemaStrokeMed, shape)
            .clickable(onClick = onInfo),
    ) {
        if (movie.posterUrl.isNotBlank()) {
            NetworkImage(
                url = movie.posterUrl,
                modifier = Modifier.fillMaxSize(),
                contentDescription = movie.title,
            )
        }
        // Multi-stop dark cinema scrim for crisp legibility over bright artwork.
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to TvCinemaInk.copy(alpha = 0.25f),
                        0.42f to Color.Transparent,
                        0.68f to TvCinemaInk.copy(alpha = 0.72f),
                        0.88f to TvCinemaInk.copy(alpha = 0.94f),
                        1.0f to TvCinemaInk,
                    ),
                ),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(Spacing.lg),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(TvCinemaCrimsonSoft)
                        .border(1.dp, TvCinemaCrimson.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = "UTAMA",
                        style = EditorialType.caption.copy(fontWeight = FontWeight.Bold, fontSize = 10.sp),
                        color = TvCinemaCrimson,
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(TvCinemaGlassLight)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = providerLabel(movie.provider),
                        style = EditorialType.caption.copy(fontWeight = FontWeight.SemiBold, fontSize = 10.sp),
                        color = TvFocusWhite,
                    )
                }
                movie.year?.takeIf { it.isNotBlank() }?.let { year ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(TvCinemaGlassLight)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = year,
                            style = EditorialType.caption.copy(fontWeight = FontWeight.SemiBold, fontSize = 10.sp),
                            color = TvFocusWhite,
                        )
                    }
                }
            }
            Spacer(Modifier.height(Spacing.sm))
            Text(
                text = movie.title,
                style = EditorialType.headlineLg.copy(fontWeight = FontWeight.ExtraBold),
                color = TvFocusWhite,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(Spacing.md))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                // High-contrast pure white Play CTA
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(TvFocusWhite)
                        .clickable(onClick = onPlay),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlayMark(Modifier.size(13.dp), tint = Ink)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (hasResume) "Lanjutkan" else "Putar",
                        style = EditorialType.button.copy(fontWeight = FontWeight.Bold),
                        color = Ink,
                    )
                }
                // Frosted glass Info CTA
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(TvCinemaGlassLight)
                        .border(1.dp, TvCinemaStrokeMed, RoundedCornerShape(10.dp))
                        .clickable(onClick = onInfo),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Info",
                        style = EditorialType.button.copy(fontWeight = FontWeight.SemiBold),
                        color = TvFocusWhite,
                    )
                }
            }
        }
    }
}

@Composable
private fun CinemaSectionTitle(title: String, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .width(3.5.dp)
                .height(18.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(TvCinemaCrimson),
        )
        Spacer(Modifier.width(Spacing.sm))
        Text(
            text = title,
            style = EditorialType.headlineSm.copy(fontWeight = FontWeight.Bold),
            color = TvFocusWhite,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Poster rail: 2:3 cards in a horizontal strip. "See All" swaps the strip for
 * the full grid in place, and the same action brings the rail back.
 */
@Composable
private fun RailSection(
    title: String,
    movies: List<Movie>,
    hero: Movie?,
    onOpen: (Movie) -> Unit,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    modifier: Modifier = Modifier,
    railLimit: Int = Int.MAX_VALUE,
) {
    val railItems = remember(movies, hero) {
        movies.filterNot { it.sameAs(hero) }.distinctBy { "${it.provider}:${it.id}" }
    }
    if (railItems.isEmpty()) return
    Column(modifier.padding(horizontal = Spacing.lg)) {
        Spacer(Modifier.height(Spacing.xl))
        SectionHeader(
            title = title,
            count = railItems.size,
            expanded = expanded,
            onToggle = onToggleExpanded,
        )
        Spacer(Modifier.height(Spacing.md))
        if (expanded) {
            ExpandedSection(movies = railItems, onOpen = onOpen, onCollapse = onToggleExpanded)
        }
    }
    if (!expanded) {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            contentPadding = PaddingValues(horizontal = Spacing.lg),
        ) {
            items(
                items = railItems.take(railLimit),
                key = { "${it.provider}:${it.id}" },
            ) { item ->
                MobilePosterCard(
                    title = item.title,
                    meta = item.year ?: providerLabel(item.provider),
                    posterUrl = item.posterUrl,
                    onClick = { onOpen(item) },
                )
            }
        }
    }
}

/** Mobile 2:3 cinema poster card with rounded corners and subtle border. */
@Composable
private fun MobilePosterCard(
    title: String,
    meta: String,
    posterUrl: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cardShape = RoundedCornerShape(12.dp)
    Column(modifier.width(126.dp).clickable(onClick = onClick)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(cardShape)
                .background(TvCinemaCard)
                .border(1.dp, TvCinemaStroke, cardShape),
            contentAlignment = Alignment.Center,
        ) {
            if (posterUrl.isNotBlank()) {
                NetworkImage(
                    url = posterUrl,
                    modifier = Modifier.fillMaxSize(),
                    contentDescription = title,
                )
            } else {
                PlayMark(Modifier.size(22.dp), tint = TvCinemaMuted)
            }
        }
        Spacer(Modifier.height(Spacing.xs))
        Text(
            text = title,
            style = EditorialType.bodySm.copy(fontWeight = FontWeight.SemiBold),
            color = TvFocusWhite,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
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

/** Ranked list: bold crimson/muted rank numerals on obsidian card rows. */
@Composable
private fun RankingSection(
    title: String,
    movies: List<Movie>,
    hero: Movie?,
    onOpen: (Movie) -> Unit,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ranked = remember(movies, hero) {
        movies.filterNot { it.sameAs(hero) }.distinctBy { "${it.provider}:${it.id}" }
    }
    if (ranked.isEmpty()) return
    Column(modifier.padding(horizontal = Spacing.lg)) {
        Spacer(Modifier.height(Spacing.xl))
        SectionHeader(
            title = title,
            count = ranked.size,
            expanded = expanded,
            onToggle = onToggleExpanded,
        )
        Spacer(Modifier.height(Spacing.md))
        if (expanded) {
            ExpandedSection(movies = ranked, onOpen = onOpen, onCollapse = onToggleExpanded)
        } else {
            val containerShape = RoundedCornerShape(14.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(containerShape)
                    .background(TvCinemaCard)
                    .border(1.dp, TvCinemaStroke, containerShape),
            ) {
                ranked.take(8).forEachIndexed { index, item ->
                    val rank = index + 1
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpen(item) }
                            .padding(horizontal = Spacing.md, vertical = Spacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = rank.toString().padStart(2, '0'),
                            style = EditorialType.headlineMd.copy(fontWeight = FontWeight.Black),
                            color = if (rank <= 3) TvCinemaCrimson else TvCinemaMuted,
                            modifier = Modifier.width(38.dp),
                        )
                        if (item.posterUrl.isNotBlank()) {
                            NetworkImage(
                                url = item.posterUrl,
                                modifier = Modifier
                                    .width(36.dp)
                                    .aspectRatio(2f / 3f)
                                    .clip(RoundedCornerShape(6.dp)),
                                contentDescription = item.title,
                            )
                            Spacer(Modifier.width(Spacing.md))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                style = EditorialType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                                color = TvFocusWhite,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = item.year ?: providerLabel(item.provider),
                                style = EditorialType.caption,
                                color = TvCinemaMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(Spacing.sm))
                        Text("›", style = EditorialType.headlineSm, color = TvCinemaMuted)
                    }
                    if (index < ranked.take(8).lastIndex) {
                        HorizontalDivider(color = TvCinemaStroke)
                    }
                }
            }
        }
    }
}

/** Latest-episode block: crisp 2:3 / landscape cards under obsidian section title. */
@Composable
private fun EpisodeSection(
    title: String,
    movies: List<Movie>,
    onOpen: (Movie) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (movies.isEmpty()) return
    Column(modifier.padding(horizontal = Spacing.lg)) {
        Spacer(Modifier.height(Spacing.xl))
        CinemaSectionTitle(title)
        Spacer(Modifier.height(Spacing.md))
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            movies.forEach { item ->
                EpisodeRow(
                    title = item.title,
                    meta = listOfNotNull(item.year, "AniFam").joinToString(" · "),
                    thumbUrl = item.posterUrl,
                    onClick = { onOpen(item) },
                )
            }
        }
    }
}

/** Section label with the result count and the See All / close action on the right. */
@Composable
private fun SectionHeader(
    title: String,
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        CinemaSectionTitle(title, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(Spacing.sm))
        Text(
            text = if (expanded) "Tutup" else "Lihat semua · $count",
            style = EditorialType.caption.copy(fontWeight = FontWeight.SemiBold),
            color = if (expanded) TvCinemaMuted else TvFocusWhite,
            modifier = Modifier
                .clip(RoundedCornerShape(percent = 50))
                .background(TvCinemaCard)
                .border(1.dp, TvCinemaStroke, RoundedCornerShape(percent = 50))
                .clickable(onClick = onToggle)
                .padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

/** Full section contents shown in place of the rail: a clean 3-column poster grid. */
@Composable
private fun ExpandedSection(
    movies: List<Movie>,
    onOpen: (Movie) -> Unit,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        Text(
            text = "${movies.size} judul",
            style = EditorialType.caption,
            color = TvCinemaMuted,
        )
        Spacer(Modifier.height(Spacing.md))
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
            movies.chunked(3).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    row.forEach { item ->
                        GridPosterTile(
                            item = item,
                            onClick = { onOpen(item) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        Spacer(Modifier.height(Spacing.lg))
        DarkPill("Kembali ke rail", onClick = onCollapse)
    }
}

/** Grid cell used by the expanded sections; mirrors the rail card's hierarchy. */
@Composable
private fun GridPosterTile(
    item: Movie,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tileShape = RoundedCornerShape(10.dp)
    Column(modifier.clickable(onClick = onClick)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(tileShape)
                .background(TvCinemaCard)
                .border(1.dp, TvCinemaStroke, tileShape),
        ) {
            NetworkImage(
                url = item.posterUrl,
                modifier = Modifier.fillMaxSize(),
                contentDescription = item.title,
            )
        }
        Spacer(Modifier.height(Spacing.xs))
        Text(
            text = item.title,
            style = EditorialType.bodySm.copy(fontWeight = FontWeight.SemiBold),
            color = TvFocusWhite,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = item.year ?: providerLabel(item.provider),
            style = EditorialType.caption,
            color = TvCinemaMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Latest-episode card row. */
@Composable
private fun EpisodeRow(
    title: String,
    meta: String,
    thumbUrl: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
) {
    val rowShape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(TvCinemaCard)
            .border(1.dp, TvCinemaStroke, rowShape)
            .clickable(onClick = onClick)
            .padding(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(108.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
                .background(TvCinemaCardRaised),
            contentAlignment = Alignment.Center,
        ) {
            if (thumbUrl.isNotBlank()) {
                NetworkImage(thumbUrl, Modifier.fillMaxSize(), contentDescription = title)
            } else {
                PlayMark(Modifier.size(18.dp), tint = TvCinemaMuted)
            }
        }
        Spacer(Modifier.width(Spacing.md))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = EditorialType.bodySm.copy(fontWeight = FontWeight.SemiBold),
                color = TvFocusWhite,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = meta,
                style = EditorialType.caption,
                color = TvCinemaMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(Spacing.sm))
        PlayMark(Modifier.size(12.dp), tint = TvCinemaMuted)
    }
}

/** Quiet inline failure: the rest of the feed keeps rendering underneath. */
@Composable
private fun ProviderNotice(
    message: String,
    modifier: Modifier = Modifier,
    onRetry: () -> Unit = {},
) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg)
            .clip(shape)
            .background(TvCinemaCard)
            .border(1.dp, TvCinemaStroke, shape)
            .clickable(onClick = onRetry)
            .padding(horizontal = Spacing.md, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(3.dp)
                .height(14.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(TvCinemaCrimson),
        )
        Spacer(Modifier.width(Spacing.sm))
        Text(
            text = message,
            style = EditorialType.caption,
            color = TvCinemaMuted,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(Spacing.sm))
        Text(
            text = "Coba lagi",
            style = EditorialType.caption.copy(fontWeight = FontWeight.SemiBold),
            color = TvFocusWhite,
        )
    }
}

/** Nothing loaded and nothing failed: say so plainly and offer a reload. */
@Composable
private fun HomeEmptyState(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.huge)) {
        Text("Belum ada tayangan", style = EditorialType.headlineMd, color = TvFocusWhite)
        Spacer(Modifier.height(Spacing.sm))
        Text(
            text = "Feed sedang kosong. Tarik ke bawah untuk memuat ulang atau coba lagi nanti.",
            style = EditorialType.bodySm,
            color = TvCinemaMuted,
        )
        Spacer(Modifier.height(Spacing.lg))
        DarkPill("Muat ulang", onClick = onRetry)
    }
}

/**
 * Continue-watching card: crisp 2:3 portrait poster with layered bottom scrim,
 * play badge, title/episode subtitle, and vivid crimson progress bar.
 */
@Composable
private fun ResumeCard(entry: WatchEntry, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .width(136.dp)
            .aspectRatio(2f / 3f)
            .clip(shape)
            .background(TvCinemaCard)
            .border(1.dp, TvCinemaStroke, shape)
            .clickable(onClick = onClick),
    ) {
        if (entry.posterUrl.isNotBlank()) {
            NetworkImage(
                url = entry.posterUrl,
                modifier = Modifier.fillMaxSize(),
                contentDescription = entry.title,
            )
        }
        // Bottom gradient scrim so title & episode subtitle are always legible.
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.45f to TvCinemaInk.copy(alpha = 0.25f),
                        0.76f to TvCinemaInk.copy(alpha = 0.85f),
                        1.0f to TvCinemaInk.copy(alpha = 0.96f),
                    ),
                ),
        )
        // Translucent centered play badge
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(40.dp)
                .clip(CircleShape)
                .background(TvCinemaInk.copy(alpha = 0.65f))
                .border(1.dp, TvFocusWhite.copy(alpha = 0.45f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            PlayMark(Modifier.size(14.dp), tint = TvFocusWhite)
        }
        // Title & episode/position caption above the crimson progress bar
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = Spacing.sm, end = Spacing.sm, bottom = 10.dp),
        ) {
            Text(
                text = entry.title,
                style = EditorialType.caption.copy(fontWeight = FontWeight.Bold),
                color = TvFocusWhite,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitle = listOfNotNull(
                entry.episodeLabel.takeIf { it.isNotBlank() },
                entry.positionLabel.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = EditorialType.caption.copy(fontSize = 10.sp),
                    color = TvCinemaMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // Vivid crimson progress bar pinned to bottom
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(3.5.dp)
                .background(TvCinemaStroke),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(entry.progress.coerceIn(0.03f, 1f))
                    .height(3.5.dp)
                    .background(TvCinemaCrimson),
            )
        }
    }
}
