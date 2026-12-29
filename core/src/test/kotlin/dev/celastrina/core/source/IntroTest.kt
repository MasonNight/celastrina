package dev.celastrina.core.source

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IntroTest {
    @Test fun `skip is available only inside the marked interval with playback left afterwards`() {
        val intro = Stream.Intro(8_000, 75_000)
        assertFalse(intro.canSkip(7_999, 90_000))
        assertTrue(intro.canSkip(8_000, 90_000))
        assertTrue(intro.canSkip(74_999, 90_000))
        assertFalse(intro.canSkip(75_000, 90_000))
        assertFalse(intro.canSkip(10_000, 0))
        assertFalse(intro.canSkip(10_000, 75_000))
        assertFalse(intro.canSkip(10_000, 60_000))
        assertFalse(Stream.Intro(-1, 50).canSkip(0, 100))
        assertFalse(Stream.Intro(50, 50).canSkip(50, 100))
        assertFalse(Stream.Intro(50, 40).canSkip(45, 100))
    }
}
