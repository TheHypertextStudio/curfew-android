package studio.hypertext.curfew.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.core.view.WindowCompat
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import studio.hypertext.curfew.alarm.SavedSunriseAlarm
import studio.hypertext.curfew.alarm.SunriseOccurrence
import studio.hypertext.curfew.alarm.SunriseSchedule
import studio.hypertext.curfew.ui.theme.CurfewTheme
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Covers the date and time pickers hosted by the schedule editor, including dismissal and validation. */
class SunrisePickerInstrumentedTest : SunriseEditorTestBase() {
    @Test fun ordinaryPhoneStartsWithTheCalendar() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        org.junit.Assume.assumeTrue(
            "A calendar requires the ordinary-size device profile",
            context.resources.configuration.screenWidthDp >= 384 && context.resources.configuration.fontScale <= 1f,
        )
        compose.setContent { EditorFixture { AlarmDatePicker(LocalDate.of(2026, 10, 20), {}, {}) } }
        compose.onNodeWithText("Type date").assertIsDisplayed()
    }

    @Test fun timeDoneChangesOnlyTheDraftUntilSave() {
        var saved: SunriseSchedule? = null
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent {
            EditorFixture { SunriseScheduleEditor(alarm, "condition-1", true, false, null, { saved = it }, {}) }
        }
        timeControl(schedule.wakeTime).performScrollTo().performClick()
        confirmTime(8, 15)
        compose.runOnIdle { assertEquals(null, saved) }
        saveEditor()
        compose.runOnIdle { assertEquals(schedule.copy(wakeTime = LocalTime.of(8, 15)), saved) }
    }

    @Test fun cancellingTimeDiscardsThePickerChange() {
        var saved: SunriseSchedule? = null
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent {
            EditorFixture { SunriseScheduleEditor(alarm, "condition-1", true, false, null, { saved = it }, {}) }
        }
        timeControl(schedule.wakeTime).performScrollTo().performClick()
        enterTime(8, 15)
        compose.onNodeWithText("Cancel").performClick()
        saveEditor()
        compose.runOnIdle { assertEquals(schedule, saved) }
    }

    @Test fun theMaterialDialAcceptsAnHourTap() {
        var chosen: LocalTime? = null
        compose.setContent { EditorFixture { AlarmTimePicker(LocalTime.of(7, 0), {}, { chosen = it }) } }
        org.junit.Assume.assumeTrue(
            "A dial requires the ordinary-size device profile",
            compose.onAllNodesWithTag("time-input-mode").fetchSemanticsNodes().isNotEmpty(),
        )
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val description =
            context.getString(
                if (android.text.format.DateFormat
                        .is24HourFormat(context)
                ) {
                    androidx.compose.material3.R.string.m3c_time_picker_hour_24h_suffix
                } else {
                    androidx.compose.material3.R.string.m3c_time_picker_hour_suffix
                },
                8,
            )
        compose.onNodeWithContentDescription(description).performTouchInput { click() }
        compose.onNodeWithText("Done").performClick()
        compose.runOnIdle { assertEquals(LocalTime.of(8, 0), chosen) }
    }

    @Test fun choosingNoonRetainsTheCorrectPeriod() {
        var chosen: LocalTime? = null
        compose.setContent { EditorFixture { AlarmTimePicker(LocalTime.MIDNIGHT, {}, { chosen = it }) } }
        confirmTime(12, 0)
        compose.runOnIdle { assertEquals(LocalTime.NOON, chosen) }
    }

    @Test fun backCancelsTheTimePickerWithoutAcceptingIt() {
        var cancelled = false
        compose.setContent {
            EditorFixture {
                AlarmTimePicker(
                    LocalTime.of(7, 0),
                    { cancelled = true },
                    { error("Back accepted the picker") },
                )
            }
        }
        compose.waitForIdle()
        Thread.sleep(500)
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        compose.waitUntil(2_000) { cancelled }
    }

    @Test fun tappingTheBackdropCancelsWithoutAcceptingThePicker() {
        var cancelled = false
        compose.setContent {
            EditorFixture {
                AlarmTimePicker(LocalTime.of(7, 0), { cancelled = true }, { error("The backdrop accepted the picker") })
            }
        }
        compose.waitForIdle()
        compose.onNode(isDialog()).performTouchInput {
            click(
                androidx.compose.ui.geometry
                    .Offset(4f, height / 2f),
            )
        }
        compose.waitUntil(2_000) { cancelled }
    }

    @Test fun invalidTimeCannotApplyThePreviousValidValue() {
        compose.setContent {
            EditorFixture { AlarmTimePicker(LocalTime.of(7, 0), {}, { error("Invalid time was accepted") }) }
        }
        if (compose
                .onAllNodesWithTag(
                    "time-input-mode",
                ).fetchSemanticsNodes()
                .isNotEmpty()
        ) {
            compose.onNodeWithTag("time-input-mode").performClick()
        }
        compose.onAllNodes(hasSetTextAction())[0].performTextReplacement("99")
        compose.onNodeWithText("Done").assertIsNotEnabled()
        if (compose.onAllNodesWithTag("time-input-mode").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithTag("time-input-mode").assertIsNotEnabled().performTouchInput { click() }
            compose.onNodeWithText("Done").assertIsNotEnabled()
        }
        compose.onNodeWithText("Cancel").assertIsEnabled()
    }

    @Test fun invalidDateCannotApplyThePreviousValidValue() {
        compose.setContent {
            EditorFixture { AlarmDatePicker(LocalDate.of(2026, 10, 20), {}, { error("Invalid date was accepted") }) }
        }
        openDateInput()
        compose.onAllNodes(hasSetTextAction())[0].performTextReplacement("13322026")
        compose.onNodeWithText("Done").assertIsNotEnabled()
        compose.onNodeWithText("Cancel").assertIsEnabled()
    }

    @Test fun cancellingDateDiscardsThePickerChange() {
        var saved: SunriseSchedule? = null
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent {
            EditorFixture { SunriseScheduleEditor(alarm, "condition-1", true, false, null, { saved = it }, {}) }
        }
        compose
            .onNodeWithText(
                schedule.onceDate!!.format(
                    DateTimeFormatter
                        .ofLocalizedDate(FormatStyle.FULL)
                        .withLocale(context.resources.configuration.locales[0]),
                ),
            ).performScrollTo()
            .performClick()
        enterDate(LocalDate.of(2026, 11, 2))
        compose.onNodeWithText("Cancel").performClick()
        saveEditor()
        compose.runOnIdle { assertEquals(schedule, saved) }
    }

    @Test
    fun weeklySelectionDoesNotRetainTheOneNightDate() {
        var saved: SunriseSchedule? = null
        compose.setContent {
            EditorFixture {
                SunriseScheduleEditor(alarm, "condition-1", true, false, null, { saved = it }, {})
            }
        }

        compose.onNodeWithText("Repeat").performClick()
        compose.onNodeWithText("Save alarm").performScrollTo().performClick()

        compose.runOnIdle {
            assertEquals(null, saved?.onceDate)
            assertEquals(DayOfWeek.entries.toSet(), saved?.weekdays)
        }
    }
}
