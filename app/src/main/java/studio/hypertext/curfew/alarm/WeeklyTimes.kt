package studio.hypertext.curfew.alarm
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime

/**
 * The times that differ from day to day in a repeating schedule. Every day is keyed by the morning
 * it wakes into, so Saturday's bedtime is the night before Saturday's alarm.
 *
 * @property wakeTimes Days whose alarm differs from the schedule's usual wake time.
 * @property bedtimes Days that have a scheduled bedtime. A day without one starts none.
 */
data class WeeklyTimes(
    val wakeTimes: Map<DayOfWeek, LocalTime> = emptyMap(),
    val bedtimes: Map<DayOfWeek, LocalTime> = emptyMap(),
) {
    /** True when every listed day is one of [days], so no time is stored for a day that is off. */
    fun coversOnly(days: Set<DayOfWeek>): Boolean = days.containsAll(wakeTimes.keys) && days.containsAll(bedtimes.keys)

    companion object {
        /** A schedule with the same wake time every day and no scheduled bedtime. */
        val NONE = WeeklyTimes()

        /** Restores times written by [encode]. Throws when an entry is not `DAY=HH:mm`. */
        fun decode(entries: Set<String>): Map<DayOfWeek, LocalTime> =
            entries.associate { entry ->
                val (day, time) = entry.split("=", limit = 2)
                DayOfWeek.valueOf(day) to LocalTime.parse(time)
            }

        /** Writes times as stable `DAY=HH:mm` entries. Saved alarms depend on this format. */
        fun encode(times: Map<DayOfWeek, LocalTime>): Set<String> =
            times.map { (day, time) -> "${day.name}=$time" }.toSet()
    }
}
