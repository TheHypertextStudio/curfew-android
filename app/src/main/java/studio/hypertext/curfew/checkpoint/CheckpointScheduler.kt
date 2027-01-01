package studio.hypertext.curfew.checkpoint

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import studio.hypertext.curfew.alarm.WakeScheduleResolver
import kotlin.random.Random
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * Computes when a checkpoint next fires. It is pure and deterministic for a given definition and time, so it can be recomputed after a reboot or time-zone change. Wall-clock resolution goes through [resolver] to handle daylight-saving gaps.
 */
class CheckpointScheduler(
    private val resolver: WakeScheduleResolver = WakeScheduleResolver(),
) {
    /** The first firing strictly after [after], or null when the checkpoint is disabled. */
    fun next(
        definition: CheckpointDefinition,
        after: Instant,
        zone: TimeZone,
    ): Instant? {
        if (!definition.enabled) return null
        val firstDay = after.toLocalDateTime(zone).date
        // Seven days always contain every weekday, and the extra day covers a firing
        // that has already passed on the first day.
        for (offset in 0..SEARCH_DAYS) {
            val date = firstDay.plus(offset.toLong(), DateTimeUnit.DAY)
            if (date.dayOfWeek !in definition.weekdays) continue
            val firing =
                timesOn(definition, date)
                    .map { resolver.resolve(date, it, zone) }
                    .firstOrNull { it > after }
            if (firing != null) return firing
        }
        return null
    }

    private fun timesOn(
        definition: CheckpointDefinition,
        date: LocalDate,
    ): List<LocalTime> =
        when (val schedule = definition.schedule) {
            is CheckpointSchedule.Fixed -> listOf(schedule.time)
            is CheckpointSchedule.Window -> listOf(windowTime(definition.id, schedule, date))
            is CheckpointSchedule.Interval -> intervalTimes(schedule)
        }

    // Derived from the id and the date, not from a live random source: a reboot or a
    // time-zone change recomputes the schedule and must land on the same minute, or a
    // prompt the user already anticipated would move.
    private fun windowTime(
        id: String,
        window: CheckpointSchedule.Window,
        date: LocalDate,
    ): LocalTime {
        val minutes = (window.end.toSecondOfDay() - window.start.toSecondOfDay()) / 60
        val seed = id.hashCode().toLong() * SEED_MIX + date.toEpochDays()
        return LocalTime.fromSecondOfDay(window.start.toSecondOfDay() + Random(seed).nextInt(minutes) * 60)
    }

    // Integer minute-of-day iteration avoids LocalTime wraparound around midnight.
    private fun intervalTimes(interval: CheckpointSchedule.Interval): List<LocalTime> {
        val startMin = interval.from.hour * 60 + interval.from.minute
        val endMin = interval.until.hour * 60 + interval.until.minute
        val step = interval.every.inWholeMinutes.toInt()
        val times = mutableListOf<LocalTime>()
        var minute = startMin
        while (minute <= endMin) {
            times += LocalTime(minute / 60, minute % 60)
            minute += step
        }
        return times
    }

    private companion object {
        const val SEARCH_DAYS = 8
        const val SEED_MIX = 1_000_003L
    }
}
