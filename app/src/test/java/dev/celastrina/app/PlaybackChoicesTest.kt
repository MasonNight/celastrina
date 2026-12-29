package dev.celastrina.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PlaybackChoicesTest {
    @Test fun subtitles_prefer_english_unless_the_viewer_has_chosen_otherwise() {
        assertEquals("en", PlaybackChoices().subtitles.preferredLanguage)
        assertEquals("pt-BR", SubtitlePreference.Language("pt-BR").preferredLanguage)
        assertEquals(null, SubtitlePreference.Off.preferredLanguage)
    }

    @Test fun invalid_speeds_cannot_enter_playback_choices() {
        for (speed in listOf(Float.NaN, Float.POSITIVE_INFINITY, 0f, -1f, 99f)) {
            assertFailsWith<IllegalArgumentException> { PlaybackChoices(speed = speed) }
        }
        assertEquals(1f, PlaybackChoices().speed)
        assertEquals(1.25f, PlaybackChoices(speed = 1.25f).speed)
    }
}
