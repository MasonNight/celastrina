package dev.celastrina.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.darkColorScheme
import dev.celastrina.core.catalogue.Catalogue
import dev.celastrina.core.catalogue.CatalogueUnreadable
import dev.celastrina.core.catalogue.Search
import dev.celastrina.core.catalogue.Title
import dev.celastrina.core.configuration.ConfigurationChange
import dev.celastrina.core.configuration.ConfigurationService
import dev.celastrina.core.configuration.TmdbKeyInUse
import dev.celastrina.core.failover.FailoverMemory
import dev.celastrina.core.household.ContinueWatching
import dev.celastrina.core.household.Watched
import dev.celastrina.core.household.Watchlist
import dev.celastrina.core.catalogue.TitleReference
import dev.celastrina.core.port.Logger
import dev.celastrina.core.source.Lookup
import dev.celastrina.core.source.StreamLookup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

private sealed interface Screen {
    data object Home : Screen
    data object Search : Screen

    /** [back] is where Back goes: home, or search when it was opened from there. */
    data class MovieDetail(val tmdbId: Int, val back: Screen = Home, val autoPlay: Boolean = false) : Screen

    /** A Continue watching card, resuming. */
    data class Resume(val watched: Watched) : Screen

    /**
     * [season] is the season tab it opens on; null opens on the first. Given [episode], the one just played, it opens on
     * that episode's season with focus on its card; null puts focus on the season tabs.
     */
    data class SeriesDetail(
        val tmdbId: Int,
        val season: Int? = null,
        val back: Screen = Home,
        val autoPlay: Boolean = false,
        val episode: TitleReference.Episode? = null,
    ) : Screen
    data class Player(val request: PlayRequest, val back: Screen) : Screen
    data class Settings(val back: Screen) : Screen
    data class About(val back: Settings) : Screen
    data class TmdbKey(val back: Settings) : Screen
    data class Sources(val back: Settings) : Screen
    data class AddSource(val back: Sources) : Screen
    data class Extensions(val back: Screen) : Screen
}

/**
 * The whole app: home, search, a Movie's or a Series' detail screen, and the player, with Back going one step up.
 * [openMovie] or [openSeries] starts on that Title's detail screen instead of home. A Movie's detail screen asks the
 * Sources [newStreamLookup] has when it opens, and a Series' when an episode is clicked; the Lookup outlives the detail screen, so Failover in the player still gets
 * Streams that arrive late, and can ask the Sources again when its Stream list may have expired. [failoverMemory] orders
 * Play's choice and Failover's candidates. [continueWatching] and [watchlist] are home's first two rows; a Continue
 * watching card resumes playback in one press. [configurationChanges] made from a computer show as notices over any screen.
 * The remote's Menu button ([menuPresses]) opens Settings from anywhere but the player; Settings leads to the Sources
 * (where [configuration] adds and changes them), the Extensions, the TMDB key ([tmdbKey] says which is in use) and About.
 */
@Composable
fun CelastrinaApp(
    catalogue: Catalogue,
    newStreamLookup: () -> StreamLookup,
    logger: Logger,
    failoverMemory: FailoverMemory,
    continueWatching: ContinueWatching,
    watchlist: Watchlist,
    configurationChanges: Flow<ConfigurationChange>,
    configuration: ConfigurationService,
    tmdbKey: TmdbKeyInUse,
    appVersion: String,
    menuPresses: Flow<Unit>,
    openMovie: Int? = null,
    openSeries: Int? = null,
    autoPlay: Boolean = false,
) {
    // Home lives here, so coming back from a detail screen finds its rows, hero and focus as they were.
    val scope = rememberCoroutineScope()
    val home = remember(catalogue) { HomeModel(catalogue, scope) }
    // Search lives from opening the search screen until Back takes it home, so a Title opened from it comes back to
    // the same query and results. Nothing of it is kept after that.
    var search by remember { mutableStateOf<Search?>(null) }
    var openedFromSearch by remember { mutableStateOf<Title?>(null) }
    var searchGrid by remember { mutableStateOf(LazyGridState()) }
    val lookupScope = rememberCoroutineScope()
    var screen by remember {
        mutableStateOf(
            openMovie?.let { Screen.MovieDetail(it, autoPlay = autoPlay) }
                ?: openSeries?.let { Screen.SeriesDetail(it, season = 1.takeIf { autoPlay }, autoPlay = autoPlay) }
                ?: Screen.Home,
        )
    }

    LaunchedEffect(menuPresses) {
        menuPresses.collect {
            when (val s = screen) {
                is Screen.Player, is Screen.Settings, is Screen.Sources, is Screen.AddSource, is Screen.Extensions, is Screen.TmdbKey -> Unit
                is Screen.About -> screen = s.back
                else -> screen = Screen.Settings(back = s)
            }
        }
    }

    MaterialTheme(colorScheme = darkColorScheme()) {
        Surface(modifier = Modifier.fillMaxSize(), colors = SurfaceDefaults.colors(containerColor = Color.Black, contentColor = Color.White)) {
            when (val s = screen) {
                Screen.Home -> HomeScreen(
                    home,
                    continueWatching,
                    watchlist,
                    onSearch = {
                        home.focusSearch = true
                        search = Search(catalogue, CoroutineScope(scope.coroutineContext + Dispatchers.Default))
                        openedFromSearch = null
                        searchGrid = LazyGridState()
                        screen = Screen.Search
                    },
                    onResume = { watched ->
                        home.focusTarget = HouseholdRow.ContinueWatching to watched.watching.title
                        home.focusSearch = false
                        screen = Screen.Resume(watched)
                    },
                ) { homeRow, title ->
                    home.focusTarget = homeRow to title
                    home.focusSearch = false
                    screen = detailOf(title, back = Screen.Home)
                }
                Screen.Search -> {
                    val current = search ?: Search(catalogue, CoroutineScope(scope.coroutineContext + Dispatchers.Default)).also { search = it }
                    BackHandler {
                        current.close()
                        search = null
                        screen = Screen.Home
                    }
                    SearchScreen(current, searchGrid, openedFromSearch) { title ->
                        openedFromSearch = title
                        screen = detailOf(title, back = Screen.Search)
                    }
                }
                is Screen.MovieDetail -> {
                    BackHandler { screen = s.back }
                    val lookUp = remember(s) { lookUpIn(lookupScope, newStreamLookup()) }
                    DetailScreen(s.tmdbId, catalogue, lookUp, failoverMemory, continueWatching, watchlist, autoPlay = s.autoPlay) { request ->
                        screen = Screen.Player(request, back = s.copy(autoPlay = false))
                    }
                }
                is Screen.Resume -> {
                    BackHandler { screen = Screen.Home }
                    val lookUp = remember(s) { lookUpIn(lookupScope, newStreamLookup()) }
                    ResumeScreen(s.watched, lookUp, failoverMemory, onPlay = { screen = Screen.Player(it, back = Screen.Home) }) {
                        val title = s.watched.watching.title
                        screen = when (title.kind) {
                            Title.Kind.Movie -> Screen.MovieDetail(title.tmdbId)
                            Title.Kind.Series -> Screen.SeriesDetail(title.tmdbId, s.watched.watching.reference.episode?.season)
                        }
                    }
                }
                is Screen.SeriesDetail -> {
                    BackHandler { screen = s.back }
                    val lookUp = remember(s) { lookUpIn(lookupScope, newStreamLookup()) }
                    SeriesDetailScreen(s.tmdbId, s.season, s.episode, catalogue, lookUp, continueWatching, watchlist, autoPlay = s.autoPlay) { episode, request ->
                        screen = Screen.Player(request, back = s.copy(episode = episode, autoPlay = false))
                    }
                }
                is Screen.Player -> {
                    // Back leaves the player, which also cancels finding a Stream or a Failover in progress.
                    BackHandler { screen = s.back }
                    val episodeLookup = remember(s) { lookUpIn(lookupScope, newStreamLookup()) }
                    fun playEpisode(next: PlayRequest) {
                        if (screen != s) {
                            next.lookup.cancel()
                            return
                        }
                        val back = (s.back as? Screen.SeriesDetail)?.copy(episode = next.watching?.reference?.episode) ?: s.back
                        screen = Screen.Player(next, back)
                    }
                    PlayerScreen(s.request, failoverMemory, continueWatching, logger, actions = {
                        episodeActions(s.request, catalogue, episodeLookup, continueWatching, ::playEpisode)
                    }, onFinished = finished@{
                        val watching = s.request.watching ?: return@finished
                        val current = watching.reference.episode ?: return@finished
                        val next = try {
                            val series = catalogue.seriesDetails(watching.title.tmdbId)
                            nextEpisode(current, series.seasons) { catalogue.episodes(series, it) }
                        } catch (_: CatalogueUnreadable) {
                            null
                        }
                        if (next != null && screen == s) {
                            playEpisode(next.preparePlayback(watching, continueWatching, episodeLookup))
                        }
                    }) { screen = s.back }
                }
                is Screen.Settings -> {
                    BackHandler { screen = s.back }
                    SettingsScreen(
                        tmdbKey,
                        updatesAvailable = remember(s) { configuration.updatesAvailable() },
                        onSources = { screen = Screen.Sources(back = s) },
                        onExtensions = { screen = Screen.Extensions(back = s) },
                        onTmdbKey = { screen = Screen.TmdbKey(back = s) },
                    ) { screen = Screen.About(back = s) }
                }
                is Screen.Sources -> {
                    BackHandler { screen = s.back }
                    SourcesScreen(configuration) { screen = Screen.AddSource(back = s) }
                }
                is Screen.AddSource -> {
                    BackHandler { screen = s.back }
                    AddSourceScreen(configuration, onExtensions = { screen = Screen.Extensions(back = s) }) { screen = s.back }
                }
                is Screen.Extensions -> {
                    BackHandler { screen = s.back }
                    ExtensionsScreen(configuration)
                }
                is Screen.About -> {
                    BackHandler { screen = s.back }
                    AboutScreen(appVersion) { screen = s.back }
                }
                is Screen.TmdbKey -> {
                    BackHandler { screen = s.back }
                    TmdbKeyScreen(tmdbKey, configuration) { screen = s.back }
                }
            }
            ChangedFromComputerNotices(configurationChanges)
        }
    }
}

private fun detailOf(title: Title, back: Screen): Screen = when (title.kind) {
    Title.Kind.Movie -> Screen.MovieDetail(title.tmdbId, back)
    Title.Kind.Series -> Screen.SeriesDetail(title.tmdbId, back = back)
}

/**
 * One Title's Lookup as it goes ([lookups]), which the player can [askAgain] when its Stream list may have expired, or
 * [cancel] when the Household leaves before a Stream was chosen.
 */
class TitleLookup(val lookups: StateFlow<Lookup?>, val askAgain: () -> Unit, val cancel: () -> Unit)

/**
 * Starts each Lookup in [scope], which outlives the detail screen that asked, so the player keeps getting Streams that
 * arrive late. A Lookup ends by itself once every Source has answered or timed out. Asking again keeps the Streams
 * already found listed until each Source answers again.
 */
private fun lookUpIn(scope: CoroutineScope, streamLookup: StreamLookup): (TitleReference) -> TitleLookup = { title ->
    val lookups = MutableStateFlow<Lookup?>(null)
    fun ask(): Job {
        val previous = lookups.value
        return scope.launch { streamLookup.watch(title, previous).collect { lookups.value = it } }
    }
    var asking = ask()
    TitleLookup(
        lookups,
        askAgain = {
            asking.cancel()
            asking = ask()
        },
        cancel = { asking.cancel() },
    )
}

fun CatalogueUnreadable.Reason.message() = when (this) {
    CatalogueUnreadable.Reason.NoKey -> "No TMDB key"
    CatalogueUnreadable.Reason.Unreachable -> "You're offline, and this isn't saved on the TV yet."
    CatalogueUnreadable.Reason.KeyRejected -> "TMDB rejected the key."
    CatalogueUnreadable.Reason.ServiceError -> "TMDB isn't answering properly right now."
}
