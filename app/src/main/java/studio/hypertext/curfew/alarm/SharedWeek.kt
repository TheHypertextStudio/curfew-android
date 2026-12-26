package studio.hypertext.curfew.alarm

import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * One day of the week the account shares between devices. Unlike a [WeekPlan] night, it is named by
 * the day blocking starts.
 *
 * @property off True when no night starts on this day.
 * @property lock When blocking starts.
 * @property unlock When blocking ends, on the next day if it is not later than [lock].
 */
data class SharedDay(
    val off: Boolean,
    val lock: LocalTime,
    val unlock: LocalTime,
) {
    /** The morning the night that starts on [day] ends on. */
    fun morningAfter(day: DayOfWeek): DayOfWeek = if (lock < unlock) day else day.plus(1)
}

/**
 * This phone's week with the times of the shared week. The shared week changes times and bedtimes
 * and adds bedtimes, but never turns an alarm on or off: the two weeks start from different
 * defaults, so a night missing from one says nothing about the other's alarm. A morning with no
 * shared night keeps its alarm and loses its bedtime.
 *
 * Returns null when two shared nights end on the same morning, because the phone has one alarm a day.
 *
 * @param days Every day of the shared week.
 */
fun WeekPlan.takingTimesFrom(days: Map<DayOfWeek, SharedDay>): WeekPlan? {
    val shared =
        days
            .filterValues { !it.off }
            .map { (day, value) -> value.morningAfter(day) to Night(value.unlock, value.lock) }
    val byMorning = shared.toMap()
    if (byMorning.size != shared.size) return null
    return WeekPlan(nights.mapValues { (morning, night) -> byMorning[morning] ?: night.copy(bedtime = null) })
}

/**
 * This phone's week written over the shared week. The phone turns a shared night on only for a
 * bedtime it has, and never turns one off. Returns null when the shared week cannot hold the result,
 * which has one night a day.
 *
 * @param previous Every day of the shared week being replaced.
 */
fun WeekPlan.sharedOver(previous: Map<DayOfWeek, SharedDay>): Map<DayOfWeek, SharedDay>? {
    val written = mutableMapOf<DayOfWeek, SharedDay>()
    for ((morning, night) in nights) {
        val lock = night.bedtime ?: previous.lockEndingOn(morning) ?: continue
        val day = if (lock < night.wake) morning else morning.minus(1)
        if (written.put(day, SharedDay(off = false, lock = lock, unlock = night.wake)) != null) return null
    }
    val covered = written.map { (day, shared) -> shared.morningAfter(day) }.toSet()

    // A night the phone did not write must not be replaced by one it did.
    val replaced =
        written.keys.any { day ->
            val old = previous.getValue(day)
            !old.off && old.morningAfter(day) !in covered
        }
    if (replaced) return null
    return previous.mapValues { (day, old) ->
        // A bedtime that moved across midnight leaves its old day.
        written[day] ?: old.copy(off = old.off || old.morningAfter(day) in covered)
    }
}

private fun Map<DayOfWeek, SharedDay>.lockEndingOn(morning: DayOfWeek): LocalTime? =
    entries.firstOrNull { (day, shared) -> !shared.off && shared.morningAfter(day) == morning }?.value?.lock

/**
 * True when changing to [next] would drop or delay an alarm or a bedtime that is due within
 * [window] of [now], including a night that is already running.
 */
fun WeekPlan.loosensWithin(
    next: WeekPlan,
    now: Instant,
    zone: ZoneId,
    window: Duration = Duration.ofHours(24),
): Boolean {
    val today = now.atZone(zone).toLocalDate()
    val end = now.plus(window)
    // A bedtime 24 hours away can belong to the morning after tomorrow.
    return (0L..2L).map(today::plusDays).any { morning ->
        val old = nights[morning.dayOfWeek]?.instantsOn(morning, zone) ?: return@any false
        if (old.wake <= now) return@any false
        val new = next.nights[morning.dayOfWeek]?.instantsOn(morning, zone)
        val alarmLoosened = old.wake <= end && (new == null || new.wake > old.wake)
        val bedtimeLoosened =
            old.bedtime != null && old.bedtime <= end && (new?.bedtime == null || new.bedtime > old.bedtime)
        alarmLoosened || bedtimeLoosened
    }
}

/** When one night's bedtime and alarm fall. */
private data class NightInstants(
    val bedtime: Instant?,
    val wake: Instant,
)

private fun Night.instantsOn(
    morning: LocalDate,
    zone: ZoneId,
): NightInstants {
    val resolver = WakeScheduleResolver()
    val bedtimeInstant =
        bedtime?.let {
            val evening = if (it < wake) morning else morning.minusDays(1)
            resolver.resolve(evening, it, zone).toInstant()
        }
    return NightInstants(bedtimeInstant, resolver.resolve(morning, wake, zone).toInstant())
}
