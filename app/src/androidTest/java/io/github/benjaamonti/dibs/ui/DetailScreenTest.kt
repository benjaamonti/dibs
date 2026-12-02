package io.github.benjaamonti.dibs.ui

import io.github.benjaamonti.dibs.R
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.benjaamonti.dibs.data.PendingRequest
import io.github.benjaamonti.dibs.data.Season
import io.github.benjaamonti.dibs.data.TmdbItem
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Season selector: what DetailScreen hands to onQueue (null = all, else "1,3"). */
@RunWith(AndroidJUnit4::class)
class DetailScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val show = TmdbItem(
        id = 1399, mediaType = "tv", name = "GoT",
        seasons = listOf(
            Season(0, "Especiales", 5),
            Season(1, "Temporada 1", 10),
            Season(2, "Temporada 2", 10),
            Season(3, "Temporada 3", 1),
        )
    )
    private val movie = TmdbItem(id = 603, mediaType = "movie", title = "Matrix")
    private val queuedWith = mutableListOf<String?>()

    private fun queuedAs(item: TmdbItem, seasons: String?) =
        PendingRequest(tmdbId = item.id, mediaType = item.mediaType, title = item.displayTitle, posterUrl = null, seasons = seasons)

    private fun open(item: TmdbItem = show, queued: PendingRequest? = null) = compose.setContent {
        MaterialTheme {
            DetailScreen(item, Result.success(item), queued, onBack = {}, onRetry = {}, options = null, onQueue = { seasons, _ -> queuedWith += seasons })
        }
    }

    private fun season(n: Int) = compose.onNodeWithText("Temporada $n")
    private val specials get() = compose.onNodeWithText("Especiales")
    private val all get() = compose.onNodeWithText(s(R.string.all_seasons))
    /** App text in the device's language, as the screen under test shows it. */
    private fun s(id: Int, vararg args: Any) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

    private fun button(text: String) = compose.onNodeWithText(text)

    @Test
    fun defaultIsAllSeasons_specialsIncluded() {
        open()
        specials.assertIsOn()
        compose.onNodeWithText(InstrumentationRegistry.getInstrumentation().targetContext.resources.getQuantityString(R.plurals.episodes, 1, 1)).assertExists()
        all.assertIsOn()
        button(s(R.string.request)).performClick()
        assertEquals(listOf<String?>(null), queuedWith)
    }

    @Test
    fun unselectingOneSeason_sendsTheRest() {
        open()
        season(2).performScrollTo().performClick()
        all.assertIsOff()
        button(s(R.string.request)).performClick()
        assertEquals(listOf<String?>("0,1,3"), queuedWith)
    }

    @Test
    fun unselectingSpecials_sendsOnlyRegularSeasons() {
        open()
        specials.performScrollTo().performClick()
        button(s(R.string.request)).performClick()
        assertEquals(listOf<String?>("1,2,3"), queuedWith)
    }

    @Test
    fun reselectingEverySeason_meansAll() {
        open()
        season(2).performScrollTo().performClick()
        season(2).performScrollTo().performClick()
        all.assertIsOn()
        button(s(R.string.request)).performClick()
        assertEquals(listOf<String?>(null), queuedWith)
    }

    @Test
    fun noSeasonSelected_cannotQueue() {
        open()
        all.performScrollTo().performClick()
        season(1).assertIsOff()
        button(s(R.string.request)).assertIsNotEnabled()
        season(3).performScrollTo().performClick()
        button(s(R.string.request)).assertIsEnabled().performClick()
        assertEquals(listOf<String?>("3"), queuedWith)
    }

    @Test
    fun queuedShow_startsFromItsSeasons_andCanBeUpdated() {
        open(queued = queuedAs(show, "1,3"))
        specials.assertIsOff()
        season(1).assertIsOn()
        season(2).assertIsOff()
        button(s(R.string.already_queued)).assertIsNotEnabled()

        season(3).performScrollTo().performClick()
        button(s(R.string.update_seasons)).assertIsEnabled().performClick()
        assertEquals(listOf<String?>("1"), queuedWith)
    }

    @Test
    fun queuedShow_backToItsSeasons_isNotAChange() {
        open(queued = queuedAs(show, null))
        season(2).performScrollTo().performClick()
        button(s(R.string.update_seasons)).assertIsEnabled()
        season(2).performScrollTo().performClick()
        button(s(R.string.already_queued)).assertIsNotEnabled()
    }

    @Test
    fun queuedMovie_justSaysEnCola() {
        open(item = movie, queued = queuedAs(movie, null))
        button(s(R.string.already_queued)).assertIsNotEnabled()
        all.assertDoesNotExist()
    }

    @Test
    fun selectionSurvivesRotation() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            MaterialTheme { DetailScreen(show, Result.success(show), null, onBack = {}, onRetry = {}, options = null, onQueue = { _, _ -> }) }
        }
        season(2).performScrollTo().performClick()
        restoration.emulateSavedInstanceStateRestore()
        season(2).assertIsOff()
        season(1).assertIsOn()
    }
}
