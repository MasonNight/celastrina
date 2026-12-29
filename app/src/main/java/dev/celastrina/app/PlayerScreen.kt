package dev.celastrina.app

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import dev.celastrina.core.failover.FailoverMemory
import dev.celastrina.core.failover.FailoverNotice
import dev.celastrina.core.failover.StreamChoice
import dev.celastrina.core.failover.oneClickChoice
import dev.celastrina.core.household.ContinueWatching
import dev.celastrina.core.household.Watching
import dev.celastrina.core.household.WorkedStream
import dev.celastrina.core.port.Clock
import dev.celastrina.core.port.Logger
import dev.celastrina.core.source.Stream
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * What Play, Choose Stream or an episode card asks the player for: [stream] of [title], from [lookup], which may still
 * be running so Streams that arrive late can still be failed over to, and which Failover can ask again when it gets
 * old. Playback starts [startAtMillis] into the Title. Continue watching remembers how far playback gets in [watching],
 * and on which Stream.
 */
data class PlayRequest(
    val stream: StreamToPlay,
    val lookup: TitleLookup,
    val title: String,
    val startAtMillis: Long = 0,
    val watching: Watching? = null,
    val playWhenReady: Boolean = true,
)

/** Which Stream a [PlayRequest] plays. */
sealed interface StreamToPlay {
    /** [stream], chosen by the Household in Choose Stream when [handPicked], otherwise by Play or resuming. */
    data class Chosen(val stream: Stream, val handPicked: Boolean) : StreamToPlay

    /**
     * None yet, as when an episode card is clicked: the player chooses one itself from the Lookup as it arrives (see
     * [oneClickChoice]), putting the Stream that [lastWorked] first.
     */
    data class ToBeChosen(val lastWorked: WorkedStream?) : StreamToPlay
}

/**
 * Plays the requested Stream full screen, with compact playback controls on the remote's D-pad. When a Stream stops
 * working, Failover moves playback to the next one and a notice says so; Back leaves the player, which cancels it.
 * When Failover gives up, the error screen's Retry and Choose Stream start a new playback session here, from where
 * playback had got to. Every 10 s, and on leaving, [continueWatching] saves the position and the Stream that worked.
 *
 * A request for a Stream [StreamToPlay.ToBeChosen] first shows "Finding a Stream…" over its picture until one is chosen. Leaving before then
 * cancels the Lookup. When no Source has anything to play, it says what happened at each, with [onBack] and Choose Stream.
 */
@Composable
fun PlayerScreen(request: PlayRequest, failoverMemory: FailoverMemory, continueWatching: ContinueWatching, logger: Logger, actions: (Player?) -> List<PlayerAction> = { emptyList() }, onFinished: suspend () -> Unit = {}, onBack: () -> Unit) {
    // Home can stop the Activity without disposing its composition. Leave the player just as Back does.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        request.lookup.cancel()
        onBack()
    }
    var session by remember(request) { mutableStateOf<Session?>(null) }
    val current = session ?: when (val stream = request.stream) {
        is StreamToPlay.Chosen -> Session(request, number = 0)
        is StreamToPlay.ToBeChosen -> {
            FindingStream(request, stream.lastWorked, failoverMemory, onBack) {
                session = Session(request.copy(stream = it), number = 0)
            }
            return
        }
    }
    DisposableEffect(request.lookup) { onDispose { request.lookup.cancel() } }
    key(current) {
        PlayingStream(current.request, failoverMemory, continueWatching, logger, actions, onFinished) { chosen, startAtMillis, playWhenReady ->
            session = Session(current.request.copy(stream = chosen, startAtMillis = startAtMillis, playWhenReady = playWhenReady), current.number + 1)
        }
    }
}

/** [number] tells a retry of the same [request] apart. */
private data class Session(val request: PlayRequest, val number: Int)

/**
 * The episode's picture with "Finding a Stream…" while [oneClickChoice] waits, then [play] with its choice. When nothing
 * can play, the same kind of screen as Give up. Leaving before a Stream is chosen cancels the Lookup.
 */
@Composable
private fun FindingStream(
    request: PlayRequest,
    lastWorked: WorkedStream?,
    failoverMemory: FailoverMemory,
    onBack: () -> Unit,
    play: (StreamToPlay.Chosen) -> Unit,
) {
    val lookup by request.lookup.lookups.collectAsState()
    var chosen by remember { mutableStateOf(false) }
    fun choose(stream: Stream, handPicked: Boolean) {
        chosen = true
        play(StreamToPlay.Chosen(stream, handPicked))
    }
    DisposableEffect(request) { onDispose { if (!chosen) request.lookup.cancel() } }
    // The choice stops waiting once enough time has passed, so the time is checked again as it passes, on the clock
    // the Lookup was asked by.
    var now by remember { mutableLongStateOf(Clock.System.nowMillis()) }
    LaunchedEffect(request) {
        while (true) {
            delay(250)
            now = Clock.System.nowMillis()
        }
    }
    val choice = lookup?.oneClickChoice(MediaCodecDecoders, failoverMemory, lastWorked, now) ?: StreamChoice.Waiting
    LaunchedEffect(choice) { if (choice is StreamChoice.Play) choose(choice.stream, handPicked = false) }
    if (choice is StreamChoice.NothingToPlay) {
        NothingToPlayScreen(request.title, choice.sources, request.lookup, onBack) { choose(it, handPicked = true) }
        return
    }
    Box(Modifier.fillMaxSize()) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current).data(request.watching?.imageUrl).size(960, 540).crossfade(true).build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)))
        Column(Modifier.align(Alignment.Center).padding(48.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(request.title, style = MaterialTheme.typography.headlineSmall)
            Text("Finding a Stream…", style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.8f))
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun PlayingStream(
    request: PlayRequest,
    failoverMemory: FailoverMemory,
    continueWatching: ContinueWatching,
    logger: Logger,
    actions: (Player?) -> List<PlayerAction>,
    onFinished: suspend () -> Unit,
    playAgain: (StreamToPlay.Chosen, startAtMillis: Long, playWhenReady: Boolean) -> Unit,
) {
    val context = LocalContext.current
    var subtitleAppearance by remember { mutableStateOf(PlaybackPreferences(context).load().appearance) }
    val session = remember {
        PlaybackSession(request, failoverMemory, continueWatching, logger) { stream, startAtMillis ->
            newPlayer(context, stream, startAtMillis)
        }
    }
    val playback by session.state.collectAsState()
    // A stopped Activity may not recompose until it returns. Cancel playback and Failover immediately.
    val playbackScope = rememberCoroutineScope()
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { playbackScope.cancel() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(session, lifecycle) {
        val job = playbackScope.launch {
            // The TV can create a player screen while asleep, after the last stop event.
            lifecycle.currentStateFlow.first { it == Lifecycle.State.RESUMED }
            session.run()
        }
        onDispose { job.cancel() }
    }

    val player = playback.player
    DisposableEffect(player) {
        val completion = playbackScope.launch {
            if (player != null) {
                player.awaitPlaybackEnd()
                onFinished()
            }
        }
        onDispose { completion.cancel() }
    }
    val ended = playback.ended
    if (ended != null) {
        GiveUpScreen(request.title, ended.reason, request.lookup, failoverMemory) { stream, handPicked ->
            playAgain(StreamToPlay.Chosen(stream, handPicked), ended.positionMillis, ended.playWhenReady)
        }
        return
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = {
                PlayerView(it).apply {
                    keepScreenOn = true
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    useController = false
                    isFocusable = false
                    descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
                }
            },
            update = {
                it.player = playback.player
                it.subtitleView?.setApplyEmbeddedStyles(false)
                it.subtitleView?.setFractionalTextSize(subtitleAppearance.fraction)
            },
            modifier = Modifier.fillMaxSize(),
        )
        val streamAction = chooseStreamAction(request) { stream ->
            val player = playback.player ?: return@chooseStreamAction
            playAgain(StreamToPlay.Chosen(stream, true), player.currentPosition, player.playWhenReady)
        }
        var intro by remember(player) { mutableStateOf<Stream.Intro?>(null) }
        LaunchedEffect(player) {
            if (player != null) intro = playback.introTiming?.load()
        }
        PlayerTransport(request.watching?.title?.name ?: request.title, playback.player,
            actions(playback.player) + streamAction + playbackMenuActions(playback.player) {
                subtitleAppearance = PlaybackPreferences(context).load().appearance
            },
            episodeLabel = request.watching?.episodeLabel,
            intro = intro,
        )
        playback.notice?.let { CornerNotice(it.message()) }
    }
}

private fun FailoverNotice.message(): String {
    val failed = if (awayFromHouseholdsChoice) "The Stream you chose from $failedSourceName" else failedSourceName
    return when (val attempt = next) {
        is FailoverNotice.Next.Trying -> {
            val progress = "${attempt.sourceName}: trying another Stream (${attempt.tried} of ${attempt.known})…"
            if (awayFromHouseholdsChoice) "$failed isn't working. $progress" else progress
        }
        FailoverNotice.Next.WaitingForSources -> "$failed isn't working, waiting for your other Sources…"
    }
}

/** Only natural completion while playing advances the episode. Cancellation detaches a replaced player. */
internal suspend fun Player.awaitPlaybackEnd() {
    val end = kotlinx.coroutines.CompletableDeferred<Unit>()
    val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (player.playbackState == Player.STATE_ENDED && player.playWhenReady) end.complete(Unit)
        }
    }
    addListener(listener)
    try {
        if (playbackState != Player.STATE_ENDED || !playWhenReady) end.await()
    } finally {
        removeListener(listener)
    }
}
