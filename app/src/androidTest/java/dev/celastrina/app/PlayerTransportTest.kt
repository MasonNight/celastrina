package dev.celastrina.app

import android.content.Intent
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.platform.app.InstrumentationRegistry
import androidx.tv.material3.MaterialTheme
import dev.celastrina.core.source.Stream
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import java.util.concurrent.atomic.AtomicLong

/** Remote and accessibility boundary, with only the platform clock controlled. No production dead actions. */
@org.junit.runner.RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlayerTransportTest {
    @Test fun select_held_across_controls_appearing_toggles_only_once() {
        withTransport { remote, time, player ->
            focused(remote, "Pause")
            time.set(6_000)
            hidden(remote)
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            fun dispatch(event: KeyEvent) = instrumentation.runOnMainSync { dispatchKeyEvent(event) }
            val now = android.os.SystemClock.uptimeMillis()
            val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0).apply {
                source = android.view.InputDevice.SOURCE_DPAD
            }
            dispatch(down)
            try {
                focused(remote, "Play")
                dispatch(KeyEvent.changeTimeRepeat(down, android.os.SystemClock.uptimeMillis(), 1))
            } finally {
                dispatch(KeyEvent.changeAction(down, KeyEvent.ACTION_UP))
            }
            instrumentation.runOnMainSync { check(!player.playWhenReady) }
            focused(remote, "Play")
            remote.press(KeyEvent.KEYCODE_DPAD_CENTER)
            focused(remote, "Pause")
            instrumentation.runOnMainSync { check(player.playWhenReady) }
        }
    }

    @Test fun every_bottom_action_returns_Up_to_Play_and_menu_Back_restores_its_opener() {
        withTransport { remote, _, _ ->
            listOf("Choose Stream", "Subtitles", "Settings").forEachIndexed { index, action ->
                remote.press(KeyEvent.KEYCODE_DPAD_DOWN)
                repeat(index) { remote.press(KeyEvent.KEYCODE_DPAD_RIGHT) }
                focusedText(remote, action)
                remote.press(KeyEvent.KEYCODE_DPAD_UP)
                focused(remote, "Pause")
            }
            remote.press(KeyEvent.KEYCODE_DPAD_DOWN)
            remote.press(KeyEvent.KEYCODE_DPAD_RIGHT)
            remote.press(KeyEvent.KEYCODE_DPAD_CENTER)
            focusedText(remote, "Tracks")
            remote.press(KeyEvent.KEYCODE_BACK)
            focusedText(remote, "Subtitles")
            remote.press(KeyEvent.KEYCODE_BACK)
            hidden(remote)
            remote.press(KeyEvent.KEYCODE_DPAD_CENTER)
            focused(remote, "Play")
        }
    }

    @Test fun idle_timeout_paused_and_menu_visibility_follow_the_clock() {
        withTransport { remote, time, _ ->
            time.set(5_100)
            hidden(remote)
            remote.press(KeyEvent.KEYCODE_DPAD_UP)
            focused(remote, "Pause")
            remote.press(KeyEvent.KEYCODE_DPAD_CENTER)
            focused(remote, "Play")
            time.set(20_000)
            focused(remote, "Play")
            remote.press(KeyEvent.KEYCODE_DPAD_DOWN)
            remote.press(KeyEvent.KEYCODE_DPAD_RIGHT)
            remote.press(KeyEvent.KEYCODE_DPAD_CENTER)
            focusedText(remote, "Tracks")
            remote.press(KeyEvent.KEYCODE_MEDIA_PLAY)
            time.set(40_000)
            focusedText(remote, "Tracks")
            Unit
        }
    }

    @Test fun hidden_remote_seeks_clamp_to_the_fixture_and_preserve_pause() {
        withTransport { remote, _, player ->
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val fixture = java.io.File(instrumentation.targetContext.cacheDir, "transport-fixture.mp4")
            instrumentation.context.assets.open("video.mp4").use { input -> fixture.outputStream().use { output -> input.copyTo(output) } }
            try {
                instrumentation.runOnMainSync {
                    player.pause()
                    player.setMediaItem(androidx.media3.common.MediaItem.fromUri(android.net.Uri.fromFile(fixture)))
                    player.prepare()
                }
                remote.await("fixture ready") { root ->
                    var ready = false
                    instrumentation.runOnMainSync { ready = player.playbackState == androidx.media3.common.Player.STATE_READY }
                    if (ready) root else null
                }
                remote.press(KeyEvent.KEYCODE_BACK)
                hidden(remote)
                remote.press(KeyEvent.KEYCODE_DPAD_RIGHT)
                remote.await("forward seek clamps to fixture duration without resuming") { root ->
                    var sought = false
                    instrumentation.runOnMainSync { sought = player.currentPosition >= 2_000 && !player.playWhenReady }
                    if (sought) root else null
                }
                hidden(remote)
                remote.press(KeyEvent.KEYCODE_DPAD_LEFT)
                remote.await("rewind returns to start without resuming") { root ->
                    var sought = false
                    instrumentation.runOnMainSync { sought = player.currentPosition == 0L && !player.playWhenReady }
                    if (sought) root else null
                }
                remote.press(KeyEvent.KEYCODE_DPAD_UP)
                focused(remote, "Play")
            } finally { fixture.delete() }
        }
    }

    @Test fun skip_intro_seeks_to_the_marker_and_preserves_pause_with_or_without_controls() {
        withTransport(Stream.Intro(0, 1_500)) { remote, _, player ->
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val fixture = java.io.File(instrumentation.targetContext.cacheDir, "intro.mp4")
            instrumentation.context.assets.open("video.mp4").use { input -> fixture.outputStream().use { input.copyTo(it) } }
            try {
                instrumentation.runOnMainSync {
                    player.pause()
                    player.setMediaItem(androidx.media3.common.MediaItem.fromUri(android.net.Uri.fromFile(fixture)))
                    player.prepare()
                }
                for (key in listOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_BACK)) {
                    remote.await("source intro available") { it.find { n -> n.text?.toString() == "Skip Intro" } }
                    remote.press(key)
                    focusedText(remote, "Skip Intro")
                    remote.press(KeyEvent.KEYCODE_DPAD_CENTER)
                    remote.await("skipped to end without resuming") { root ->
                        var skipped = false
                        instrumentation.runOnMainSync { skipped = player.currentPosition == 1_500L && !player.playWhenReady }
                        if (skipped && root.find { it.text?.toString() == "Skip Intro" } == null) root else null
                    }
                    if (key == KeyEvent.KEYCODE_DPAD_UP) {
                        focused(remote, "Play")
                        instrumentation.runOnMainSync { player.seekTo(0) }
                    } else hidden(remote)
                }
            } finally { fixture.delete() }
        }
    }

    private fun focused(remote: Remote, label: String) = remote.await("$label focused") {
        it.focusedControlWithLabel { n -> n.contentDescription?.toString()?.contains(label) == true }
    }
    private fun focusedText(remote: Remote, label: String) = remote.await("$label focused") {
        it.focusedControlWithLabel { n -> n.text?.toString() == label }
    }
    private fun hidden(remote: Remote) = remote.await("controls hidden") {
        if (it.find { n -> n.contentDescription?.toString()?.contains("Rewind") == true } == null) it else null
    }

    private fun withTransport(intro: Stream.Intro? = null, test: ComponentActivity.(Remote, AtomicLong, ExoPlayer) -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val activity = instrumentation.startActivitySync(context.packageManager.getLaunchIntentForPackage(context.packageName)!!.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }) as ComponentActivity
        val time = AtomicLong()
        var releasePlayer: (() -> Unit)? = null
        lateinit var player: ExoPlayer
        try {
            instrumentation.runOnMainSync {
                player = ExoPlayer.Builder(context).build().apply { playWhenReady = true }
                releasePlayer = { player.release() }
                val request = PlayRequest(StreamToPlay.ToBeChosen(null), TitleLookup(MutableStateFlow(null), {}, {}), "Fixture Title")
                val streamAction = chooseStreamAction(request) {}
                activity.setContent {
                    MaterialTheme {
                        PlayerTransport(request.title, player, listOf(streamAction) + playbackMenuActions(player) {}, time::get, intro = intro)
                    }
                }
            }
            val remote = Remote(instrumentation)
            focused(remote, "Pause")
            activity.test(remote, time, player)
        } finally {
            instrumentation.runOnMainSync { activity.finish(); releasePlayer?.invoke() }
        }
    }
}
