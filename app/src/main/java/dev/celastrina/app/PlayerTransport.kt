package dev.celastrina.app

import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.delay

/** Only supplied actions are rendered. A menu owns its focused content and calls close to restore its action. */
data class PlayerAction(
    val id: String,
    val label: String,
    val menu: @Composable (close: () -> Unit) -> Unit,
)

/** Transport owns remote input; the session continues to own the player and Failover. */
@kotlin.OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun PlayerTransport(
    title: String,
    player: Player?,
    actions: List<PlayerAction> = emptyList(),
    nowMillis: () -> Long = SystemClock::uptimeMillis,
) {
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val controls = remember { PlayerControls(nowMillis()) }
    val visible by controls.visibility.collectAsState()
    var playing by remember { mutableStateOf(player?.playWhenReady == true) }
    var position by remember { mutableLongStateOf(0) }
    var duration by remember { mutableLongStateOf(0) }
    var menu by remember { mutableStateOf<PlayerAction?>(null) }
    val activeMenu = actions.firstOrNull { it.id == menu?.id }
    LaunchedEffect(activeMenu?.id) {
        if (menu != null && activeMenu == null) { menu = null; controls.reveal(nowMillis()) }
    }
    val root = remember { FocusRequester() }
    var playFocused by remember { mutableStateOf(false) }
    val rewind = remember { FocusRequester() }
    val play = remember { FocusRequester() }
    val forward = remember { FocusRequester() }
    val bottom = actions.associate { it.id to remember(it.id) { FocusRequester() } }
    var restore by remember { mutableStateOf<String?>(null) }
    fun seek(delta: Long) {
        controls.input(nowMillis())
        player?.let { it.seekTo((it.currentPosition + delta).coerceIn(0, it.duration.takeIf { d -> d > 0 } ?: Long.MAX_VALUE)) }
    }
    fun toggle() {
        player?.let { it.playWhenReady = !it.playWhenReady; playing = it.playWhenReady }
        controls.reveal(nowMillis())
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                playing = playWhenReady
                if (!playWhenReady) controls.reveal(nowMillis())
            }
        }
        playing = player?.playWhenReady == true
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }
    LaunchedEffect(player) {
        while (true) {
            position = player?.currentPosition ?: 0
            duration = player?.duration?.coerceAtLeast(0) ?: 0
            controls.tick(nowMillis(), playing, menu != null)
            delay(100)
        }
    }
    LaunchedEffect(visible, menu) {
        if (menu == null) {
            if (visible) (restore?.let(bottom::get) ?: play).requestFocusOnceShown() else root.requestFocusOnceShown()
            restore = null
        }
    }
    BackHandler(menu != null || visible) {
        if (menu != null) { restore = menu?.id; menu = null; controls.reveal(nowMillis()) }
        else controls.hide()
    }
    Box(Modifier.fillMaxSize().onPreviewKeyEvent { event ->
        val key = event.nativeKeyEvent
        if (key.keyCode == KeyEvent.KEYCODE_BACK && backDispatcher != null) {
            // Consume both key phases so the focused view cannot clear focus instead of closing a menu.
            if (key.action == KeyEvent.ACTION_UP) backDispatcher.onBackPressed()
            return@onPreviewKeyEvent true
        }
        // A physical Select press can reveal and focus Play before its key-up arrives.
        // Own both phases so the newly focused TV button cannot toggle a second time.
        if (menu == null && (!visible || playFocused) &&
            (key.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || key.keyCode == KeyEvent.KEYCODE_ENTER ||
                key.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)
        ) {
            if (key.action == KeyEvent.ACTION_DOWN && key.repeatCount == 0) toggle()
            return@onPreviewKeyEvent true
        }
        if (key.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
        controls.input(nowMillis())
        when (key.keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> { toggle(); true }
            KeyEvent.KEYCODE_MEDIA_PLAY -> { player?.play(); controls.reveal(nowMillis()); true }
            KeyEvent.KEYCODE_MEDIA_PAUSE -> { player?.pause(); controls.reveal(nowMillis()); true }
            KeyEvent.KEYCODE_MEDIA_REWIND -> { seek(-10_000); true }
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { seek(10_000); true }
            else -> if (!visible && menu == null) {
                when (key.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> { seek(-10_000); true }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> { seek(10_000); true }
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> { controls.reveal(nowMillis()); true }
                    else -> false
                }
            } else false
        }
    }.focusRequester(root).focusable()) {
        if (visible) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .6f), Color.Transparent, Color.Black.copy(alpha = .85f)))))
            Text(title, Modifier.align(Alignment.TopStart).padding(48.dp), style = MaterialTheme.typography.headlineMedium)
            if (menu == null) {
                Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                    TransportButton("Rewind", "↶ 10s", Modifier.size(76.dp).focusRequester(rewind).focusProperties { left = FocusRequester.Cancel; right = play; down = bottom.values.firstOrNull() ?: FocusRequester.Cancel; up = FocusRequester.Cancel }) { seek(-10_000) }
                    TransportButton(if (playing) "Pause" else "Play", if (playing) "Ⅱ" else "▶", Modifier.size(96.dp).onFocusChanged { playFocused = it.isFocused }.focusRequester(play).focusProperties { left = rewind; right = forward; down = bottom.values.firstOrNull() ?: FocusRequester.Cancel; up = FocusRequester.Cancel }) { toggle() }
                    TransportButton("Forward", "10s ↷", Modifier.size(76.dp).focusRequester(forward).focusProperties { left = play; right = FocusRequester.Cancel; down = bottom.values.firstOrNull() ?: FocusRequester.Cancel; up = FocusRequester.Cancel }) { seek(10_000) }
                }
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(48.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(playbackTime(position))
                        Box(Modifier.weight(1f).height(4.dp).background(Color.White.copy(alpha = .3f))) {
                            Box(Modifier.fillMaxWidth(if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f).height(4.dp).background(Color.White))
                        }
                        Text("−${playbackTime((duration - position).coerceAtLeast(0))}")
                    }
                    Row(Modifier.align(Alignment.CenterHorizontally), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        actions.forEachIndexed { actionPosition, action ->
                            Button(onClick = { menu = action }, modifier = Modifier.focusRequester(bottom.getValue(action.id)).focusProperties {
                                up = play; down = FocusRequester.Cancel
                                left = actions.getOrNull(actionPosition - 1)?.let { bottom.getValue(it.id) } ?: FocusRequester.Cancel
                                right = actions.getOrNull(actionPosition + 1)?.let { bottom.getValue(it.id) } ?: FocusRequester.Cancel
                            }) { Text(action.label) }
                        }
                    }
                }
            }
        }
        activeMenu?.let { action ->
            action.menu { restore = action.id; menu = null; controls.reveal(nowMillis()) }
        }
    }
}

@Composable
private fun TransportButton(label: String, icon: String, modifier: Modifier, click: () -> Unit) {
    Button(onClick = click, modifier = modifier.semantics { contentDescription = label }, shape = ButtonDefaults.shape(CircleShape)) {
        Text(icon, modifier = Modifier.clearAndSetSemantics {})
    }
}

private fun playbackTime(millis: Long): String {
    val seconds = millis.coerceAtLeast(0) / 1000
    return if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)
    else "%d:%02d".format(seconds / 60, seconds % 60)
}
