package dev.celastrina.app

import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.LocalContentColor
import dev.celastrina.core.source.Stream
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
    episodeLabel: String? = null,
    intro: Stream.Intro? = null,
) {
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val controls = remember { PlayerControls(nowMillis()) }
    val visible by controls.visibility.collectAsState()
    var playing by remember { mutableStateOf(player?.playWhenReady == true) }
    var position by remember(player) { mutableLongStateOf(0) }
    var duration by remember(player) { mutableLongStateOf(0) }
    var menu by remember { mutableStateOf<PlayerAction?>(null) }
    val activeMenu = actions.firstOrNull { it.id == menu?.id }
    LaunchedEffect(activeMenu?.id) {
        if (menu != null && activeMenu == null) { menu = null; controls.reveal(nowMillis()) }
    }
    val root = remember { FocusRequester() }
    var playFocused by remember { mutableStateOf(false) }
    val skip = remember { FocusRequester() }
    var skipFocused by remember { mutableStateOf(false) }
    var seekable by remember(player) { mutableStateOf(false) }
    val inIntro = seekable && intro?.canSkip(position, duration) == true
    var dismissed by remember(player, inIntro) { mutableStateOf(false) }
    val skipVisible = inIntro && menu == null && (visible || !dismissed)
    fun skipIntro() {
        if (player != null && intro != null && player.isCurrentMediaItemSeekable &&
            intro.canSkip(player.currentPosition, player.duration)
        ) {
            player.seekTo(intro.endMillis)
            position = intro.endMillis
            controls.input(nowMillis())
        }
    }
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
            seekable = player?.isCurrentMediaItemSeekable == true
            controls.tick(nowMillis(), playing, menu != null)
            delay(100)
        }
    }
    LaunchedEffect(visible, menu, skipVisible && !visible) {
        if (menu == null) {
            when {
                visible -> restore?.let(bottom::get) ?: play
                skipVisible -> skip
                else -> root
            }.requestFocusOnceShown()
            restore = null
        }
    }
    // Capture focus before removing the button. Disposal clears its focus before the effect runs.
    val restorePlay = !skipVisible && skipFocused && visible && menu == null
    LaunchedEffect(skipVisible) {
        if (restorePlay) play.requestFocusOnceShown()
    }
    BackHandler(menu != null || visible || skipVisible) {
        if (menu != null) { restore = menu?.id; menu = null; controls.reveal(nowMillis()) }
        else if (visible) controls.hide()
        else dismissed = true
    }
    var handlingSelect by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().onPreviewKeyEvent { event ->
        val key = event.nativeKeyEvent
        if (key.keyCode == KeyEvent.KEYCODE_BACK && backDispatcher != null) {
            // Consume both key phases so the focused view cannot clear focus instead of closing a menu.
            if (key.action == KeyEvent.ACTION_UP) backDispatcher.onBackPressed()
            return@onPreviewKeyEvent true
        }
        // A physical Select press can reveal and focus Play before its key-up arrives.
        // Own both phases so the newly focused TV button cannot toggle a second time.
        if ((handlingSelect || (menu == null && (!visible || playFocused || skipFocused))) &&
            (key.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || key.keyCode == KeyEvent.KEYCODE_ENTER ||
                key.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)
        ) {
            if (key.action == KeyEvent.ACTION_DOWN && key.repeatCount == 0) {
                handlingSelect = true
                if (skipVisible && (!visible || skipFocused)) skipIntro() else toggle()
            }
            if (key.action == KeyEvent.ACTION_UP) handlingSelect = false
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
        if (visible && menu == null) {
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .72f), Color.Black.copy(alpha = .93f))))
                    .padding(start = 44.dp, end = 44.dp, top = 68.dp, bottom = 30.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        if (episodeLabel != null) {
                            Text(episodeLabel, color = Color.White.copy(alpha = .8f), style = MaterialTheme.typography.labelLarge,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(title, style = MaterialTheme.typography.headlineMedium, color = Color.White,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    val firstAction = bottom.values.firstOrNull() ?: FocusRequester.Cancel
                    val above = if (skipVisible) skip else FocusRequester.Cancel
                    TransportButton("Rewind", Modifier.focusRequester(rewind).focusProperties {
                        left = FocusRequester.Cancel; right = play; down = firstAction; up = above
                    }) { seek(-10_000) }
                    TransportButton(if (playing) "Pause" else "Play", Modifier.onFocusChanged { playFocused = it.isFocused }
                        .focusRequester(play).focusProperties {
                            left = rewind; right = forward; down = firstAction; up = above
                        }) { toggle() }
                    TransportButton("Forward", Modifier.focusRequester(forward).focusProperties {
                        left = play; right = FocusRequester.Cancel; down = firstAction; up = above
                    }) { seek(10_000) }
                }
                Timeline(position, duration)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    actions.forEachIndexed { actionPosition, action ->
                        Button(
                            onClick = { menu = action },
                            colors = transportColors(),
                            contentPadding = PaddingValues(horizontal = 15.dp, vertical = 9.dp),
                            modifier = Modifier.focusRequester(bottom.getValue(action.id)).focusProperties {
                                up = play; down = FocusRequester.Cancel
                                left = actions.getOrNull(actionPosition - 1)?.let { bottom.getValue(it.id) } ?: FocusRequester.Cancel
                                right = actions.getOrNull(actionPosition + 1)?.let { bottom.getValue(it.id) } ?: FocusRequester.Cancel
                            },
                        ) {
                            if (action.id == "subtitles") {
                                CaptionIcon()
                                Box(Modifier.width(8.dp))
                            }
                            Text(action.label, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
        if (skipVisible) {
            Box(Modifier.align(Alignment.BottomEnd).padding(end = 44.dp, bottom = if (visible) 218.dp else 42.dp)) {
                Button(
                    onClick = ::skipIntro,
                    modifier = Modifier.focusRequester(skip).onFocusChanged { skipFocused = it.isFocused }
                        .focusProperties { down = if (visible) play else FocusRequester.Cancel },
                    colors = transportColors(),
                ) {
                    Text("Skip Intro", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        activeMenu?.let { action ->
            action.menu { restore = action.id; menu = null; controls.reveal(nowMillis()) }
        }
    }
}

@Composable
private fun transportColors() = ButtonDefaults.colors(
    containerColor = Color(0xB339393F), contentColor = Color.White,
    focusedContainerColor = Color.White, focusedContentColor = Color.Black,
)

@Composable
private fun Timeline(position: Long, duration: Long) {
    val fraction = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(Modifier.fillMaxWidth().height(10.dp)) {
            val start = Offset(0f, center.y)
            val progress = Offset(size.width * fraction, center.y)
            drawLine(Color.White.copy(alpha = .35f), start, Offset(size.width, center.y), 4.dp.toPx(), StrokeCap.Round)
            drawLine(Color.White, start, progress, 4.dp.toPx(), StrokeCap.Round)
            drawCircle(Color.White, 5.dp.toPx(), progress)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(playbackTime(position), style = MaterialTheme.typography.labelMedium, color = Color.White)
            Text(if (duration > 0) "−${playbackTime((duration - position).coerceAtLeast(0))}" else "–:––",
                style = MaterialTheme.typography.labelMedium, color = Color.White)
        }
    }
}

@Composable
private fun CaptionIcon() {
    val tint = LocalContentColor.current
    Canvas(Modifier.size(18.dp, 14.dp).clearAndSetSemantics {}) {
        val stroke = 1.5.dp.toPx()
        drawRoundRect(tint, cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()), style = Stroke(stroke))
        for (y in listOf(.4f, .66f)) {
            drawLine(tint, Offset(size.width * .22f, size.height * y), Offset(size.width * .78f, size.height * y), stroke, StrokeCap.Round)
        }
    }
}

@Composable
private fun TransportButton(label: String, modifier: Modifier, click: () -> Unit) {
    Button(
        onClick = click, modifier = modifier.size(46.dp).semantics { contentDescription = label },
        shape = ButtonDefaults.shape(CircleShape), colors = transportColors(), contentPadding = PaddingValues(0.dp),
    ) {
        val tint = LocalContentColor.current
        Box(Modifier.fillMaxSize().clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(24.dp)) {
                val unit = size.width / 24
                when (label) {
                    "Play" -> drawPath(Path().apply {
                        moveTo(6 * unit, 3 * unit)
                        lineTo(21 * unit, 12 * unit)
                        lineTo(6 * unit, 21 * unit)
                        close()
                    }, tint)
                    "Pause" -> for (x in listOf(5f, 14f)) {
                        drawRect(tint, Offset(x * unit, 3 * unit), Size(5 * unit, 18 * unit))
                    }
                    else -> {
                        val sign = if (label == "Forward") 1 else -1
                        val stroke = Stroke(1.8f * unit, cap = StrokeCap.Round)
                        drawArc(tint, -90f, -sign * 300f, false, Offset(unit, 2 * unit), Size(22 * unit, 21 * unit), style = stroke)
                        val tip = Offset((12 + sign * 2) * unit, 2 * unit)
                        for (dy in listOf(-3, 3)) drawLine(tint, tip, tip + Offset(-sign * 3 * unit, dy * unit), stroke.width, StrokeCap.Round)
                    }
                }
            }
            if (label == "Forward" || label == "Rewind") Text("10", style = MaterialTheme.typography.labelSmall)
        }
    }
}

private fun playbackTime(millis: Long): String {
    val seconds = millis.coerceAtLeast(0) / 1000
    return if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)
    else "%d:%02d".format(seconds / 60, seconds % 60)
}
