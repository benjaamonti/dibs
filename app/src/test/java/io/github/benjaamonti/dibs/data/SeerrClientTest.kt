package io.github.benjaamonti.dibs.data

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** SeerrClient through its interface, against a fake Seerr. */
class SeerrClientTest {
    private val server = MockWebServer()
    private val client by lazy { SeerrClient(server.url("/").toString(), "test-key") }

    private val movie = PendingRequest(id = 1, tmdbId = 603, mediaType = "movie", title = "Matrix", posterUrl = null)
    private val tvSome = PendingRequest(id = 2, tmdbId = 1399, mediaType = "tv", title = "GoT", posterUrl = null, seasons = "1,3")
    private val tvAll = PendingRequest(id = 3, tmdbId = 1396, mediaType = "tv", title = "BB", posterUrl = null)

    @After fun tearDown() = server.shutdown()

    private fun respond(code: Int, body: String = "") = server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    private fun fixture(name: String) = javaClass.getResource("/fixtures/$name")!!.readText()
    private fun respondSeerrStatus() = respond(200, fixture("seerr-status.json")) // real: Seerr 3.5.2
    private fun dead() = SeerrClient(MockWebServer().apply { start(); shutdown() }.url("/").toString(), "k")

    // ---------- status ----------

    @Test fun `status - Seerr up and key accepted`() = runBlocking {
        respondSeerrStatus()
        respond(200)
        assertEquals(ServerStatus.ONLINE, client.status())
        server.takeRequest().run {
            assertEquals("/api/v1/status", path)
            assertNull("the public status check must not carry the key", getHeader("X-Api-Key"))
        }
        server.takeRequest().run {
            assertEquals("/api/v1/auth/me", path)
            assertEquals("test-key", getHeader("X-Api-Key"))
        }
    }

    @Test fun `status - bad key, whether Seerr answers 403 or 401`() = runBlocking {
        respondSeerrStatus(); respond(403, fixture("seerr-forbidden.json")) // what Seerr 3.5.2 answers to a bad key
        assertEquals(ServerStatus.UNAUTHORIZED, client.status())
        respondSeerrStatus(); respond(401)
        assertEquals(ServerStatus.UNAUTHORIZED, client.status())
    }

    @Test fun `status - failing server is offline and the key isn't checked`() = runBlocking {
        respond(503)
        assertEquals(ServerStatus.OFFLINE, client.status())
        assertEquals(1, server.requestCount)
    }

    @Test fun `status - something else answering 200 is offline and never gets the key`() = runBlocking {
        respond(200, "<html>router login</html>")
        assertEquals(ServerStatus.OFFLINE, client.status())
        assertEquals(1, server.requestCount)
        assertNull(server.takeRequest().getHeader("X-Api-Key"))
    }

    @Test fun `status - server off`() = runBlocking {
        assertEquals(ServerStatus.OFFLINE, dead().status())
    }

    // ---------- send ----------

    @Test fun `send - checks it's Seerr once, then posts each request with the key`() = runBlocking {
        respondSeerrStatus()
        respond(201)
        respond(409) // already requested: also done
        respond(201)

        assertEquals(listOf(SendResult.Sent, SendResult.Sent, SendResult.Sent), listOf(movie, tvSome, tvAll).map { client.send(it) })

        assertEquals("/api/v1/status", server.takeRequest().path)
        val bodies = List(3) {
            server.takeRequest().run {
                assertEquals("POST /api/v1/request", "$method $path")
                assertEquals("test-key", getHeader("X-Api-Key"))
                body.readUtf8()
            }
        }
        assertEquals(
            listOf(
                """{"mediaType":"movie","mediaId":603}""",
                """{"mediaType":"tv","mediaId":1399,"seasons":[1,3]}""",
                """{"mediaType":"tv","mediaId":1396,"seasons":"all"}""",
            ),
            bodies
        )
    }

    @Test fun `send - refusals carry Seerr's message`() = runBlocking {
        respondSeerrStatus()
        respond(403, fixture("seerr-forbidden.json")) // real: Seerr's auth middleware
        respond(403, """{"message":"Movie Quota exceeded."}""") // Seerr's error handler shape; not captured (needs a refused POST)
        respond(500, "<html>Bad gateway</html>") // not JSON

        assertEquals(SendResult.Refused("403: You do not have permission to access this endpoint"), client.send(movie))
        assertEquals(SendResult.Refused("403: Movie Quota exceeded."), client.send(tvSome))
        assertEquals(SendResult.Refused("500"), client.send(tvAll))
    }

    @Test fun `send - something that isn't Seerr is unreachable and never gets the key`() = runBlocking {
        respond(200, """{"name":"some other api"}""")
        assertEquals(SendResult.Unreachable, client.send(movie))
        assertEquals(1, server.requestCount) // no POST
        assertNull(server.takeRequest().getHeader("X-Api-Key"))
    }

    @Test fun `send - server off or connection dropped is unreachable`() = runBlocking {
        assertEquals(SendResult.Unreachable, dead().send(movie))

        respondSeerrStatus()
        // AFTER_REQUEST (AT_START only applies to new connections, OkHttp reuses the pooled one); several, in case OkHttp retries.
        repeat(3) { server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST)) }
        assertEquals(SendResult.Unreachable, client.send(movie))
    }
}
