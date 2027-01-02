package studio.hypertext.curfew.alarm
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/**
 * One scheduled night, from its bedtime to the alarm it ends at.
 *
 * @property morning The date of the alarm that ends the night. It names the night, so a night that
 * already started is not started again.
 */
data class BedtimeWindow(
    val morning: LocalDate,
    val startsAt: Instant,
    val endsAt: Instant,
) {
    /** True from bedtime until the alarm time. */
    operator fun contains(instant: Instant): Boolean = instant >= startsAt && instant < endsAt
}

/**
 * The last day [bedtimeWindow] looks at, counted from today. A week from today has the same weekday
 * as today, so the search meets every weekday again even when this morning's alarm has passed. The
 * search needs this end because a schedule with an alarm but no bedtime never has a night to find.
 */
private const val DAYS_SEARCHED = 8L

/**
 * The night that is running at [now], or else the next one to come. Returns null when the schedule
 * is off or has no bedtime. A bedtime earlier than the wake time falls after midnight, on the
 * morning's own date. Any other bedtime falls on the evening before.
 */
fun SunriseSchedule.bedtimeWindow(
    now: Instant,
    zone: TimeZone,
): BedtimeWindow? {
    if (!enabled) return null
    val today = now.toLocalDateTime(zone).date
    val resolver = WakeScheduleResolver()
    return (0L..DAYS_SEARCHED)
        .asSequence()
        .map { today.plus(it, DateTimeUnit.DAY) }
        .mapNotNull { morning ->
            val bedtime = times.bedtimes[morning.dayOfWeek] ?: return@mapNotNull null
            val wake = wakeTimeOn(morning.dayOfWeek)
            val evening = if (bedtime < wake) morning else morning.minus(1, DateTimeUnit.DAY)
            BedtimeWindow(
                morning,
                resolver.resolve(evening, bedtime, zone),
                resolver.resolve(morning, wake, zone),
            )
        }.firstOrNull { it.endsAt > now }
}
