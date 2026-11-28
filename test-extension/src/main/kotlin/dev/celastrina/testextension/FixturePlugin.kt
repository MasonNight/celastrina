package dev.celastrina.testextension

import com.lagradost.cloudstream3.plugins.BasePlugin

/**
 * Celastrina's test Extension: a CloudStream plugin with one synthetic provider. It exists
 * only so automated tests can load a real `.cs3`; it is never released, recommended or imported by the runbook.
 *
 * A `.cs3` that carries a `providers.txt` registers one such provider per line, named by it, instead: the tests' newer
 * versions use it to add and drop providers.
 */
class FixturePlugin : BasePlugin() {
    override fun load() {
        val names = javaClass.getResourceAsStream("/providers.txt")?.bufferedReader()?.use { it.readLines() }?.filter { it.isNotBlank() }
        (names ?: listOf(FixtureProvider().name)).forEach { name -> registerMainAPI(FixtureProvider().apply { this.name = name }) }
    }
}
