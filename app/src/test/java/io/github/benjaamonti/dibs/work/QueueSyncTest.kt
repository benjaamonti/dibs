package io.github.benjaamonti.dibs.work

import io.github.benjaamonti.dibs.data.PendingDao
import io.github.benjaamonti.dibs.data.PendingRequest
import io.github.benjaamonti.dibs.data.RemoteRequest
import io.github.benjaamonti.dibs.data.TmdbItem
import io.github.benjaamonti.dibs.data.WatchlistItem
import io.github.benjaamonti.dibs.data.SeerrClient
import io.github.benjaamonti.dibs.data.ServiceTag
import io.github.benjaamonti.dibs.data.RootFolder
import io.github.benjaamonti.dibs.data.QualityProfile
import io.github.benjaamonti.dibs.data.ServiceServer
import io.github.benjaamonti.dibs.data.ServiceOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** The queue in memory: the test adapter of PendingDao (Room is the app's). */
private class FakeQueue(vararg items: PendingRequest) : PendingDao {
    val rows = ConcurrentHashMap(items.associateBy { it.id })
    override fun observeAll(): Flow<List<PendingRequest>> = TODO("not used by syncQueue")
    override suspend fun getAll() = rows.values.sortedBy { it.id }
    override suspend fun get(id: Long) = rows[id]
    override suspend fun insert(p: PendingRequest): Long = TODO("not used by syncQueue")
    override suspend fun delete(p: PendingRequest) { rows.remove(p.id) }
    override suspend fun update(id: Long, seasons: String?, profileId: Int?, rootFolder: String?, tags: String?) {
        rows.computeIfPresent(id) { _, r -> r.copy(seasons = seasons, profileId = profileId, rootFolder = rootFolder, tags = tags, lastError = null) }
    }
    override suspend fun setLastError(id: Long, reason: String?) { rows.computeIfPresent(id) { _, r -> r.copy(lastError = reason) } }
    var remote = listOf<RemoteRequest>()
    override fun observeRemote(): Flow<List<RemoteRequest>> = TODO("not used by syncRemote")
    override suspend fun getRemote() = remote
    override suspend fun clearRemote() { remote = emptyList() }
    override suspend fun deleteRemote(mediaType: String, tmdbId: Int) { remote = remote.filterNot { it.mediaType == mediaType && it.tmdbId == tmdbId } }
    var watch = listOf<WatchlistItem>()
    private fun WatchlistItem.isKey(t: String, id: Int) = mediaType == t && tmdbId == id
    override fun observeWatchlist(): Flow<List<WatchlistItem>> = TODO("not used here")
    override suspend fun getWatchlist() = watch
    override suspend fun putWatch(item: WatchlistItem) { watch = watch.filterNot { it.isKey(item.mediaType, item.tmdbId) } + item }
    override suspend fun deleteWatch(mediaType: String, tmdbId: Int) { watch = watch.filterNot { it.isKey(mediaType, tmdbId) } }
    override suspend fun watchAdded(mediaType: String, tmdbId: Int) { watch = watch.map { if (it.isKey(mediaType, tmdbId) && it.pending == "add") it.copy(pending = null) else it } }
    override suspend fun watchRemoved(mediaType: String, tmdbId: Int) { watch = watch.filterNot { it.isKey(mediaType, tmdbId) && it.pending == "remove" } }
    override suspend fun clearSyncedWatch() { watch = watch.filter { it.pending != null } }
    override suspend fun insertWatch(rows: List<WatchlistItem>) { watch = watch + rows.filter { r -> watch.none { it.isKey(r.mediaType, r.tmdbId) } } }
    override suspend fun insertRemote(rows: List<RemoteRequest>) { remote = rows }
}

/** syncQueue through its interface: an in-memory queue and a fake Seerr. */
class QueueSyncTest {
    private val server = MockWebServer()
    private val movie = PendingRequest(id = 1, tmdbId = 603, mediaType = "movie", title = "Matrix", posterUrl = null)
    private val tvSome = PendingRequest(id = 2, tmdbId = 1399, mediaType = "tv", title = "GoT", posterUrl = null, seasons = "1,3")
    private val tvAll = PendingRequest(id = 3, tmdbId = 1396, mediaType = "tv", title = "BB", posterUrl = null)

    private val wifi = NetState(onWifi = true, onVpn = false)

    @After fun tearDown() = server.shutdown()

    private fun seerr() = SeerrClient(server.url("/").toString(), "test-key")
    private fun deadSeerr() = SeerrClient(MockWebServer().apply { start(); shutdown() }.url("/").toString(), "k")
    private fun respond(code: Int, body: String = "") = server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    private val seerrStatus = javaClass.getResource("/fixtures/seerr-status.json")!!.readText() // real: Seerr 3.5.2
    private fun respondSeerrStatus() = respond(200, seerrStatus)

    @Test fun `remote requests - Seerr's list replaces the local copy, a title already known isn't fetched again`() = runBlocking {
        val queue = FakeQueue()
        val old = RemoteRequest(1, "movie", "Gone", null, "approved") // deleted on Seerr since
        val kept = RemoteRequest(603, "movie", "Matrix", "p.jpg", "approved", year = "1999")
        queue.remote = listOf(old, kept)
        respondSeerrStatus()
        respond(200, """{"id": 7}""")
        respond(200, """{"results": [
            {"status": 2, "createdAt": "2026-11-29T10:00:00.000Z", "updatedAt": "2026-11-29T10:00:00.000Z", "media": {"tmdbId": 603, "mediaType": "movie", "status": 5}},
            {"status": 1, "media": {"tmdbId": 1399, "mediaType": "tv", "status": 3}, "seasons": [{"seasonNumber": 2}]},
            {"status": 2, "media": {"tmdbId": 1399, "mediaType": "tv", "status": 3}, "seasons": [{"seasonNumber": 1}]}]}""")
        respond(200, """{"name": "GoT", "firstAirDate": "2011-04-17", "posterPath": "/g.jpg"}""")

        syncRemote(queue, seerr())

        assertEquals(listOf("Matrix" to "available", "GoT" to "pending"), queue.remote.map { it.title to it.state })
        assertEquals("1,2", queue.remote[1].seasons)
        assertEquals("2011", queue.remote[1].year)
        assertEquals(4, server.requestCount) // status, me, requests, GoT's title: Matrix's was kept
    }

    @Test fun `deleting - a request goes by its ids, a media removes the files then the media`() = runBlocking {
        val r = RemoteRequest(1399, "tv", "GoT", null, "approved", requestIds = "5,9", mediaId = 77)
        respondSeerrStatus(); respond(204); respond(204)
        assertEquals(true, seerr().deleteRequests(r))
        respondSeerrStatus(); respond(204); respond(200)
        assertEquals(true, seerr().deleteMedia(r))
        assertEquals(listOf("GET /api/v1/status", "DELETE /api/v1/request/5", "DELETE /api/v1/request/9", "GET /api/v1/status", "DELETE /api/v1/media/77/file", "DELETE /api/v1/media/77"),
            List(6) { server.takeRequest().let { "${it.method} ${it.path}" } })
        respondSeerrStatus(); respond(500)
        assertEquals(false, seerr().deleteRequests(r)) // Seerr refused: nothing is dropped locally
    }

    @Test fun `remote requests - a title that times out is left out, the rest of the list stays`() = runBlocking {
        val queue = FakeQueue()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = when (request.path) {
                "/api/v1/status" -> MockResponse().setBody(seerrStatus)
                "/api/v1/auth/me" -> MockResponse().setBody("""{"id": 7}""")
                "/api/v1/movie/10" -> MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START) // this title's fetch dies
                "/api/v1/movie/20" -> MockResponse().setBody("""{"title": "Second"}""")
                else -> MockResponse().setBody("""{"results": [
                    {"id": 1, "status": 2, "media": {"id": 1, "tmdbId": 10, "mediaType": "movie", "status": 2}},
                    {"id": 2, "status": 2, "media": {"id": 2, "tmdbId": 20, "mediaType": "movie", "status": 2}}]}""")
            }
        }

        syncRemote(queue, seerr())

        assertEquals(listOf("Second"), queue.remote.map { it.title }) // the first comes back on the next pass
    }

    @Test fun `deleting - the row goes only when Seerr did it`() = runBlocking {
        val r = RemoteRequest(603, "movie", "Matrix", null, "approved", requestIds = "4", mediaId = 8)
        val queue = FakeQueue().apply { remote = listOf(r) }
        respondSeerrStatus(); respond(500)
        assertEquals(false, deleteRemote(queue, seerr(), r, withMedia = false))
        assertEquals(listOf(r), queue.remote) // still on Seerr: still shown

        respondSeerrStatus(); respond(204)
        assertEquals(true, deleteRemote(queue, seerr(), r, withMedia = false))
        assertEquals(emptyList<RemoteRequest>(), queue.remote)
    }

    @Test fun `deleting - no request ids is not a success`() = runBlocking {
        respondSeerrStatus()
        assertEquals(false, seerr().deleteRequests(RemoteRequest(1, "movie", "X", null, "approved")))
    }

    @Test fun `remote requests - the user comes from the key check, asked once`() = runBlocking {
        val queue = FakeQueue()
        val client = seerr()
        respondSeerrStatus(); respond(200, """{"id": 7}""")
        respond(200, """{"results": []}""")
        client.status()
        syncRemote(queue, client)
        assertEquals(listOf("GET /api/v1/status", "GET /api/v1/auth/me", "GET /api/v1/request?requestedBy=7&skip=0&take=100"),
            List(3) { server.takeRequest().let { "${it.method} ${it.path}" } })
    }

    private val matrix = TmdbItem(id = 603, mediaType = "movie", title = "Matrix", posterPath = "/m.jpg", releaseDate = "1999-03-31")

    @Test fun `watchlist star - offline changes queue up, and undoing one that hasn't left drops it`() = runBlocking {
        val q = FakeQueue()
        setWatchlisted(q, matrix, on = true)
        assertEquals(listOf(WatchlistItem(603, "movie", "Matrix", "/m.jpg", "1999", "add", q.watch[0].addedAt)), q.watch)
        setWatchlisted(q, matrix, on = false)
        assertEquals("never sent: nothing to undo on Seerr", emptyList<WatchlistItem>(), q.watch)

        q.watch = listOf(WatchlistItem(603, "movie", "Matrix", null)) // as Seerr has it
        setWatchlisted(q, matrix, on = false)
        assertEquals("remove", q.watch.single().pending)
        setWatchlisted(q, matrix, on = true)
        assertEquals(null, q.watch.single().pending) // back as Seerr has it: nothing to send
    }

    @Test fun `watchlist sync - sends the changes, then takes Seerr's list keeping titles it knows`() = runBlocking {
        val q = FakeQueue()
        q.watch = listOf(
            WatchlistItem(603, "movie", "Matrix", "/m.jpg", "1999", "add"),
            WatchlistItem(1399, "tv", "GoT", null, pending = "remove"),
        )
        respondSeerrStatus()
        respond(201) // POST Matrix
        respond(204) // DELETE GoT
        respond(200, """{"page": 1, "totalPages": 1, "results": [
            {"tmdbId": 603, "mediaType": "movie", "title": "Matrix"},
            {"tmdbId": 68006, "mediaType": "tv", "title": "Taken", "createdAt": "2026-12-01T10:00:00.000Z"}]}""")
        respond(200, """{"name": "Taken", "firstAirDate": "2017-02-27", "posterPath": "/t.jpg"}""")

        syncWatchlist(q, seerr())

        assertEquals(setOf("Matrix" to "/m.jpg", "Taken" to "/t.jpg"), q.watch.map { it.title to it.posterPath }.toSet())
        assertEquals(listOf(null, null), q.watch.map { it.pending })
        val sent = List(4) { server.takeRequest() }.drop(1).map { "${it.method} ${it.path}" }
        assertEquals(listOf("POST /api/v1/watchlist", "DELETE /api/v1/watchlist/1399?mediaType=tv", "GET /api/v1/discover/watchlist?page=1"), sent)
    }

    @Test fun `watchlist sync - Seerr unreachable keeps every change for later, and wake-ups wait for it`() = runBlocking {
        val q = FakeQueue().apply { watch = listOf(WatchlistItem(603, "movie", "Matrix", null, pending = "add")) }
        syncWatchlist(q, deadSeerr())
        assertEquals("add", q.watch.single().pending)
        val r = syncQueue(q, deadSeerr(), wifiOnly = true, net = NetState(onWifi = false, onVpn = false))
        assertEquals(listOf(WakeUp.WIFI), r.waitFor) // only a watchlist change waits, and still gets the Wi-Fi wake-up
    }

    @Test fun `remote requests - Seerr unreachable keeps what is there`() = runBlocking {
        val queue = FakeQueue().apply { remote = listOf(RemoteRequest(603, "movie", "Matrix", null, "approved")) }
        syncRemote(queue, deadSeerr())
        assertEquals(1, queue.remote.size)
    }

    @Test fun `sends, removes what Seerr took, keeps the refused with its reason`() = runBlocking {
        val queue = FakeQueue(movie, tvSome, tvAll)
        respondSeerrStatus()
        respond(201)
        respond(409)
        respond(403, """{"message":"Movie Quota exceeded."}""")

        val result = syncQueue(queue, seerr(), wifiOnly = true, net = wifi)

        val refusedBB = tvAll.copy(lastError = "403: Movie Quota exceeded.")
        assertEquals(SyncResult(sent = 2, waitFor = emptyList(), newlyRefused = listOf(refusedBB), retrySoon = false), result)
        assertEquals(listOf(refusedBB), queue.getAll())
    }

    @Test fun `everything sent - nothing to wait for, whatever the network`() = runBlocking {
        respondSeerrStatus()
        respond(201)
        val result = syncQueue(FakeQueue(movie), seerr(), wifiOnly = false, net = NetState(onWifi = false, onVpn = true))
        assertEquals(SyncResult(sent = 1, waitFor = emptyList(), newlyRefused = emptyList(), retrySoon = false), result)
    }

    @Test fun `Solo Wi-Fi off Wi-Fi - nothing is sent, waits for Wi-Fi`() = runBlocking {
        val queue = FakeQueue(movie)
        val result = syncQueue(queue, seerr(), wifiOnly = true, net = NetState(onWifi = false, onVpn = true))
        assertEquals(SyncResult(sent = 0, waitFor = listOf(WakeUp.WIFI), newlyRefused = emptyList(), retrySoon = false), result)
        assertEquals(0, server.requestCount)
        assertEquals(listOf(movie), queue.getAll())
    }

    @Test fun `Seerr unreachable - what to wait for, by network situation`() = runBlocking {
        suspend fun waitFor(wifiOnly: Boolean, onWifi: Boolean, onVpn: Boolean) =
            syncQueue(FakeQueue(movie), deadSeerr(), wifiOnly, NetState(onWifi, onVpn)).waitFor

        // "Solo Wi-Fi" on: only Wi-Fi matters
        assertEquals(emptyList<WakeUp>(), waitFor(wifiOnly = true, onWifi = true, onVpn = false))
        // "Solo Wi-Fi" off: also the VPN coming up (Tailscale reconnecting), or dropping if it's up now
        assertEquals(listOf(WakeUp.VPN), waitFor(wifiOnly = false, onWifi = true, onVpn = false))
        assertEquals(listOf(WakeUp.VPN_DROP), waitFor(wifiOnly = false, onWifi = true, onVpn = true))
        assertEquals(listOf(WakeUp.WIFI, WakeUp.VPN), waitFor(wifiOnly = false, onWifi = false, onVpn = false))
        assertEquals(listOf(WakeUp.WIFI, WakeUp.VPN_DROP), waitFor(wifiOnly = false, onWifi = false, onVpn = true))
    }

    @Test fun `a refusal is told once, and again only if the reason changes`() = runBlocking {
        val queue = FakeQueue(movie)
        suspend fun refusedWith(reason: String): List<String?> {
            respondSeerrStatus()
            respond(403, """{"message":"$reason"}""")
            return syncQueue(queue, seerr(), wifiOnly = true, net = wifi).newlyRefused.map { it.lastError }
        }

        assertEquals(listOf("403: Quota exceeded."), refusedWith("Quota exceeded."))
        assertEquals("the retry 15 min later says the same: no new notification", emptyList<String?>(), refusedWith("Quota exceeded."))
        assertEquals(listOf("403: No permission."), refusedWith("No permission."))
    }

    @Test fun `Seerr not answering - retry soon a few times, then leave it to the periodic run`() = runBlocking {
        suspend fun retrySoon(attempt: Int) =
            syncQueue(FakeQueue(movie), deadSeerr(), wifiOnly = true, net = wifi, attempt = attempt).retrySoon

        assertEquals(List(QUICK_RETRIES) { true } + false, (0..QUICK_RETRIES).map { retrySoon(it) })
    }

    @Test fun `cancelled or edited while sending - goes as it is now, or not at all`() = runBlocking {
        val queue = FakeQueue(movie, tvSome, tvAll)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path == "/api/v1/status") return MockResponse().setBody(seerrStatus)
                if (request.body.readUtf8().contains("603")) { // while Matrix is being sent, the user...
                    queue.rows.remove(tvAll.id) // ...cancels BB
                    queue.rows[tvSome.id] = tvSome.copy(seasons = "2") // ...and changes GoT's seasons
                }
                return MockResponse().setResponseCode(201)
            }
        }

        assertEquals(2, syncQueue(queue, seerr(), wifiOnly = true, net = wifi).sent)
        val posts = List(server.requestCount) { server.takeRequest() }.filter { it.method == "POST" }
        assertEquals(2, posts.size)
        assertEquals("""{"mediaType":"tv","mediaId":1399,"seasons":[2]}""", posts[1].body.readUtf8())
    }

    @Test fun `two passes at once send each request once`() = runBlocking {
        val queue = FakeQueue(movie, tvSome, tvAll)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                if (request.path == "/api/v1/status") MockResponse().setBody(seerrStatus)
                else MockResponse().setResponseCode(201).setHeadersDelay(30, TimeUnit.MILLISECONDS) // widens the race
        }
        // e.g. arriving home: the Wi-Fi wake-up and the app-open run start together
        val a = async(Dispatchers.IO) { syncQueue(queue, seerr(), wifiOnly = true, net = wifi) }
        val b = async(Dispatchers.IO) { syncQueue(queue, seerr(), wifiOnly = true, net = wifi) }

        assertEquals(3, a.await().sent + b.await().sent)
        assertEquals(emptyList<PendingRequest>(), queue.getAll())
        assertEquals(3, List(server.requestCount) { server.takeRequest() }.count { it.method == "POST" })
    }

    @Test fun `connection lost midway - the rest stays queued`() = runBlocking {
        val queue = FakeQueue(movie, tvSome, tvAll)
        respondSeerrStatus()
        respond(201)
        // AFTER_REQUEST (AT_START only applies to new connections, OkHttp reuses the pooled one); several, in case OkHttp retries.
        repeat(3) { server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST)) }

        assertEquals(1, syncQueue(queue, seerr(), wifiOnly = true, net = wifi).sent)
        assertEquals(listOf(tvSome, tvAll), queue.getAll()) // untouched: no refusal recorded
    }

    // Seerr's Advanced choices, as its /service routes list them.
    private val radarr = ServiceOptions(
        ServiceServer(id = 0, isDefault = true, activeProfileId = 4, activeDirectory = "/data/movies", activeTags = listOf(1)),
        profiles = listOf(QualityProfile(4, "HD-1080p"), QualityProfile(6, "Ultra-HD")),
        rootFolders = listOf(RootFolder("/data/movies"), RootFolder("/data/kids")),
        tags = listOf(ServiceTag(1, "movies"), ServiceTag(2, "kids")),
    )
    private val chosen = movie.copy(profileId = 6, rootFolder = "/data/kids", tags = "1,2")

    @Test fun `choices Seerr still has go as they are`() {
        assertEquals(chosen to null, reconcile(chosen, radarr))
    }

    @Test fun `a gone profile or folder falls back to the default, gone tags drop, and it is reported`() {
        val now = radarr.copy(profiles = radarr.profiles.take(1), rootFolders = radarr.rootFolders.take(1), tags = radarr.tags.take(1))
        val (sent, change) = reconcile(chosen, now)
        assertEquals(movie.copy(profileId = null, rootFolder = null, tags = "1"), sent)
        assertEquals(Adjusted(chosen, profileReset = true, folderReset = true, tagsRemoved = 1), change)
    }

    @Test fun `untouched choices or unknown options change nothing`() {
        assertEquals(movie to null, reconcile(movie, radarr))
        assertEquals(chosen to null, reconcile(chosen, null)) // Seerr wouldn't list them: send as chosen
    }

    @Test fun `a request with choices is checked against Seerr before it goes, and the change reported`() = runBlocking {
        val bodies = mutableListOf<String>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = when (request.path) {
                "/api/v1/status" -> MockResponse().setBody(seerrStatus)
                "/api/v1/service/radarr" -> MockResponse().setBody("""[{"id":0,"name":"Radarr","is4k":false,"isDefault":true,"activeProfileId":4,"activeDirectory":"/data/movies","activeTags":[1]}]""")
                "/api/v1/service/radarr/0" -> MockResponse().setBody(
                    """{"server":{"id":0,"isDefault":true,"activeProfileId":4},"profiles":[{"id":4,"name":"HD-1080p"}],""" +
                        """"rootFolders":[{"id":1,"path":"/data/movies","freeSpace":1}],"tags":[{"id":1,"label":"movies"}]}"""
                )
                "/api/v1/service/sonarr" -> MockResponse().setBody("[]")
                "/api/v1/request" -> MockResponse().setResponseCode(201).also { bodies += request.body.readUtf8() }
                else -> MockResponse().setResponseCode(404)
            }
        }
        val result = syncQueue(FakeQueue(chosen), seerr(), wifiOnly = true, net = wifi)
        assertEquals(1, result.sent)
        assertEquals(listOf(Adjusted(chosen, profileReset = true, folderReset = true, tagsRemoved = 1)), result.adjusted)
        assertEquals("""{"mediaType":"movie","mediaId":603,"tags":[1]}""", bodies.single()) // gone choices left to Seerr
    }
}
