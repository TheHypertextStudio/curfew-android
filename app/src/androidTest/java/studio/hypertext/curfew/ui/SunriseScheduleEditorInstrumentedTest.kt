package studio.hypertext.curfew.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import studio.hypertext.curfew.alarm.AlarmSetupDraft
import studio.hypertext.curfew.alarm.SunriseSchedule
import java.time.DayOfWeek
import java.time.LocalTime

/** Covers saving, setup mode, and recurring-only enforcement in the schedule editor. */
class SunriseScheduleEditorInstrumentedTest : SunriseEditorTestBase() {
    @Test
    fun editingWithoutSavedAlarmRunsSetupAndPreparesDailyDraft() {
        var saves = 0
        var prepared: AlarmSetupDraft? = null
        compose.setContent {
            EditorFixture {
                SunriseScheduleEditor(
                    alarm = null,
                    callbackId = null,
                    canArm = false,
                    busy = false,
                    error = null,
                    onSave = { saves++ },
                    onFinishSetup = {},
                    onPrepare = { prepared = it },
                )
            }
        }

        compose.onNodeWithText("Save alarm").assertDoesNotExist()
        compose.onNodeWithText("Once").assertDoesNotExist()
        compose.onNodeWithText("Repeat").assertDoesNotExist()
        compose
            .onNodeWithText("Continue")
            .revealed()
            .assertIsEnabled()
            .performClick()
        compose.runOnIdle {
            assertEquals(0, saves)
            assertNull(prepared?.onceDate)
            assertEquals(DayOfWeek.entries.toSet(), prepared?.weekdays)
        }
    }

    @Test
    fun editingTheSavedAlarmPreservesItsIdentityAndSavesRecurringDays() {
        var saved: SunriseSchedule? = null
        compose.setContent {
            EditorFixture {
                SunriseScheduleEditor(alarm, "condition-1", true, false, null, { saved = it }, {})
            }
        }

        compose
            .onNodeWithText("Save alarm")
            .revealed()
            .assertIsEnabled()
            .performClick()
        compose.runOnIdle {
            assertEquals(schedule.id, saved?.id)
            assertEquals(schedule.wakeTime, saved?.wakeTime)
            assertNull(saved?.onceDate)
            assertEquals(DayOfWeek.entries.toSet(), saved?.weekdays)
        }
    }

    @Test
    fun timePickerUsesThemedDoneAndCancelActions() {
        compose.setContent {
            EditorFixture { SunriseScheduleEditor(alarm, "condition-1", true, false, null, {}, {}) }
        }
        timeControl(schedule.wakeTime)
            .performScrollTo()
            .performClick()
        compose.onNodeWithText("Done").assertIsDisplayed()
        compose.onNodeWithText("Cancel").assertIsDisplayed().performClick()
        compose.onNodeWithText("Save alarm").revealed().assertIsDisplayed()
    }
}
