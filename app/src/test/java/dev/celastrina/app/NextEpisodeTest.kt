package dev.celastrina.app

import dev.celastrina.core.catalogue.Episode
import dev.celastrina.core.catalogue.Season
import dev.celastrina.core.catalogue.Title
import dev.celastrina.core.catalogue.TitleReference
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NextEpisodeTest {
    private val seasons = listOf(Season(2, "Two", 2), Season(0, "Specials", 1), Season(1, "One", 2))

    private fun number(season: Int, episode: Int) = TitleReference.Episode(season, episode, null, null)

    private fun next(season: Int, episode: Int) = runBlocking {
        nextEpisode(number(season, episode), seasons) { selected ->
            (selected.episodeCount downTo 1).map { index ->
                val reference = TitleReference(Title.Kind.Series, 1, null, null, "Series", "Series", emptyList(), null, number(selected.number, index))
                Episode(null, index, "Episode", null, reference)
            }
        }?.reference?.episode
    }

    @Test fun follows_episode_and_season_numbers_instead_of_list_order() {
        assertEquals(number(1, 2), next(1, 1))
        assertEquals(number(2, 1), next(1, 2))
    }

    @Test fun stops_at_series_end_specials_or_a_missing_episode() {
        assertNull(next(2, 2))
        assertNull(next(0, 1))
        assertNull(next(1, 3))
    }
}
