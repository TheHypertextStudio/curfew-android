package studio.hypertext.curfew.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneOffset

class SharedWeekTest {
    private val wake = LocalTime.of(7, 0)
    private val evening = LocalTime.of(23, 0)
    private val afterMidnight = LocalTime.of(0, 30)
    private val allOff = DayOfWeek.entries.associateWith { SharedDay(off = true, lock = evening, unlock = wake) }

    @Test
    fun aBedtimeInTheEveningBelongsToTheDayBefore() {
        val shared = plan(DayOfWeek.MONDAY to Night(wake, evening)).sharedOver(allOff)!!

        assertEquals(SharedDay(off = false, lock = evening, unlock = wake), shared[DayOfWeek.SUNDAY])
        assertTrue(shared.filterKeys { it != DayOfWeek.SUNDAY }.values.all { it.off })
    }

    @Test
    fun aBedtimeAfterMidnightBelongsToTheMorningItself() {
        val shared = plan(DayOfWeek.MONDAY to Night(wake, afterMidnight)).sharedOver(allOff)!!

        assertFalse(shared.getValue(DayOfWeek.MONDAY).off)
    }

    @Test
    fun aDefaultMacWeekTurnsNoPhoneAlarmOnOrOff() {
        // The Mac's weekend is Saturday and Sunday evenings, so no shared night ends on Monday.
        val mac =
            DayOfWeek.entries.associateWith {
                SharedDay(off = it >= DayOfWeek.SATURDAY, lock = LocalTime.of(22, 0), unlock = LocalTime.of(6, 0))
            }
        val phone = WeekPlan(DayOfWeek.entries.take(5).associateWith { Night(wake, evening) })

        val result = phone.takingTimesFrom(mac)!!

        assertEquals(phone.days, result.days)
        assertEquals(Night(wake), result.nights[DayOfWeek.MONDAY])
        assertEquals(Night(LocalTime.of(6, 0), LocalTime.of(22, 0)), result.nights[DayOfWeek.TUESDAY])
    }

    @Test
    fun aMorningWithoutABedtimeKeepsTheSharedLockTime() {
        val previous = plan(DayOfWeek.MONDAY to Night(wake, LocalTime.of(21, 45))).sharedOver(allOff)!!

        val shared = plan(DayOfWeek.MONDAY to Night(LocalTime.of(6, 0))).sharedOver(previous)!!

        assertEquals(LocalTime.of(21, 45), shared.getValue(DayOfWeek.SUNDAY).lock)
        assertEquals(LocalTime.of(6, 0), shared.getValue(DayOfWeek.SUNDAY).unlock)
    }

    @Test
    fun aPhoneNeverTurnsASharedNightOffOrOnWithoutABedtime() {
        val previous = plan(DayOfWeek.MONDAY to Night(wake, evening)).sharedOver(allOff)!!

        val shared = plan(DayOfWeek.FRIDAY to Night(wake)).sharedOver(previous)!!

        assertEquals(previous, shared)
    }

    @Test
    fun aBedtimeMovedPastMidnightLeavesItsOldDay() {
        val previous = plan(DayOfWeek.MONDAY to Night(wake, evening)).sharedOver(allOff)!!

        val shared = plan(DayOfWeek.MONDAY to Night(wake, afterMidnight)).sharedOver(previous)!!

        assertTrue(shared.getValue(DayOfWeek.SUNDAY).off)
        assertFalse(shared.getValue(DayOfWeek.MONDAY).off)
    }

    @Test
    fun twoMorningsThatNeedOneDayAreNotShared() {
        val plan =
            plan(
                DayOfWeek.MONDAY to Night(wake, afterMidnight),
                DayOfWeek.TUESDAY to Night(wake, evening),
            )

        assertNull(plan.sharedOver(allOff))
    }

    @Test
    fun onlyALaterOrMissingTimeDueWithinADayIsLooser() {
        // Sunday 2026-12-27 at noon, the day before the Monday night below ends.
        val now = Instant.parse("2026-12-27T12:00:00Z")
        val current = plan(DayOfWeek.MONDAY to Night(wake, evening), DayOfWeek.FRIDAY to Night(wake, evening))

        fun loosens(next: WeekPlan) = current.loosensWithin(next, now, ZoneOffset.UTC)

        assertTrue(loosens(current.with(DayOfWeek.MONDAY, Night(LocalTime.of(8, 0), evening))))
        assertTrue(loosens(current.with(DayOfWeek.MONDAY, Night(wake, LocalTime.of(23, 30)))))
        assertTrue(loosens(current.with(DayOfWeek.MONDAY, Night(wake))))
        assertTrue(loosens(current.without(DayOfWeek.MONDAY)))
        assertFalse(loosens(current.with(DayOfWeek.MONDAY, Night(LocalTime.of(6, 0), LocalTime.of(22, 0)))))
        assertFalse(loosens(current.without(DayOfWeek.FRIDAY)))
    }

    @Test
    fun aRunningNightCannotBeEnded() {
        val now = Instant.parse("2026-12-28T02:00:00Z")
        val current = plan(DayOfWeek.MONDAY to Night(wake, evening), DayOfWeek.FRIDAY to Night(wake, evening))

        assertTrue(current.loosensWithin(current.without(DayOfWeek.MONDAY), now, ZoneOffset.UTC))
    }

    private fun plan(vararg nights: Pair<DayOfWeek, Night>) = WeekPlan(nights.toMap())
}
