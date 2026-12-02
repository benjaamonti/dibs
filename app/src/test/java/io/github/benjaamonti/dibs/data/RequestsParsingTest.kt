package io.github.benjaamonti.dibs.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Seerr's request list and TMDB's extra details, parsed. */
class RequestsParsingTest {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private fun rows(s: String) = Json.parseToJsonElement(s).jsonArray.map { it.jsonObject }

    @Test fun `state - what the user should read`() {
        assertEquals("available", requestState(2, 5))
        assertEquals("declined", requestState(3, 1))
        assertEquals("partial", requestState(2, 4))
        assertEquals("pending", requestState(1, 2))
        assertEquals("processing", requestState(2, 3))
        assertEquals("approved", requestState(2, 2))
        assertEquals("approved", requestState(null, null))
    }

    @Test fun `several requests of a show merge, a declined season stays requestable`() {
        val r = parseRequests(rows("""[
          {"id": 9, "status": 1, "media": {"id": 77, "tmdbId": 1399, "mediaType": "tv", "status": 3}, "seasons": [{"seasonNumber": 2}]},
          {"id": 5, "status": 2, "media": {"id": 77, "tmdbId": 1399, "mediaType": "tv", "status": 3}, "seasons": [{"seasonNumber": 1}]},
          {"id": 4, "status": 3, "media": {"id": 77, "tmdbId": 1399, "mediaType": "tv", "status": 3}, "seasons": [{"seasonNumber": 3}]},
          {"id": 1, "status": 2, "media": {"id": 8, "tmdbId": 603, "mediaType": "movie", "status": 5}},
          {"id": 2, "status": 2}]""")) // the last one has no media: skipped

        assertEquals(2, r.size)
        val show = r.first { it.tmdbId == 1399 }
        assertEquals("1,2", show.seasons) // 3 was declined
        assertEquals("9,5,4", show.requestIds)
        assertEquals("pending", show.state) // the newest request speaks for the show
        assertEquals(77, show.mediaId)
        assertNull(r.first { it.tmdbId == 603 }.seasons)
    }

    @Test fun `movie details - age rating, release dates, runtime and original title`() {
        val m = json.decodeFromString<TmdbItem>("""{
          "id": 1, "title": "The Hunger Games", "original_title": "The Hunger Games", "runtime": 142,
          "release_dates": {"results": [
            {"iso_3166_1": "AR", "release_dates": [{"type": 3, "release_date": "2012-03-22T00:00:00.000Z", "certification": "+13"}]},
            {"iso_3166_1": "US", "release_dates": [
              {"type": 1, "release_date": "2012-03-12T00:00:00.000Z", "certification": ""},
              {"type": 3, "release_date": "2012-03-23T00:00:00.000Z", "certification": "PG-13"},
              {"type": 3, "release_date": "2012-03-25T00:00:00.000Z", "certification": "PG-13"},
              {"type": 5, "release_date": "2012-08-18T00:00:00.000Z", "certification": "PG-13"}]}]}}""")

        assertEquals("PG-13", m.certification("US"))
        assertEquals("+13", m.certification("AR"))
        assertNull(m.certification("JP"))
        assertEquals(listOf(3 to "2012-03-23", 5 to "2012-08-18"), m.releases("US")) // earliest of each kind, premieres left out
        assertEquals(142, m.minutes)
        assertNull(m.originalDisplayTitle) // same as the title: not shown twice
    }

    @Test fun `show details - episode runtime and the rating of a show`() {
        val t = json.decodeFromString<TmdbItem>("""{
          "id": 2, "name": "Dr. Stone", "original_name": "ドクターストーン", "episode_run_time": [25], "runtime": 0,
          "content_ratings": {"results": [{"iso_3166_1": "US", "rating": "TV-14"}]}, "vote_average": 8.1}""")

        assertEquals(25, t.minutes) // a 0 runtime is "unknown"
        assertEquals("TV-14", t.certification("US"))
        assertEquals("ドクターストーン", t.originalDisplayTitle)
        assertEquals(81, t.tmdbPercent)
    }
}
