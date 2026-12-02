package io.github.benjaamonti.dibs.data

import io.github.benjaamonti.dibs.R
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TmdbCatalog through its interface, against a fake TMDB serving real responses captured from TMDB on 2026-11-25
 * (es-AR; long lists trimmed, everything else as TMDB sent it). LiveServersTest checks the live API still matches.
 */
class TmdbCatalogTest {
    private val server = MockWebServer()
    private val catalog by lazy { TmdbCatalog("test-token", server.url("/3/").toString()) }

    @After fun tearDown() = server.shutdown()

    private fun fixture(name: String) = javaClass.getResource("/fixtures/$name")!!.readText()
    private fun respond(body: String, code: Int = 200) = server.enqueue(MockResponse().setResponseCode(code).setBody(body))

    /** A real response re-labelled as another page of a [total]-page result. */
    private fun asPage(name: String, page: Int, total: Int) = fixture(name)
        .replace(Regex("\"page\": \\d+"), "\"page\": $page")
        .replace(Regex("\"total_pages\": \\d+"), "\"total_pages\": $total")

    @Test fun `pages - each title once, until the last page`() = runBlocking {
        val search = catalog.search("")
        respond(asPage("tmdb-trending.json", 1, 3))
        assertEquals(3, search.loadMore().size)
        respond(asPage("tmdb-trending.json", 2, 3)) // trending shifted: the same three again
        assertEquals("repeats are dropped (the grid's keys must be unique)", 3, search.loadMore().size)
        respond(asPage("tmdb-search.json", 3, 3)) // a person, a movie and a show
        assertEquals(5, search.loadMore().size)

        assertEquals(false, search.hasMore)
        assertEquals(5, search.loadMore().size) // past the end: no request, same items
        assertEquals(listOf("1", "2", "3"), List(3) { server.takeRequest().requestUrl!!.queryParameter("page") })
        assertEquals(3, server.requestCount)
    }

    @Test fun `blank query - this week's trending`() = runBlocking {
        respond(fixture("tmdb-trending.json"))
        val items = catalog.search("  ").loadMore()

        assertEquals(listOf("Vengadores: Doomsday", "Los Juegos del Hambre: Amanecer en la cosecha", "La Odisea"), items.map { it.displayTitle })
        assertTrue(items.all { it.mediaType == "movie" && it.year == "2026" && it.posterUrl != null })
        server.takeRequest().run {
            assertEquals("/3/trending/all/week", requestUrl!!.encodedPath)
            assertEquals("es-AR", requestUrl!!.queryParameter("language"))
            assertEquals("Bearer test-token", getHeader("Authorization"))
        }
    }

    @Test fun `search - people are left out`() = runBlocking {
        respond(fixture("tmdb-search.json")) // "Keanu Reeves": a person, a movie and a show
        val items = catalog.search("Keanu Reeves").loadMore()

        assertEquals(listOf(1066975 to "movie", 317494 to "tv"), items.map { it.id to it.mediaType })
        server.takeRequest().requestUrl!!.run {
            assertEquals("/3/search/multi", encodedPath)
            assertEquals("Keanu Reeves", queryParameter("query"))
        }
    }

    @Test fun `show details - genres, cast and every season including specials`() = runBlocking {
        respond(fixture("tmdb-tv-1399.json"))
        val got = catalog.details(TmdbItem(id = 1399, mediaType = "tv", name = "GoT"))

        assertEquals("tv", got.mediaType) // TMDB's details have no media_type: kept from the item
        assertEquals("Juego de tronos", got.displayTitle)
        assertEquals(listOf("Sci-Fi & Fantasy", "Drama", "Action & Adventure"), got.genres.map { it.name })
        assertEquals(listOf("Peter Dinklage", "Kit Harington", "Nikolaj Coster-Waldau"), got.credits?.cast?.map { it.name })
        assertEquals((0..8).toList(), got.seasons.map { it.number })
        assertEquals(Season(0, "Especiales", 300), got.seasons.first())
        server.takeRequest().requestUrl!!.run {
            assertEquals("/3/tv/1399", encodedPath)
            assertEquals("credits,keywords,watch/providers,external_ids,recommendations,similar,content_ratings", queryParameter("append_to_response"))
        }
    }

    @Test fun `movie details`() = runBlocking {
        respond(fixture("tmdb-movie-603.json"))
        val matrix = catalog.details(TmdbItem(id = 603, mediaType = "movie", title = "Matrix"))

        assertEquals("movie", matrix.mediaType)
        assertEquals("Matrix" to "1999", matrix.displayTitle to matrix.year)
        assertEquals(listOf("Acción", "Ciencia ficción"), matrix.genres.map { it.name })
        assertEquals("https://image.tmdb.org/t/p/w342/8rT9kG2EYkZpJmYCuTJNnPDEube.jpg", matrix.posterUrl)
        assertTrue(matrix.seasons.isEmpty())
    }

    @Test fun `a null where a number is expected still parses`() = runBlocking {
        respond(fixture("tmdb-tv-1399.json").replaceFirst("\"episode_count\": 300", "\"episode_count\": null"))
        assertEquals(0, catalog.details(TmdbItem(id = 1399, mediaType = "tv")).seasons.first().episodeCount)
    }

    @Test fun `failures read as the user sees them`() = runBlocking {
        respond(fixture("tmdb-unauthorized.json"), code = 401) // what TMDB answers to a bad token
        assertEquals(UiText(R.string.tmdb_error_token), tmdbError(runCatching { catalog.search("x").loadMore() }.exceptionOrNull()))

        val dead = TmdbCatalog("t", MockWebServer().apply { start(); shutdown() }.url("/3/").toString())
        assertEquals(UiText(R.string.tmdb_error_offline), tmdbError(runCatching { dead.search("x").loadMore() }.exceptionOrNull()))

        respond("{}", code = 503)
        assertEquals(UiText(R.string.tmdb_error_server, listOf(503)), tmdbError(runCatching { catalog.search("x").loadMore() }.exceptionOrNull()))
        respond("{}", code = 429)
        assertEquals(UiText(R.string.tmdb_error_rate_limit), tmdbError(runCatching { catalog.search("x").loadMore() }.exceptionOrNull()))
        respond("not json")
        assertEquals(UiText(R.string.tmdb_error_unexpected), tmdbError(runCatching { catalog.search("x").loadMore() }.exceptionOrNull()))
    }

    @Test fun `a failed page is asked again, nothing skipped`() = runBlocking {
        val results = catalog.search("")
        respond("{}", code = 503)
        runCatching { results.loadMore() }
        respond(fixture("tmdb-trending.json"))
        assertTrue(results.loadMore().isNotEmpty())
        assertEquals(listOf("1", "1"), List(2) { server.takeRequest().requestUrl!!.queryParameter("page") }) // the retry, not page 2
    }
}
