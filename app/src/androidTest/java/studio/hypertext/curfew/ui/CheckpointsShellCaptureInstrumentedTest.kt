package studio.hypertext.curfew.ui

import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.adaptive.HingeInfo
import androidx.compose.material3.adaptive.Posture
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.printToString
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.yearMonth
import org.junit.Rule
import org.junit.Test
import studio.hypertext.curfew.checkpoint.Answer
import studio.hypertext.curfew.checkpoint.CheckpointDraft
import studio.hypertext.curfew.checkpoint.CheckpointQuestion
import studio.hypertext.curfew.checkpoint.CheckpointSession
import studio.hypertext.curfew.ui.checkpoints.CheckpointEditorActions
import studio.hypertext.curfew.ui.checkpoints.CheckpointEditorScreen
import studio.hypertext.curfew.ui.checkpoints.CheckpointEditorUiState
import studio.hypertext.curfew.ui.checkpoints.CheckpointHistoryActions
import studio.hypertext.curfew.ui.checkpoints.CheckpointHistoryScreen
import studio.hypertext.curfew.ui.checkpoints.CheckpointsOverviewActions
import studio.hypertext.curfew.ui.checkpoints.CheckpointsOverviewScreen
import studio.hypertext.curfew.ui.checkpoints.CheckpointsOverviewUiState
import studio.hypertext.curfew.ui.theme.AppearanceSettings
import studio.hypertext.curfew.ui.theme.CurfewTheme
import java.io.File
import kotlin.time.Clock

/** Pause before each screenshot so the software renderer finishes the frame the layout produced. */
private const val SETTLE_MILLIS = 800L

/**
 * Renders the Checkpoints overview, editor, History, and Settings scenes inside the real adaptive
 * shell with fixed sample data and writes a PNG per scene to the app's external files directory.
 */
class CheckpointsShellCaptureInstrumentedTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val today =
        Clock.System
            .now()
            .toLocalDateTime(TimeZoneContext.System.currentTimeZone())
            .date

    /** Enumerated hinge injection modes for foldable capture verification. */
    private enum class FixturePostureMode { NONE, BOOK, TABLETOP }

    private fun buildPosture(
        mode: FixturePostureMode,
        widthPx: Float,
        heightPx: Float,
    ): Posture? =
        when (mode) {
            FixturePostureMode.NONE -> {
                null
            }

            FixturePostureMode.BOOK -> {
                val midX = widthPx / 2f
                Posture(
                    hingeList =
                        listOf(
                            HingeInfo(
                                bounds = Rect(midX - 12f, 0f, midX + 12f, heightPx),
                                isFlat = false,
                                isVertical = true,
                                isSeparating = true,
                                isOccluding = true,
                            ),
                        ),
                )
            }

            FixturePostureMode.TABLETOP -> {
                val midY = heightPx / 2f
                Posture(
                    isTabletop = true,
                    hingeList =
                        listOf(
                            HingeInfo(
                                bounds = Rect(0f, midY - 12f, widthPx, midY + 12f),
                                isFlat = false,
                                isVertical = false,
                                isSeparating = true,
                                isOccluding = true,
                            ),
                        ),
                )
            }
        }

    private fun show(
        destination: CurfewDestination,
        editorStep: Int = 0,
        foldableVariant: FoldableOverviewVariant = FoldableOverviewVariant.HERO_LEFT_QUESTIONS_RIGHT,
        postureMode: FixturePostureMode = FixturePostureMode.NONE,
    ) {
        val stack = mutableStateListOf(CurfewDestination.Daily, destination)
        val navigation = CurfewNavigationState(stack)
        compose.runOnUiThread { compose.activity.enableEdgeToEdge() }
        compose.setContent {
            CaptureShell(stack, navigation, editorStep, foldableVariant, postureMode)
        }
        compose.waitForIdle()
    }

    @Composable
    private fun CaptureShell(
        stack: SnapshotStateList<CurfewDestination>,
        navigation: CurfewNavigationState,
        editorStep: Int,
        foldableVariant: FoldableOverviewVariant,
        postureMode: FixturePostureMode,
    ) {
        var searchQuery by remember { mutableStateOf("") }
        var appearance by remember { mutableStateOf(AppearanceSettings()) }
        val containerSize = LocalWindowInfo.current.containerSize
        val injectedPosture =
            buildPosture(postureMode, containerSize.width.toFloat(), containerSize.height.toFloat())
        CurfewTheme(appearance = appearance) {
            CompositionLocalProvider(
                LocalFoldableOverviewVariant provides foldableVariant,
                LocalCurfewPosture provides injectedPosture,
            ) {
                CurfewApp(
                    navigation = navigation,
                    onBack = { stack.removeLastOrNull() },
                    onOpenSettings = {},
                    topBar = { dest, showSettings ->
                        if (dest != CurfewDestination.CheckpointHistory &&
                            dest != CurfewDestination.CheckpointEditor
                        ) {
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
                                CheckpointsOverviewUiState(captureCheckpointDefinitions, alertSetupNeeded = true),
                                CheckpointsOverviewActions(),
                            )
                        }

                        CurfewDestination.CheckpointEditor -> {
                            CheckpointEditorScreen(
                                CheckpointEditorUiState(
                                    draft = CheckpointDraft.from(captureCheckpointDefinitions.first()),
                                    isNew = false,
                                    step = editorStep,
                                ),
                                CheckpointEditorActions(),
                            )
                        }

                        CurfewDestination.CheckpointHistory -> {
                            CheckpointHistoryScreen(
                                captureHistoryState(today, searchQuery),
                                CheckpointHistoryActions(onSearch = { searchQuery = it }),
                            )
                        }

                        CurfewDestination.Settings -> {
                            CurfewSettingsScreen(
                                conditionLabel = "Home gate",
                                conditionVerified = true,
                                readinessComplete = true,
                                signedIn = false,
                                enforcementSummary = "Ready",
                                onCheckIn = {},
                                onReadiness = {},
                                onAccount = {},
                                onBedtimeProtection = {},
                                onCheckpoints = {},
                                onAppearance = { navigation.navigate(CurfewDestination.Appearance) },
                                appearance = appearance,
                                supportsWallpaperColors = true,
                                onThemePaletteChange = { appearance = appearance.copy(palette = it) },
                                detailContent = { category -> CaptureSettingsDetailContent(category) },
                            )
                        }

                        CurfewDestination.Appearance -> {
                            AppearanceSettingsScreen(
                                appearance = appearance,
                                supportsWallpaperColors = true,
                                onThemePaletteChange = { appearance = appearance.copy(palette = it) },
                            )
                        }

                        else -> {
                            Unit
                        }
                    }
                }
            }
        }
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.getExternalFilesDir(null), "capture").apply { mkdirs() }
        val outputFile = File(directory, "$name.png")
        repeat(3) {
            Thread.sleep(SETTLE_MILLIS)
            val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            if (bitmap != null) {
                outputFile.outputStream().use {
                    bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                }
                if (outputFile.length() > 0L) {
                    File(directory, "$name.txt")
                        .writeText(compose.onRoot(useUnmergedTree = true).printToString(maxDepth = 12))
                    return
                }
            }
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

    /** Captures unfolded foldable Variant A: hero on left, scrollable questions on right, checkpoints strip below. */
    @Test
    fun overviewFoldableVariantA() {
        show(CurfewDestination.Checkpoints, foldableVariant = FoldableOverviewVariant.HERO_LEFT_QUESTIONS_RIGHT)
        capture("$profile-overview-variant-a")
    }

    /** Captures unfolded foldable Variant B: compact hero + questions on left, checkpoints list on right. */
    @Test
    fun overviewFoldableVariantB() {
        show(CurfewDestination.Checkpoints, foldableVariant = FoldableOverviewVariant.TWO_PANE_LIST_RIGHT)
        capture("$profile-overview-variant-b")
    }

    /** Captures the overview under an injected vertical Book posture separating hinge. */
    @Test
    fun overviewBookPosture() {
        show(CurfewDestination.Checkpoints, postureMode = FixturePostureMode.BOOK)
        capture("$profile-overview-book")
    }

    /** Captures the overview under an injected horizontal Tabletop posture hinge. */
    @Test
    fun overviewTabletopPosture() {
        show(CurfewDestination.Checkpoints, postureMode = FixturePostureMode.TABLETOP)
        capture("$profile-overview-tabletop")
    }

    /** Captures editor section 1, Name and questions. */
    @Test
    fun editorQuestions() = captureEditor(0)

    /** Captures editor section 2, Schedule. */
    @Test
    fun editorSchedule() = captureEditor(1)

    /** Captures editor section 3, Alert style. */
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
            compose.onNodeWithText(today.yearMonth.year.toString(), substring = true).performClick()
            capture("$profile-history-jump")
        }
    }

    /** Captures active History search after tapping Search and typing a filter query. */
    @Test
    fun historySearch() {
        show(CurfewDestination.CheckpointHistory)
        compose.onNodeWithContentDescription("Search answers").performClick()
        compose.onNodeWithText("Search answers").performTextInput("work")
        compose.waitForIdle()
        capture("$profile-history-search")
    }

    /** Captures Settings across compact/medium list and expanded List-Detail layouts. */
    @Test
    fun settings() {
        show(CurfewDestination.Settings)
        capture("$profile-settings")
    }

    /** Captures the dedicated compact/medium Appearance destination. */
    @Test
    fun appearance() {
        show(CurfewDestination.Appearance)
        capture("$profile-appearance")
    }

    /** Captures Settings List-Detail under an injected vertical Book posture separating hinge. */
    @Test
    fun settingsBook() {
        show(CurfewDestination.Settings, postureMode = FixturePostureMode.BOOK)
        capture("$profile-settings-book")
    }

    /** Captures the full-screen prompt on a rating question with the skip slot empty and a 1 / 3 pill. */
    @Test
    fun promptRating() {
        val questions =
            listOf(
                CheckpointQuestion.Rating("q1", "How is your day going?", 10, "Rough", "Great"),
                CheckpointQuestion
                    .Choice("q2", "What deserves your focus next?", listOf("Deep work", "Walk outside", "Wrap up")),
                CheckpointQuestion.Text("q3", "One note for later"),
            )
        val session = CheckpointSession(questions, index = 0, answers = mapOf("q1" to Answer.Rating(8)))
        compose.runOnUiThread { compose.activity.enableEdgeToEdge() }
        compose.setContent {
            CurfewTheme {
                CheckpointPromptScreen(
                    name = "Afternoon checkpoint",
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
        compose.runOnUiThread { compose.activity.enableEdgeToEdge() }
        compose.setContent {
            CurfewTheme {
                CheckpointPromptScreen(
                    name = "Afternoon checkpoint",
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
