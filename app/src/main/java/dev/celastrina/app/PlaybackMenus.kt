package dev.celastrina.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.Tracks
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import java.util.Locale

/** Menus use the transport's action seam, so Back and opener focus remain transport-owned. */
@Composable
internal fun playbackMenuActions(player: Player?, appearanceChanged: () -> Unit): List<PlayerAction> {
    val context = LocalContext.current
    val preferences = remember(context) { PlaybackPreferences(context) }
    return listOf(
        PlayerAction("subtitles", "Subtitles") { close -> PlaybackMenu(player, preferences, true, appearanceChanged, close) },
        PlayerAction("settings", "Settings") { close -> PlaybackMenu(player, preferences, false, appearanceChanged, close) },
    )
}

private enum class MenuPage(val label: String) {
    Audio("Audio"), Tracks("Tracks"), Speed("Speed"), Appearance("Appearance"), Quality("Quality"),
}

private data class MenuChoice(val label: String, val select: () -> Unit)

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun PlaybackMenu(player: Player?, preferences: PlaybackPreferences, subtitles: Boolean, appearanceChanged: () -> Unit, close: () -> Unit) {
    var page by remember { mutableStateOf<MenuPage?>(null) }
    var choices by remember { mutableStateOf(preferences.load()) }
    var tracks by remember(player) { mutableStateOf(player?.currentTracks ?: Tracks.EMPTY) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onTracksChanged(value: Tracks) { tracks = value }
        }
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }
    fun save(value: PlaybackChoices) {
        preferences.save(value)
        choices = value
        player?.applyPlaybackChoices(value)
        appearanceChanged()
    }
    fun trackChoices(category: Int): List<MenuChoice> = tracks.groups.filter { it.type == category }.flatMap { group ->
        (0 until group.length).filter { group.isTrackSupported(it) }.map { trackPosition ->
            val details = group.getTrackFormat(trackPosition)
            val language = details.language
            val label = details.label ?: language?.let { Locale.forLanguageTag(it).displayLanguage }?.takeIf { it.isNotBlank() } ?: "Track ${trackPosition + 1}"
            MenuChoice((if (group.isTrackSelected(trackPosition)) "✓ " else "") + label + if (category == C.TRACK_TYPE_VIDEO) " ${details.height}p" else "") {
                if (category == C.TRACK_TYPE_AUDIO) save(choices.copy(audioLanguage = language))
                if (category == C.TRACK_TYPE_TEXT) save(choices.copy(subtitles = language?.let { SubtitlePreference.Language(it) } ?: SubtitlePreference.Default))
                player?.let {
                    it.trackSelectionParameters = it.trackSelectionParameters.buildUpon()
                        .setTrackTypeDisabled(category, false)
                        .clearOverridesOfType(category)
                        .addOverride(TrackSelectionOverride(group.mediaTrackGroup, trackPosition)).build()
                }
            }
        }
    }
    fun subtitleChoice(label: String, preference: SubtitlePreference) =
        MenuChoice(if (choices.subtitles == preference) "✓ $label" else label) {
            player?.let { it.trackSelectionParameters = it.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_TEXT).build() }
            save(choices.copy(subtitles = preference))
        }
    BackHandler(page != null) { page = null }
    val options = when (page) {
        MenuPage.Audio -> trackChoices(C.TRACK_TYPE_AUDIO)
        MenuPage.Tracks -> listOf(
            subtitleChoice("Off", SubtitlePreference.Off),
            subtitleChoice("Auto (English)", SubtitlePreference.Default),
        ) + trackChoices(C.TRACK_TYPE_TEXT)
        MenuPage.Speed -> playbackSpeeds.map { speed -> MenuChoice("${if (choices.speed == speed) "✓ " else ""}${speed}×") { save(choices.copy(speed = speed)) } }
        MenuPage.Appearance -> SubtitleAppearance.entries.map { appearance -> MenuChoice("${if (choices.appearance == appearance) "✓ " else ""}${appearance.name}") { save(choices.copy(appearance = appearance)) } }
        MenuPage.Quality -> listOf(MenuChoice("Auto") {
            player?.let { it.trackSelectionParameters = it.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO).setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE).build() }
        }) + trackChoices(C.TRACK_TYPE_VIDEO).filter { it.label.contains(Regex(" [1-9][0-9]*p$")) }
        null -> (if (subtitles) listOf(MenuPage.Tracks, MenuPage.Appearance) else listOf(MenuPage.Audio, MenuPage.Speed, MenuPage.Quality)).map { name -> MenuChoice(name.label) { page = name } }
    }
    val focus = remember(page) { FocusRequester() }
    Box(Modifier.fillMaxSize().padding(horizontal = 44.dp, vertical = 32.dp), contentAlignment = Alignment.BottomEnd) {
        Column(
            Modifier.width(350.dp).heightIn(max = 440.dp)
                .background(Color(0xF21C1C20), RoundedCornerShape(22.dp)).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(page?.label ?: if (subtitles) "Subtitles" else "Settings", style = MaterialTheme.typography.headlineMedium)
            val preferred = when (page) { MenuPage.Audio -> choices.audioLanguage; MenuPage.Tracks -> (choices.subtitles as? SubtitlePreference.Language)?.tag; else -> null }
            if (preferred != null) {
                Text("Preferred language: $preferred · uses an available track when missing", style = MaterialTheme.typography.titleMedium)
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (options.isEmpty()) item { Text("No supported tracks available", style = MaterialTheme.typography.titleLarge) }
                itemsIndexed(options) { trackPosition, choice ->
                    Button(onClick = choice.select, modifier = if (trackPosition == 0) Modifier.focusRequester(focus) else Modifier) { Text(choice.label, style = MaterialTheme.typography.titleLarge) }
                }
                item { Button(onClick = { if (page != null) page = null else close() }, modifier = if (options.isEmpty()) Modifier.focusRequester(focus) else Modifier) { Text("Back") } }
            }
        }
    }
    LaunchedEffect(page) { focus.requestFocusOnceShown() }
}
