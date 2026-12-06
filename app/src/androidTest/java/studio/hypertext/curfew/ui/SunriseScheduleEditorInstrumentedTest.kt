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

/** Covers saving, identity preservation, and one-night date handling in the schedule editor. */
class SunriseScheduleEditorInstrumentedTest : SunriseEditorTestBase() {
    @Test
    fun savingRequiresAConfiguredReleaseCondition() {
        var saves = 0
        var setup = 0
        compose.setContent {
            EditorFixture {
                SunriseScheduleEditor(null, null, false, false, null, { saves++ }, { setup++ })
            }
        }

        compose.onNodeWithText("Save alarm").assertDoesNotExist()
        compose
            .onNodeWithText("Continue alarm setup")
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        compose.runOnIdle {
            assertEquals(0, saves)
            assertEquals(1, setup)
        }
    }

    @Test
    fun editingTheSavedAlarmPreservesItsIdentityAndOneNightDate() {
        var saved: SunriseSchedule? = null
        compose.setContent {
            EditorFixture {
                SunriseScheduleEditor(alarm, "condition-1", true, false, null, { saved = it }, {})
            }
        }

        compose
            .onNodeWithText("Save alarm")
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        compose.runOnIdle { assertEquals(schedule, saved) }
    }

    @Test
    fun timePickerUsesThemedDoneAndCancelActions() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent {
            EditorFixture { SunriseScheduleEditor(alarm, "condition-1", true, false, null, {}, {}) }
        }
        timeControl(schedule.wakeTime)
            .performScrollTo()
            .performClick()
        compose.onNodeWithText("Done").assertIsDisplayed()
        compose.onNodeWithText("Cancel").assertIsDisplayed().performClick()
        compose.onNodeWithText("Save alarm").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun datePickerUsesThemedDoneAndCancelActions() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent {
            EditorFixture { SunriseScheduleEditor(alarm, "condition-1", true, false, null, {}, {}) }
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
        compose.onNodeWithText("Done").assertIsDisplayed()
        compose.onNodeWithText("Cancel").assertIsDisplayed().performClick()
        compose.onNodeWithText("Save alarm").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun changingTimeKeepsAnExplicitOneNightDate() {
        var saved: SunriseSchedule? = null
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val locale = context.resources.configuration.locales[0]
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val initialTime = LocalTime.of(7, 0)
        val chosenDate = today.plusDays(14)
        compose.setContent {
            EditorFixture {
                SunriseScheduleEditor(null, "condition-1", true, false, null, { saved = it }, {})
            }
        }
        val format = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale)
        compose
            .onNode(hasText(today.format(format)) or hasText(today.plusDays(1).format(format)))
            .performScrollTo()
            .performClick()
        enterDate(chosenDate)
        compose.onNodeWithText("Done").assertIsEnabled().performClick()
        awaitEditorWindow()
        compose.onNodeWithText(chosenDate.format(format)).performScrollTo().assertIsDisplayed()
        timeControl(initialTime).performScrollTo().performClick()
        confirmTime(8, 15)
        awaitEditorWindow()
        compose.onNodeWithText(chosenDate.format(format)).performScrollTo().assertIsDisplayed()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        if (InstrumentationRegistry.getArguments().getString("captureDateDraft") == "true") {
            instrumentation.uiAutomation.takeScreenshot()?.let { image ->
                context.cacheDir.resolve("one-night-date-draft.png").outputStream().use {
                    image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                }
            }
        }
        saveEditor()
        compose.runOnIdle {
            assertEquals(LocalTime.of(8, 15), saved?.wakeTime)
            assertEquals("Changing time must preserve the chosen one-night date", chosenDate, saved?.onceDate)
        }
    }

    @Test
    fun changingTimeStillUpdatesAnInferredOneNightDate() {
        var saved: SunriseSchedule? = null
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val locale = context.resources.configuration.locales[0]
        compose.setContent {
            EditorFixture {
                SunriseScheduleEditor(null, "condition-1", true, false, null, { saved = it }, {})
            }
        }
        timeControl(LocalTime.of(7, 0)).performScrollTo().performClick()
        confirmTime(0, 0)
        saveEditor()
        compose.runOnIdle {
            assertEquals(LocalTime.MIDNIGHT, saved?.wakeTime)
            assertEquals(LocalDate.now(ZoneId.systemDefault()).plusDays(1), saved?.onceDate)
        }
    }

}
