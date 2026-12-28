package studio.hypertext.curfew.checkpoint

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

/**
 * Pins next-firing computation for fixed, window, and interval schedules, weekday filtering, and daylight-saving gaps.
 */
class CheckpointSchedulerTest {
    private val zone = TimeZoneContext.System.get("America/Los_Angeles")
    private val scheduler = CheckpointScheduler()
    private val rating = CheckpointQuestion.Rating(id = "day", prompt = "How is your day going?", scaleMax = 5)

    private fun definition(
        schedule: CheckpointSchedule,
        weekdays: Set<DayOfWeek> = DayOfWeek.entries.toSet(),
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
    ) = LocalDate.parse(date).atTime(LocalTime.parse(time)).toInstant(zone, TransitionHandler.USE_OFFSET_BEFORE)

    @Test
    fun fixedScheduleFiresLaterTheSameDay() {
        val next =
            scheduler.next(definition(CheckpointSchedule.Fixed(LocalTime(15, 0))), at("2026-11-30", "09:00"), zone)
        assertEquals(at("2026-11-30", "15:00"), next)
    }

    @Test
    fun fixedScheduleRollsToTomorrowOnceTodayHasPassed() {
        val next =
            scheduler.next(definition(CheckpointSchedule.Fixed(LocalTime(15, 0))), at("2026-11-30", "15:00"), zone)
        assertEquals(at("2026-12-01", "15:00"), next)
    }

    @Test
    fun fixedScheduleSkipsDaysOutsideTheSelectedWeekdays() {
        val next =
            scheduler.next(
                definition(CheckpointSchedule.Fixed(LocalTime(15, 0)), weekdays = setOf(DayOfWeek.WEDNESDAY)),
                at("2026-11-30", "09:00"),
                zone,
            )
        assertEquals(at("2026-12-02", "15:00"), next)
    }

    @Test
    fun windowScheduleLandsInsideTheWindow() {
        val window = CheckpointSchedule.Window(LocalTime(14, 0), LocalTime(16, 0))
        val next = scheduler.next(definition(window), at("2026-11-30", "09:00"), zone)
        assertNotNull(next)
        val local = next!!.toLocalDateTime(zone).time
        assertTrue("fired at $local", local >= LocalTime(14, 0) && local < LocalTime(16, 0))
    }

    @Test
    fun windowScheduleIsStableAcrossRecomputation() {
        val window = CheckpointSchedule.Window(LocalTime(14, 0), LocalTime(16, 0))
        val first = scheduler.next(definition(window), at("2026-11-30", "09:00"), zone)
        val second = scheduler.next(definition(window), at("2026-11-30", "09:05"), zone)
        assertEquals(first, second)
    }

    @Test
    fun windowScheduleVariesAcrossDays() {
        val window = CheckpointSchedule.Window(LocalTime(14, 0), LocalTime(16, 0))
        val times =
            (0 until 10)
                .map { offset ->
                    scheduler
                        .next(
                            definition(window),
                            at("2026-11-30", "00:00").plus((offset.toLong()).days),
                            zone,
                        )!!
                        .toLocalDateTime(zone)
                        .time
                }.toSet()
        assertTrue("expected variety, got $times", times.size > 3)
    }

    @Test
    fun windowScheduleDiffersBetweenCheckpoints() {
        val window = CheckpointSchedule.Window(LocalTime(14, 0), LocalTime(16, 0))
        val a = scheduler.next(definition(window, id = "a"), at("2026-11-30", "09:00"), zone)
        val b = scheduler.next(definition(window, id = "b"), at("2026-11-30", "09:00"), zone)
        assertTrue(a != b)
    }

    @Test
    fun intervalScheduleFiresOnTheNextSlot() {
        val interval =
            CheckpointSchedule.Interval(
                from = LocalTime(9, 0),
                until = LocalTime(18, 0),
                every = 3.hours,
            )
        val next = scheduler.next(definition(interval), at("2026-11-30", "10:00"), zone)
        assertEquals(at("2026-11-30", "12:00"), next)
    }

    @Test
    fun intervalScheduleIncludesTheUntilBoundary() {
        val interval = CheckpointSchedule.Interval(LocalTime(9, 0), LocalTime(18, 0), 3.hours)
        val next = scheduler.next(definition(interval), at("2026-11-30", "17:00"), zone)
        assertEquals(at("2026-11-30", "18:00"), next)
    }

    @Test
    fun intervalScheduleRollsToTomorrowMorning() {
        val interval = CheckpointSchedule.Interval(LocalTime(9, 0), LocalTime(18, 0), 3.hours)
        val next = scheduler.next(definition(interval), at("2026-11-30", "18:00"), zone)
        assertEquals(at("2026-12-01", "09:00"), next)
    }

    @Test
    fun intervalUpToMidnightAndTwelveHoursTerminatesCleanly() {
        val interval = CheckpointSchedule.Interval(LocalTime(0, 0), LocalTime(23, 59), 12.hours)
        val next = scheduler.next(definition(interval), at("2026-11-30", "12:00"), zone)
        assertEquals(at("2026-12-01", "00:00"), next)
    }

    @Test
    fun disabledCheckpointNeverFires() {
        val disabled = definition(CheckpointSchedule.Fixed(LocalTime(15, 0))).copy(enabled = false)
        assertNull(scheduler.next(disabled, at("2026-11-30", "09:00"), zone))
    }

    @Test
    fun springForwardGapResolvesToTheFirstValidInstant() {
        val next =
            scheduler.next(
                definition(CheckpointSchedule.Fixed(LocalTime(2, 30))),
                at("2027-03-14", "00:00"),
                zone,
            )
        assertEquals(at("2027-03-14", "03:00"), next)
    }
}
