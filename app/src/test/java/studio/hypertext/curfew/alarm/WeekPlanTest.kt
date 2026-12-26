package studio.hypertext.curfew.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalTime

/** Covers editing a week and converting it to the stored form. */
class WeekPlanTest {
    private val early = Night(LocalTime.of(6, 30), LocalTime.of(22, 30))

    /** A day that differs survives being stored and read back. */
    @Test
    fun storedFormKeepsEveryNight() {
        val plan = WeekPlan.NEW.with(DayOfWeek.MONDAY, early).without(DayOfWeek.SUNDAY)

        assertEquals(WeekPlan.DEFAULT_WAKE, plan.usualWake)
        assertEquals(plan, WeekPlan.of(plan.usualWake, plan.days, plan.times))
        assertEquals(plan, WeekPlan.decode(plan.encode()))
    }

    /** A night without a bedtime stays without one through saved state. */
    @Test
    fun missingBedtimeStaysMissing() {
        val plan = WeekPlan(mapOf(DayOfWeek.FRIDAY to Night(LocalTime.of(9, 0))))

        assertEquals(plan, WeekPlan.decode(plan.encode()))
    }

    /** Copying a night reaches Monday to Friday and leaves the weekend alone. */
    @Test
    fun copyToWeekdaysLeavesTheWeekend() {
        val plan = WeekPlan.NEW.with(DayOfWeek.TUESDAY, early).copyToWeekdays(DayOfWeek.TUESDAY)

        assertEquals(early, plan.nights[DayOfWeek.FRIDAY])
        assertEquals(WeekPlan.NEW.nights[DayOfWeek.SATURDAY], plan.nights[DayOfWeek.SATURDAY])
    }

    /** An alarm always rings on at least one day. */
    @Test
    fun lastDayStaysOn() {
        val plan = WeekPlan(mapOf(DayOfWeek.MONDAY to early))

        assertEquals(plan, plan.without(DayOfWeek.MONDAY))
    }

    /** The axis covers the evening to the morning and widens for late alarms. */
    @Test
    fun axisWidensToFitEveryNight() {
        assertEquals(WeekAxis(20 * 60, 32 * 60), WeekAxis.of(WeekPlan.NEW))

        val late = WeekPlan(mapOf(DayOfWeek.MONDAY to Night(LocalTime.of(10, 30), LocalTime.of(1, 0))))
        val axis = WeekAxis.of(late)

        assertEquals(WeekAxis(20 * 60, 35 * 60), axis)
        assertEquals(5f / 15f, requireNotNull(axis.bedtimeFraction(late.nights.getValue(DayOfWeek.MONDAY))), 0.001f)
        assertNull(axis.bedtimeFraction(Night(LocalTime.of(7, 0))))
    }
}
