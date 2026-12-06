package studio.hypertext.curfew.ui

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import studio.hypertext.curfew.checkpoint.Answer
import studio.hypertext.curfew.checkpoint.CheckpointDefinition
import studio.hypertext.curfew.checkpoint.CheckpointDraft
import studio.hypertext.curfew.checkpoint.CheckpointQuestion
import studio.hypertext.curfew.checkpoint.CheckpointSchedule
import studio.hypertext.curfew.checkpoint.CheckpointSession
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
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

/** Pause before each screenshot so the software renderer finishes the frame the layout produced. */
private const val SETTLE_MILLIS = 800L

/**
 * Renders the Checkpoints overview, editor, and History inside the real adaptive shell with
 * fixed sample data and writes a PNG per scene to the app's external files directory.
 *
 * It asserts only that each scene composes. A reviewer reads the PNGs, which the capture
 * script pulls after switching the emulator window profile with `wm size`. It is a visual
 * aid and does not replace the behavior tests.
 */
class CheckpointsShellCaptureInstrumentedTest {
    @get:Rule
    val compose = createComposeRule()

    private val today = LocalDate.now()
    private val weekdays = DayOfWeek.entries.toSet()

    private val definitions = listOf(
        CheckpointDefinition(
            id = "afternoon",
            name = "Afternoon check-in",
            questions = listOf(
                CheckpointQuestion.Rating("q1", "How is your day going?", 10, "Rough", "Great"),
                CheckpointQuestion.Text("q2", "What is taking your attention?"),
            ),
            schedule = CheckpointSchedule.Fixed(LocalTime.of(15, 0)),
            weekdays = weekdays - setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY),
        ),
        CheckpointDefinition(
            id = "evening",
            name = "Evening wind-down",
            questions = listOf(CheckpointQuestion.YesNo("q3", "Did you step away from work?")),
            schedule = CheckpointSchedule.Window(LocalTime.of(19, 0), LocalTime.of(21, 0)),
            weekdays = weekdays,
        ),
    )

    private fun historyState(): CheckpointHistoryUiState {
        val month = YearMonth.from(today)
        val activity = (1..today.dayOfMonth).associate { day ->
            month.atDay(day) to DayActivity.entries[day % DayActivity.entries.size]
        }
        val entries = listOf(
            HistoryEntry("r1", "afternoon", today, "Afternoon check-in", "3:00 PM", "How is your day going? 8", "8 / 10", HistoryBadgeTone.RATING),
            HistoryEntry("r2", "evening", today.minusDays(1), "Evening wind-down", "7:42 PM", "Did you step away from work? Yes", "Answered", HistoryBadgeTone.ANSWERED),
            HistoryEntry("r3", "afternoon", today.minusDays(1), "Afternoon check-in", "3:00 PM", "", "Skipped", HistoryBadgeTone.MUTED),
        )
        return CheckpointHistoryUiState(
            filter = HistoryFilterState(
                selectedMonth = month,
                availableYearRange = (today.year - 3)..today.year,
                availableCheckpoints = definitions.map { it.id to it.name },
            ),
            summary = HistoryMonthSummary(activity, answeredCount = 12, totalCount = 15, hasAnyHistory = true),
            dayGroups = entries.groupBy { it.date }.map { (date, rows) -> HistoryDayGroup(date, rows) },
        )
    }

    private fun show(destination: CurfewDestination, editorStep: Int = 0) {
        val stack = mutableStateListOf(CurfewDestination.Daily, destination)
        val navigation = CurfewNavigationState(stack)
        compose.setContent {
            CurfewTheme {
                CurfewApp(
                    navigation = navigation,
                    onBack = { stack.removeLastOrNull() },
                    onEditAlarm = {},
                    onOpenSettings = {},
                ) { current, _ ->
                    when (current) {
                        CurfewDestination.Checkpoints -> CheckpointsOverviewScreen(
                            CheckpointsOverviewUiState(definitions, alertSetupNeeded = true),
                            CheckpointsOverviewActions(),
                        )
                        CurfewDestination.CheckpointEditor -> CheckpointEditorScreen(
                            CheckpointEditorUiState(
                                draft = CheckpointDraft.from(definitions.first()),
                                isNew = false,
                                step = editorStep,
                            ),
                            CheckpointEditorActions(),
                        )
                        CurfewDestination.CheckpointHistory -> CheckpointHistoryScreen(
                            historyState(),
                            CheckpointHistoryActions(),
                        )
                        else -> Unit
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        // The software renderer on the emulator can lag a frame behind the finished layout, and
        // the screenshot then shows an empty window.
        Thread.sleep(SETTLE_MILLIS)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.getExternalFilesDir(null), "capture").apply { mkdirs() }
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(directory, "$name.txt").writeText(compose.onRoot(useUnmergedTree = true).printToString(maxDepth = 12))
        File(directory, "$name.png").outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private val profile: String
        get() = InstrumentationRegistry.getArguments().getString("profile") ?: "default"

    /** Captures the overview with the readiness banner visible. */
    @Test
    fun overview() {
        show(CurfewDestination.Checkpoints)
        capture("$profile-overview")
    }

    /** Captures editor step 1, Name and questions. */
    @Test
    fun editorQuestions() = captureEditor(0)

    /** Captures editor step 2, Schedule. */
    @Test
    fun editorSchedule() = captureEditor(1)

    /** Captures editor step 3, Alert style. */
    @Test
    fun editorAlert() = captureEditor(2)

    private fun captureEditor(step: Int) {
        show(CurfewDestination.CheckpointEditor, editorStep = step)
        capture("$profile-editor-$step")
    }

    /** Captures History and then its month and year jump dialog. */
    @Test
    fun history() {
        show(CurfewDestination.CheckpointHistory)
        capture("$profile-history")
        runCatching {
            compose.onNodeWithText(YearMonth.from(today).year.toString(), substring = true).performClick()
            capture("$profile-history-jump")
        }
    }

    /** Captures the full-screen prompt on a rating question with the skip slot empty and a 1 / 3 pill. */
    @Test
    fun promptRating() {
        val questions = listOf(
            CheckpointQuestion.Rating("q1", "How is your day going?", 10, "Rough", "Great"),
            CheckpointQuestion.Choice("q2", "What deserves your focus next?", listOf("Deep work", "Walk outside", "Wrap up")),
            CheckpointQuestion.Text("q3", "One note for later"),
        )
        val session = CheckpointSession(questions, index = 0, answers = mapOf("q1" to Answer.Rating(8)))
        compose.setContent {
            CurfewTheme {
                CheckpointPromptScreen(
                    name = "Afternoon check-in",
                    timeLabel = "3:00 PM",
                    phase = PromptPhase.Asking(session),
                    secondsUntilSkip = 25,
                    onAnswer = { _, _ -> },
                    onNext = {},
                    onSkip = {},
                    onClose = {},
                )
            }
        }
        capture("$profile-prompt-rating")
    }

    /** Captures the chrome-free completion screen after the last question is answered. */
    @Test
    fun promptFinished() {
        compose.setContent {
            CurfewTheme {
                CheckpointPromptScreen(
                    name = "Afternoon check-in",
                    timeLabel = "3:00 PM",
                    phase = PromptPhase.Finished(PromptOutcome.SAVED),
                    secondsUntilSkip = 0,
                    onAnswer = { _, _ -> },
                    onNext = {},
                    onSkip = {},
                    onClose = {},
                )
            }
        }
        capture("$profile-prompt-finished")
    }
}
