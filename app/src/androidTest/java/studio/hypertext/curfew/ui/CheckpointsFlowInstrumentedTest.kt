package studio.hypertext.curfew.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import studio.hypertext.curfew.checkpoint.CheckpointDefinition
import studio.hypertext.curfew.checkpoint.CheckpointDraft
import studio.hypertext.curfew.checkpoint.CheckpointQuestion
import studio.hypertext.curfew.checkpoint.CheckpointSchedule
import studio.hypertext.curfew.ui.checkpoints.CheckpointEditorActions
import studio.hypertext.curfew.ui.checkpoints.CheckpointEditorScreen
import studio.hypertext.curfew.ui.checkpoints.CheckpointEditorUiState
import studio.hypertext.curfew.ui.checkpoints.CheckpointHistoryActions
import studio.hypertext.curfew.ui.checkpoints.CheckpointHistoryScreen
import studio.hypertext.curfew.ui.checkpoints.CheckpointHistoryUiState
import studio.hypertext.curfew.ui.checkpoints.CheckpointsOverviewActions
import studio.hypertext.curfew.ui.checkpoints.CheckpointsOverviewScreen
import studio.hypertext.curfew.ui.checkpoints.CheckpointsOverviewUiState
import studio.hypertext.curfew.ui.checkpoints.DayActivity
import studio.hypertext.curfew.ui.checkpoints.HistoryBadgeTone
import studio.hypertext.curfew.ui.checkpoints.HistoryDayGroup
import studio.hypertext.curfew.ui.checkpoints.HistoryEntry
import studio.hypertext.curfew.ui.checkpoints.HistoryFilterState
import studio.hypertext.curfew.ui.checkpoints.HistoryMonthSummary
import studio.hypertext.curfew.ui.theme.CurfewTheme
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

/**
 * Verifies interactive Checkpoints flows inside the shared [CurfewApp] shell: navigation to
 * editor and History, stepping through the 3-step editor, opening the question editor sheet,
 * and using multi-year History jump and search controls.
 */
class CheckpointsFlowInstrumentedTest {
    @get:Rule
    val compose = createComposeRule()

    private val today = LocalDate.now()
    private val sampleDefinition = CheckpointDefinition(
        id = "afternoon",
        name = "Afternoon check-in",
        questions = listOf(
            CheckpointQuestion.Rating("q1", "How is your day going?", 10, "Rough", "Great"),
            CheckpointQuestion.Text("q2", "What is taking your attention?"),
        ),
        schedule = CheckpointSchedule.Fixed(LocalTime.of(15, 0)),
        weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY),
    )

    /** Walks through overview -> editor steps 1 to 3 -> question sheet -> save inside the shell. */
    @Test
    fun editorCreationFlowStepsAndOpensQuestionSheet() {
        var savedCount = 0
        compose.setContent {
            val stack = remember { mutableStateListOf(CurfewDestination.Daily, CurfewDestination.Checkpoints) }
            val navigation = remember { CurfewNavigationState(stack) }
            var editorState by remember {
                mutableStateOf(
                    CheckpointEditorUiState(
                        draft = CheckpointDraft.blank("new-1"),
                        isNew = true,
                        step = 0,
                    ),
                )
            }
            CurfewTheme {
                CurfewApp(
                    navigation = navigation,
                    onBack = { stack.removeLastOrNull() },
                    onEditAlarm = {},
                    onOpenSettings = {},
                ) { current, _ ->
                    when (current) {
                        CurfewDestination.Checkpoints -> CheckpointsOverviewScreen(
                            CheckpointsOverviewUiState(listOf(sampleDefinition)),
                            CheckpointsOverviewActions(
                                onNew = {
                                    editorState = CheckpointEditorUiState(CheckpointDraft.blank("new-1"), isNew = true, step = 0)
                                    navigation.navigate(CurfewDestination.CheckpointEditor)
                                },
                            ),
                        )
                        CurfewDestination.CheckpointEditor -> CheckpointEditorScreen(
                            editorState,
                            CheckpointEditorActions(
                                onClose = { stack.removeLastOrNull() },
                                onNextStep = { editorState = editorState.copy(step = (editorState.step + 1).coerceAtMost(2)) },
                                onPreviousStep = { editorState = editorState.copy(step = (editorState.step - 1).coerceAtLeast(0)) },
                                onSelectStep = { step -> editorState = editorState.copy(step = step) },
                                onChange = { transform -> editorState = editorState.copy(draft = transform(editorState.draft)) },
                                onSave = {
                                    savedCount++
                                    stack.removeLastOrNull()
                                },
                            ),
                        )
                        else -> Unit
                    }
                }
            }
        }

        compose.onNodeWithText("New checkpoint").performClick()
        compose.onNodeWithText("Name and questions").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("What should it ask?").fetchSemanticsNodes().isEmpty())

        compose.onNodeWithText("How is your day going?").performClick()
        compose.onNodeWithText("Done").performScrollTo().performClick()

        compose.onNodeWithText("Next").performClick()
        compose.onNodeWithText("Schedule").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("When should it fire?").fetchSemanticsNodes().isEmpty())

        compose.onNodeWithText("Next").performClick()
        compose.onNodeWithText("Alert style").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("Cue").fetchSemanticsNodes().isEmpty())

        compose.onNodeWithText("Create checkpoint").performClick()
        compose.runOnIdle { assertEquals(1, savedCount) }
    }

    /** Verifies History opens the multi-year jump picker, switches year, and filters search text. */
    @Test
    fun historySupportsYearJumpAndSearch() {
        val currentMonth = YearMonth.from(today)
        val priorYear = currentMonth.year - 2
        var selectedMonth = currentMonth
        var searchQuery = ""
        compose.setContent {
            val stack = remember { mutableStateListOf(CurfewDestination.Daily, CurfewDestination.CheckpointHistory) }
            val navigation = remember { CurfewNavigationState(stack) }
            var filter by remember {
                mutableStateOf(
                    HistoryFilterState(
                        selectedMonth = currentMonth,
                        availableYearRange = priorYear..currentMonth.year,
                        availableCheckpoints = listOf(sampleDefinition.id to sampleDefinition.name),
                    ),
                )
            }
            val entry = HistoryEntry("r1", sampleDefinition.id, today, sampleDefinition.name, "3:00 PM", "How is your day going? 8", "8 / 10", HistoryBadgeTone.RATING)
            CurfewTheme {
                CurfewApp(
                    navigation = navigation,
                    onBack = { stack.removeLastOrNull() },
                    onEditAlarm = {},
                    onOpenSettings = {},
                ) { current, _ ->
                    if (current == CurfewDestination.CheckpointHistory) {
                        CheckpointHistoryScreen(
                            state = CheckpointHistoryUiState(
                                filter = filter,
                                summary = HistoryMonthSummary(
                                    dayActivity = mapOf(today to DayActivity.ANSWERED),
                                    answeredCount = 1,
                                    totalCount = 1,
                                    hasAnyHistory = true,
                                ),
                                dayGroups = listOf(HistoryDayGroup(today, listOf(entry))),
                            ),
                            actions = CheckpointHistoryActions(
                                onSelectMonth = {
                                    selectedMonth = it
                                    filter = filter.copy(selectedMonth = it)
                                },
                                onSearch = {
                                    searchQuery = it
                                    filter = filter.copy(searchQuery = it)
                                },
                            ),
                        )
                    }
                }
            }
        }

        compose.onNodeWithText(currentMonth.year.toString(), substring = true).performClick()
        compose.onNodeWithText(priorYear.toString()).performClick()
        compose.onNodeWithText("Jan").performClick()
        compose.runOnIdle { assertEquals(YearMonth.of(priorYear, 1), selectedMonth) }

        compose.onNodeWithText("Search answers").performTextInput("focused")
        compose.runOnIdle { assertEquals("focused", searchQuery) }
        compose.onNodeWithContentDescription("Clear search").assertIsDisplayed()
    }
}
