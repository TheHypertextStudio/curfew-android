package studio.hypertext.curfew.alarm

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Covers moving one end of a night in steps, as dragging a bar does. */
class NightMoveTest {
    private val night = Night(wake = LocalTime(7, 0), bedtime = LocalTime(23, 0))

    /** An end lands on the nearest quarter hour and the other end stays. */
    @Test
    fun anEndLandsOnTheNearestStep() {
        assertEquals(night.copy(wake = LocalTime(7, 30)), night.movedTo(NightEnd.WAKE, 24 * 60 + 7 * 60 + 25f))
        assertEquals(night.copy(bedtime = LocalTime(22, 15)), night.movedTo(NightEnd.BEDTIME, 22 * 60 + 20f))
    }

    /** A bedtime dragged past midnight belongs to the alarm's own morning. */
    @Test
    fun bedtimeCrossesMidnight() {
        val late = night.movedTo(NightEnd.BEDTIME, 25 * 60f)

        assertEquals(LocalTime(1, 0), late.bedtime)
        assertEquals(25 * 60, late.minuteOf(NightEnd.BEDTIME))
        assertEquals(night, late.movedTo(NightEnd.BEDTIME, 23 * 60f))
    }

    /** Neither end passes the other. */
    @Test
    fun aNightNeverTurnsInsideOut() {
        assertEquals(LocalTime(6, 30), night.movedTo(NightEnd.BEDTIME, 40 * 60f).bedtime)

        val afterMidnight = Night(wake = LocalTime(7, 0), bedtime = LocalTime(2, 0))
        assertEquals(LocalTime(2, 30), afterMidnight.movedTo(NightEnd.WAKE, 0f).wake)
    }

    /** The alarm stays on its own morning, and a night stays short of a whole day. */
    @Test
    fun theAlarmStaysOnItsMorning() {
        assertEquals(LocalTime(0, 0), night.movedTo(NightEnd.WAKE, 0f).wake)
        assertEquals(LocalTime(17, 0), night.movedTo(NightEnd.WAKE, 100 * 60f).wake)
        assertEquals(LocalTime(13, 0), night.movedTo(NightEnd.BEDTIME, 0f).bedtime)
        assertEquals(LocalTime(23, 45), Night(LocalTime(7, 0)).movedTo(NightEnd.WAKE, 100 * 60f).wake)
    }

    /** A time chosen to the minute, outside what a drag allows, is not changed by moving the other way. */
    @Test
    fun anExactShortNightIsKept() {
        val short = Night(wake = LocalTime(7, 0), bedtime = LocalTime(6, 50))

        assertEquals(short, short.movedTo(NightEnd.BEDTIME, 40 * 60f))
        assertEquals(short, short.movedTo(NightEnd.WAKE, 0f))
    }

    /** One step always changes a time that is between two steps. */
    @Test
    fun aStepMovesATimeBetweenSteps() {
        val uneven = Night(wake = LocalTime(7, 10))

        assertEquals(LocalTime(7, 30), uneven.movedBy(NightEnd.WAKE, 1).wake)
        assertEquals(LocalTime(7, 0), uneven.movedBy(NightEnd.WAKE, -1).wake)
    }

    /** Moving the bedtime of a night without one does nothing. */
    @Test
    fun aMissingBedtimeStaysMissing() {
        val alarmOnly = Night(LocalTime(7, 0))

        assertNull(alarmOnly.minuteOf(NightEnd.BEDTIME))
        assertEquals(alarmOnly, alarmOnly.movedTo(NightEnd.BEDTIME, 23 * 60f))
    }

    /** A widened axis covers both clocks. */
    @Test
    fun axisIncludesBothClocks() {
        assertEquals(WeekAxis(18 * 60, 34 * 60), WeekAxis(20 * 60, 34 * 60).including(WeekAxis(18 * 60, 32 * 60)))
    }

    /** A weekly draft takes a changed week, and a one-time draft has none. */
    @Test
    fun aDraftTakesAChangedWeek() {
        val week = WeekPlan.NEW.with(DayOfWeek.FRIDAY, night.copy(wake = LocalTime(6, 15))).without(DayOfWeek.SUNDAY)
        val draft = AlarmSetupDraft("draft", LocalTime(7, 0), null, DayOfWeek.entries.toSet())

        assertEquals(week, draft.with(week).plan)
        assertNull(AlarmSetupDraft("once", LocalTime(7, 0), LocalDate(2026, 10, 21), emptySet()).plan)
    }
}
