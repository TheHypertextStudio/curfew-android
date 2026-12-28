package studio.hypertext.curfew.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.YearMonth
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.yearMonth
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
import studio.hypertext.curfew.ui.checkpoints.HistoryAnswerPreview
import studio.hypertext.curfew.ui.checkpoints.HistoryBadgeTone
import studio.hypertext.curfew.ui.checkpoints.HistoryDayGroup
import studio.hypertext.curfew.ui.checkpoints.HistoryEntry
import studio.hypertext.curfew.ui.checkpoints.HistoryFilterState
import studio.hypertext.curfew.ui.checkpoints.HistoryMonthSummary
import studio.hypertext.curfew.ui.theme.CurfewTheme
import kotlin.time.Clock

/**
 * Verifies interactive Checkpoints flows inside the shared [CurfewApp] shell: navigation to
 * editor and History, stepping through the 3-step editor, opening the question editor sheet,
 * and using multi-year History jump and search controls.
 */
class CheckpointsFlowInstrumentedTest {
    @get:Rule
    val compose = createComposeRule()

    private val today =
        Clock.System
            .now()
            .toLocalDateTime(TimeZoneContext.System.currentTimeZone())
            .date
    private val sampleDefinition =
        CheckpointDefinition(
            id = "afternoon",
            name = "Afternoon checkpoint",
            questions =
                listOf(
                    CheckpointQuestion.Rating("q1", "How is your day going?", 10, "Rough", "Great"),
                    CheckpointQuestion.Text("q2", "What is taking your attention?"),
                ),
            schedule = CheckpointSchedule.Fixed(LocalTime(15, 0)),
            weekdays =
                setOf(
                    DayOfWeek.MONDAY,
                    DayOfWeek.TUESDAY,
                    DayOfWeek.WEDNESDAY,
                    DayOfWeek.THURSDAY,
                    DayOfWeek.FRIDAY,
                ),
        )

    /** Walks through overview -> editor steps 1 to 3 -> question sheet -> save inside the shell. */
    @Test
    fun editorCreationFlowStepsAndOpensQuestionSheet() {
        var savedCount = 0
        compose.setContent { EditorFlowShell(onSaved = { savedCount++ }) }

        compose.onNodeWithText("New checkpoint").performClick()
        compose.onNodeWithText("Questions").assertIsDisplayed()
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

    @Composable
    private fun EditorFlowShell(onSaved: () -> Unit) {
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
                onOpenSettings = {},
                topBar = { dest, showSettings ->
                    if (dest != CurfewDestination.CheckpointHistory && dest != CurfewDestination.CheckpointEditor) {
                        CurfewTopBar(
                            dest,
                            onBack = { stack.removeLastOrNull() },
                            onOpenSettings = {},
                            showSettingsAction = showSettings,
                        )
                    }
                },
            ) { current, _ ->
                when (current) {
                    CurfewDestination.Checkpoints -> {
                        CheckpointsOverviewScreen(
                            CheckpointsOverviewUiState(listOf(sampleDefinition)),
                            CheckpointsOverviewActions(
                                onNew = {
                                    editorState =
                                        CheckpointEditorUiState(
                                            CheckpointDraft.blank("new-1"),
                                            isNew = true,
                                            step = 0,
                                        )
                                    navigation.navigate(CurfewDestination.CheckpointEditor)
                                },
                            ),
                        )
                    }

                    CurfewDestination.CheckpointEditor -> {
                        CheckpointEditorScreen(
                            editorState,
                            CheckpointEditorActions(
                                onClose = { stack.removeLastOrNull() },
                                onNextStep = {
                                    editorState = editorState.copy(step = (editorState.step + 1).coerceAtMost(2))
                                },
                                onPreviousStep = {
                                    editorState = editorState.copy(step = (editorState.step - 1).coerceAtLeast(0))
                                },
                                onSelectStep = { step -> editorState = editorState.copy(step = step) },
                                onChange = { transform ->
                                    editorState = editorState.copy(draft = transform(editorState.draft))
                                },
                                onSave = {
                                    onSaved()
                                    stack.removeLastOrNull()
                                },
                            ),
                        )
                    }

                    else -> {
                        Unit
                    }
                }
            }
        }
    }

    /** Verifies History opens the multi-year jump picker, switches year, and filters search text. */
    @Test
    fun historySupportsYearJumpAndSearch() {
        val currentMonth = today.yearMonth
        val priorYear = currentMonth.year - 2
        var selectedMonth = currentMonth
        var searchQuery = ""
        compose.setContent {
            HistoryFlowShell(
                currentMonth = currentMonth,
                priorYear = priorYear,
                onMonthSelected = { selectedMonth = it },
                onSearched = { searchQuery = it },
            )
        }

        compose.onNodeWithText(currentMonth.year.toString(), substring = true).performClick()
        compose.onNodeWithText(priorYear.toString()).performClick()
        compose.onNodeWithText("Jan").performClick()
        compose.runOnIdle { assertEquals(YearMonth(priorYear, 1), selectedMonth) }

        compose.onNodeWithContentDescription("Search answers").performClick()
        compose.onNodeWithText("Search answers").performTextInput("focused")
        compose.runOnIdle { assertEquals("focused", searchQuery) }
        compose.onNodeWithContentDescription("Clear search").assertIsDisplayed()
    }

    @Composable
    private fun HistoryFlowShell(
        currentMonth: YearMonth,
        priorYear: Int,
        onMonthSelected: (YearMonth) -> Unit,
        onSearched: (String) -> Unit,
    ) {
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
        CurfewTheme {
            CurfewApp(
                navigation = navigation,
                onBack = { stack.removeLastOrNull() },
                onOpenSettings = {},
                topBar = { dest, showSettings ->
                    if (dest != CurfewDestination.CheckpointHistory && dest != CurfewDestination.CheckpointEditor) {
                        CurfewTopBar(
                            dest,
                            onBack = { stack.removeLastOrNull() },
                            onOpenSettings = {},
                            showSettingsAction = showSettings,
                        )
                    }
                },
            ) { current, _ ->
                if (current == CurfewDestination.CheckpointHistory) {
                    CheckpointHistoryScreen(
                        state = sampleHistoryState(filter),
                        actions =
                            CheckpointHistoryActions(
                                onSelectMonth = {
                                    onMonthSelected(it)
                                    filter = filter.copy(selectedMonth = it)
                                },
                                onSearch = {
                                    onSearched(it)
                                    filter = filter.copy(searchQuery = it)
                                },
                            ),
                    )
                }
            }
        }
    }

    private fun sampleHistoryState(filter: HistoryFilterState): CheckpointHistoryUiState {
        val entry =
            HistoryEntry(
                "r1",
                sampleDefinition.id,
                today,
                sampleDefinition.name,
                "3:00 PM",
                listOf(HistoryAnswerPreview("How is your day going?", "8")),
                "8 / 10",
                HistoryBadgeTone.RATING,
            )
        return CheckpointHistoryUiState(
            filter = filter,
            summary =
                HistoryMonthSummary(
                    dayActivity = mapOf(today to DayActivity.ANSWERED),
                    answeredCount = 1,
                    totalCount = 1,
                    hasAnyHistory = true,
                ),
            dayGroups = listOf(HistoryDayGroup(today, listOf(entry))),
        )
    }

    /** Resizes a live container across compact, medium, and expanded bounds and checks controls remain intact. */
    @Test
    fun windowResizeReflowsBetweenCompactMediumAndExpanded() {
        val windowSize = mutableStateOf(DpSize(390.dp, 844.dp))
        compose.setContent {
            val stack = remember { mutableStateListOf(CurfewDestination.Daily, CurfewDestination.Checkpoints) }
            val navigation = remember { CurfewNavigationState(stack) }
            CurfewTheme {
                DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(windowSize.value)) {
                    Box(Modifier.fillMaxSize()) {
                        CurfewApp(
                            navigation = navigation,
                            onBack = { stack.removeLastOrNull() },
                            onOpenSettings = {},
                            topBar = { dest, showSettings ->
                                CurfewTopBar(
                                    dest,
                                    onBack = { stack.removeLastOrNull() },
                                    onOpenSettings = {},
                                    showSettingsAction = showSettings,
                                )
                            },
                        ) { current, _ ->
                            if (current == CurfewDestination.Checkpoints) {
                                CheckpointsOverviewScreen(
                                    CheckpointsOverviewUiState(listOf(sampleDefinition)),
                                    CheckpointsOverviewActions(),
                                )
                            }
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("Afternoon checkpoint").assertIsDisplayed()

        compose.runOnIdle { windowSize.value = DpSize(720.dp, 1000.dp) }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Settings").assertIsDisplayed()
        compose.onNodeWithText("Edit checkpoint").assertIsDisplayed()

        compose.runOnIdle { windowSize.value = DpSize(1100.dp, 820.dp) }
        compose.waitForIdle()
        compose.onNodeWithText("How is your day going?").assertIsDisplayed()

        compose.runOnIdle { windowSize.value = DpSize(390.dp, 844.dp) }
        compose.waitForIdle()
        compose.onNodeWithText("Afternoon checkpoint").assertIsDisplayed()
    }
}
