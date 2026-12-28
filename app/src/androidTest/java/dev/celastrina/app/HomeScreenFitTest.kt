package dev.celastrina.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.tv.material3.MaterialTheme
import dev.celastrina.core.adapter.FileStorage
import dev.celastrina.core.catalogue.Catalogue
import dev.celastrina.core.catalogue.Title
import dev.celastrina.core.catalogue.TitleReference
import dev.celastrina.core.catalogue.TmdbSettings
import dev.celastrina.core.household.ContinueWatching
import dev.celastrina.core.household.Watched
import dev.celastrina.core.household.Watching
import dev.celastrina.core.household.Watchlist
import dev.celastrina.core.port.Clock
import dev.celastrina.core.source.SourceId
import dev.celastrina.core.source.Stream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Home's public screen interface, at the Household TV's 960 x 540dp, with isolated Household state. */
@RunWith(AndroidJUnit4::class)
class HomeScreenFitTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val remote = Remote(instrumentation)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var activity: ComponentActivity? = null
    private var restoreDisplay = emptyList<String>()

    @get:Rule val storage = TemporaryFolder()

    @Before
    fun householdTvDisplay() {
        // DebugArtwork uses Coil's unminified names, as in SeriesScreenFitTest.
        assumeTrue(BuildConfig.DEBUG)
        restoreDisplay = listOf(
            restoreCommand(remote.shell("wm size"), "wm size"),
            restoreCommand(remote.shell("wm density"), "wm density"),
        )
        remote.shell("wm size 1920x1080")
        remote.shell("wm density 320")
    }

    @After
    fun restore() {
        activity?.let { opened -> instrumentation.runOnMainSync { opened.finish() } }
        scope.cancel()
        restoreDisplay.forEach { remote.shell(it) }
    }

    @Test
    fun compact_Hero_leaves_Continue_watching_and_the_next_Row_heading_visible() {
        val app = context.applicationContext as CelastrinaApplication
        SmokeCatalogue(app, instrumentation.context.assets).use { catalogue ->
            catalogue.seed()
            val files = FileStorage(storage.root)
            val watched = ContinueWatching(files, Clock.System)
            val title = Title(HEAVY_SERIES_ID, Title.Kind.Series, HEAVY_SERIES, 2019, null, null)
            val watching = Watching(title, TitleReference(title.kind, title.tmdbId, null, null, title.name, title.name, emptyList(), 2019), "S1 E1", null)
            watched.save(watching, Stream(SourceId("fixture"), "one", "https://example.test/video", Stream.Delivery.Progressive), 60_000, 120_000)
            val resumed = AtomicReference<Watched?>()
            val searched = AtomicBoolean()
            DebugArtwork.put(context, HEAVY_SERIES_LOGO_URL, tallLogo())
            try {
                openHome(watched, Watchlist(files), onSearch = { searched.set(true) }, onResume = { resumed.set(it) })
                remote.await("Continue watching focused under a loaded Hero logo") { root ->
                    val heading = root.find { it.text?.toString() == "Continue watching" } ?: return@await null
                    val rowTop = Rect().also(heading::getBoundsInScreen).top
                    root.find {
                        it.contentDescription?.toString() == HEAVY_SERIES && it.text == null &&
                            Rect().also(it::getBoundsInScreen).bottom <= rowTop
                    }
                        ?.takeIf { root.focusedControlWithLabel { it.text?.toString() == HEAVY_SERIES } != null }
                }
                val root = assertNotNull(remote.root)
                assertTrue(root.find { it.text?.toString()?.startsWith("A synopsis long enough") == true } == null,
                    "The compact Hero must leave the synopsis for the detail screen")
                val card = assertNotNull(root.focusedControlWithLabel { it.text?.toString() == HEAVY_SERIES })
                val cardBounds = Rect().also(card::getBoundsInScreen)
                assertTrue(cardBounds.width() > cardBounds.height(), "Continue watching uses landscape cards: $cardBounds")
                val movies = Rect().also(assertNotNull(root.find { it.text?.toString() == "Movies" })::getBoundsInScreen)
                assertTrue(cardBounds.top > 0 && cardBounds.bottom < movies.top && movies.bottom < 1080,
                    "The first card and next Row heading must fit below the compact Hero: $cardBounds, $movies")

                remote.press(KeyEvent.KEYCODE_DPAD_CENTER)
                remote.await("one press resumes the focused Title") { it.takeIf { resumed.get() != null } }
                assertEquals(watched.row.value.single(), resumed.get())
                remote.press(KeyEvent.KEYCODE_DPAD_UP)
                remote.await("Search focused above Continue watching") { it.focusedControlWithLabel { node -> node.text?.contains("Search") == true } }
                remote.press(KeyEvent.KEYCODE_DPAD_CENTER)
                remote.await("Search opens in one press") { it.takeIf { searched.get() } }
            } finally {
                activity?.let { opened -> instrumentation.runOnMainSync { opened.finish() } }
                DebugArtwork.remove(context, HEAVY_SERIES_LOGO_URL)
            }
        }
    }

    @Test
    fun without_Household_Rows_the_first_Movie_and_Search_remain_reachable() {
        val app = context.applicationContext as CelastrinaApplication
        SmokeCatalogue(app, instrumentation.context.assets).use { catalogue ->
            catalogue.seed()
            val files = FileStorage(storage.root)
            try {
                openHome(ContinueWatching(files, Clock.System), Watchlist(files))
                fun firstMovieFocused(root: android.view.accessibility.AccessibilityNodeInfo) =
                    root.focusedControlWithLabel { it.contentDescription?.toString() == SMOKE_MOVIE || it.text?.toString() == SMOKE_MOVIE }
                remote.await("first Movie focused without artwork or Household Rows", ::firstMovieFocused)
                val root = assertNotNull(remote.root)
                assertTrue(root.find { it.text?.toString() in listOf("Continue watching", "Watchlist") } == null)
                remote.press(KeyEvent.KEYCODE_DPAD_UP)
                remote.await("Search focused without Continue watching") { it.focusedControlWithLabel { node -> node.text?.contains("Search") == true } }
                remote.press(KeyEvent.KEYCODE_DPAD_DOWN)
                remote.await("return to the first Movie", ::firstMovieFocused)
            } finally {
                activity?.let { opened -> instrumentation.runOnMainSync { opened.finish() } }
            }
        }
    }

    private fun openHome(
        watched: ContinueWatching,
        watchlist: Watchlist,
        onSearch: () -> Unit = {},
        onResume: (Watched) -> Unit = {},
    ) {
        val app = context.applicationContext as CelastrinaApplication
        val catalogue = Catalogue(app.http, TmdbSettings("screen-smoke-test"), Locale.getDefault(), app.catalogueCache)
        remote.press(KeyEvent.KEYCODE_WAKEUP)
        val intent = assertNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
        val opened = instrumentation.startActivitySync(intent) as ComponentActivity
        activity = opened
        instrumentation.runOnMainSync {
            val model = HomeModel(catalogue, scope)
            opened.setContent {
                MaterialTheme { HomeScreen(model, watched, watchlist, onSearch, onResume, onOpen = { _, _ -> }) }
            }
        }
    }

    private fun restoreCommand(reported: String, command: String): String =
        Regex("Override \\w+: (\\S+)").find(reported)?.let { "$command ${it.groupValues[1]}" } ?: "$command reset"

    private fun tallLogo(): ByteArray {
        val bitmap = Bitmap.createBitmap(720, 240, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawColor(Color.rgb(230, 200, 60))
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }
}
