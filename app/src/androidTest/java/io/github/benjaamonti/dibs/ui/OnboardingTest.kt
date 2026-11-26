package io.github.benjaamonti.dibs.ui

import io.github.benjaamonti.dibs.R
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.benjaamonti.dibs.data.ServerStatus
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** First run: no token is a way to Ajustes, not an error. */
@RunWith(AndroidJUnit4::class)
class OnboardingTest {
    @get:Rule
    val compose = createComposeRule()

    private var setups = 0
    /** App text in the device's language, as the screen under test shows it. */
    private fun s(id: Int, vararg args: Any) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)
    private var refreshes = 0

    @Test
    fun discoverWithoutToken_offersAjustes() {
        compose.setContent {
            DibsTheme {
                DiscoverScreen(
                    query = "", onQueryChange = {}, results = emptyList(), pending = emptyList(), error = null,
                    loading = false, onRetry = {}, needsSetup = true, onSetup = { setups++ },
                    gridState = rememberLazyGridState(), onOpen = {}, onLoadMore = {},
                )
            }
        }
        compose.onNodeWithText(s(R.string.setup_title)).assertExists()
        compose.onNodeWithText(s(R.string.trending)).assertDoesNotExist()
        // By EditableText: a disabled field drops its SetText action, so that matcher can't find it
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).assertIsNotEnabled() // nothing to search without a token
        compose.onNodeWithText(s(R.string.go_to_settings)).performClick()
        assertEquals(1, setups)
    }

    @Test
    fun statusAlert_checksAgain() { // in Ajustes, the one place the status shows
        compose.setContent { DibsTheme { ServerStatusAlert(ServerStatus.UNAUTHORIZED, { refreshes++ }) } }
        compose.onNodeWithContentDescription(s(R.string.check_again)).performClick()
        assertEquals(1, refreshes)
    }
}
