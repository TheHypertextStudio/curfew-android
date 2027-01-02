package studio.hypertext.curfew.alarm

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import studio.hypertext.curfew.di.suspendRunCatching
import kotlin.time.Instant

/**
 * Persisted Sunrise schedule and its currently assigned occurrence. [completedThrough]
 * prevents a completed local date from being selected again. [pending] is a saved week that waits
 * to replace the one in [schedule].
 */
data class SavedSunriseAlarm(
    val schedule: SunriseSchedule,
    val occurrence: SunriseOccurrence?,
    val completedThrough: LocalDate? = null,
    val pending: PendingWeek? = null,
)

/**
 * Reads and writes the durable alarm journal. The schedule controller uses this port so its
 * decisions can be tested without DataStore.
 */
interface SunriseScheduleStore {
    suspend fun read(): SavedSunriseAlarm?

    suspend fun write(alarm: SavedSunriseAlarm)
}

/**
 * Represents the platform work required to arm, inspect, and cancel occurrences. The
 * controller separates this work from its planning and journal logic.
 */
interface SunriseScheduleRuntime {
    suspend fun canArm(callbackId: String?): Boolean

    suspend fun phase(campaignId: String): SunriseOccurrencePhase?

    suspend fun arm(
        occurrence: SunriseOccurrence,
        callbackId: String?,
    )

    suspend fun cancel(campaignId: String)
}

/**
 * Raised when an enabled schedule has no future occurrence. Callers can show the date
 * correction without depending on exception text.
 */
internal class FutureAlarmTimeRequired : IllegalArgumentException()

/**
 * Coordinates schedule planning, runtime registration, and journal updates under one lock. A
 * save publishes a new schedule only after it is safe to arm the corresponding occurrence.
 */
class SunriseScheduleController(
    private val store: SunriseScheduleStore,
    private val runtime: SunriseScheduleRuntime,
    private val clockAt: (Instant) -> DeviceClock,
    private val mutex: Mutex = Mutex(),
) {
    /** Saves a person's edit. Whatever [changedTo] holds back waits as the pending week. */
    suspend fun save(
        schedule: SunriseSchedule,
        now: Instant,
        zone: TimeZone,
    ): SavedSunriseAlarm =
        mutex.withLock {
            val previous = readAt(now)
            val proposed = schedule.week
            if (previous == null || proposed == null) {
                return@withLock apply(schedule, null, previous, now, zone, requireOccurrence = true)
            }
            val change = previous.changedTo(proposed, schedule.enabled)
            val pending = previous.pendingAfter(change, proposed, clockAt(now))
            apply(schedule.withWeek(change.week), pending, previous, now, zone, requireOccurrence = true)
        }

    /**
     * Turns the saved alarm on or off. Off stops the alarm at once, while its bedtimes go on for the
     * wait. Returns null when no alarm is saved.
     */
    suspend fun setEnabled(
        enabled: Boolean,
        now: Instant,
        zone: TimeZone,
    ): SavedSunriseAlarm? =
        mutex.withLock {
            val previous = readAt(now) ?: return@withLock null
            if (!enabled) return@withLock turnOff(previous, now, zone, requireOccurrence = true)
            val proposed = previous.editableWeek
            val change = proposed?.let { previous.changedTo(it, enabled = true) }
            val schedule = previous.schedule.copy(enabled = true)
            apply(
                schedule = if (change == null) schedule else schedule.withWeek(change.week),
                pending = change?.let { previous.pendingAfter(it, proposed, clockAt(now)) },
                previous = previous,
                now = now,
                zone = zone,
                requireOccurrence = true,
            )
        }

    /** Takes the week another device set. It waited there, so it applies here at once. */
    suspend fun adopt(
        week: WeekPlan,
        now: Instant,
        zone: TimeZone,
    ): SavedSunriseAlarm? =
        mutex.withLock {
            val previous = readAt(now) ?: return@withLock null
            val next = previous.adopting(week)
            apply(next.schedule, next.pending, previous, now, zone, requireOccurrence = true)
        }

    /**
     * Reads the saved alarm and keeps the end of its wait right after the phone's date or time
     * changed. Call it before [restore], which writes nothing while the alarm cannot be armed.
     */
    suspend fun settle(now: Instant): SavedSunriseAlarm? =
        mutex.withLock {
            val saved = store.read()
            val current = saved?.readOn(clockAt(now))
            if (current?.pending != null && current != saved) store.write(current)
            current
        }

    suspend fun revokeCondition(
        callbackId: String,
        now: Instant,
        zone: TimeZone,
        revoke: suspend () -> Unit,
    ) = mutex.withLock {
        val previous = readAt(now)
        if (previous?.schedule?.callbackId == callbackId && previous.schedule.enabled) {
            turnOff(previous, now, zone, requireOccurrence = false)
        }
        revoke()
    }

    /** Rebuilds the alarm from storage and starts a waiting week whose time has come. */
    suspend fun restore(
        now: Instant,
        zone: TimeZone,
    ): SavedSunriseAlarm? =
        mutex.withLock {
            val previous = readAt(now) ?: return@withLock null
            apply(previous.schedule, previous.pending, previous, now, zone, requireOccurrence = false)
        }

    suspend fun consume(campaignId: String): SavedSunriseAlarm? =
        mutex.withLock {
            val previous = store.read() ?: return@withLock null
            val occurrence = previous.occurrence ?: return@withLock previous
            if (occurrence.campaignId != campaignId ||
                runtime.phase(campaignId) != SunriseOccurrencePhase.FINISHED
            ) {
                return@withLock previous
            }

            // Commit release independently of readiness for the next morning.
            val completed =
                previous.copy(
                    occurrence = null,
                    completedThrough = maxOf(previous.completedThrough ?: occurrence.localDate, occurrence.localDate),
                )
            store.write(completed)
            completed
        }

    private suspend fun readAt(now: Instant): SavedSunriseAlarm? = store.read()?.readOn(clockAt(now))

    private suspend fun turnOff(
        previous: SavedSunriseAlarm,
        now: Instant,
        zone: TimeZone,
        requireOccurrence: Boolean,
    ): SavedSunriseAlarm {
        val pending = previous.pendingAfterTurningOff(clockAt(now))
        return apply(previous.schedule.copy(enabled = false), pending, previous, now, zone, requireOccurrence)
    }

    private suspend fun apply(
        schedule: SunriseSchedule,
        pending: PendingWeek?,
        previous: SavedSunriseAlarm?,
        now: Instant,
        zone: TimeZone,
        requireOccurrence: Boolean,
    ): SavedSunriseAlarm {
        val phase =
            previous?.occurrence?.let {
                // A committed occurrence with missing runtime must be reconstructed, not skipped.
                runtime.phase(it.campaignId) ?: SunriseOccurrencePhase.SCHEDULED
            }
        val sameAlarm = previous?.schedule?.id == schedule.id
        val previousOccurrence =
            previous?.occurrence?.takeUnless {
                !sameAlarm && phase == SunriseOccurrencePhase.FINISHED
            }
        val plan =
            SunriseSchedulePlanner().plan(
                schedule,
                now,
                zone,
                previousOccurrence,
                phase,
                previous?.completedThrough?.takeIf { sameAlarm },
            )
        val next = SavedSunriseAlarm(schedule, plan.occurrence, plan.completedThrough, pending)
        if (requireOccurrence && schedule.enabled && plan.occurrence == null) throw FutureAlarmTimeRequired()
        val shouldArm = plan.occurrence != null && phase != SunriseOccurrencePhase.ACTIVE
        if (schedule.enabled && plan.occurrence != null &&
            (requireOccurrence || phase != SunriseOccurrencePhase.ACTIVE) &&
            !runtime.canArm(schedule.callbackId)
        ) {
            throw IllegalStateException("Finish alarm setup and connect your check-in.")
        }
        if (shouldArm) {
            runtime.arm(requireNotNull(plan.occurrence), schedule.callbackId)
        }
        try {
            store.write(next)
        } catch (failure: Exception) {
            if (shouldArm) {
                suspendRunCatching {
                    if (previous?.occurrence?.campaignId != plan.occurrence.campaignId) {
                        runtime.cancel(requireNotNull(plan.occurrence).campaignId)
                    }
                    if (previous?.occurrence != null && phase == SunriseOccurrencePhase.SCHEDULED) {
                        runtime.arm(previous.occurrence, previous.schedule.callbackId)
                    }
                }.onFailure(failure::addSuppressed)
            }
            throw failure
        }
        plan.cancelCampaignId?.let { runtime.cancel(it) }
        return next
    }
}
