package studio.hypertext.curfew.enforcement

import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import studio.hypertext.curfew.docket.DocketActiveWork
import kotlin.uuid.Uuid

/**
 * Reads Docket's active work for the signed-in owner. [isConnected] is false until the owner
 * connects Docket, and the coordinator then skips the source entirely.
 */
interface DocketActiveWorkReader {
    /** True when Docket credentials exist on this phone. */
    suspend fun isConnected(): Boolean

    /** Reads `docket://hub/active-work`; throws when the poll fails. */
    suspend fun readActiveWork(): DocketActiveWork
}

/**
 * Keeps the last good Docket answer through short outages. Without it, losing the network for
 * one poll would drop the open-ended claim and end the block, which makes airplane mode an exit.
 * After [graceMs] without a good answer the last answer is dropped, so a phone that stays
 * offline does not keep a block running on stale data forever.
 */
class DocketObservationCache(
    private val graceMs: Long = DEFAULT_GRACE_MS,
) {
    private var lastWork: DocketActiveWork? = null
    private var lastSuccessEpochMs: Long = Long.MIN_VALUE

    /** Records a successful poll and returns its answer. */
    fun onSuccess(
        work: DocketActiveWork,
        nowEpochMs: Long,
    ): DocketActiveWork {
        lastWork = work
        lastSuccessEpochMs = nowEpochMs
        return work
    }

    /** Returns the last good answer while it is younger than [graceMs], otherwise null. */
    fun onFailure(nowEpochMs: Long): DocketActiveWork? = lastWork?.takeIf { nowEpochMs - lastSuccessEpochMs < graceMs }

    /** Forgets the cached answer, for example after the owner disconnects Docket. */
    fun clear() {
        lastWork = null
        lastSuccessEpochMs = Long.MIN_VALUE
    }

    private companion object {
        const val DEFAULT_GRACE_MS = 10 * 60_000L
    }
}

/**
 * Runs one reconciliation pass over every work-block source and persists the result. The
 * accessibility service calls [tick] in a loop and waits the returned delay: 5 seconds during a
 * block and 30 seconds when idle (the macOS Docket client's cadence), shortened so a schedule
 * boundary or calendar event start is never more than a few seconds late. Each pass first ends
 * a block whose early-exit wait has passed (see [EnforcementPreferences.completeExitIfReady]).
 */
class WorkBlockCoordinator(
    private val preferences: EnforcementPreferences,
    private val calendar: CalendarInstanceReader?,
    private val docket: DocketActiveWorkReader?,
    private val wallClock: () -> Long,
    private val elapsedClock: () -> Long,
    private val zone: () -> TimeZone = TimeZoneContext.System::currentTimeZone,
    /** Runs after a waited-out exit ended a block, so its record can reach the other devices. */
    private val onEndedEarly: () -> Unit = {},
) {
    private val docketCache = DocketObservationCache()

    /** Reconciles once and returns how long to wait before the next pass. */
    suspend fun tick(): Long {
        val now = wallClock()
        // Finish a waited-out exit first, so this pass cannot extend the block it ends.
        if (preferences.completeExitIfReady(now, elapsedClock())) onEndedEarly()
        val settings = preferences.readWorkBlockSettings()
        val events =
            settings.calendarId
                ?.let { id -> calendar?.instances(id, now - LOOKBEHIND_MS, now + LOOKAHEAD_MS) }
                .orEmpty()
        val claims =
            ScheduleWorkSource.claimsAt(settings, now, zone()) +
                CalendarWorkSource.claimsAt(settings, events, now) +
                DocketWorkSource.claimsFor(settings, pollDocket(now), now)
        val current = preferences.readSession()
        val result =
            WorkBlockReconciler.reconcile(
                current = current,
                observed = claims,
                suppressedKeys = preferences.readSuppressedClaimKeys(),
                nowEpochMs = now,
                nowElapsedMs = elapsedClock(),
                newSessionId = { Uuid.random().toString() },
            )
        if (result.changed) preferences.saveReconciliation(result.session, result.suppressedKeys)
        return nextDelay(settings, events, result.session, now, preferences.readExitRequest()?.readyEpochMs)
    }

    private suspend fun pollDocket(now: Long): DocketActiveWork? {
        val reader = docket ?: return null
        if (!reader.isConnected()) {
            docketCache.clear()
            return null
        }
        return runCatching { reader.readActiveWork() }.fold(
            onSuccess = { docketCache.onSuccess(it, now) },
            onFailure = { docketCache.onFailure(now) },
        )
    }

    private fun nextDelay(
        settings: WorkBlockSettings,
        events: List<CalendarEventInstance>,
        session: EnforcementSession?,
        now: Long,
        exitReadyEpochMs: Long?,
    ): Long {
        val inBlock =
            session?.state == EnforcementSessionState.ACTIVE && session.purpose == EnforcementPurpose.PROTECTED_WORK
        val base = if (inBlock) ACTIVE_POLL_MS else IDLE_POLL_MS
        val boundaries =
            listOfNotNull(
                ScheduleWorkSource.nextBoundaryAfter(settings, now, zone()),
                events.map { it.beginEpochMs }.filter { it > now }.minOrNull(),
                session?.wallClockExpiryEpochMs?.takeIf { inBlock && it > now },
                exitReadyEpochMs?.takeIf { inBlock && it > now },
            )
        val untilBoundary = boundaries.minOrNull()?.let { it - now }
        return (untilBoundary?.coerceAtMost(base) ?: base).coerceAtLeast(MIN_DELAY_MS)
    }

    private companion object {
        const val ACTIVE_POLL_MS = 5_000L
        const val IDLE_POLL_MS = 30_000L
        const val MIN_DELAY_MS = 250L
        const val LOOKBEHIND_MS = 24 * 60 * 60_000L
        const val LOOKAHEAD_MS = 60 * 60_000L
    }
}
