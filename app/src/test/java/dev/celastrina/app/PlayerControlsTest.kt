package dev.celastrina.app

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlayerControlsTest {
    @Test fun controls_hide_only_after_five_idle_playing_seconds() {
        val controls = PlayerControls()
        controls.tick(4_999, playing = true, menuOpen = false)
        assertTrue(controls.visible)
        controls.tick(5_000, playing = true, menuOpen = false)
        assertFalse(controls.visible)
        controls.reveal(6_000)
        controls.tick(20_000, playing = false, menuOpen = false)
        assertTrue(controls.visible)
        controls.tick(20_000, playing = true, menuOpen = true)
        assertTrue(controls.visible)
    }
}
