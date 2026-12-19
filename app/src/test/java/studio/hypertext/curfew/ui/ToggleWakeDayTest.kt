package studio.hypertext.curfew.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek

/** The day chips in the wake schedule editor never let the person turn off the last selected day. */
class ToggleWakeDayTest {
    @Test
    fun turnsADayOffWhenOthersStaySelected() {
        assertEquals(127 xor (1 shl DayOfWeek.SUNDAY.ordinal), toggleWakeDay(127, DayOfWeek.SUNDAY))
    }

    @Test
    fun turnsADayBackOn() {
        val mondayOnly = 1 shl DayOfWeek.MONDAY.ordinal
        val withFriday = mondayOnly or (1 shl DayOfWeek.FRIDAY.ordinal)
        assertEquals(withFriday, toggleWakeDay(mondayOnly, DayOfWeek.FRIDAY))
    }

    @Test
    fun keepsTheLastSelectedDayOn() {
        val mondayOnly = 1 shl DayOfWeek.MONDAY.ordinal
        assertEquals(mondayOnly, toggleWakeDay(mondayOnly, DayOfWeek.MONDAY))
    }
}
