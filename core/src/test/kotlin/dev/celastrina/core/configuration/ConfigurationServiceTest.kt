package dev.celastrina.core.configuration

import dev.celastrina.core.source.SourceId
import dev.celastrina.core.catalogue.Title
import dev.celastrina.core.catalogue.TitleReference
import dev.celastrina.core.failover.FailoverMemory
import dev.celastrina.core.household.ContinueWatching
import dev.celastrina.core.household.Watching
import dev.celastrina.core.household.Watchlist
import dev.celastrina.core.household.WorkedStream
import dev.celastrina.core.adapter.FileStorage
import dev.celastrina.core.source.Stream
import dev.celastrina.core.port.HttpClient
import dev.celastrina.core.port.HttpResponse
import dev.celastrina.core.testing.VirtualClock
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days

@OptIn(ExperimentalCoroutinesApi::class)
class ConfigurationServiceTest {

    @TempDir
    lateinit var dir: File

    /** Configuration tests use a synthetic manifest and never go online. */
    private val offline = object : HttpClient {
        override suspend fun get(url: String, headers: Map<String, String>): HttpResponse {
            check(url.startsWith("https://fixture.example/"))
            return HttpResponse(200, """{"id":"test.fixture","name":"Fixture","version":"1.0.0","resources":["stream"],"types":["movie"],"catalogs":[]}""".encodeToByteArray())
        }
        override suspend fun postJson(url: String, json: String, headers: Map<String, String>): HttpResponse = error("No network in these tests: $url")
    }

    private val clock = VirtualClock()
    private val fixture = StoredSource(SourceId("fixture"), "Fixture", "stremio", url = "https://fixture.example/manifest.json")

    private fun seedFixture() = ConfigurationStore(FileStorage(dir)).save(listOf(fixture))

    private fun service(projectTmdbKey: String = PROJECT_KEY) =
        ConfigurationService(FileStorage(dir), offline, appVersion = "1.2.3", projectTmdbKey = projectTmdbKey, clock = clock)

    @Test
    fun `a new Household's status shows the app version, the project TMDB key, no Sources or Extensions and the protocol version`() {
        assertEquals(
            Status(appVersion = "1.2.3", tmdbKey = TmdbKeyInUse.Project, sources = 0, extensions = 0, protocolVersion = 1),
            service().status(),
        )
    }

    @Test
    fun `a new Household's Catalogue uses the project TMDB key`() {
        assertEquals(PROJECT_KEY, service().tmdbSettings().apiKey)
    }

    @Test
    fun `a TMDB key set from a computer replaces the project key, survives a restart and is announced`() = runTest {
        val service = service()
        val announced = announcementsOf(service)

        assertEquals(WriteOutcome.Ok, service.setTmdbKey("  household-key  ", ChangedFrom.Computer))

        val afterRestart = service()
        assertEquals("household-key", afterRestart.tmdbSettings().apiKey)
        assertEquals(TmdbKeyInUse.Override, afterRestart.status().tmdbKey)
        assertEquals(listOf(ConfigurationChange(ConfigurationChange.Action.TmdbKeySet, sourceName = null, ChangedFrom.Computer)), announced)
    }

    @Test
    fun `status says which TMDB key is in use without revealing either`() {
        val service = service()
        service.setTmdbKey("household-key", ChangedFrom.Computer)

        val status = service.status().toString()

        assertFalse("household-key" in status, status)
        assertFalse(PROJECT_KEY in status, status)
    }

    @Test
    fun `setting the same TMDB key again is harmless and announces nothing`() = runTest {
        val service = service()
        service.setTmdbKey("household-key", ChangedFrom.Computer)
        val announced = announcementsOf(service)

        assertEquals(WriteOutcome.Ok, service.setTmdbKey("household-key", ChangedFrom.Computer))

        assertEquals(emptyList(), announced)
    }

    @Test
    fun `a blank TMDB key is refused and keeps the key in use`() {
        val service = service()
        service.setTmdbKey("household-key", ChangedFrom.Computer)

        assertEquals(
            WriteOutcome.Invalid(WriteOutcome.Problem.BlankTmdbKey, "A TMDB key can't be blank. To go back to the project key, clear the key instead."),
            service.setTmdbKey(" ", ChangedFrom.Computer),
        )
        assertEquals("household-key", service().tmdbSettings().apiKey)
    }

    @Test
    fun `clearing the TMDB key goes back to the project key, and clearing it again is harmless`() = runTest {
        val service = service()
        service.setTmdbKey("household-key", ChangedFrom.Computer)
        val announced = announcementsOf(service)

        assertEquals(WriteOutcome.Ok, service.clearTmdbKey(ChangedFrom.Computer))
        assertEquals(WriteOutcome.Ok, service.clearTmdbKey(ChangedFrom.Computer))

        val afterRestart = service()
        assertEquals(PROJECT_KEY, afterRestart.tmdbSettings().apiKey)
        assertEquals(TmdbKeyInUse.Project, afterRestart.status().tmdbKey)
        assertEquals(listOf(ConfigurationChange(ConfigurationChange.Action.TmdbKeyCleared, sourceName = null, ChangedFrom.Computer)), announced)
    }

    @Test
    fun `a build without a project key has no TMDB key until the Household sets one`() {
        val service = service(projectTmdbKey = "")
        assertEquals(TmdbKeyInUse.None, service.status().tmdbKey)
        assertEquals("", service.tmdbSettings().apiKey)

        service.setTmdbKey("household-key", ChangedFrom.Computer)
        assertEquals(TmdbKeyInUse.Override, service(projectTmdbKey = "").status().tmdbKey)

        service.clearTmdbKey(ChangedFrom.Computer)
        assertEquals(TmdbKeyInUse.None, service(projectTmdbKey = "").status().tmdbKey)
    }

    @Test
    fun `a new Household has no Sources`() {
        assertEquals(emptyList(), service().list())
    }

    @Test
    fun `an upgrade removes every retired Source and preserves other Sources in order`() {
        val storage = FileStorage(dir)
        ConfigurationStore(storage).save(
            listOf(
                StoredSource(SourceId("internet-archive"), "Internet Archive", "internet-archive"),
                fixture,
                StoredSource(SourceId("my-archive"), "My Archive", "internet-archive", enabled = false),
                fixture.copy(id = SourceId("other"), name = "Other"),
            ),
        )

        assertEquals(listOf("fixture", "other"), service().list().map { it.id.value })
        assertEquals(listOf("fixture", "other"), ConfigurationStore(storage).load().map { it.id.value })
    }

    @Test
    fun `renaming a Source from a computer keeps its ID, survives a restart and is announced`() = runTest {
        seedFixture()
        val service = service()
        val announced = announcementsOf(service)

        assertEquals(WriteOutcome.Ok, service.update(SourceId("fixture"), SourceChanges(name = "  Renamed Fixture  "), ChangedFrom.Computer))

        val afterRestart = service().list().single()
        assertEquals("fixture" to "Renamed Fixture", afterRestart.id.value to afterRestart.name)
        assertEquals("Renamed Fixture", service().sources().single().name)
        assertEquals(
            listOf(ConfigurationChange(ConfigurationChange.Action.Renamed, "Renamed Fixture", ChangedFrom.Computer, previousName = "Fixture")),
            announced,
        )
    }

    @Test
    fun `renaming to the same name again is harmless and announces nothing`() = runTest {
        seedFixture()
        val service = service()
        service.update(SourceId("fixture"), SourceChanges(name = "Renamed Fixture"), ChangedFrom.Computer)
        val announced = announcementsOf(service)

        assertEquals(WriteOutcome.Ok, service.update(SourceId("fixture"), SourceChanges(name = "Renamed Fixture"), ChangedFrom.Computer))

        assertEquals(emptyList(), announced)
    }

    @Test
    fun `a rename with a blank name or of a Source that doesn't exist is refused and changes nothing`() = runTest {
        seedFixture()
        val service = service()

        assertEquals(
            WriteOutcome.Invalid(WriteOutcome.Problem.BlankName, "A Source needs a name."),
            service.update(SourceId("fixture"), SourceChanges(name = " "), ChangedFrom.Computer),
        )
        assertEquals(
            WriteOutcome.Invalid(WriteOutcome.Problem.UnknownSource, "There's no Source with the ID jellyfin."),
            service.update(SourceId("jellyfin"), SourceChanges(name = "Jellyfin"), ChangedFrom.Computer),
        )
        assertEquals(listOf("Fixture"), service().list().map { it.name })
    }

    @Test
    fun `a disabled Source stays listed but isn't asked in a Lookup, and enabling it brings it back`() = runTest {
        seedFixture()
        val service = service()
        val announced = announcementsOf(service)

        assertEquals(WriteOutcome.Ok, service.disable(SourceId("fixture"), ChangedFrom.Computer))
        assertEquals(WriteOutcome.Ok, service.disable(SourceId("fixture"), ChangedFrom.Computer))

        assertEquals(listOf(false), service().list().map { it.enabled })
        assertEquals(emptyList(), service().sources())

        assertEquals(WriteOutcome.Ok, service.enable(SourceId("fixture"), ChangedFrom.Tv))
        assertEquals(WriteOutcome.Ok, service.enable(SourceId("fixture"), ChangedFrom.Tv))

        assertEquals(listOf("fixture"), service().sources().map { it.id.value })
        assertEquals(
            listOf(
                ConfigurationChange(ConfigurationChange.Action.Disabled, "Fixture", ChangedFrom.Computer),
                ConfigurationChange(ConfigurationChange.Action.Enabled, "Fixture", ChangedFrom.Tv),
            ),
            announced,
        )
    }

    @Test
    fun `a removed Source is gone for good, and removing it again is harmless`() = runTest {
        seedFixture()
        val service = service()
        val announced = announcementsOf(service)

        assertEquals(WriteOutcome.Ok, service.remove(SourceId("fixture"), ChangedFrom.Computer))
        assertEquals(WriteOutcome.Ok, service.remove(SourceId("fixture"), ChangedFrom.Computer))

        val afterRestart = service()
        assertEquals(emptyList(), afterRestart.list())
        assertEquals(emptyList(), afterRestart.sources())
        assertEquals(0, afterRestart.status().sources)
        assertEquals(listOf(ConfigurationChange(ConfigurationChange.Action.Removed, "Fixture", ChangedFrom.Computer)), announced)
    }

    @Test
    fun `removing a Source forgets its Streams' Failover memory, and only its`() {
        seedFixture()
        val memory = FailoverMemory(FileStorage(dir), clock)
        val service = ConfigurationService(FileStorage(dir), offline, appVersion = "1.2.3", projectTmdbKey = PROJECT_KEY, clock = clock, failoverMemory = memory)
        val archive = Stream(sourceId = SourceId("fixture"), id = "a", url = "https://fixture.example/a.mp4", delivery = Stream.Delivery.Progressive)
        val other = Stream(sourceId = SourceId("movie-night"), id = "b", url = "http://192.168.1.20/b.mp4", delivery = Stream.Delivery.Progressive)
        memory.demote(archive)
        memory.demote(other)

        service.remove(SourceId("fixture"), ChangedFrom.Tv)

        assertFalse(memory.isDemoted(archive))
        assertTrue(FailoverMemory(FileStorage(dir), clock).isDemoted(other))
        assertFalse(FailoverMemory(FileStorage(dir), clock).isDemoted(archive))
    }

    @Test
    fun `removing a Source leaves Continue watching and the Watchlist as they were`() {
        seedFixture()
        val continueWatching = ContinueWatching(FileStorage(dir), clock)
        val watchlist = Watchlist(FileStorage(dir))
        val theMatrix = Title(603, Title.Kind.Movie, "The Matrix", 1999, posterUrl = null, category = null)
        val watching = Watching(theMatrix, TitleReference(Title.Kind.Movie, 603, "tt0133093", null, "The Matrix", "The Matrix", emptyList(), 1999), null, null)
        val archive = Stream(sourceId = SourceId("fixture"), id = "a", url = "https://fixture.example/a.mp4", delivery = Stream.Delivery.Progressive)
        continueWatching.save(watching, archive, positionMillis = 600_000, durationMillis = 8_160_000)
        watchlist.add(theMatrix)

        service().remove(SourceId("fixture"), ChangedFrom.Tv)

        val afterRestart = ContinueWatching(FileStorage(dir), clock)
        assertEquals(listOf(watching), afterRestart.row.value.map { it.watching })
        assertEquals(WorkedStream(SourceId("fixture"), "a"), afterRestart.of(watching.reference)?.lastWorked)
        assertEquals(listOf(theMatrix), Watchlist(FileStorage(dir)).titles.value)
    }

    @Test
    fun `a Source added from a computer is marked with when, and one added on the TV isn't`() = runTest {
        val service = service()
        val addedAt = clock.nowMillis()

        service.add(NewSource(kind = "stremio", name = "Fixture Two", url = "https://fixture.example/two/manifest.json"), ChangedFrom.Computer)
        service.add(NewSource(kind = "stremio", name = "Fixture Three", url = "https://fixture.example/three/manifest.json"), ChangedFrom.Tv)

        assertEquals(
            listOf(addedAt, null),
            service().list().map { it.addedFromComputerAt },
        )
    }

    @Test
    fun `a Source changed from a computer is marked with when it last was, and changes on the TV or that change nothing leave it`() = runTest {
        seedFixture()
        val service = service()
        clock.advanceBy(1.days)
        service.update(SourceId("fixture"), SourceChanges(name = "Renamed Fixture"), ChangedFrom.Computer)
        val renamedAt = clock.nowMillis()

        clock.advanceBy(1.days)
        service.update(SourceId("fixture"), SourceChanges(name = "Renamed Fixture"), ChangedFrom.Computer)
        service.disable(SourceId("fixture"), ChangedFrom.Tv)
        assertEquals(renamedAt, service().list().single().changedFromComputerAt)

        service.enable(SourceId("fixture"), ChangedFrom.Computer)
        assertEquals(clock.nowMillis(), service().list().single().changedFromComputerAt)
        assertEquals(null, service().list().single().addedFromComputerAt)
    }

    @Test
    fun `enabling or disabling a Source that doesn't exist is refused`() = runTest {
        val unknown = WriteOutcome.Invalid(WriteOutcome.Problem.UnknownSource, "There's no Source with the ID jellyfin.")

        assertEquals(unknown, service().enable(SourceId("jellyfin"), ChangedFrom.Computer))
        assertEquals(unknown, service().disable(SourceId("jellyfin"), ChangedFrom.Computer))
    }

    private companion object {
        const val PROJECT_KEY = "project-key"
    }

    /** Everything [service] announces from now on, as the on-screen notices would see it. */
    private fun TestScope.announcementsOf(service: ConfigurationService): List<ConfigurationChange> {
        val announced = mutableListOf<ConfigurationChange>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { service.changes.toList(announced) }
        return announced
    }
}
