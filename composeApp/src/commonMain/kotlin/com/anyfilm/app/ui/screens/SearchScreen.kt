package com.anyfilm.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import com.anyfilm.app.ui.tv.tvClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anyfilm.app.data.AppStorage
import com.anyfilm.app.data.ArchiveApi
import com.anyfilm.app.data.Movie
import com.anyfilm.app.data.Provider
import com.anyfilm.app.data.TrendingTopics
import com.anyfilm.app.data.provider.SharedAniFamClient
import com.anyfilm.app.data.provider.SharedMovieBoxClient
import com.anyfilm.app.data.provider.parseMovieBoxPage
import com.anyfilm.app.theme.EditorialType
import com.anyfilm.app.theme.Spacing
import com.anyfilm.app.theme.TvCinemaCard
import com.anyfilm.app.theme.TvCinemaCardRaised
import com.anyfilm.app.theme.TvCinemaCrimson
import com.anyfilm.app.theme.TvCinemaGlassLight
import com.anyfilm.app.theme.TvCinemaInk
import com.anyfilm.app.theme.TvCinemaMuted
import com.anyfilm.app.theme.TvCinemaStroke
import com.anyfilm.app.theme.TvCinemaStrokeMed
import com.anyfilm.app.theme.TvCinemaSurface
import com.anyfilm.app.theme.TvFocusWhite
import com.anyfilm.app.ui.components.ChoicePill
import com.anyfilm.app.ui.components.ErrorBlock
import com.anyfilm.app.ui.components.LoadingBlock
import com.anyfilm.app.ui.components.NetworkImage
import com.anyfilm.app.ui.components.friendlyErrorMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val MAX_SEARCH_SUGGESTIONS = 8
private const val MAX_SEARCH_HISTORY = 5
private const val SEARCH_HISTORY_KEY = "search_history"

/** Last few searched terms, newest first, persisted through [AppStorage]. */
private object SearchHistoryStore {
    fun load(): List<String> =
        AppStorage.getString(SEARCH_HISTORY_KEY)
            ?.split('\n')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.distinct()
            ?.take(MAX_SEARCH_HISTORY)
            .orEmpty()

    fun save(entries: List<String>) {
        val trimmed = entries
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_SEARCH_HISTORY)
        if (trimmed.isEmpty()) {
            AppStorage.remove(SEARCH_HISTORY_KEY)
        } else {
            AppStorage.putString(SEARCH_HISTORY_KEY, trimmed.joinToString("\n"))
        }
    }

    /**
     * Pushes [query] to the front. An entry that is just a prefix typed on the
     * way to this query (e.g. "bat" before "batman") is replaced, not kept.
     */
    fun record(query: String, current: List<String>): List<String> {
        val q = query.trim()
        if (q.length < 2) return current
        var rest = current.filterNot { it.equals(q, ignoreCase = true) }
        if (rest.firstOrNull()?.let { q.startsWith(it, ignoreCase = true) } == true) {
            rest = rest.drop(1)
        }
        val updated = (listOf(q) + rest).take(MAX_SEARCH_HISTORY)
        save(updated)
        return updated
    }

    fun remove(query: String, current: List<String>): List<String> {
        val updated = current.filterNot { it.equals(query, ignoreCase = true) }
        save(updated)
        return updated
    }
}

/**
 * Trending MovieBox titles, fetched once per app session and reused for the
 * local half of the search suggestions. Failures are cached too, so typing
 * never retries the request on every keystroke.
 */
private object TrendingSuggestionCache {
    private var movies: List<Movie>? = null

    suspend fun get(): List<Movie> {
        movies?.let { return it }
        val fetched = try {
            SharedMovieBoxClient.trendingMovies()
        } catch (c: CancellationException) {
            throw c
        } catch (_: Exception) {
            emptyList()
        }
        movies = fetched
        return fetched
    }
}

/**
 * Dedupes by provider+id and floats the closest title matches first:
 * exact → prefix → contains → rest, shorter titles first inside each bucket.
 */
internal fun rankSearchResults(query: String, items: List<Movie>): List<Movie> {
    val q = query.trim().lowercase()
    val distinct = items.distinctBy { "${it.provider}:${it.id}" }
    if (q.isEmpty()) return distinct
    return distinct.sortedWith(
        compareByDescending<Movie> { it.title.trim().lowercase() == q }
            .thenByDescending { it.title.lowercase().startsWith(q) }
            .thenByDescending { it.title.lowercase().contains(q) }
            .thenBy { it.title.length }
            .thenByDescending { it.year?.toIntOrNull() ?: 0 },
    )
}

/** Result ordering offered above the list. */
private enum class SearchSort(val label: String) {
    Relevance("Relevansi"),
    Newest("Terbaru"),
}

/**
 * Relevance keeps the order from [rankSearchResults]. Newest orders by year
 * because [Movie] carries no release date; undated titles go last.
 */
private fun applySearchSort(items: List<Movie>, sort: SearchSort): List<Movie> = when (sort) {
    SearchSort.Relevance -> items
    SearchSort.Newest -> items.sortedWith(
        compareByDescending<Movie> { it.year?.toIntOrNull() ?: Int.MIN_VALUE }
            .thenBy { it.title.lowercase() },
    )
}

@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onOpen: (Movie) -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Movie>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var noResults by remember { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }
    var suggestions by remember { mutableStateOf<List<Movie>>(emptyList()) }
    var history by remember { mutableStateOf(SearchHistoryStore.load()) }
    var providerFilter by remember { mutableStateOf<Provider?>(null) }
    var sort by remember { mutableStateOf(SearchSort.Relevance) }
    // MovieBox paging for the current query: the page already shown and whether more may exist.
    var movieBoxPage by remember { mutableStateOf(0) }
    var hasMoreMovieBox by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var loadMoreError by remember { mutableStateOf<String?>(null) }
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

    // Debounced suggestions while the query is still short (1-2 chars). Keyed
    // on the query so a new keystroke cancels the previous job.
    LaunchedEffect(query) {
        val trimmed = query.trim()
        if (trimmed.length !in 1..2) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        delay(250)
        val local = rankSearchResults(
            trimmed,
            TrendingSuggestionCache.get().filter { it.title.contains(trimmed, ignoreCase = true) },
        )
        val aniFam = try {
            SharedAniFamClient.searchSuggest(trimmed)
        } catch (c: CancellationException) {
            throw c
        } catch (_: Exception) {
            emptyList()
        }
        suggestions = (aniFam + local)
            .distinctBy { "${it.provider}:${it.id}" }
            .take(MAX_SEARCH_SUGGESTIONS)
    }

    LaunchedEffect(query, reload) {
        if (query.length < 2) {
            results = emptyList()
            error = null
            noResults = false
            loading = false
            providerFilter = null
            movieBoxPage = 0
            hasMoreMovieBox = false
            loadMoreError = null
            return@LaunchedEffect
        }
        delay(450)
        loading = true
        error = null
        noResults = false
        loadMoreError = null
        history = SearchHistoryStore.record(query, history)
        // Old keystrokes must not overwrite newer ones: let cancellation propagate.
        var archiveFailure: Throwable? = null
        var movieBoxFailure: Throwable? = null
        val archive = try {
            ArchiveApi.search(query)
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            archiveFailure = e
            emptyList()
        }
        val movieBox = try {
            SharedMovieBoxClient.searchMovies(query)
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            movieBoxFailure = e
            emptyList()
        }
        val aniFam = try {
            SharedAniFamClient.search(query)
        } catch (c: CancellationException) {
            throw c
        } catch (_: Exception) {
            emptyList()
        }
        results = rankSearchResults(query, archive + movieBox + aniFam)
        movieBoxPage = if (movieBoxFailure == null) 1 else 0
        hasMoreMovieBox = movieBoxFailure == null && movieBox.isNotEmpty()
        if (results.isEmpty()) {
            // A failure with nothing to show is an error; a clean empty answer is "no results".
            val failure = movieBoxFailure ?: archiveFailure
            if (failure != null) {
                error = failure.message ?: "Network error"
            } else {
                noResults = true
            }
        }
        loading = false
    }

    // Appends the next MovieBox page without touching the results already on screen.
    val loadMoreMovieBox: () -> Unit = {
        val keyword = query.trim()
        val basePage = movieBoxPage
        if (!loadingMore && hasMoreMovieBox && keyword.length >= 2) {
            loadingMore = true
            loadMoreError = null
            scope.launch {
                try {
                    val next = parseMovieBoxPage(SharedMovieBoxClient.search(keyword, basePage + 1))
                    // A newer search may have landed while this page was in flight.
                    if (query.trim() == keyword && movieBoxPage == basePage) {
                        movieBoxPage = basePage + 1
                        if (next.isEmpty()) {
                            hasMoreMovieBox = false
                        } else {
                            results = rankSearchResults(keyword, results + next)
                        }
                    }
                } catch (c: CancellationException) {
                    throw c
                } catch (e: Exception) {
                    if (query.trim() == keyword && movieBoxPage == basePage) {
                        loadMoreError = e.message ?: "Gagal memuat halaman berikutnya."
                    }
                } finally {
                    loadingMore = false
                }
            }
        }
    }

    Column(
        modifier
            .fillMaxSize()
            .background(TvCinemaSurface),
    ) {
        // Obsidian top bar with back & rounded search input
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(TvCinemaInk)
                .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "‹",
                style = EditorialType.headlineMd.copy(fontWeight = FontWeight.Bold),
                color = TvFocusWhite,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .tvClickable(focusScale = 1.08f, onClick = onBack)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
            Spacer(Modifier.width(Spacing.sm))
            val searchShape = RoundedCornerShape(12.dp)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(searchShape)
                    .background(TvCinemaCard)
                    .border(1.dp, TvCinemaStrokeMed, searchShape)
                    .padding(horizontal = Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    textStyle = EditorialType.body.copy(color = TvFocusWhite),
                    cursorBrush = SolidColor(TvCinemaCrimson),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester),
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (query.isEmpty()) {
                                Text("Cari film, serial, anime…", style = EditorialType.bodySm, color = TvCinemaMuted)
                            }
                            innerTextField()
                        }
                    },
                )
                if (query.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(percent = 50))
                            .tvClickable(focusScale = 1.15f) { query = "" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("✕", style = EditorialType.caption.copy(fontWeight = FontWeight.Bold), color = TvCinemaMuted)
                    }
                }
            }
        }
        HorizontalDivider(color = TvCinemaStroke)

        if (loading) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(2.5.dp),
                color = TvCinemaCrimson,
                trackColor = TvCinemaCard,
            )
        }

        if (suggestions.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().background(TvCinemaCard)) {
                Text(
                    text = "Saran pencarian",
                    style = EditorialType.caption.copy(fontWeight = FontWeight.SemiBold),
                    color = TvCinemaMuted,
                    modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs),
                )
                suggestions.forEach { item ->
                    SearchSuggestionRow(item) { query = item.title }
                }
                HorizontalDivider(color = TvCinemaStroke)
            }
        }

        when {
            query.length < 2 -> {
                Column(
                    Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = Spacing.lg, vertical = Spacing.lg),
                ) {
                    if (history.isNotEmpty() && suggestions.isEmpty()) {
                        SearchHistorySection(
                            history = history,
                            onPick = { query = it },
                            onRemove = { history = SearchHistoryStore.remove(it, history) },
                        )
                        Spacer(Modifier.height(Spacing.xl))
                    }
                    SearchSectionHeading("Trending")
                    Spacer(Modifier.height(Spacing.md))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        TrendingTopics.forEach { topic ->
                            val chipShape = RoundedCornerShape(percent = 50)
                            Text(
                                text = topic,
                                style = EditorialType.caption.copy(fontWeight = FontWeight.SemiBold),
                                color = TvFocusWhite,
                                modifier = Modifier
                                    .clip(chipShape)
                                    .background(TvCinemaCard)
                                    .border(1.dp, TvCinemaStroke, chipShape)
                                    .tvClickable(shape = chipShape, focusScale = 1.06f) { query = topic }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(Spacing.lg))
                    Text(
                        text = "Ketik minimal 2 huruf untuk mencari di MovieBox, AniFam & Internet Archive.",
                        style = EditorialType.caption,
                        color = TvCinemaMuted,
                    )
                }
            }

            error != null -> ErrorBlock(error!!) { reload++ }

            noResults -> NoResults(query) { query = it }

            loading && results.isEmpty() -> LoadingBlock(label = "Mencari di MovieBox, AniFam & Archive…")

            else -> {
                val movieBoxCount = results.count { it.provider == Provider.MovieBox }
                val aniFamCount = results.count { it.provider == Provider.AniFam }
                val archiveCount = results.count { it.provider == Provider.Archive }
                val filteredResults = if (providerFilter == null) {
                    results
                } else {
                    results.filter { it.provider == providerFilter }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChoicePill("Semua", selected = providerFilter == null) { providerFilter = null }
                    listOf(Provider.MovieBox, Provider.AniFam, Provider.Archive).forEach { provider ->
                        ChoicePill(provider.name, selected = providerFilter == provider) {
                            providerFilter = provider
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Urutkan", style = EditorialType.caption, color = TvCinemaMuted)
                    SearchSort.entries.forEach { option ->
                        ChoicePill(option.label, selected = sort == option) { sort = option }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${filteredResults.size} hasil · MovieBox $movieBoxCount · AniFam $aniFamCount · Archive $archiveCount",
                        style = EditorialType.caption,
                        color = TvCinemaMuted,
                    )
                }
                val visibleResults = applySearchSort(filteredResults, sort)
                if (visibleResults.isEmpty()) {
                    Column(Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.lg)) {
                        Text(
                            text = "Tidak ada hasil${providerFilter?.let { " dari ${it.name}" } ?: ""}.",
                            style = EditorialType.bodySm,
                            color = TvCinemaMuted,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        items(visibleResults, key = { "${it.provider}:${it.id}" }) { item ->
                            SearchResultRow(item) { onOpen(item) }
                        }
                        if ((providerFilter == null || providerFilter == Provider.MovieBox) &&
                            (hasMoreMovieBox || loadingMore || loadMoreError != null)
                        ) {
                            item {
                                LoadMoreMovieBoxRow(
                                    loading = loadingMore,
                                    error = loadMoreError,
                                    onClick = loadMoreMovieBox,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchSectionHeading(title: String) {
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
private fun NoResults(query: String, onSuggestion: (String) -> Unit) {
    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.lg, vertical = Spacing.xl),
    ) {
        SearchSectionHeading("Tidak ditemukan")
        Spacer(Modifier.height(Spacing.md))
        Text(
            text = "\"$query\" tidak ada di MovieBox, AniFam, atau Internet Archive.",
            style = EditorialType.headlineSm,
            color = TvFocusWhite,
        )
        Spacer(Modifier.height(Spacing.sm))
        Text("Coba ejaan lain atau salah satu judul trending:", style = EditorialType.bodySm, color = TvCinemaMuted)
        Spacer(Modifier.height(Spacing.md))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            TrendingTopics.take(6).forEach { topic ->
                ChoicePill(topic, selected = false) { onSuggestion(topic) }
            }
        }
    }
}

@Composable
private fun SearchHistorySection(
    history: List<String>,
    onPick: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        SearchSectionHeading("Pencarian terakhir")
        Spacer(Modifier.height(Spacing.sm))
        val containerShape = RoundedCornerShape(12.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(containerShape)
                .background(TvCinemaCard)
                .border(1.dp, TvCinemaStroke, containerShape),
        ) {
            history.forEachIndexed { index, term ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvClickable(focusScale = 1.01f) { onPick(term) }
                        .padding(start = Spacing.md, end = Spacing.xs, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = term,
                        style = EditorialType.bodySm,
                        color = TvFocusWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier.size(36.dp).tvClickable(focusScale = 1.15f) { onRemove(term) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("✕", style = EditorialType.caption, color = TvCinemaMuted)
                    }
                }
                if (index < history.lastIndex) {
                    HorizontalDivider(color = TvCinemaStroke)
                }
            }
        }
    }
}

/** Trailing row of the MovieBox results: fetches the next page while keeping what is shown. */
@Composable
private fun LoadMoreMovieBoxRow(
    loading: Boolean,
    error: String?,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (loading) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(2.5.dp),
                color = TvCinemaCrimson,
                trackColor = TvCinemaCard,
            )
            Spacer(Modifier.height(Spacing.sm))
            Text("Memuat lebih banyak…", style = EditorialType.caption, color = TvCinemaMuted)
        } else {
            ChoicePill("Muat lebih banyak", selected = false, onClick = onClick)
        }
        if (error != null) {
            Spacer(Modifier.height(Spacing.xs))
            Text(
                text = friendlyErrorMessage(error),
                style = EditorialType.caption,
                color = TvCinemaMuted,
            )
        }
    }
}

@Composable
private fun SearchSuggestionRow(item: Movie, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tvClickable(focusScale = 1.02f, onClick = onClick)
            .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NetworkImage(
            url = item.posterUrl,
            modifier = Modifier
                .width(32.dp)
                .height(48.dp)
                .clip(RoundedCornerShape(6.dp)),
            contentDescription = item.title,
        )
        Spacer(Modifier.width(Spacing.md))
        Text(
            text = item.title,
            style = EditorialType.bodySm,
            color = TvFocusWhite,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(Spacing.sm))
        SearchProviderBadge(item.provider.name)
    }
}

@Composable
private fun SearchResultRow(item: Movie, onClick: () -> Unit) {
    val cardShape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(TvCinemaCard)
            .border(1.dp, TvCinemaStroke, cardShape)
            .tvClickable(shape = cardShape, focusScale = 1.01f, onClick = onClick)
            .padding(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(56.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(8.dp))
                .background(TvCinemaCardRaised),
        ) {
            NetworkImage(
                url = item.posterUrl,
                modifier = Modifier.fillMaxSize(),
                contentDescription = item.title,
            )
        }
        Spacer(Modifier.width(Spacing.md))
        Column(Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = EditorialType.bodySm.copy(fontWeight = FontWeight.Bold),
                color = TvFocusWhite,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                SearchProviderBadge(item.provider.name)
                item.year?.takeIf { it.isNotBlank() }?.let { year ->
                    Text(
                        text = year,
                        style = EditorialType.caption,
                        color = TvCinemaMuted,
                    )
                }
            }
        }
        Spacer(Modifier.width(Spacing.sm))
        Text("›", style = EditorialType.headlineSm, color = TvCinemaMuted)
    }
}

@Composable
private fun SearchProviderBadge(label: String) {
    Text(
        text = label,
        style = EditorialType.caption.copy(fontWeight = FontWeight.SemiBold, fontSize = 10.sp),
        color = TvFocusWhite,
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(TvCinemaGlassLight)
            .border(1.dp, TvCinemaStroke, RoundedCornerShape(5.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}
