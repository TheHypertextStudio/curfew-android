package studio.hypertext.curfew.alarm

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZoneContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import kotlin.time.Instant

/** Covers schedules whose days have their own wake times and bedtimes. */
class WeeklyTimesTest {
    private val zone = TimeZoneContext.System.get("America/Los_Angeles")

    /** Weekdays at 7:00 with a later Saturday. */
    private val schedule =
        SunriseSchedule(
            id = "morning",
            wakeTime = LocalTime(7, 0),
            onceDate = null,
            weekdays = setOf(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY),
            enabled = true,
            times = WeeklyTimes(wakeTimes = mapOf(DayOfWeek.SATURDAY to LocalTime(9, 0))),
        )

    @Test
    fun `a day with its own wake time rings then`() {
        val afterFriday = Instant.parse("2026-10-23T14:00:00Z")

        assertEquals(Instant.parse("2026-10-24T16:00:00Z"), schedule.nextOccurrence(afterFriday, zone)?.startsAt)
    }

    @Test
    fun `a day without its own wake time uses the usual one`() {
        val thursday = Instant.parse("2026-10-22T20:00:00Z")

        assertEquals(Instant.parse("2026-10-23T14:00:00Z"), schedule.nextOccurrence(thursday, zone)?.startsAt)
    }

    @Test
    fun `a day that is off cannot keep its own times`() {
        assertThrows(IllegalArgumentException::class.java) {
            schedule.copy(times = WeeklyTimes(bedtimes = mapOf(DayOfWeek.SUNDAY to LocalTime(23, 0))))
        }
    }

    @Test
    fun `saved day times read back unchanged`() {
        val times = mapOf(DayOfWeek.MONDAY to LocalTime(22, 30), DayOfWeek.SATURDAY to LocalTime(0, 30))

        assertEquals(times, WeeklyTimes.decode(WeeklyTimes.encode(times)))
    }
}
