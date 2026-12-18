package studio.hypertext.curfew.enforcement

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
 * Wall time and elapsed time both constrain expiry.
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
        if (currentEpochMs < startEpochMs) return true // Clock rollback detected
        if (currentEpochMs >= wallClockExpiryEpochMs) return true
        val elapsedDuration = currentElapsedRealtimeMs - elapsedRealtimeStartMs
        if (elapsedDuration >= durationMs) return true
        return false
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
