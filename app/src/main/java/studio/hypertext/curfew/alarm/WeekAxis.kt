package studio.hypertext.curfew.alarm
import kotlinx.datetime.LocalTime

/** Minutes in one day on the clock a night is drawn against. */
internal const val MINUTES_PER_DAY = 24 * 60
private const val EARLIEST_EVENING = 20 * 60
private const val LATEST_MORNING = MINUTES_PER_DAY + 8 * 60

/** Minutes from the midnight that starts the evening before an alarm to its [wake] time. */
internal fun wakeMinute(wake: LocalTime): Int = MINUTES_PER_DAY + wake.toSecondOfDay() / 60

/** Minutes from the same midnight to [bedtime], which is after it when it is earlier than [wake]. */
internal fun bedtimeMinute(
    bedtime: LocalTime,
    wake: LocalTime,
): Int = bedtime.toSecondOfDay() / 60 + if (bedtime < wake) MINUTES_PER_DAY else 0

/**
 * The shared clock the week's nights are drawn against, from evening to morning. It covers 8 PM to
 * 8 AM and widens by whole hours to fit earlier bedtimes and later alarms.
 *
 * @property start Minutes from the midnight before the evening to the top of the axis.
 * @property end Minutes from the same midnight to the bottom of the axis.
 */
data class WeekAxis(
    val start: Int,
    val end: Int,
) {
    /** Where [night]'s bedtime falls from 0 to 1, or null when it has none. */
    fun bedtimeFraction(night: Night): Float? = night.bedtime?.let { fraction(bedtimeMinute(it, night.wake)) }

    /** Where [night]'s alarm falls from 0 to 1. */
    fun wakeFraction(night: Night): Float = fraction(wakeMinute(night.wake))

    /** The axis that covers this one and [other], so a bar can be dragged past either edge. */
    fun including(other: WeekAxis): WeekAxis = WeekAxis(start = minOf(start, other.start), end = maxOf(end, other.end))

    private fun fraction(minute: Int): Float = (minute - start).toFloat() / (end - start)

    companion object {
        /** The axis that fits every night in [plan]. */
        fun of(plan: WeekPlan): WeekAxis {
            val bedtimes =
                plan.nights.values.mapNotNull { night -> night.bedtime?.let { bedtimeMinute(it, night.wake) } }
            val wakes = plan.nights.values.map { wakeMinute(it.wake) }
            val first = minOf(EARLIEST_EVENING, (bedtimes + wakes).min())
            val last = maxOf(LATEST_MORNING, wakes.max())
            return WeekAxis(start = first / 60 * 60, end = (last + 59) / 60 * 60)
        }
    }
}
