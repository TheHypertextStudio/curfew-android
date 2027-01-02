package studio.hypertext.curfew.alarm

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

class WeekChangeTest {
    private val start = clock(0.hours)
    private val night = Night(LocalTime(7, 0), LocalTime(23, 0))
    private val week = WeekPlan(DayOfWeek.entries.associateWith { night })
    private val alarm = alarmWith(week)

    @Test
    fun `an earlier bedtime and an added day apply at once`() {
        val fiveDays = week.without(DayOfWeek.SATURDAY).without(DayOfWeek.SUNDAY)
        val stricter = week.with(DayOfWeek.MONDAY, night.copy(bedtime = LocalTime(22, 0)))

        val saved = alarmWith(fiveDays).saving(stricter, start)

        assertEquals(stricter, saved.schedule.week)
        assertEquals(stricter, saved.lock)
        assertNull(saved.pending)
    }

    @Test
    fun `later times, a removed bedtime and a day off leave everything as it was for a day`() {
        val looser =
            listOf(
                week.with(DayOfWeek.MONDAY, night.copy(bedtime = LocalTime(23, 15))),
                week.with(DayOfWeek.MONDAY, night.copy(bedtime = LocalTime(1, 0))),
                week.with(DayOfWeek.MONDAY, night.copy(wake = LocalTime(7, 15))),
                week.with(DayOfWeek.MONDAY, night.copy(bedtime = null)),
                week.without(DayOfWeek.MONDAY),
            )

        looser.forEach {
            val saved = alarm.saving(it, start)
            assertEquals(week, saved.schedule.week)
            assertEquals(week, saved.lock)
            assertEquals(saved, saved.readOn(clock(23.hours)).copy(pending = saved.pending))
            val started = saved.readOn(clock(24.hours))
            assertEquals(it, started.schedule.week)
            assertNull(started.pending)
        }
    }

    @Test
    fun `an earlier alarm rings at once while its night keeps its old end`() {
        val earlier = week.with(DayOfWeek.MONDAY, night.copy(wake = LocalTime(5, 0)))

        val saved = alarm.saving(earlier, start)

        assertEquals(earlier, saved.schedule.week)
        assertEquals(week, saved.lock)
        assertEquals(week, saved.sharedWeek)
        assertEquals(setOf(Loosening.EARLIER_END), alarm.changedTo(earlier).loosenings)
        assertEquals(earlier, saved.readOn(clock(24.hours)).lock)
    }

    @Test
    fun `a mixed change tightens now and loosens later`() {
        val proposed =
            week
                .with(DayOfWeek.MONDAY, Night(LocalTime(8, 0), LocalTime(22, 0)))
                .with(DayOfWeek.TUESDAY, Night(LocalTime(6, 0), LocalTime(0, 30)))

        val saved = alarm.saving(proposed, start)

        val monday = Night(LocalTime(7, 0), LocalTime(22, 0))
        val tuesday = Night(LocalTime(6, 0), LocalTime(23, 0))
        assertEquals(week.with(DayOfWeek.MONDAY, monday).with(DayOfWeek.TUESDAY, tuesday), saved.schedule.week)
        assertEquals(week.with(DayOfWeek.MONDAY, monday), saved.lock)
        assertEquals(proposed, saved.pending?.week)
    }

    @Test
    fun `moving to another part of the day never blocks the hours between the two nights`() {
        val dayShift = week
        val nightShift = week.with(DayOfWeek.MONDAY, Night(LocalTime(20, 0), LocalTime(14, 0)))

        val toNights = alarm.saving(nightShift, start)
        assertEquals(dayShift, toNights.schedule.week)
        assertEquals(dayShift, toNights.lock)

        val toDays = alarmWith(nightShift).saving(dayShift, start)
        assertEquals(dayShift, toDays.schedule.week)
        assertEquals(nightShift, toDays.lock)
    }

    @Test
    fun `tightening a waiting week keeps its end and loosening it waits again`() {
        val waiting = alarm.saving(week.with(DayOfWeek.MONDAY, night.copy(wake = LocalTime(9, 0))), start)
        val tighter = week.with(DayOfWeek.MONDAY, night.copy(wake = LocalTime(8, 0)))
        val looser = waiting.editableWeek!!.without(DayOfWeek.FRIDAY)
        val later = clock(20.hours)

        assertEquals(start.afterWait(), waiting.saving(tighter, later).pending?.end)
        assertEquals(later.afterWait(), waiting.saving(looser, later).pending?.end)
        assertEquals(alarm, waiting.saving(week, later))
    }

    @Test
    fun `turning the alarm off, editing and turning it on again keeps every limit`() {
        val looser = week.without(DayOfWeek.MONDAY)
        val off = alarm.turnedOff(start)
        assertEquals(week, off.lock)
        assertNull(off.sharedWeek)

        val edited = off.saving(looser, clock(1.hours))
        val on = edited.turnedOn(clock(2.hours))

        assertEquals(week, edited.lock)
        assertEquals(week, on.schedule.week)
        assertEquals(week, on.lock)
        assertEquals(looser, on.pending?.week)
        assertEquals(start.afterWait(), on.pending?.end)
        assertEquals(alarm, off.turnedOn(clock(1.hours)))
    }

    @Test
    fun `bedtimes stop a day after the alarm is turned off and then edits apply at once`() {
        val off = alarm.turnedOff(start).readOn(clock(24.hours))
        val looser = week.without(DayOfWeek.MONDAY)

        assertNull(off.lock)
        assertEquals(off, off.turnedOff(clock(25.hours)))
        val edited = off.saving(looser, clock(25.hours))
        assertEquals(looser, edited.schedule.week)
        assertNull(edited.pending)
    }

    @Test
    fun `changing the date does not end a wait, even after a restart`() {
        val saved = alarm.saving(week.without(DayOfWeek.MONDAY), start)
        val dateMoved = start.copy(now = start.now + 3.days)

        val settled = saved.readOn(dateMoved)
        assertEquals(week, settled.schedule.week)
        assertEquals(dateMoved.now + 24.hours, settled.pending?.end?.at)

        val restarted = DeviceClock(dateMoved.now + 1.hours, 0, "boot-2")
        assertEquals(
            restarted.now + 23.hours,
            settled
                .readOn(restarted)
                .pending
                ?.end
                ?.at,
        )
        // A date set back must not hold the week for longer than one wait.
        val dateLost = DeviceClock(start.now - 300.days, 0, "boot-3")
        assertEquals(
            dateLost.now + 24.hours,
            settled
                .readOn(dateLost)
                .pending
                ?.end
                ?.at,
        )
    }

    @Test
    fun `a week from another device applies at once and keeps the days waiting here`() {
        val waiting = alarm.saving(week.without(DayOfWeek.MONDAY), start)
        val friday = night.copy(wake = LocalTime(8, 0))

        val adopted = waiting.adopting(week.with(DayOfWeek.FRIDAY, friday))

        assertEquals(week.with(DayOfWeek.FRIDAY, friday), adopted.schedule.week)
        assertEquals(week.with(DayOfWeek.FRIDAY, friday), adopted.lock)
        assertEquals(week.with(DayOfWeek.FRIDAY, friday).without(DayOfWeek.MONDAY), adopted.pending?.week)
        assertNull(alarm.adopting(week.without(DayOfWeek.MONDAY)).pending)
    }

    @Test
    fun `a week from another device leaves an earlier alarm here alone`() {
        val earlier = week.with(DayOfWeek.MONDAY, night.copy(wake = LocalTime(5, 0)))
        val waiting = alarm.saving(earlier, start)
        val friday = night.copy(bedtime = LocalTime(22, 0))

        val adopted = waiting.adopting(waiting.sharedWeek!!.with(DayOfWeek.FRIDAY, friday))

        assertEquals(earlier.with(DayOfWeek.FRIDAY, friday), adopted.schedule.week)
        assertEquals(week.with(DayOfWeek.FRIDAY, friday), adopted.lock)
    }

    private fun clock(after: Duration) = DeviceClock(Instant.parse("2026-10-19T13:00:00Z") + after, after.inWholeMilliseconds, "boot-1")

    private fun SavedSunriseAlarm.saving(
        proposed: WeekPlan,
        clock: DeviceClock,
    ): SavedSunriseAlarm {
        val change = changedTo(proposed)
        return copy(schedule = schedule.withWeek(change.week), pending = pendingAfter(change, proposed, clock))
    }

    private fun SavedSunriseAlarm.turnedOff(clock: DeviceClock) =
        copy(schedule = schedule.copy(enabled = false), pending = pendingAfterTurningOff(clock))

    private fun SavedSunriseAlarm.turnedOn(clock: DeviceClock): SavedSunriseAlarm {
        val proposed = requireNotNull(editableWeek)
        val change = changedTo(proposed, enabled = true)
        return copy(
            schedule = schedule.copy(enabled = true).withWeek(change.week),
            pending = pendingAfter(change, proposed, clock),
        )
    }

    private fun alarmWith(week: WeekPlan): SavedSunriseAlarm =
        SavedSunriseAlarm(
            SunriseSchedule("alarm-1", week.usualWake, null, week.days, enabled = true, times = week.times),
            occurrence = null,
        )
}
