package io.github.benjaamonti.dibs.ui

import io.github.benjaamonti.dibs.data.UiText
import io.github.benjaamonti.dibs.R
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.benjaamonti.dibs.data.Config
import io.github.benjaamonti.dibs.data.ServerStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Loading, failure and unsaved-edit states the user can see. */
@RunWith(AndroidJUnit4::class)
class ScreenStatesTest {
    @get:Rule
    val compose = createComposeRule()

    private var retries = 0
    /** App text in the device's language, as the screen under test shows it. */
    private fun s(id: Int, vararg args: Any) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

    private fun discover(query: String, error: UiText?, loading: Boolean) = compose.setContent {
        DibsTheme {
            DiscoverScreen(
                query = query, onQueryChange = {}, results = emptyList(), pending = emptyList(), error = error,
                loading = loading, onRetry = { retries++ }, needsSetup = false, onSetup = {},
                gridState = rememberLazyGridState(), onOpen = {}, onLoadMore = {},
            )
        }
    }

    @Test
    fun tmdbFailure_offersRetry() {
        discover("", UiText(R.string.tmdb_error_offline), loading = false)
        compose.onNodeWithText(s(R.string.retry)).performClick()
        assertEquals(1, retries)
    }

    @Test
    fun loading_showsSkeletons_notTheNoResultsMessage() {
        discover("matrix", null, loading = true)
        compose.onNodeWithContentDescription(s(R.string.loading)).assertExists()
        compose.onNodeWithText(s(R.string.no_results, "matrix")).assertDoesNotExist()
    }

    @Test
    fun ajustes_keepsWhatWasTyped_afterLeavingTheScreen() {
        val draft = SettingsDraft(Config("http://192.168.1.10:5055", "", "", true))
        var shown by mutableStateOf(true)
        compose.setContent { DibsTheme { if (shown) SettingsScreen(draft, ServerStatus.ONLINE, {}, true, {}, "", {}) {} } }
        compose.onNodeWithContentDescription(s(R.string.server_url)).performTextReplacement("http://10.0.0.5:5055")
        shown = false // another tab
        compose.waitForIdle()
        shown = true
        compose.onNodeWithText("http://10.0.0.5:5055").assertExists()
    }

    @Test
    fun setup_savesWhatWasTyped_orSkips() {
        val draft = SettingsDraft(Config())
        var saved: Config? = null
        var skipped = false
        compose.setContent { DibsTheme { SetupScreen(draft, onSave = { saved = it }, onSkip = { skipped = true }) } }

        compose.onNodeWithContentDescription(s(R.string.server_url)).performTextReplacement("http://")
        compose.onNodeWithText(s(R.string.setup_save)).assertIsNotEnabled() // not a URL yet

        compose.onNodeWithContentDescription(s(R.string.server_url)).performTextReplacement("192.168.1.10:5055")
        compose.onNodeWithText(s(R.string.setup_save)).assertIsEnabled().performClick()
        assertEquals("http://192.168.1.10:5055", saved?.seerrUrl)

        compose.onNodeWithText(s(R.string.setup_later)).performClick()
        assertTrue(skipped)
    }
}
