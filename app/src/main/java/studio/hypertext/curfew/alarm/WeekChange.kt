package studio.hypertext.curfew.alarm

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/** How long a later bedtime, a later alarm or a day off waits after it is saved. */
private val LOOSER_WEEK_WAIT = 24.hours

/**
 * A saved week that has not started yet.
 *
 * @property week The week the person saved.
 * @property startsAt When [week] replaces the one in use.
 */
data class PendingWeek(
    val week: WeekPlan,
    val startsAt: Instant,
)

/**
 * What saving a week does.
 *
 * @property week The week in use from now on.
 * @property pending The rest of the change, or null when all of it applies at once.
 */
data class WeekChange(
    val week: WeekPlan,
    val pending: PendingWeek?,
)

/** This schedule's week, or null for a one-night alarm. */
val SunriseSchedule.week: WeekPlan?
    get() = if (onceDate == null) WeekPlan.of(wakeTime, weekdays, times) else null

/** This schedule repeating with [week]'s days and times. Its check-in and switch stay as they are. */
fun SunriseSchedule.withWeek(week: WeekPlan): SunriseSchedule =
    copy(wakeTime = week.usualWake, onceDate = null, weekdays = week.days, times = week.times)

/** The week an edit starts from: the one waiting to start, or else the one in use. */
val SavedSunriseAlarm.editableWeek: WeekPlan?
    get() = pending?.week ?: schedule.week

/**
 * What saving [proposed] over this alarm does at [now]. Earlier times and added days apply at once.
 * Later times, removed bedtimes and days off wait 24 hours, so a limit cannot be lifted at the
 * moment it starts to matter. A change that only tightens a waiting week keeps that week's start,
 * because it adds nothing new to wait for. An alarm that is off has no limit to keep, so its week
 * changes at once.
 */
fun SavedSunriseAlarm.changedTo(
    proposed: WeekPlan,
    now: Instant,
): WeekChange {
    val current = schedule.week?.takeIf { schedule.enabled } ?: return WeekChange(proposed, null)
    if (!current.loosensTo(proposed)) return WeekChange(proposed, null)
    val waiting = pending?.takeUnless { it.week.loosensTo(proposed) }
    return WeekChange(
        week = current.strictestWith(proposed),
        pending = PendingWeek(proposed, waiting?.startsAt ?: (now + LOOSER_WEEK_WAIT)),
    )
}

/** This alarm at [now], with a waiting week in use once its time has come. */
fun SavedSunriseAlarm.startingDueWeek(now: Instant): SavedSunriseAlarm {
    val due = pending?.takeIf { it.startsAt <= now } ?: return this
    return copy(schedule = schedule.withWeek(due.week), pending = null)
}

/**
 * The waiting week after another device replaced [previous] with [replacement]. Days this phone
 * changed stay changed, and every other day follows [replacement].
 */
fun PendingWeek.movedOnto(
    previous: WeekPlan,
    replacement: WeekPlan,
): PendingWeek? {
    val nights =
        weekOf { day ->
            val changedHere = week.nights[day] != previous.nights[day]
            if (changedHere) week.nights[day] else replacement.nights[day]
        }
    if (nights.isEmpty() || nights == replacement.nights) return null
    return copy(week = WeekPlan(nights))
}

/** True when [next] has a later or missing bedtime, a later alarm or a day off that this week does not. */
private fun WeekPlan.loosensTo(next: WeekPlan): Boolean = strictestWith(next) != next

/** Every day that is on in either week, with the earlier of its bedtimes and the earlier of its alarms. */
private fun WeekPlan.strictestWith(other: WeekPlan): WeekPlan =
    WeekPlan(
        weekOf { day ->
            val mine = nights[day]
            val theirs = other.nights[day]
            if (mine != null && theirs != null) mine.strictestWith(theirs) else mine ?: theirs
        },
    )

private fun Night.strictestWith(other: Night): Night {
    val wakeAt = minOf(wakeMinute(wake), wakeMinute(other.wake))
    val bedtimeAt =
        listOfNotNull(
            bedtime?.let { bedtimeMinute(it, wake) },
            other.bedtime?.let { bedtimeMinute(it, other.wake) },
        ).minOrNull()
    // A night is at most a day long, so two that barely overlap cannot be joined.
    if (bedtimeAt != null && wakeAt - bedtimeAt > MINUTES_PER_DAY) return this
    return Night(wake = clockTime(wakeAt), bedtime = bedtimeAt?.let(::clockTime))
}

private fun clockTime(minute: Int): LocalTime = LocalTime.fromSecondOfDay(minute % MINUTES_PER_DAY * 60)

private fun weekOf(night: (DayOfWeek) -> Night?): Map<DayOfWeek, Night> =
    DayOfWeek.entries.mapNotNull { day -> night(day)?.let { day to it } }.toMap()
