package studio.hypertext.curfew.enforcement

import kotlin.math.absoluteValue

/** Differences below this are the clocks drifting apart, not a person changing the time. */
private const val CLOCK_DRIFT_MS = 1_000L

/**
 * The reason selected when starting a protection session. It drives the session label and
 * notification copy.
 */
enum class EnforcementPurpose {
    BEDTIME,
    PROTECTED_WORK,
}

/**
 * Persisted lifecycle of a protection session. Only active sessions may intercept; emergency
 * stop and reboot disarm are distinct outcomes.
 */
enum class EnforcementSessionState {
    ACTIVE,
    CANCELLED_EMERGENCY,
    EXPIRED,
    DISARMED_AFTER_REBOOT,
}

/**
 * A time-bounded protection session with a snapshot of the selected apps and consent revision.
 * A bedtime ends by elapsed time alone, so changing the phone's date or time neither ends nor
 * lengthens it. Wall time and elapsed time both end a work block.
 *
 * Bedtime sessions intercept only [chosenAppPackages]. Protected work sessions run in allow-list
 * mode: they intercept every package outside [allowedAppPackages] and the safety set. [label]
 * names the block on the block screen, and [claims] records which sources keep a work block
 * running so the reconciler can merge and extend it without ever shortening it.
 */
data class EnforcementSession(
    val sessionId: String,
    val purpose: EnforcementPurpose,
    val startEpochMs: Long,
    val elapsedRealtimeStartMs: Long,
    val durationMinutes: Int,
    val wallClockExpiryEpochMs: Long,
    val chosenAppPackages: Set<String>,
    val consentRevision: Int,
    val state: EnforcementSessionState,
    val label: String = "",
    val allowedAppPackages: Set<String> = emptySet(),
    val claims: List<WorkBlockClaim> = emptyList(),
) {
    val durationMs: Long get() = durationMinutes * 60 * 1000L

    fun isExpired(
        currentEpochMs: Long,
        currentElapsedRealtimeMs: Long,
    ): Boolean {
        if (state != EnforcementSessionState.ACTIVE) return true
        if (purpose == EnforcementPurpose.BEDTIME) {
            val elapsed = currentElapsedRealtimeMs - elapsedRealtimeStartMs
            // Elapsed time before the start means the phone restarted, which ends a bedtime.
            return elapsed !in 0 until wallClockExpiryEpochMs - startEpochMs
        }
        if (currentEpochMs < startEpochMs) return true // Clock rollback detected
        if (currentEpochMs >= wallClockExpiryEpochMs) return true
        val elapsedDuration = currentElapsedRealtimeMs - elapsedRealtimeStartMs
        if (elapsedDuration >= durationMs) return true
        return false
    }

    /**
     * This bedtime with its start and end moved by however much the phone's date or time was
     * changed while it ran, so the end it shows and shares is the moment it really ends.
     */
    fun atClock(
        nowEpochMs: Long,
        nowElapsedMs: Long,
    ): EnforcementSession {
        val elapsed = nowElapsedMs - elapsedRealtimeStartMs
        if (purpose != EnforcementPurpose.BEDTIME || isExpired(nowEpochMs, nowElapsedMs)) return this
        val moved = nowEpochMs - elapsed - startEpochMs
        if (moved.absoluteValue < CLOCK_DRIFT_MS) return this
        return copy(startEpochMs = startEpochMs + moved, wallClockExpiryEpochMs = wallClockExpiryEpochMs + moved)
    }

    /**
     * The state this session should take after the phone reboots at [nowEpochMs], when elapsed
     * realtime restarted near zero at [nowElapsedMs]. Bedtime disarms until the owner confirms
     * it again. A protected work block still inside its wall-clock window resumes with its
     * elapsed anchor moved into the new boot; one whose window passed, or whose start lies in
     * the future after a clock rollback, expires.
     */
    fun resumedAfterReboot(
        nowEpochMs: Long,
        nowElapsedMs: Long,
    ): EnforcementSession =
        when {
            state != EnforcementSessionState.ACTIVE -> {
                this
            }

            purpose == EnforcementPurpose.BEDTIME -> {
                copy(state = EnforcementSessionState.DISARMED_AFTER_REBOOT)
            }

            nowEpochMs < startEpochMs || nowEpochMs >= wallClockExpiryEpochMs -> {
                copy(
                    state = EnforcementSessionState.EXPIRED,
                )
            }

            else -> {
                copy(elapsedRealtimeStartMs = nowElapsedMs - (nowEpochMs - startEpochMs))
            }
        }
}
