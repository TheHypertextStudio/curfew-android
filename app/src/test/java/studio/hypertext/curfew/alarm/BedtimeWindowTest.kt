package studio.hypertext.curfew.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Covers which night a saved week is in, or comes to next. */
class BedtimeWindowTest {
    private val zone = ZoneId.of("America/Los_Angeles")

    /** Friday wakes after a 22:30 bedtime. Saturday's bedtime is after midnight. */
    private val schedule =
        SunriseSchedule(
            id = "week",
            wakeTime = LocalTime.of(7, 0),
            onceDate = null,
            weekdays = setOf(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY),
            enabled = true,
            times =
                WeeklyTimes(
                    bedtimes =
                        mapOf(
                            DayOfWeek.FRIDAY to LocalTime.of(22, 30),
                            DayOfWeek.SATURDAY to LocalTime.of(0, 30),
                        ),
                ),
        )

    @Test
    fun `an evening bedtime starts the night before its alarm`() {
        val night = schedule.bedtimeWindow(Instant.parse("2026-10-22T20:00:00Z"), zone)

        assertEquals(LocalDate.of(2026, 10, 23), night?.morning)
        assertEquals(Instant.parse("2026-10-23T05:30:00Z"), night?.startsAt)
        assertEquals(Instant.parse("2026-10-23T14:00:00Z"), night?.endsAt)
    }

    @Test
    fun `a running night is returned until its alarm time`() {
        val during = Instant.parse("2026-10-23T09:00:00Z")

        assertTrue(during in requireNotNull(schedule.bedtimeWindow(during, zone)))
    }

    @Test
    fun `a bedtime after midnight starts on the morning's own date`() {
        val night = schedule.bedtimeWindow(Instant.parse("2026-10-23T14:00:00Z"), zone)

        assertEquals(Instant.parse("2026-10-24T07:30:00Z"), night?.startsAt)
    }

    @Test
    fun `a disabled schedule has no night`() {
        assertNull(schedule.copy(enabled = false).bedtimeWindow(Instant.parse("2026-10-22T20:00:00Z"), zone))
    }
}
