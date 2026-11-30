package dev.celastrina.core.testing

import com.lagradost.cloudstream3.app
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import okio.ForwardingSource
import okio.buffer
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Serves the test Extension Repository and simulates a healthy, failing or stalled test provider. */
class RecordedExtensionSites : AutoCloseable {

    /** Serve the `.cs3` with one byte changed, as a corrupted or substituted download would be. */
    @Volatile
    var tamperedCode = false

    /**
     * List version 2 of the test Extension, as its Repository would after its author released one. Version 2 is the
     * same Extension with an extra file in its `.cs3`, so its code, and its SHA-256, differ from version 1's.
     */
    @Volatile
    var newerVersion = false

    /** The providers version 2 registers, when it changes them: a `providers.txt` in its `.cs3` names them. */
    @Volatile
    var newerProviders: List<String>? = null

    /** Answer the provider with HTTP 500 and an HTML page, as it does when it's down. */
    @Volatile
    var providerDown = false

    /** Never answer the provider: a request waits until the server closes. */
    @Volatile
    var providerHangs = false

    private val closing = CountDownLatch(1)
    private val requested = mutableListOf<String>()
    private val openResponses = AtomicInteger()

    /** Provider response bodies still owned by the Extension after an HTTP request returns. */
    val openProviderResponses: Int get() = openResponses.get()

    /** The path and query of every request so far, oldest first. */
    val requests: List<String> get() = synchronized(requested) { requested.toList() }

    private val repository = File(checkNotNull(System.getProperty("celastrina.testRepository")) { "Run through Gradle: no test repository" })

    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
        executor = java.util.concurrent.Executors.newCachedThreadPool()
        createContext("/") { exchange -> exchange.use(::respond) }
        start()
    }

    private val base = "http://127.0.0.1:${server.address.port}"

    val repositoryUrl = "$base/repo/repo.json"
    val otherRepositoryUrl = "$base/other/repo.json"

    init {
        val port = server.address.port
        val toHere = Interceptor { chain ->
            val url = chain.request().url
            val routed = if (url.host == "fixture.example") url.newBuilder().scheme("http").host("127.0.0.1").port(port).build() else url
            val response = chain.proceed(chain.request().newBuilder().url(routed).build())
            if (url.host != "fixture.example") response else {
                val body = response.body
                openResponses.incrementAndGet()
                val closed = AtomicBoolean()
                val tracked = object : ResponseBody() {
                    private val trackedSource = object : ForwardingSource(body.source()) {
                        override fun close() {
                            try {
                                super.close()
                            } finally {
                                if (closed.compareAndSet(false, true)) openResponses.decrementAndGet()
                            }
                        }
                    }.buffer()

                    override fun contentType() = body.contentType()
                    override fun contentLength() = body.contentLength()
                    override fun source() = trackedSource
                }
                response.newBuilder().body(tracked).build()
            }
        }
        app.baseClient = OkHttpClient.Builder().addInterceptor(toHere).build()
    }

    private fun respond(exchange: HttpExchange) {
        synchronized(requested) { requested += exchange.requestURI.toString() }
        val path = exchange.requestURI.path
        when {
            path.startsWith("/repo/") || path.startsWith("/other/") -> answerRepository(exchange, path.substringAfter('/').substringAfter('/'))
            providerHangs -> closing.await()
            providerDown -> exchange.send(500, ByteArray(0), "text/plain")
            path.startsWith("/metadata/") || path == "/search" -> exchange.send(200, byteArrayOf(1), "application/octet-stream")
            else -> exchange.send(404, ByteArray(0), "text/plain")
        }
    }

    private fun answerRepository(exchange: HttpExchange, name: String) {
        val file = File(repository, name).takeIf { it.isFile } ?: return exchange.send(404, ByteArray(0), "text/plain")
        val bytes = when {
            !newerVersion -> file.readBytes()
            name.endsWith(".cs3") -> newerCode(file)
            name == "plugins.json" -> file.readText()
                .replace("\"version\":1,", "\"version\":2,")
                .replace(Regex("\"fileHash\":\"sha256-[0-9a-f]+\""), "\"fileHash\":\"sha256-${sha256(newerCode(File(repository, "Fixture.cs3")))}\"")
                .encodeToByteArray()
            else -> file.readBytes()
        }
        if (tamperedCode && name.endsWith(".cs3")) bytes[bytes.size / 2] = (bytes[bytes.size / 2] + 1).toByte()
        exchange.send(200, bytes, if (name.endsWith(".json")) "application/json" else "application/octet-stream")
    }

    /**
     * The `.cs3` [file] with one more file in it. Every entry gets a fixed time, so each request builds the same bytes
     * and the SHA-256 listed in `plugins.json` matches the download, whenever the two are asked for.
     */
    private fun newerCode(file: File): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            ZipInputStream(file.inputStream()).use { original ->
                generateSequence { original.nextEntry }.forEach { entry ->
                    zip.putNextEntry(ZipEntry(entry.name).apply { time = NEWER_CODE_TIME })
                    original.copyTo(zip)
                    zip.closeEntry()
                }
            }
            zip.putNextEntry(ZipEntry("version-2.txt").apply { time = NEWER_CODE_TIME })
            zip.write("2".encodeToByteArray())
            zip.closeEntry()
            newerProviders?.let { names ->
                zip.putNextEntry(ZipEntry("providers.txt").apply { time = NEWER_CODE_TIME })
                zip.write(names.joinToString("\n").encodeToByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun HttpExchange.send(status: Int, body: ByteArray, contentType: String) {
        responseHeaders.add("Content-Type", contentType)
        sendResponseHeaders(status, if (body.isEmpty()) -1 else body.size.toLong())
        if (body.isNotEmpty()) responseBody.write(body)
    }


    override fun close() {
        closing.countDown()
        server.stop(0)
    }

    private companion object {
        /** 2026-01-01, the time stamped on every entry of the newer `.cs3`. */
        const val NEWER_CODE_TIME = 1_767_225_600_000L

        fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    }
}
