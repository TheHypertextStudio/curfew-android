package studio.hypertext.curfew.alarm

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZoneContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Instant

/** Covers which night a saved week is in, or comes to next. */
class BedtimeWindowTest {
    private val zone = TimeZoneContext.System.get("America/Los_Angeles")

    /** Friday wakes after a 22:30 bedtime. Saturday's bedtime is after midnight. */
    private val schedule =
        SunriseSchedule(
            id = "week",
            wakeTime = LocalTime(7, 0),
            onceDate = null,
            weekdays = setOf(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY),
            enabled = true,
            times =
                WeeklyTimes(
                    bedtimes =
                        mapOf(
                            DayOfWeek.FRIDAY to LocalTime(22, 30),
                            DayOfWeek.SATURDAY to LocalTime(0, 30),
                        ),
                ),
        )

    @Test
    fun `an evening bedtime starts the night before its alarm`() {
        val night = schedule.bedtimeWindow(Instant.parse("2026-10-22T20:00:00Z"), zone)

        assertEquals(LocalDate(2026, 10, 23), night?.morning)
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

    /** The time limit stops a search that never ends. The scheduler runs this search on every save. */
    @Test(timeout = 5_000)
    fun `an alarm with no bedtime has no night`() {
        val alarmOnly = schedule.copy(times = WeeklyTimes.NONE)

        assertNull(alarmOnly.bedtimeWindow(Instant.parse("2026-10-22T20:00:00Z"), zone))
    }

    @Test
    fun `a weekly bedtime comes round again once its alarm has passed`() {
        val fridayOnly =
            schedule.copy(
                weekdays = setOf(DayOfWeek.FRIDAY),
                times = WeeklyTimes(bedtimes = mapOf(DayOfWeek.FRIDAY to LocalTime(22, 30))),
            )

        val night = fridayOnly.bedtimeWindow(Instant.parse("2026-10-23T14:00:00Z"), zone)

        assertEquals(LocalDate(2026, 10, 30), night?.morning)
    }
}
