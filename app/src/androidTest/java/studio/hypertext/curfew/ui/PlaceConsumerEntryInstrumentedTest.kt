package studio.hypertext.curfew.ui

import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import studio.hypertext.curfew.MainActivity
import studio.hypertext.curfew.persistence.FirstUsePreferences

class PlaceConsumerEntryInstrumentedTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val journals = SetupJournalFixture(InstrumentationRegistry.getInstrumentation().targetContext)

    @Before fun isolate(): Unit = runBlocking { journals.isolate() }

    @After fun restore(): Unit = runBlocking { journals.restore() }

    @Test fun ordinaryCheckInNeedsNeitherEndpointNorPrivateKey(): Unit =
        runBlocking {
            FirstUsePreferences(InstrumentationRegistry.getInstrumentation().targetContext).chooseContinue()
            ActivityScenario.launch(MainActivity::class.java).use {
                // Setup cannot be skipped, so a first-run owner reaches the check-in through the wake time.
                compose.waitUntil(10_000) {
                    compose.onAllNodesWithText("Set your week").fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithText("Continue").performClick()
                compose.waitUntil(10_000) {
                    compose.onAllNodesWithText("Get up to turn it off").fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithText("Make my code").assertExists()
                compose.onNodeWithText("Service address").assertDoesNotExist()
                compose.onNodeWithText("Save setup file").assertDoesNotExist()
            }
        }
}
