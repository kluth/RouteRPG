package app.kiloquest

import android.app.Application
import android.content.Context
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.SocketException
import java.net.URI
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RoutingRedirectTransportTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val prefs get() = app.getSharedPreferences("private_redirect_transport_fixture", Context.MODE_PRIVATE)
    private val sourceHits = ConcurrentLinkedQueue<Pair<String, String?>>()
    private val destinationHits = AtomicInteger()
    private val code = AtomicInteger()
    private lateinit var source: Loopback
    private lateinit var destination: Loopback

    @Before fun arrange() {
        AppNetwork.configure { true }
        assertTrue(ServerConfig.save(prefs, "https://routing.invalid/nav", "synthetic-only"))
        destination = Loopback { _, _ ->
            destinationHits.incrementAndGet()
            "HTTP/1.1 200 OK\r\nConnection: close\r\nContent-Length: 15\r\n\r\ngeneric success"
        }
        source = Loopback { request, headers ->
            sourceHits += request.substringBefore(' ') to headers["x-api-token"]
            "HTTP/1.1 ${code.get()} Redirect\r\nLocation: ${destination.url}/target\r\nConnection: close\r\nContent-Length: 0\r\n\r\n"
        }
    }

    @After fun reset() {
        if (::source.isInitialized) source.close()
        if (::destination.isInitialized) destination.close()
        AppNetwork.configure { false }
        prefs.edit().clear().commit()
        ServerConfig.load(prefs)
    }

    @Test fun valhallaRejectsRedirectsWithoutSendingASecondRequest() = runBlocking {
        for (status in listOf(301, 302, 303, 307, 308)) {
            code.set(status)
            val failure = runCatching {
                fetchValhalla("route", "{}") { requested ->
                    assertEquals("https://routing.invalid/nav/route", requested)
                    URI("${source.url}/route").toURL().openConnection() as HttpURLConnection
                }
            }.exceptionOrNull()
            assertTrue("expected HTTP $status, obtained $failure", failure?.message.orEmpty().startsWith("HTTP $status:"))
            assertEquals("redirect destination must not receive a request for $status", 0, destinationHits.get())
        }
        assertEquals(List(5) { "POST" to "synthetic-only" }, sourceHits.toList())
    }

    @Test fun genericUncredentialedHttpKeepsItsDefaultRedirectBehavior() = runBlocking {
        code.set(302)
        assertEquals("generic success", http("${source.url}/route"))
        assertEquals(listOf("GET" to null), sourceHits.toList())
        assertEquals(1, destinationHits.get())
    }
    /** Tiny HTTP fixture bound to loopback only; avoids adding a JDK module or dependency. */
    private class Loopback(response: (String, Map<String, String>) -> String) : AutoCloseable {
        private val server = ServerSocket().apply { bind(InetSocketAddress("127.0.0.1", 0)) }
        val url = "http://127.0.0.1:${server.localPort}"
        private val worker = thread(isDaemon = true, name = "routing-redirect-fixture") {
            try {
                while (!server.isClosed) server.accept().use { socket ->
                    socket.soTimeout = 3_000
                    val input = BufferedInputStream(socket.getInputStream())
                    val request = input.line()
                    val headers = mutableMapOf<String, String>()
                    while (true) {
                        val h = input.line()
                        if (h.isEmpty()) break
                        headers[h.substringBefore(':').lowercase()] = h.substringAfter(':').trim()
                    }
                    val length = headers["content-length"]?.toInt() ?: 0
                    check(length in 0..256)
                    repeat(length) { check(input.read() >= 0) }
                    socket.getOutputStream().write(response(request, headers).toByteArray(Charsets.US_ASCII))
                }
            } catch (e: SocketException) {
                if (!server.isClosed) throw e
            }
        }

        override fun close() {
            server.close()
            worker.join(1_000)
        }

        private fun BufferedInputStream.line(): String {
            val out = ByteArrayOutputStream()
            while (out.size() < 2048) {
                val b = read()
                check(b >= 0) { "Unexpected EOF in synthetic fixture" }
                if (b == 10) return out.toString(Charsets.US_ASCII.name()).trimEnd('\r')
                out.write(b)
            }
            error("Synthetic header exceeds fixture bound")
        }
    }
}
