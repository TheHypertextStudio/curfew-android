package studio.hypertext.curfew.alarm

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime

/**
 * A saved week that has not started yet.
 *
 * @property week The week the person saved.
 * @property lock The nights that keep blocking until [end], or null when none do. They can end
 * later than the alarm that already rings, or go on after the alarm is turned off.
 * @property end When [week] starts and [lock] stops.
 */
data class PendingWeek(
    val week: WeekPlan,
    val lock: WeekPlan?,
    val end: WaitEnd,
)

/** A way in which a saved week is looser than the one in use. */
enum class Loosening {
    /** An alarm that rings later, or not at all. */
    LATER_ALARM,

    /** A bedtime that starts later, or not at all. */
    LATER_BEDTIME,

    /** A bedtime that ends earlier because its alarm moved earlier. */
    EARLIER_END,
}

/** Whether a change waits, and whether it starts a wait or joins the one that is running. */
enum class ChangeWait {
    NONE,
    RUNNING,
    NEW,
}

/**
 * What saving a week does.
 *
 * @property week The week whose alarms ring from now on.
 * @property lock The nights that block until the wait is over, or null when none do.
 * @property loosenings What the change loosens, which is why it waits.
 */
data class WeekChange(
    val week: WeekPlan,
    val lock: WeekPlan?,
    val wait: ChangeWait,
    val loosenings: Set<Loosening>,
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

/** The nights that block now, or null when none do. */
val SavedSunriseAlarm.lock: WeekPlan?
    get() = if (pending != null) pending.lock else schedule.week?.takeIf { schedule.enabled }?.bedtimesOnly()

/** The schedule whose bedtimes block now, or null when none do. */
val SavedSunriseAlarm.lockSchedule: SunriseSchedule?
    get() = lock?.let { schedule.copy(enabled = true).withWeek(it) }

/**
 * The week as other devices should see it, or null while no repeating alarm is on. An alarm that already rings earlier still shows the end
 * of its night, so an account's other devices cannot shorten a night before its wait is over.
 */
val SavedSunriseAlarm.sharedWeek: WeekPlan?
    get() =
        schedule.takeIf { it.enabled }?.week?.let { week ->
            WeekPlan(week.nights.mapValues { (day, night) -> night.longestWith(lock?.nights?.get(day)) })
        }

/**
 * What saving [proposed] does, with the alarm switch left at [enabled]. Anything that loosens a
 * night waits, so a limit cannot be lifted at the moment it starts to matter, and the rest applies
 * at once. A change that only tightens a waiting week joins its wait, because it adds nothing new
 * to wait for. An alarm that has been off for the whole wait has no limit left to keep.
 */
fun SavedSunriseAlarm.changedTo(
    proposed: WeekPlan,
    enabled: Boolean = schedule.enabled,
): WeekChange {
    val current = schedule.week
    val loosened =
        if (current == null || (!schedule.enabled && pending == null)) {
            emptySet()
        } else {
            looseningsBetween(current, lock, proposed)
        }
    if (!enabled && pending != null) {
        val reference = current?.strictestWith(proposed) ?: proposed
        return WeekChange(reference, pending.lock, ChangeWait.RUNNING, loosened.kinds())
    }
    if (current == null || loosened.isEmpty()) {
        return WeekChange(proposed, proposed.bedtimesOnly(), ChangeWait.NONE, emptySet())
    }
    val addsToWaiting =
        pending == null || loosened.any { it in looseningsBetween(pending.week, pending.week.bedtimesOnly(), proposed) }
    val week = current.strictestWith(proposed)
    return WeekChange(
        week = week,
        lock = longestOf(lock, week.bedtimesOnly()),
        wait = if (addsToWaiting) ChangeWait.NEW else ChangeWait.RUNNING,
        loosenings = loosened.kinds(),
    )
}

/** The waiting week that [change] to [proposed] leaves behind at [clock], or null when nothing waits. */
fun SavedSunriseAlarm.pendingAfter(
    change: WeekChange,
    proposed: WeekPlan,
    clock: DeviceClock,
): PendingWeek? {
    val end =
        when (change.wait) {
            ChangeWait.NONE -> return null
            ChangeWait.RUNNING -> pending?.end ?: clock.afterWait()
            ChangeWait.NEW -> clock.afterWait()
        }
    return PendingWeek(proposed, change.lock, end)
}

/**
 * What waits after the alarm is turned off at [clock]: its bedtimes go on for the whole wait, and
 * turning it on again before then brings back the same limits.
 */
fun SavedSunriseAlarm.pendingAfterTurningOff(clock: DeviceClock): PendingWeek? {
    if (!schedule.enabled) return pending
    return editableWeek?.let { PendingWeek(it, lock, clock.afterWait()) }
}

/** This alarm at [clock], with its wait checked against the clock and a week that is due in use. */
fun SavedSunriseAlarm.readOn(clock: DeviceClock): SavedSunriseAlarm {
    val waiting = pending ?: return this
    if (waiting.end.isOver(clock)) return copy(schedule = schedule.withWeek(waiting.week), pending = null)
    return copy(pending = waiting.copy(end = waiting.end.readOn(clock)))
}

/**
 * This alarm after another device set [shared]. Days the other device left alone keep what rings,
 * blocks and waits here. Days it changed follow it at once, because the change waited there.
 */
fun SavedSunriseAlarm.adopting(shared: WeekPlan): SavedSunriseAlarm {
    val current = schedule.week ?: return copy(schedule = schedule.withWeek(shared), pending = null)
    val before = (sharedWeek ?: current).nights

    fun adopted(own: WeekPlan?): Map<DayOfWeek, Night> =
        weekOf { day -> if (shared.nights[day] == before[day]) own?.nights?.get(day) else shared.nights[day] }

    val week = WeekPlan(adopted(current).ifEmpty { shared.nights })
    val waiting = pending ?: return copy(schedule = schedule.withWeek(week))
    val later =
        weekOf { day ->
            val waits = waiting.week.nights[day] != current.nights[day]
            (if (waits) waiting.week else week).nights[day]
        }
    val lock = adopted(waiting.lock).filterValues { it.bedtime != null }.toWeek()
    val next = later.toWeek() ?: week
    val settled = schedule.enabled && next == week && lock == week.bedtimesOnly()
    return copy(
        schedule = schedule.withWeek(week),
        pending = if (settled) null else waiting.copy(week = next, lock = lock),
    )
}

private fun looseningsBetween(
    alarms: WeekPlan,
    lock: WeekPlan?,
    next: WeekPlan,
): Set<Pair<DayOfWeek, Loosening>> =
    buildSet {
        alarms.nights.forEach { (day, night) ->
            val wake = next.nights[day]?.wake
            if (wake == null || wake > night.wake) add(day to Loosening.LATER_ALARM)
        }
        lock?.nights.orEmpty().forEach { (day, night) ->
            val other = next.nights[day]?.takeIf { it.bedtime != null }
            if (other == null || other.startMinute() > night.startMinute()) add(day to Loosening.LATER_BEDTIME)
            if (other != null && other.wake < night.wake) add(day to Loosening.EARLIER_END)
        }
    }

private fun Set<Pair<DayOfWeek, Loosening>>.kinds(): Set<Loosening> = map { it.second }.toSet()

private fun WeekPlan.bedtimesOnly(): WeekPlan? = nights.filterValues { it.bedtime != null }.toWeek()

private fun Map<DayOfWeek, Night>.toWeek(): WeekPlan? = if (isEmpty()) null else WeekPlan(this)

private fun weekOf(night: (DayOfWeek) -> Night?): Map<DayOfWeek, Night> =
    DayOfWeek.entries.mapNotNull { day -> night(day)?.let { day to it } }.toMap()

/** Every day that is on in either week, with the earlier of its bedtimes and the earlier of its alarms. */
private fun WeekPlan.strictestWith(other: WeekPlan): WeekPlan =
    WeekPlan(
        weekOf { day ->
            val mine = nights[day]
            val theirs = other.nights[day]
            if (mine != null && theirs != null) mine.strictestWith(theirs) else mine ?: theirs
        },
    )

/** Every night in either lock, from the earlier bedtime to the later end. */
private fun longestOf(
    first: WeekPlan?,
    second: WeekPlan?,
): WeekPlan? = weekOf { day -> first?.nights?.get(day)?.longestWith(second?.nights?.get(day)) ?: second?.nights?.get(day) }.toWeek()

private fun Night.longestWith(other: Night?): Night =
    if (other == null || !overlaps(other)) this else joinedWith(other, maxOf(wakeMinute(wake), wakeMinute(other.wake)))

/** The earlier bedtime and the earlier alarm, or the earlier night when the two do not overlap. */
private fun Night.strictestWith(other: Night): Night =
    if (overlaps(other)) {
        joinedWith(other, minOf(wakeMinute(wake), wakeMinute(other.wake)))
    } else {
        minOf(this, other, compareBy { it.wake })
    }

/** False for two nights with time between them, which must not block the hours neither one covers. */
private fun Night.overlaps(other: Night): Boolean =
    bedtime == null || other.bedtime == null ||
        (startMinute() <= wakeMinute(other.wake) && other.startMinute() <= wakeMinute(wake))

/** A night from the earlier bedtime of the two to [wakeAt]. */
private fun Night.joinedWith(
    other: Night,
    wakeAt: Int,
): Night {
    val bedtimeAt = listOf(this, other).filter { it.bedtime != null }.minOfOrNull { it.startMinute() }
    // A night is at most a day long.
    if (bedtimeAt != null && wakeAt - bedtimeAt > MINUTES_PER_DAY) return this
    return Night(wake = clockTime(wakeAt), bedtime = bedtimeAt?.let(::clockTime))
}

/** Minutes from the midnight before the evening to the bedtime, or to the alarm when there is none. */
private fun Night.startMinute(): Int = bedtime?.let { bedtimeMinute(it, wake) } ?: wakeMinute(wake)

private fun clockTime(minute: Int): LocalTime = LocalTime.fromSecondOfDay(minute % MINUTES_PER_DAY * 60)
