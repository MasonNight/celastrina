package dev.celastrina.app

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import dev.celastrina.core.failover.Failover
import dev.celastrina.core.failover.FailoverMemory
import dev.celastrina.core.failover.FailoverNotice
import dev.celastrina.core.failover.FailoverStep
import dev.celastrina.core.failover.PlayerEvent
import dev.celastrina.core.household.ContinueWatching
import dev.celastrina.core.port.Clock
import dev.celastrina.core.port.Logger
import dev.celastrina.core.source.Stream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Runs the chosen Stream and its Failover attempts until Back or Give up. */
@OptIn(UnstableApi::class)
internal class PlaybackSession(
    private val request: PlayRequest,
    private val memory: FailoverMemory,
    private val continueWatching: ContinueWatching,
    private val logger: Logger,
    private val checkAddress: suspend (Stream) -> PlayerEvent.AddressCheckAnswer = Stream::checkAddress,
    private val createPlayer: (Stream, startAtMillis: Long) -> ExoPlayer,
) {
    data class State(val player: ExoPlayer? = null, val notice: FailoverNotice? = null, val ended: Ended? = null, val introTiming: Stream.IntroTiming? = null)

    data class Ended(val reason: FailoverStep.GaveUp, val positionMillis: Long, val playWhenReady: Boolean)

    private val playback = MutableStateFlow(State())
    val state = playback.asStateFlow()

    /** Run once on behalf of the screen. Cancelling this call releases the player and cancels Address checks. */
    suspend fun run() = withContext(Dispatchers.Main) {
        val chosen = checkNotNull(request.stream as? StreamToPlay.Chosen) { "Choose a Stream before starting playback" }
        val failover = Failover(
            checkNotNull(request.lookup.lookups.value),
            chosen.stream,
            chosen.handPicked,
            MediaCodecDecoders,
            memory,
            Clock.System,
            logger,
            askSourcesAgain = request.lookup.askAgain,
            startAtMillis = request.startAtMillis,
        )
        val addressChecks = AddressChecks(this, checkAddress)
        val ended = CompletableDeferred<Ended>()
        var attempt: Attempt? = null
        var durationMillis: Long? = null
        var seconds = 0
        var playWhenReady = request.playWhenReady

        fun saveProgress() {
            val watching = request.watching ?: return
            val worked = failover.worked ?: return
            continueWatching.save(watching, worked, failover.positionMillis, durationMillis)
        }

        fun releasePlayer() {
            val previous = attempt ?: return
            attempt = null
            playWhenReady = previous.player.playWhenReady
            previous.player.removeListener(previous.events)
            previous.player.release()
            saveProgress()
        }

        fun applyStep(step: FailoverStep?) {
            if (ended.isCompleted) return
            if (step != null) {
                releasePlayer()
                seconds = 0
            }
            if (step is FailoverStep.GaveUp) {
                ended.complete(Ended(step, failover.positionMillis, playWhenReady))
                return
            }
            val stream = failover.playing
            if (attempt == null && stream != null && failover.addressCheck == null) {
                val player = createPlayer(stream, failover.startAtMillis)
                val events = Media3FailoverEvents(player) { event ->
                    // Dispatch off the player callback before a step can release that player.
                    launch(Dispatchers.Main) {
                        if (attempt?.player === player && !ended.isCompleted) {
                            if (event == PlayerEvent.FirstFrame) durationMillis = player.knownDuration()
                            applyStep(failover.on(event))
                        }
                    }
                }
                attempt = Attempt(player, events)
                player.addListener(events)
                player.playWhenReady = playWhenReady
            }
            playback.value = State(attempt?.player, failover.notice, introTiming = stream?.introTiming)
            addressChecks.update(failover) { applyStep(failover.on(it)) }
        }

        try {
            applyStep(null)
            launch {
                request.lookup.lookups.filterNotNull().collect { applyStep(failover.lookupChanged(it)) }
            }
            launch {
                while (!ended.isCompleted) {
                    delay(1_000)
                    if (ended.isCompleted) break
                    val player = attempt?.player
                    if (player != null && failover.worked == failover.playing) {
                        player.knownDuration()?.let { durationMillis = it }
                    }
                    val step = failover.on(PlayerEvent.Position(player?.currentPosition ?: failover.startAtMillis))
                    if (++seconds % SAVE_EVERY_SECONDS == 0 && step == null) saveProgress()
                    applyStep(step)
                }
            }
            playback.value = State(ended = ended.await())
        } finally {
            // Flush the final position before saving a session replaced between periodic samples.
            attempt?.player?.let { failover.on(PlayerEvent.Position(it.currentPosition)) }
            coroutineContext.cancelChildren()
            releasePlayer()
            playback.value = State(ended = playback.value.ended)
        }
    }

    private data class Attempt(val player: ExoPlayer, val events: Media3FailoverEvents)
}

private fun ExoPlayer.knownDuration(): Long? = duration.takeIf { it != C.TIME_UNSET && it > 0 }

private const val SAVE_EVERY_SECONDS = 10

/**
 * A player already playing [stream] from [startAtMillis]. Create it on the main thread, which owns the player.
 */
@OptIn(UnstableApi::class)
internal fun newPlayer(context: Context, stream: Stream, startAtMillis: Long): ExoPlayer {
    // The Stream's headers (a token, a Referer) go with every request, its subtitles' included.
    val http = DefaultHttpDataSource.Factory()
        .setAllowCrossProtocolRedirects(true)
        .setDefaultRequestProperties(stream.playbackHeaders())
    return ExoPlayer.Builder(context)
        .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(context, http)))
        .build()
        .apply {
            applyPlaybackChoices(PlaybackPreferences(context).load())
            setMediaItem(stream.toMediaItem(), startAtMillis)
            prepare()
            playWhenReady = true
        }
}

private fun Stream.toMediaItem(): MediaItem = MediaItem.Builder()
    .setUri(url)
    .setMimeType(when (delivery) {
        Stream.Delivery.Hls -> MimeTypes.APPLICATION_M3U8
        Stream.Delivery.Dash -> MimeTypes.APPLICATION_MPD
        // An explicit MIME type makes Media3 use the settled delivery even if the address suggests an adaptive format.
        Stream.Delivery.Progressive -> "application/octet-stream"
        else -> null
    })
    .setSubtitleConfigurations(subtitles.map { it.toConfiguration() })
    .build()

private fun Stream.Subtitle.toConfiguration(): MediaItem.SubtitleConfiguration =
    MediaItem.SubtitleConfiguration.Builder(Uri.parse(url))
        .setMimeType(subtitleMimeType(url))
        .setLanguage(language)
        .setLabel(label)
        .build()

/** Sidecar subtitles are known by their file extension; WebVTT when there is none to go by. */
private fun subtitleMimeType(url: String): String = when (Uri.parse(url).lastPathSegment.orEmpty().substringAfterLast('.', "").lowercase()) {
    "srt" -> MimeTypes.APPLICATION_SUBRIP
    "ass", "ssa" -> MimeTypes.TEXT_SSA
    "ttml", "dfxp", "xml" -> MimeTypes.APPLICATION_TTML
    else -> MimeTypes.TEXT_VTT
}
