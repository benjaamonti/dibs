package io.github.benjaamonti.dibs.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.benjaamonti.dibs.R
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.benjaamonti.dibs.data.*
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The detail and Pending screens with the new info, fed the way TMDB and Seerr send it.  */
@RunWith(AndroidJUnit4::class)
class RichDetailTest {
    @get:Rule val compose = createComposeRule()
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    private val movie = json.decodeFromString<TmdbItem>("""{
      "id": 70160, "title": "The Hunger Games", "overview": "A girl volunteers.", "tagline": "The world will be watching.",
      "release_date": "2012-03-23", "runtime": 142, "status": "Released", "revenue": 694000000, "budget": 75000000,
      "original_language": "en", "vote_average": 7.2, "imdb_id": "tt1392170",
      "genres": [{"name": "Adventure"}], "production_countries": [{"iso_3166_1": "US", "name": "United States"}],
      "production_companies": [{"name": "Lionsgate"}, {"name": "Color Force"}],
      "belongs_to_collection": {"id": 131635, "name": "The Hunger Games Collection"},
      "release_dates": {"results": [{"iso_3166_1": "US", "release_dates": [
         {"type": 3, "release_date": "2012-03-23T00:00:00.000Z", "certification": "PG-13"},
         {"type": 4, "release_date": "2012-06-12T00:00:00.000Z", "certification": ""}]}]},
      "credits": {"cast": [{"name": "Jennifer Lawrence", "character": "Katniss Everdeen"}],
                  "crew": [{"name": "Gary Ross", "job": "Director"}, {"name": "Suzanne Collins", "job": "Screenplay"}]},
      "keywords": {"keywords": [{"id": 1, "name": "dystopia"}]},
      "watch/providers": {"results": {"US": {"flatrate": [{"provider_name": "Hulu"}]}}},
      "recommendations": {"results": [{"id": 101299, "title": "Catching Fire"}]},
      "similar": {"results": [{"id": 12, "title": "Finding Nemo"}]}
    }""").copy(mediaType = "movie", collectionParts = listOf(TmdbItem(id = 101299, mediaType = "movie", title = "Catching Fire Part", releaseDate = "2013-11-15")))

    private val show = json.decodeFromString<TmdbItem>("""{
      "id": 209867, "name": "Dr. Stone", "first_air_date": "2024-10-05", "last_air_date": "2025-03-15", "status": "Ended", "type": "Scripted",
      "original_name": "チ。", "original_language": "ja", "episode_run_time": [25], "number_of_episodes": 25,
      "networks": [{"name": "NHK G"}], "production_countries": [{"iso_3166_1": "JP", "name": "Japan"}],
      "keywords": {"results": [{"id": 210024, "name": "anime"}]},
      "seasons": [{"season_number": 1, "name": "Season 1", "episode_count": 25}]
    }""").copy(mediaType = "tv")

    private fun s(id: Int, vararg a: Any) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *a)
    private fun scrollTo(text: String) {
        compose.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText(text))
    }

    @Test fun movie_showsEveryInfoSection() {
        compose.setContent { MaterialTheme { DetailScreen(movie, Result.success(movie), null, {}, {}, null, { _, _ -> }, remote = RemoteRequest(70160, "movie", "The Hunger Games", null, "available")) } }
        compose.onNodeWithText("The world will be watching.").assertExists()
        compose.onNodeWithText(s(R.string.already_on_seerr)).assertIsNotEnabled()
        scrollTo("Gary Ross")
        listOf("PG-13", "Gary Ross", "Suzanne Collins", "\$694,000,000", "\$75,000,000", "English", "United States", "Lionsgate\nColor Force", "72%").forEach {
            compose.onNode(hasText(it, substring = true)).assertExists()
        }
        scrollTo("Catching Fire Part")
        compose.onNodeWithText("Jennifer Lawrence").assertExists()
        compose.onNodeWithText("Katniss Everdeen").assertExists()
        scrollTo("Catching Fire"); compose.onNodeWithText(s(R.string.recommendations)).assertExists()
        scrollTo("Finding Nemo"); compose.onNodeWithText(s(R.string.similar)).assertExists()
        compose.onAllNodes(hasScrollAction())[0].performScrollToNode(hasContentDescription("Hulu"))
        compose.onNodeWithContentDescription("Hulu").assertExists()
        scrollTo("dystopia")
    }

    @Test fun series_expandsEpisodesAndAsksForThemOnce() {
        val asked = mutableListOf<Int>()
        val eps = mutableStateOfEpisodes()
        compose.setContent { MaterialTheme { DetailScreen(show, Result.success(show), null, {}, {}, null, { _, _ -> }, episodes = eps, onLoadEpisodes = { asked += it }) } }
        scrollTo("Season 1")
        compose.onNodeWithContentDescription(s(R.string.show_episodes)).performClick()
        assertEquals(listOf(1), asked)
        compose.onNodeWithText("25 - Thaumazein").assertExists()
        compose.onNodeWithText("Albert goes to deliver an order of bread.").assertExists()
        compose.onNodeWithText("Anime").assertExists()
        compose.onNodeWithText("NHK G").assertExists()
    }

    @Test fun series_seasonsSeerrHasCantBeRequestedAgain() {
        val two = show.copy(seasons = show.seasons + Season(2, "Season 2", 10))
        val queued = mutableListOf<String?>()
        compose.setContent { MaterialTheme { DetailScreen(two, Result.success(two), null, {}, {}, null, { s, _ -> queued += s }, remote = RemoteRequest(209867, "tv", "Dr. Stone", null, "approved", seasons = "1")) } }
        scrollTo("Season 1")
        compose.onNodeWithText("Season 1").performClick() // only a toast: it stays out of the request
        compose.onNodeWithText(s(R.string.request)).assertIsEnabled().performClick()
        assertEquals(listOf<String?>("2"), queued) // never "all": that would include season 1 again
    }

    @Test fun series_everySeasonOnSeerr_nothingToRequest() {
        compose.setContent { MaterialTheme { DetailScreen(show, Result.success(show), null, {}, {}, null, { _, _ -> }, remote = RemoteRequest(209867, "tv", "Dr. Stone", null, "approved", seasons = "1")) } }
        compose.onNodeWithText(s(R.string.already_on_seerr)).assertIsNotEnabled()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun pending_swipeAsksFirst_thenDoesTheActionChosenInSettings() {
        val deleted = mutableListOf<Pair<String, Boolean>>()
        val r = RemoteRequest(2, "movie", "On Server", null, "available", requestIds = "4", mediaId = 8)
        compose.setContent {
            MaterialTheme {
                PendingScreen(emptyList(), ServerStatus.ONLINE, {}, {}, {}, remote = listOf(r), onDeleteRemote = { x, m -> deleted += x.title to m },
                    swipeLeft = SwipeAction.DELETE_REQUEST, swipeRight = SwipeAction.REMOVE_MEDIA)
            }
        }
        compose.onNodeWithText(s(R.string.delete_request)).assertDoesNotExist() // no buttons on the card

        compose.onNodeWithText("On Server").performTouchInput { swipeLeft() }
        assertEquals(emptyList<Pair<String, Boolean>>(), deleted) // a dialog first
        compose.onNodeWithText(s(R.string.delete_request)).performClick()
        assertEquals(listOf("On Server" to false), deleted)

        compose.onNodeWithText("On Server").performCustomAccessibilityActionWithLabel(s(R.string.remove_from_radarr)) // TalkBack's way
        compose.onNodeWithText(s(R.string.remove_from_radarr)).performClick()
        assertEquals(listOf("On Server" to false, "On Server" to true), deleted)
    }

    @Test fun pending_confirmationOff_deletesAtOnce_filesStillAsk() {
        val deleted = mutableListOf<Pair<String, Boolean>>()
        val r = RemoteRequest(2, "movie", "On Server", null, "available", requestIds = "4", mediaId = 8)
        compose.setContent {
            MaterialTheme {
                PendingScreen(emptyList(), ServerStatus.ONLINE, {}, {}, {}, remote = listOf(r), onDeleteRemote = { x, m -> deleted += x.title to m },
                    swipeLeft = SwipeAction.DELETE_REQUEST, swipeRight = SwipeAction.REMOVE_MEDIA, confirms = { it == SwipeAction.REMOVE_MEDIA })
            }
        }
        compose.onNodeWithText("On Server").performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertEquals(listOf("On Server" to false), deleted) // no dialog
        compose.onNodeWithText("On Server").performTouchInput { swipeRight() }
        compose.waitForIdle()
        assertEquals(1, deleted.size) // files: still asks
        compose.onNodeWithText(s(R.string.remove_from_radarr)).assertExists()
    }

    @Test fun pending_declinedShow_doesNotSayAllSeasons() {
        val r = RemoteRequest(3, "tv", "Declined Show", null, "declined", seasons = null)
        compose.setContent { MaterialTheme { PendingScreen(emptyList(), ServerStatus.ONLINE, {}, {}, {}, remote = listOf(r)) } }
        compose.onNodeWithText(s(R.string.remote_declined)).assertExists()
        compose.onNodeWithText(s(R.string.all_seasons)).assertDoesNotExist()
    }

    @Test fun pending_dialogSurvivesRotation() {
        val restore = StateRestorationTester(compose)
        val r = RemoteRequest(2, "movie", "On Server", null, "available", requestIds = "4", mediaId = 8)
        restore.setContent { MaterialTheme { PendingScreen(emptyList(), ServerStatus.ONLINE, {}, {}, {}, remote = listOf(r), swipeLeft = SwipeAction.DELETE_REQUEST) } }
        compose.onNodeWithText("On Server").performTouchInput { swipeLeft() }
        compose.onNodeWithText(s(R.string.delete_request_confirm, "On Server")).assertExists()
        restore.emulateSavedInstanceStateRestore()
        compose.onNodeWithText(s(R.string.delete_request_confirm, "On Server")).assertExists()
    }

    @Test fun poster_showsWhatSeerrHas() {
        val item = TmdbItem(id = 2, mediaType = "movie", title = "On Server")
        compose.setContent { MaterialTheme { PosterCard(item, queued = null, onClick = {}, remote = RemoteRequest(2, "movie", "On Server", null, "available")) } }
        compose.onNodeWithContentDescription(s(R.string.remote_available)).assertExists() // a green ✓ dot, named for TalkBack
    }

    @Test fun typePill_hiddenFromSettings() {
        val item = TmdbItem(id = 2, mediaType = "movie", title = "On Server")
        compose.setContent {
            MaterialTheme { androidx.compose.runtime.CompositionLocalProvider(LocalShowTypePill provides false) { PosterCard(item, queued = null, onClick = {}) } }
        }
        compose.onNodeWithText(s(R.string.media_movie).uppercase()).assertDoesNotExist()
    }

    @Test fun detail_starTogglesTheWatchlist() {
        val toggled = mutableListOf<Boolean>()
        var on by mutableStateOf(false)
        compose.setContent { MaterialTheme { DetailScreen(movie, Result.success(movie), null, {}, {}, null, { _, _ -> }, watchlisted = on, onWatchlist = { toggled += it; on = it }) } }
        compose.onNodeWithContentDescription(s(R.string.watchlist_star)).assertIsOff().performClick().assertIsOn().performClick()
        assertEquals(listOf(true, false), toggled)
    }

    @Test fun watchlist_showsTitlesAndWhatWaits() {
        val rows = listOf(
            WatchlistItem(1, "movie", "Waiting One", null, pending = "add"),
            WatchlistItem(2, "tv", "Synced Show", null),
            WatchlistItem(3, "movie", "Leaving One", null, pending = "remove"),
        )
        compose.setContent { MaterialTheme { WatchlistScreen(rows, emptyList(), emptyList(), onOpen = {}) } }
        compose.onNodeWithText(InstrumentationRegistry.getInstrumentation().targetContext.resources.getQuantityString(R.plurals.watchlist_waiting, 2, 2)).assertExists()
        compose.onNodeWithText("Leaving One").assertDoesNotExist() // its removal waits: counted, not shown
        compose.onNodeWithText("Waiting One").assertExists() // no poster: the title stands in
        compose.onNodeWithText("Synced Show").assertExists()
    }

    @Test fun watchlist_empty() {
        compose.setContent { MaterialTheme { WatchlistScreen(emptyList(), emptyList(), emptyList(), onOpen = {}) } }
        compose.onNodeWithText(s(R.string.watchlist_empty)).assertExists()
    }

    @Test fun pending_seerrOffline_noSwipe() {
        val r = RemoteRequest(2, "movie", "On Server", null, "available", requestIds = "4", mediaId = 8)
        compose.setContent { MaterialTheme { PendingScreen(emptyList(), ServerStatus.OFFLINE, {}, {}, {}, remote = listOf(r), swipeLeft = SwipeAction.DELETE_REQUEST) } }
        compose.onNodeWithText("On Server").performTouchInput { swipeLeft() }
        compose.onNodeWithText(s(R.string.delete_request)).assertDoesNotExist()
    }

    private fun mutableStateOfEpisodes() = mapOf(1 to Result.success(listOf(Episode(25, "Thaumazein", "Albert goes to deliver an order of bread.", "2025-03-08"))))

    @Test fun pending_queueOnTop_serverRequestsBelow() {
        val queued = PendingRequest(id = 1, tmdbId = 1, mediaType = "movie", title = "Only On Phone", posterUrl = null)
        val remote = listOf(
            RemoteRequest(2, "movie", "On Server", null, "available", year = "2015", requestedAt = System.currentTimeMillis() - 2 * 86_400_000L),
            RemoteRequest(3, "tv", "Nocturne", null, "partial", seasons = "1", year = "2026", requestedAt = System.currentTimeMillis()),
        )
        compose.setContent { MaterialTheme { PendingScreen(listOf(queued), ServerStatus.OFFLINE, {}, {}, {}, remote = remote) } }
        val top = compose.onNodeWithText("Only On Phone").fetchSemanticsNode().boundsInRoot.top
        val below = compose.onNodeWithText("On Server").fetchSemanticsNode().boundsInRoot.top
        assert(top < below) { "queue must be above the server list" }
        compose.onNodeWithText(s(R.string.remote_partial)).assertExists()
        compose.onNodeWithText(s(R.string.remote_available)).assertExists()
    }
}
