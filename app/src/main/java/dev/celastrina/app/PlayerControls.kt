package dev.celastrina.app

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Monotonic input/timer boundary for transport idleness, independent of playback's Failover clock. */
internal class PlayerControls(startMillis: Long = 0) {
    private val shown = MutableStateFlow(true)
    val visibility = shown.asStateFlow()
    val visible: Boolean get() = shown.value
    private var lastInputMillis = startMillis

    fun input(nowMillis: Long) { lastInputMillis = nowMillis }
    fun reveal(nowMillis: Long) { input(nowMillis); shown.value = true }
    fun hide() { shown.value = false }
    fun tick(nowMillis: Long, playing: Boolean, menuOpen: Boolean) {
        if (playing && !menuOpen && nowMillis - lastInputMillis >= 5_000) hide()
    }
}
