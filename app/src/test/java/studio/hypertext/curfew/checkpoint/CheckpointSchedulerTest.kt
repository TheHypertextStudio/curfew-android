package studio.hypertext.curfew.checkpoint

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Pins next-firing computation for fixed, window, and interval schedules, weekday filtering, and daylight-saving gaps.
 */
class CheckpointSchedulerTest {
    private val zone = ZoneId.of("America/Los_Angeles")
    private val scheduler = CheckpointScheduler()
    private val rating = CheckpointQuestion.Rating(id = "day", prompt = "How is your day going?", scaleMax = 5)

    private fun definition(
        schedule: CheckpointSchedule,
        weekdays: Set<DayOfWeek> = DayOfWeek.values().toSet(),
        id: String = "afternoon",
    ) = CheckpointDefinition(
        id = id,
        name = "Afternoon checkpoint",
        questions = listOf(rating),
        schedule = schedule,
        weekdays = weekdays,
    )

    private fun at(
        date: String,
        time: String,
    ) = ZonedDateTime.of(LocalDate.parse(date), LocalTime.parse(time), zone).toInstant()

    @Test
    fun fixedScheduleFiresLaterTheSameDay() {
        val next =
            scheduler.next(definition(CheckpointSchedule.Fixed(LocalTime.of(15, 0))), at("2026-11-30", "09:00"), zone)
        assertEquals(at("2026-11-30", "15:00"), next)
    }

    @Test
    fun fixedScheduleRollsToTomorrowOnceTodayHasPassed() {
        val next =
            scheduler.next(definition(CheckpointSchedule.Fixed(LocalTime.of(15, 0))), at("2026-11-30", "15:00"), zone)
        assertEquals(at("2026-12-01", "15:00"), next)
    }

    @Test
    fun fixedScheduleSkipsDaysOutsideTheSelectedWeekdays() {
        val next =
            scheduler.next(
                definition(CheckpointSchedule.Fixed(LocalTime.of(15, 0)), weekdays = setOf(DayOfWeek.WEDNESDAY)),
                at("2026-11-30", "09:00"),
                zone,
            )
        assertEquals(at("2026-12-02", "15:00"), next)
    }

    @Test
    fun windowScheduleLandsInsideTheWindow() {
        val window = CheckpointSchedule.Window(LocalTime.of(14, 0), LocalTime.of(16, 0))
        val next = scheduler.next(definition(window), at("2026-11-30", "09:00"), zone)
        assertNotNull(next)
        val local = next!!.atZone(zone).toLocalTime()
        assertTrue("fired at $local", !local.isBefore(LocalTime.of(14, 0)) && local.isBefore(LocalTime.of(16, 0)))
    }

    @Test
    fun windowScheduleIsStableAcrossRecomputation() {
        val window = CheckpointSchedule.Window(LocalTime.of(14, 0), LocalTime.of(16, 0))
        val first = scheduler.next(definition(window), at("2026-11-30", "09:00"), zone)
        val second = scheduler.next(definition(window), at("2026-11-30", "09:05"), zone)
        assertEquals(first, second)
    }

    @Test
    fun windowScheduleVariesAcrossDays() {
        val window = CheckpointSchedule.Window(LocalTime.of(14, 0), LocalTime.of(16, 0))
        val times =
            (0 until 10)
                .map { offset ->
                    scheduler
                        .next(
                            definition(window),
                            at("2026-11-30", "00:00").plus(Duration.ofDays(offset.toLong())),
                            zone,
                        )!!
                        .atZone(zone)
                        .toLocalTime()
                }.toSet()
        assertTrue("expected variety, got $times", times.size > 3)
    }

    @Test
    fun windowScheduleDiffersBetweenCheckpoints() {
        val window = CheckpointSchedule.Window(LocalTime.of(14, 0), LocalTime.of(16, 0))
        val a = scheduler.next(definition(window, id = "a"), at("2026-11-30", "09:00"), zone)
        val b = scheduler.next(definition(window, id = "b"), at("2026-11-30", "09:00"), zone)
        assertTrue(a != b)
    }

    @Test
    fun intervalScheduleFiresOnTheNextSlot() {
        val interval =
            CheckpointSchedule.Interval(
                from = LocalTime.of(9, 0),
                until = LocalTime.of(18, 0),
                every = Duration.ofHours(3),
            )
        val next = scheduler.next(definition(interval), at("2026-11-30", "10:00"), zone)
        assertEquals(at("2026-11-30", "12:00"), next)
    }

    @Test
    fun intervalScheduleIncludesTheUntilBoundary() {
        val interval = CheckpointSchedule.Interval(LocalTime.of(9, 0), LocalTime.of(18, 0), Duration.ofHours(3))
        val next = scheduler.next(definition(interval), at("2026-11-30", "17:00"), zone)
        assertEquals(at("2026-11-30", "18:00"), next)
    }

    @Test
    fun intervalScheduleRollsToTomorrowMorning() {
        val interval = CheckpointSchedule.Interval(LocalTime.of(9, 0), LocalTime.of(18, 0), Duration.ofHours(3))
        val next = scheduler.next(definition(interval), at("2026-11-30", "18:00"), zone)
        assertEquals(at("2026-12-01", "09:00"), next)
    }

    @Test
    fun intervalUpToMidnightAndTwelveHoursTerminatesCleanly() {
        val interval = CheckpointSchedule.Interval(LocalTime.of(0, 0), LocalTime.of(23, 59), Duration.ofHours(12))
        val next = scheduler.next(definition(interval), at("2026-11-30", "12:00"), zone)
        assertEquals(at("2026-12-01", "00:00"), next)
    }

    @Test
    fun disabledCheckpointNeverFires() {
        val disabled = definition(CheckpointSchedule.Fixed(LocalTime.of(15, 0))).copy(enabled = false)
        assertNull(scheduler.next(disabled, at("2026-11-30", "09:00"), zone))
    }

    @Test
    fun springForwardGapResolvesToTheFirstValidInstant() {
        val next =
            scheduler.next(
                definition(CheckpointSchedule.Fixed(LocalTime.of(2, 30))),
                at("2027-03-14", "00:00"),
                zone,
            )
        assertEquals(at("2027-03-14", "03:00"), next)
    }
}
