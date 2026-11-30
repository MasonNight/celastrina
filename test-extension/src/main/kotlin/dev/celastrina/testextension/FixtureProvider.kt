package dev.celastrina.testextension

import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import com.lagradost.cloudstream3.syncproviders.SyncIdName
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.newExtractorLink
import java.io.IOException
import java.net.URLEncoder

/** Synthetic responses for exercising the Extension API on the JVM and against the minified Android app. */
class FixtureProvider : MainAPI() {
    override var name = "Fixture Source"
    override var mainUrl = "https://fixture.example"
    override var lang = "en"
    override val supportedTypes = setOf(TvType.Movie, TvType.TvSeries)
    override val supportedSyncNames = setOf(SyncIdName.Imdb)

    override suspend fun getLoadUrl(name: SyncIdName, id: String): String? {
        if (name != SyncIdName.Imdb) return null
        return titles.firstOrNull { it.imdb == id }?.let { "$mainUrl/metadata/${it.id}" }
    }

    override suspend fun search(query: String): List<SearchResponse> {
        checkSite("$mainUrl/search?q=${URLEncoder.encode(query, "UTF-8")}")
        return titles.filter { it.name.equals(query, ignoreCase = true) && it.episodes == 0 }.map {
            newMovieSearchResponse(it.name, "$mainUrl/metadata/${it.id}", TvType.Movie) { year = it.year }
        }
    }

    override suspend fun load(url: String): LoadResponse? {
        checkSite(url)
        val title = titles.firstOrNull { it.id == url.substringAfterLast('/') } ?: return null
        if (title.episodes == 0) return newMovieLoadResponse(title.name, url, TvType.Movie, dataUrl = title.id) { year = title.year }
        val episodes = (1..title.episodes).map { number ->
            newEpisode("${title.id}/S01E${number.toString().padStart(2, '0')}", fix = false).apply {
                season = 1
                episode = number
            }
        }
        return newTvSeriesLoadResponse(title.name, url, TvType.TvSeries, episodes) { year = title.year }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit,
    ): Boolean {
        val title = titles.firstOrNull { it.id == data.substringBefore('/') } ?: return false
        val file = if (title.episodes > 0) "${data.substringAfter('/')}.mp4" else title.file ?: return false
        callback(newExtractorLink(name, file, "$mainUrl/video/${title.id}/$file", ExtractorLinkType.VIDEO) { quality = 1080 })
        if (title.imdb == "tt0063350") {
            callback(newExtractorLink(name, "Plain video", "$mainUrl/test-stream/video", ExtractorLinkType.VIDEO))
            callback(newExtractorLink(name, "HLS", "$mainUrl/test-stream/hls", ExtractorLinkType.M3U8))
            callback(newExtractorLink(name, "DASH", "$mainUrl/test-stream/dash", ExtractorLinkType.DASH))
        }
        return true
    }

    private suspend fun checkSite(url: String) {
        app.get(url).okhttpResponse.use { response ->
            // Consume and close the response before the next lookup reuses its connection.
            response.body.bytes()
            if (response.code != 200) throw IOException("Fixture site failed")
        }
    }

    private data class FixtureTitle(val id: String, val name: String, val year: Int, val file: String? = null, val imdb: String? = null, val episodes: Int = 0)

    private val titles = listOf(
        FixtureTitle("night-movie", "Night of the Living Dead", 1968, "night.mp4", "tt0063350"),
        FixtureTitle("midnight-movie", "Murder at Midnight", 1931, "midnight.mp4"),
        FixtureTitle("gunsmoke-a", "Gunsmoke Ranch", 1937),
        FixtureTitle("gunsmoke-b", "Gunsmoke Ranch", 1937),
        FixtureTitle("scarecrow-movie", "The Scarecrow", 1920, "scarecrow.mp4"),
        FixtureTitle("quatermass-movie", "The Quatermass Xperiment", 1955),
        FixtureTitle("pioneer-series", "Pioneer One", 2010, imdb = "tt1748166", episodes = 4),
    )
}
