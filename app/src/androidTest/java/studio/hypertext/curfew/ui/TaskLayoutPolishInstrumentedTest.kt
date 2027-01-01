package studio.hypertext.curfew.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import studio.hypertext.curfew.alarm.SavedSunriseAlarm
import studio.hypertext.curfew.alarm.SunriseSchedule
import studio.hypertext.curfew.readiness.AlarmPresentation
import studio.hypertext.curfew.readiness.AlarmReadiness
import studio.hypertext.curfew.readiness.ReadinessAction
import studio.hypertext.curfew.ui.theme.CurfewTheme

class TaskLayoutPolishInstrumentedTest {
    @get:Rule val compose = createComposeRule()
    private val schedule =
        SunriseSchedule("layout", LocalTime(7, 0), LocalDate(2026, 10, 20), emptySet(), true, "check-in")

    @Test fun shortDailyViewportShowsTheWholeCheckInRow() {
        compose.setContent {
            CurfewTheme {
                Box(Modifier.size(390.dp, 235.dp).testTag("viewport")) {
                    SunriseDailyScreen(
                        SavedSunriseAlarm(schedule, null),
                        "Morning check-in",
                        true,
                        true,
                        false,
                        null,
                        {},
                        {},
                        {},
                        {},
                    )
                }
            }
        }
        val row =
            compose
                .onNodeWithText("Morning check-in")
                .fetchSemanticsNode()
                .layoutInfo.coordinates
        val viewport = compose.onNodeWithTag("viewport").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "The entire check-in row must fit without scrolling in a short window",
            row.positionInRoot().y + row.size.height <= viewport.bottom + 1f,
        )
    }

    @Test fun setupContinueStaysFullyVisibleInAShortWindow() {
        compose.setContent {
            CurfewTheme {
                Box(Modifier.size(360.dp, 560.dp).testTag("viewport")) {
                    SunriseScheduleEditor(null, "check-in", true, false, null, {}, {}, setupMode = true)
                }
            }
        }
        val button = compose.onNodeWithText("Continue").fetchSemanticsNode().boundsInRoot
        val viewport = compose.onNodeWithTag("viewport").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Continue must sit wholly inside the window without scrolling: $button in $viewport",
            button.top >= viewport.top && button.bottom <= viewport.bottom + 1f,
        )
    }

    @Test fun enlargedPermissionButtonCentersEveryLine() {
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 2f)) {
                CurfewTheme {
                    Box(Modifier.size(240.dp, 650.dp)) {
                        AlarmReadinessScreen(
                            AlarmReadiness(
                                false,
                                setOf(ReadinessAction.GRANT_FULL_SCREEN_ACCESS),
                                emptySet(),
                                AlarmPresentation.FULL_SCREEN,
                            ),
                            {},
                            {},
                            {},
                            {},
                            {},
                            {},
                            {},
                            {},
                        )
                    }
                }
            }
        }
        val results = mutableListOf<TextLayoutResult>()
        compose
            .onNodeWithText("Allow alarm screen", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        val layout = results.single()
        assertTrue("This fixture must exercise a wrapped label", layout.lineCount > 1)
        for (line in 0 until layout.lineCount) {
            assertEquals(
                "Every permission-label line must share the button's center",
                layout.size.width / 2f,
                (layout.getLineLeft(line) + layout.getLineRight(line)) / 2f,
                1f,
            )
        }
    }
}
