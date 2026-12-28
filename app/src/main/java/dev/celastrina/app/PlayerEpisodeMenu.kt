package dev.celastrina.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import dev.celastrina.core.catalogue.Catalogue
import dev.celastrina.core.catalogue.CatalogueUnreadable
import dev.celastrina.core.catalogue.Episode
import dev.celastrina.core.catalogue.Season
import dev.celastrina.core.catalogue.SeriesDetails
import dev.celastrina.core.catalogue.Title
import dev.celastrina.core.catalogue.TitleReference
import dev.celastrina.core.household.ContinueWatching
import dev.celastrina.core.household.Watching
import kotlinx.coroutines.ensureActive

/** Catalogue browsing owns no Lookup and cannot interrupt playback. A committed choice uses normal playback routing. */
internal fun episodeActions(
    playback: PlayRequest,
    catalogue: Catalogue,
    lookUp: (TitleReference) -> TitleLookup,
    progress: ContinueWatching,
    play: (PlayRequest) -> Unit,
): List<PlayerAction> {
    val watching = playback.watching ?: return emptyList()
    if (watching.title.kind != Title.Kind.Series) return emptyList()
    return listOf(PlayerAction("episodes", "Episodes") { close ->
        var committed by remember { mutableStateOf(false) }
        EpisodeMenu(watching, catalogue, close) { episode ->
            if (committed) return@EpisodeMenu
            committed = true
            val current = watching.reference.episode
            val selected = episode.reference.episode
            if (selected?.isSameAs(current) != true) {
                play(episode.preparePlayback(watching, progress, lookUp))
            }
            close()
        }
    })
}

@Composable
private fun EpisodeMenu(watching: Watching, catalogue: Catalogue, close: () -> Unit, choose: (Episode) -> Unit) {
    var details by remember { mutableStateOf<SeriesDetails?>(null) }
    var season by remember { mutableStateOf<Season?>(null) }
    var episodes by remember { mutableStateOf<List<Episode>?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    val episodeFocus = remember { FocusRequester() }
    LaunchedEffect(watching.title.tmdbId) {
        try {
            val loaded = catalogue.seriesDetails(watching.title.tmdbId)
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            details = loaded
            season = loaded.seasons.firstOrNull { it.number == watching.reference.episode?.season } ?: loaded.seasons.firstOrNull()
        } catch (e: CatalogueUnreadable) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            failure = e.reason.message()
        }
    }
    LaunchedEffect(season) {
        episodes = null
        val selected = season ?: return@LaunchedEffect
        failure = null
        try {
            val loaded = catalogue.episodes(details!!, selected)
            // Cancellation alone need not stop a third-party/network response.
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            episodes = loaded
        } catch (e: CatalogueUnreadable) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            failure = e.reason.message()
        }
    }
    Column(Modifier.fillMaxSize().background(Color.Black).padding(48.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Episodes · ${watching.title.name}")
        Button(onClick = close, modifier = Modifier.focusRequester(focus)) { Text("Cancel") }
        LaunchedEffect(Unit) { focus.requestFocusOnceShown() }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(details?.seasons.orEmpty(), key = { it.number }) { seasonChoice ->
                Button(onClick = { season = seasonChoice }) { Text(seasonChoice.name) }
            }
        }
        failure?.let { Text(it) }
        if (failure == null && episodes == null) Text("Loading episodes…")
        if (episodes?.isEmpty() == true) Text("No episodes in this Season.")
        val scrollState = rememberLazyListState()
        LaunchedEffect(episodes) {
            val loaded = episodes.orEmpty()
            if (loaded.isNotEmpty()) {
                val current = watching.reference.episode
                val position = loaded.indexOfFirst { it.reference.episode?.isSameAs(current) == true }.coerceAtLeast(0)
                scrollState.scrollToItem(position)
            }
        }
        val initial = episodes.orEmpty().firstOrNull { it.reference.episode?.isSameAs(watching.reference.episode) == true }
            ?: episodes.orEmpty().firstOrNull()
        LazyColumn(state = scrollState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(episodes.orEmpty(), key = { it.number }) { episode ->
                val current = watching.reference.episode
                val number = episode.reference.episode
                val marker = if (number?.isSameAs(current) == true) " · Current" else ""
                if (episode == initial) LaunchedEffect(episode.reference) { episodeFocus.requestFocusOnceShown() }
                Button(onClick = { choose(episode) }, modifier = if (episode == initial) Modifier.focusRequester(episodeFocus) else Modifier) { Text("${episode.label()}$marker") }
            }
        }
    }
}

internal fun Episode.preparePlayback(
    watching: Watching,
    progress: ContinueWatching,
    lookUp: (TitleReference) -> TitleLookup,
): PlayRequest {
    val episode = this
    val saved = progress.of(episode.reference)
    val label = episode.label()
    return PlayRequest(
        StreamToPlay.ToBeChosen(saved?.lastWorked),
        lookUp(episode.reference),
        "${watching.title.name} · $label",
        saved?.resumeAtMillis ?: 0,
        Watching(watching.title, episode.reference, label, episode.stillUrl ?: watching.imageUrl),
    )
}

internal suspend fun nextEpisode(
    current: TitleReference.Episode,
    seasons: List<Season>,
    episodes: suspend (Season) -> List<Episode>,
): Episode? {
    val season = seasons.find { it.number == current.season } ?: return null
    val listed = episodes(season)
    if (listed.none { it.number == current.episode }) return null
    listed.filter { it.number > current.episode }.minByOrNull { it.number }?.let { return it }
    if (season.isSpecials) return null
    val next = seasons.filter { it.number > current.season && it.episodeCount > 0 }.minByOrNull { it.number } ?: return null
    return episodes(next).minByOrNull { it.number }
}
