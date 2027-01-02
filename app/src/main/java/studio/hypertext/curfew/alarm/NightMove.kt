package studio.hypertext.curfew.alarm

import kotlinx.datetime.LocalTime
import kotlin.math.roundToInt

/** How far one step moves a bedtime or an alarm, in minutes. */
const val NIGHT_STEP_MINUTES = 15

/** The shortest night a drag can leave, in minutes. A shorter one chosen exactly stays as it is. */
private const val SHORTEST_NIGHT = 30

/** The longest night a drag can make, in minutes, so a bedtime never passes the previous alarm time. */
private const val LONGEST_NIGHT = 18 * 60

/** The two times of a [Night] that can be moved. */
enum class NightEnd {
    BEDTIME,
    WAKE,
}

/** Minutes from the midnight before the evening to [end], or null when the night has no bedtime. */
fun Night.minuteOf(end: NightEnd): Int? =
    when (end) {
        NightEnd.BEDTIME -> bedtime?.let { bedtimeMinute(it, wake) }
        NightEnd.WAKE -> wakeMinute(wake)
    }

/**
 * This night with [end] at the step nearest to [minute], counted like [minuteOf]. The other end
 * stays where it is, and the night never turns inside out. A night without a bedtime keeps none.
 */
fun Night.movedTo(
    end: NightEnd,
    minute: Float,
): Night {
    val step = (minute / NIGHT_STEP_MINUTES).roundToInt() * NIGHT_STEP_MINUTES
    val wakeAt = wakeMinute(wake)
    val bedtimeAt = bedtime?.let { bedtimeMinute(it, wake) }
    val length = bedtimeAt?.let { wakeAt - it }
    val shortest = minOf(SHORTEST_NIGHT, length ?: SHORTEST_NIGHT)
    val longest = maxOf(LONGEST_NIGHT, length ?: LONGEST_NIGHT)
    return when (end) {
        NightEnd.BEDTIME -> {
            if (bedtimeAt == null) return this
            copy(bedtime = clockTime(step.coerceIn(wakeAt - longest, wakeAt - shortest)))
        }

        NightEnd.WAKE -> {
            // The alarm stays on its own morning.
            val lastStep = 2 * MINUTES_PER_DAY - NIGHT_STEP_MINUTES
            val earliest = maxOf(MINUTES_PER_DAY, bedtimeAt?.plus(shortest) ?: MINUTES_PER_DAY)
            val latest = maxOf(wakeAt, minOf(lastStep, bedtimeAt?.plus(longest) ?: lastStep))
            copy(wake = clockTime(step.coerceIn(earliest, latest)))
        }
    }
}

/** This night with [end] moved by [steps] steps, later when positive. */
fun Night.movedBy(
    end: NightEnd,
    steps: Int,
): Night = minuteOf(end)?.let { movedTo(end, (it + steps * NIGHT_STEP_MINUTES).toFloat()) } ?: this

private fun clockTime(minute: Int): LocalTime = LocalTime.fromSecondOfDay(minute.mod(MINUTES_PER_DAY) * 60)
