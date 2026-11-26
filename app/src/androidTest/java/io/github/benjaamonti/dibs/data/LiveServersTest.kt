package io.github.benjaamonti.dibs.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Against the user's real Seerr and TMDB, with the config typed in the app: checks that the real responses still
 * look like what the code (and the JVM tests' fixtures) expect. Read-only: GETs only, never a request POST.
 * Skips whatever isn't configured. The keys stay in this process and are never printed.
 */
@RunWith(AndroidJUnit4::class)
class LiveServersTest {
    private val cfg = runBlocking { ApplicationProvider.getApplicationContext<Context>().loadConfig() }

    @Test
    fun seerr_publicStatusCarriesVersion() {
        assumeTrue("no Seerr URL configured", cfg.seerrUrl.isNotBlank())
        val url = cfg.seerrUrl.trimEnd('/') + "/api/v1/status"
        val body = OkHttpClient().newCall(Request.Builder().url(url).build()).execute().use { it.body.string() }
        assertTrue("SeerrClient only trusts a status with \"version\", got: $body", "version" in Json.parseToJsonElement(body).jsonObject)
    }

    @Test
    fun seerr_isOnlineWithTheConfiguredKey() {
        assumeTrue("no Seerr URL configured", cfg.seerrUrl.isNotBlank())
        assertEquals(ServerStatus.ONLINE, runBlocking { SeerrClient(cfg.seerrUrl, cfg.seerrKey).status() })
    }

    @Test
    fun seerr_advancedOptionsParse() = runBlocking { // GETs on /service only, like Seerr's request dialog
        assumeTrue("no Seerr URL configured", cfg.seerrUrl.isNotBlank())
        val options = SeerrClient(cfg.seerrUrl, cfg.seerrKey).options()
        assertTrue("Seerr listed no Radarr or Sonarr options", options?.movie != null || options?.tv != null)
        listOfNotNull(options?.movie, options?.tv).forEach { s ->
            assertTrue("a server without quality profiles", s.profiles.isNotEmpty())
            assertTrue("its default profile isn't among them", s.server.activeProfileId == null || s.profiles.any { it.id == s.server.activeProfileId })
        }
    }

    @Test
    fun tmdb_tellsAnimeApart() = runBlocking {
        assumeTrue("no TMDB token configured", cfg.tmdbToken.isNotBlank())
        val tmdb = TmdbCatalog(cfg.tmdbToken)
        assertTrue("Solo Leveling should be anime", tmdb.details(TmdbItem(id = 127532, mediaType = "tv")).isAnime)
        assertTrue("Breaking Bad shouldn't be anime", !tmdb.details(TmdbItem(id = 1396, mediaType = "tv")).isAnime)
    }

    @Test
    fun tmdb_realResponsesParse() = runBlocking {
        assumeTrue("no TMDB token configured", cfg.tmdbToken.isNotBlank())
        val tmdb = TmdbCatalog(cfg.tmdbToken)

        val trending = tmdb.search("").loadMore()
        assertTrue("trending is empty", trending.isNotEmpty())
        assertTrue("only movies and shows", trending.all { it.mediaType == "movie" || it.mediaType == "tv" })
        assertTrue("every item has a title", trending.none { it.displayTitle == "?" })

        assertTrue("search finds Breaking Bad as a show", tmdb.search("Breaking Bad").loadMore().any { it.id == 1396 && it.mediaType == "tv" })

        val got = tmdb.details(TmdbItem(id = 1399, mediaType = "tv"))
        assertEquals("tv", got.mediaType)
        assertTrue("genres", got.genres.isNotEmpty())
        assertTrue("cast", got.credits?.cast.orEmpty().isNotEmpty())
        assertTrue("specials and seasons 1-8, got ${got.seasons.map { it.number }}", got.seasons.map { it.number }.containsAll((0..8).toList()))
        assertTrue("every season has a name and episodes", got.seasons.all { it.name.isNotEmpty() && it.episodeCount > 0 })

        val matrix = tmdb.details(TmdbItem(id = 603, mediaType = "movie"))
        assertEquals("movie", matrix.mediaType)
        assertEquals("1999", matrix.year)
        assertTrue("genres", matrix.genres.isNotEmpty())
        assertTrue("a movie has no seasons", matrix.seasons.isEmpty())
    }
}
