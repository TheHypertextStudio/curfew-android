package studio.hypertext.curfew.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import studio.hypertext.curfew.checkpoint.CheckpointQuestion
import studio.hypertext.curfew.checkpoint.CheckpointSession
import studio.hypertext.curfew.ui.theme.CurfewTheme

/**
 * Compose instrumented tests for [CheckpointPromptScreen], driving it with a hand-held [PromptPhase] state.
 * Checks the prompt flow has no dismiss control or countdown and that the header hides once the session finishes. Needs a device or emulator; uses [CurfewTheme] with dynamic color off for stable rendering.
 */
class CheckpointPromptScreenInstrumentedTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun multiQuestionFlowHasNoDismissOrCountdownAndHidesHeaderWhenDone() {
        var phase by mutableStateOf<PromptPhase>(PromptPhase.Asking(CheckpointSession(promptQuestions())))
        var secondsUntilSkip by mutableIntStateOf(20)
        var closed = false

        compose.setContent {
            CurfewTheme(dynamicColor = false) {
                CheckpointPromptScreen(
                    name = "Afternoon checkpoint",
                    timeLabel = "3:00 PM",
                    phase = phase,
                    secondsUntilSkip = secondsUntilSkip,
                    onAnswer = { id, answer ->
                        val asking = phase as? PromptPhase.Asking ?: return@CheckpointPromptScreen
                        phase = PromptPhase.Asking(asking.session.answerFor(id, answer))
                    },
                    onNext = {
                        val asking = phase as? PromptPhase.Asking ?: return@CheckpointPromptScreen
                        val next = asking.session.advanceIfReady()
                        phase =
                            if (next.isComplete) {
                                PromptPhase.Finished(PromptOutcome.SAVED)
                            } else {
                                PromptPhase.Asking(next)
                            }
                    },
                    onSkip = { phase = PromptPhase.Finished(PromptOutcome.SKIPPED) },
                    onClose = { closed = true },
                )
            }
        }

        assertFirstQuestionHasNoEscapeControls()

        // Answer 10-point two-row rating and advance.
        compose.onNodeWithText("8").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithText("Next").assertIsEnabled().performClick()

        // Multi-word Choice option wraps cleanly and stays accessible.
        compose
            .onNodeWithText("Deep uninterrupted work on the plan")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        compose.onNodeWithText("Next").performClick()

        // Countdown reaches 0 -> Skip reveals in the reserved slot; Text answer completes flow.
        secondsUntilSkip = 0
        compose.onNodeWithText("Skip").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithText("Type here").performTextInput("Ship the release")
        compose.onNodeWithText("Done").assertIsEnabled().performClick()

        // Completion screen removes top header and counter chrome.
        // The keyboard from the text answer closes on the system's clock, which Compose does not wait for,
        // and until it is gone the short window can leave no room for the message.
        compose.waitUntil(timeoutMillis = 10_000) { compose.onNodeWithText("Checkpoint saved").isDisplayed() }
        compose.onAllNodesWithText("Afternoon checkpoint").assertCountEquals(0)
        compose.onAllNodesWithText("3 / 3").assertCountEquals(0)
        compose.onNodeWithText("Close").assertIsEnabled().performClick()
        assertTrue(closed)
    }

    /** The host activity has no Surface around the prompt, so the theme alone must give text a color. */
    @Test
    fun nameAndQuestionAreReadableInDarkMode() {
        var expected = Color.Unspecified
        compose.setContent {
            CurfewTheme(darkTheme = true, dynamicColor = false) {
                expected = MaterialTheme.colorScheme.onSurface
                CheckpointPromptScreen(
                    name = "Afternoon checkpoint",
                    timeLabel = "3:00 PM",
                    phase = PromptPhase.Asking(CheckpointSession(promptQuestions())),
                    secondsUntilSkip = 20,
                    onAnswer = { _, _ -> },
                    onNext = {},
                    onSkip = {},
                    onClose = {},
                )
            }
        }

        listOf("Afternoon checkpoint", "Focus level?").forEach { text ->
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(text).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertEquals(
                expected,
                layouts
                    .single()
                    .layoutInput.style.color,
            )
        }
    }

    private fun promptQuestions(): List<CheckpointQuestion> =
        listOf(
            CheckpointQuestion
                .Rating("r", "Focus level?", scaleMax = 10, lowLabel = "Scattered", highLabel = "Locked in"),
            CheckpointQuestion.Choice(
                "c",
                "What describes the morning?",
                listOf("Deep uninterrupted work on the plan", "Back-to-back syncs"),
            ),
            CheckpointQuestion.Text("t", "What matters next?"),
        )

    private fun assertFirstQuestionHasNoEscapeControls() {
        // No dismiss, no snooze, no visible skip countdown, and no verbose "Question 1 of 3" label.
        compose.onNodeWithText("Afternoon checkpoint").assertIsDisplayed()
        compose.onNodeWithText("3:00 PM").assertIsDisplayed()
        compose.onNodeWithText("1 / 3").assertIsDisplayed()
        compose.onAllNodesWithText("Question 1 of 3", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("Skip available in", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("Skip").assertCountEquals(0)
        compose.onAllNodesWithText("Dismiss").assertCountEquals(0)
        compose.onAllNodesWithText("Snooze").assertCountEquals(0)
        compose.onNodeWithText("Next").assertIsNotEnabled().assertHeightIsAtLeast(48.dp)
    }
}
