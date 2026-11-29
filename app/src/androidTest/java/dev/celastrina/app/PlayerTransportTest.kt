package dev.celastrina.app

import android.content.Intent
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.platform.app.InstrumentationRegistry
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import org.junit.Test
import java.util.concurrent.atomic.AtomicLong

/** Remote and accessibility boundary, with only the platform clock controlled. No production dead actions. */
@org.junit.runner.RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlayerTransportTest {
    @Test fun every_bottom_action_returns_Up_to_Play_and_menu_Back_restores_its_opener() {
        withTransport { remote, _, _ ->
            for (index in 0..2) {
                remote.press(KeyEvent.KEYCODE_DPAD_DOWN)
                repeat(index) { remote.press(KeyEvent.KEYCODE_DPAD_RIGHT) }
                remote.await("action $index focused") { it.focusedControlWithLabel { n -> n.text?.toString() == "Action $index" } }
                remote.press(KeyEvent.KEYCODE_DPAD_UP)
                focused(remote, "Pause")
            }
            remote.press(KeyEvent.KEYCODE_DPAD_DOWN)
            remote.press(KeyEvent.KEYCODE_DPAD_CENTER)
            remote.await("only menu option focused") { it.focusedControlWithLabel { n -> n.text?.toString() == "Menu option" } }
            remote.press(KeyEvent.KEYCODE_BACK)
            remote.await("opener restored") { it.focusedControlWithLabel { n -> n.text?.toString() == "Action 0" } }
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
            remote.press(KeyEvent.KEYCODE_DPAD_CENTER)
            remote.press(KeyEvent.KEYCODE_MEDIA_PLAY)
            time.set(40_000)
            remote.await("menu remains visible") { it.focusedControlWithLabel { n -> n.text?.toString() == "Menu option" } }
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

    private fun focused(remote: Remote, label: String) = remote.await("$label focused") {
        it.focusedControlWithLabel { n -> n.contentDescription?.toString()?.contains(label) == true }
    }
    private fun hidden(remote: Remote) = remote.await("controls hidden") {
        if (it.find { n -> n.contentDescription?.toString()?.contains("Rewind") == true } == null) it else null
    }

    private fun withTransport(test: (Remote, AtomicLong, ExoPlayer) -> Unit) {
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
                activity.setContent {
                    MaterialTheme {
                        PlayerTransport("Fixture Title", player, (0..2).map { index ->
                            PlayerAction("$index", "Action $index") { close ->
                                val focus = remember { FocusRequester() }
                                LaunchedEffect(Unit) { focus.requestFocus() }
                                Button(onClick = close, modifier = Modifier.focusRequester(focus)) { Text("Menu option") }
                            }
                        }, time::get)
                    }
                }
            }
            val remote = Remote(instrumentation)
            focused(remote, "Pause")
            test(remote, time, player)
        } finally {
            instrumentation.runOnMainSync { activity.finish(); releasePlayer?.invoke() }
        }
    }
}
