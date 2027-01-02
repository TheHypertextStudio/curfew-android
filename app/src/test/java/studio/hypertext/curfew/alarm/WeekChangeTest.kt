package studio.hypertext.curfew.alarm

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

class WeekChangeTest {
    private val now = Instant.parse("2026-10-19T13:00:00Z")
    private val night = Night(LocalTime(7, 0), LocalTime(23, 0))
    private val week = WeekPlan(DayOfWeek.entries.associateWith { night })
    private val alarm = alarmWith(week)

    @Test
    fun `earlier times and added days apply at once`() {
        val fiveDays = week.without(DayOfWeek.SATURDAY).without(DayOfWeek.SUNDAY)
        val stricter = week.with(DayOfWeek.MONDAY, Night(LocalTime(6, 0), LocalTime(22, 0)))

        assertEquals(WeekChange(stricter, null), alarmWith(fiveDays).changedTo(stricter, now))
    }

    @Test
    fun `a later bedtime, a later alarm, a removed bedtime and a day off each wait a day`() {
        val looser =
            listOf(
                week.with(DayOfWeek.MONDAY, night.copy(bedtime = LocalTime(23, 15))),
                week.with(DayOfWeek.MONDAY, night.copy(bedtime = LocalTime(1, 0))),
                week.with(DayOfWeek.MONDAY, night.copy(wake = LocalTime(7, 15))),
                week.with(DayOfWeek.MONDAY, night.copy(bedtime = null)),
                week.without(DayOfWeek.MONDAY),
            )

        looser.forEach { assertEquals(WeekChange(week, PendingWeek(it, now + 24.hours)), alarm.changedTo(it, now)) }
    }

    @Test
    fun `a mixed change tightens now and loosens later`() {
        val proposed =
            week
                .with(DayOfWeek.MONDAY, Night(LocalTime(8, 0), LocalTime(22, 0)))
                .with(DayOfWeek.TUESDAY, Night(LocalTime(6, 0), LocalTime(0, 30)))
        val expectedNow =
            week
                .with(DayOfWeek.MONDAY, Night(LocalTime(7, 0), LocalTime(22, 0)))
                .with(DayOfWeek.TUESDAY, Night(LocalTime(6, 0), LocalTime(23, 0)))

        assertEquals(
            WeekChange(expectedNow, PendingWeek(proposed, now + 24.hours)),
            alarm.changedTo(proposed, now),
        )
    }

    @Test
    fun `tightening a waiting week keeps its start and loosening it waits again`() {
        val waiting = PendingWeek(week.with(DayOfWeek.MONDAY, night.copy(wake = LocalTime(9, 0))), now + 2.hours)
        val tighter = week.with(DayOfWeek.MONDAY, night.copy(wake = LocalTime(8, 0)))
        val looser = waiting.week.without(DayOfWeek.FRIDAY)
        val pending = alarm.copy(pending = waiting)

        assertEquals(PendingWeek(tighter, waiting.startsAt), pending.changedTo(tighter, now).pending)
        assertEquals(PendingWeek(looser, now + 24.hours), pending.changedTo(looser, now).pending)
        assertEquals(WeekChange(week, null), pending.changedTo(week, now))
    }

    @Test
    fun `a week that is off changes at once`() {
        val off = alarm.copy(schedule = alarm.schedule.copy(enabled = false))
        val looser = week.without(DayOfWeek.MONDAY)

        assertEquals(WeekChange(looser, null), off.changedTo(looser, now))
    }

    @Test
    fun `a waiting week starts at its time and not before`() {
        val looser = week.without(DayOfWeek.MONDAY)
        val pending = alarm.copy(pending = PendingWeek(looser, now + 1.hours))

        assertEquals(pending, pending.startingDueWeek(now))
        val started = pending.startingDueWeek(now + 1.hours)
        assertEquals(looser, started.schedule.week)
        assertNull(started.pending)
    }

    @Test
    fun `a week from another device keeps the days waiting here`() {
        val waiting = PendingWeek(week.without(DayOfWeek.MONDAY), now + 1.hours)
        val adopted = week.with(DayOfWeek.FRIDAY, night.copy(wake = LocalTime(6, 0)))

        val moved = waiting.movedOnto(week, adopted)

        assertEquals(PendingWeek(adopted.without(DayOfWeek.MONDAY), waiting.startsAt), moved)
        assertNull(waiting.movedOnto(week, waiting.week))
    }

    private fun alarmWith(week: WeekPlan): SavedSunriseAlarm =
        SavedSunriseAlarm(
            SunriseSchedule("alarm-1", week.usualWake, null, week.days, enabled = true, times = week.times),
            occurrence = null,
        )
}
