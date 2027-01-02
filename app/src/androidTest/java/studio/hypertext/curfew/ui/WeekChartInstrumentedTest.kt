package studio.hypertext.curfew.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.hypertext.curfew.alarm.AlarmSetupDraft
import studio.hypertext.curfew.alarm.Night
import studio.hypertext.curfew.alarm.SunriseSchedule
import studio.hypertext.curfew.alarm.WeekPlan

/** Covers changing the week on the chart itself: dragging a bar, opening a day and screen-reader steps. */
class WeekChartInstrumentedTest : SunriseEditorTestBase() {
    private val draft =
        mutableStateOf(AlarmSetupDraft("draft", LocalTime(7, 0), null, DayOfWeek.entries.toSet()).with(WeekPlan.NEW))
    private var activations = 0
    private var checkIns = 0

    private fun showReview(busy: Boolean = false) {
        compose.setContent {
            EditorFixture {
                AlarmSetupReview(
                    draft = draft.value,
                    conditionLabel = null,
                    busy = busy,
                    error = null,
                    onChange = { draft.value = it },
                    onCheckIn = { checkIns++ },
                    onActivate = { activations++ },
                )
            }
        }
    }

    private fun morning(name: String): SemanticsNodeInteraction =
        compose.onNode(hasContentDescription("$name, ", substring = true) and hasClickAction()).revealed()

    private fun night(day: DayOfWeek): Night? = compose.runOnIdle { requireNotNull(draft.value.plan).nights[day] }

    /** Dragging the alarm end moves only that morning's alarm, and never turns the alarm on. */
    @Test fun draggingTheAlarmEndChangesOnlyThatMorning() {
        showReview()
        morning("Monday").performTouchInput {
            val from = Offset(width * ALARM_END, centerY)
            swipe(from, from + Offset(-width * DRAG, 0f))
        }

        val moved = requireNotNull(night(DayOfWeek.MONDAY))
        assertTrue("The alarm moved earlier: $moved", moved.wake < LocalTime(7, 0))
        assertEquals(0, moved.wake.minute % 15)
        assertEquals(LocalTime(23, 0), moved.bedtime)
        assertEquals(WeekPlan.NEW.nights[DayOfWeek.TUESDAY], night(DayOfWeek.TUESDAY))
        compose.runOnIdle { assertEquals(0, activations) }
    }

    /** An up-and-down movement over a row scrolls the page instead of changing a time. */
    @Test fun scrollingOverARowChangesNothing() {
        showReview()
        morning("Monday").performTouchInput {
            val from = Offset(width * ALARM_END, centerY)
            swipe(from, from + Offset(0f, -height * 2f))
        }

        assertEquals(WeekPlan.NEW, compose.runOnIdle { draft.value.plan })
    }

    /** A chart that is turned off ignores drags. */
    @Test fun aBusyChartIgnoresDrags() {
        showReview(busy = true)
        compose.onNode(hasContentDescription("Monday, ", substring = true)).revealed().performTouchInput {
            val from = Offset(width * ALARM_END, centerY)
            swipe(from, from + Offset(-width * DRAG, 0f))
        }

        assertEquals(WeekPlan.NEW, compose.runOnIdle { draft.value.plan })
    }

    /** A tap opens the morning's editor in place, and a second tap closes it. */
    @Test fun tappingAMorningOpensItsEditor() {
        showReview()
        morning("Tuesday").performClick()
        compose
            .onNodeWithText("Turn off Tuesday")
            .revealed()
            .assertIsDisplayed()
            .performClick()
        assertEquals(null, night(DayOfWeek.TUESDAY))

        morning("Tuesday").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Turn on Tuesday").assertDoesNotExist()
    }

    /** Every step a drag can make is also a screen-reader action. */
    @Test fun screenReadersMoveATimeWithoutDragging() {
        showReview()
        val actions =
            morning("Wednesday")
                .fetchSemanticsNode()
                .config
                .getOrNull(SemanticsActions.CustomActions)
                .orEmpty()
        val later = actions.firstOrNull { it.label == "Bedtime 15 minutes later" }
        assertNotNull("Actions: ${actions.map { it.label }}", later)
        compose.runOnIdle { later?.action?.invoke() }

        assertEquals(LocalTime(23, 15), night(DayOfWeek.WEDNESDAY)?.bedtime)
    }

    /** With no check-in chosen, its row leads to adding one. */
    @Test fun anEmptyCheckInCanBeAdded() {
        showReview()
        compose.onNodeWithContentDescription("Add check-in").revealed().performClick()

        compose.runOnIdle { assertEquals(1, checkIns) }
    }

    /** In the schedule editor a drag stays a draft until Save. */
    @Test fun draggingASavedAlarmWaitsForSave() {
        var saved: SunriseSchedule? = null
        compose.setContent {
            EditorFixture { SunriseScheduleEditor(alarm, "condition-1", true, false, null, { saved = it }, {}) }
        }
        morning("Friday").performTouchInput {
            val from = Offset(width * ALARM_END, centerY)
            swipe(from, from + Offset(-width * DRAG, 0f))
        }
        compose.runOnIdle { assertEquals(null, saved) }

        saveEditor()
        compose.runOnIdle {
            val friday = saved?.times?.wakeTimes?.get(DayOfWeek.FRIDAY)
            assertTrue("Friday rings earlier: $friday", friday != null && friday < schedule.wakeTime)
        }
    }

    private companion object {
        /** Where the alarm end of a 7:00 bar sits across a row, as a fraction of its width. */
        const val ALARM_END = 0.88f

        /** How far the tests drag, as a fraction of the row's width. */
        const val DRAG = 0.2f
    }
}
