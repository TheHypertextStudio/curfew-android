package studio.hypertext.curfew.enforcement

import kotlinx.serialization.Serializable

/**
 * The owner's request to end one work block early. Curfew keeps blocking until the wait in
 * [WorkBlockExitPolicy.WAIT_MS] has passed, then ends the block and records [reason].
 *
 * It is persisted as JSON in [EnforcementPreferences], so the wait survives process death, a
 * force-stop and a reboot: whatever runs next (the service tick or the block screen) finishes it.
 * [sessionId] ties the request to one block; a request for any other session is stale and
 * dropped. The field names are persisted, so renaming one drops a pending request.
 */
@Serializable
data class WorkBlockExitRequest(
    val sessionId: String,
    val reason: String,
    val requestedEpochMs: Long,
    val requestedElapsedMs: Long,
) {
    /** Wall-clock time the block ends, unless the owner cancels first. */
    val readyEpochMs: Long get() = requestedEpochMs + WorkBlockExitPolicy.WAIT_MS

    /**
     * Milliseconds still to wait at [nowEpochMs] / [nowElapsedMs]. Both clocks must agree that
     * the wait has passed, so moving the phone's clock forward does not skip it. When elapsed
     * time is behind the request, the phone rebooted, and the wall clock alone decides.
     */
    fun remainingMs(
        nowEpochMs: Long,
        nowElapsedMs: Long,
    ): Long {
        val wall = WorkBlockExitPolicy.WAIT_MS - (nowEpochMs - requestedEpochMs)
        val elapsed =
            if (nowElapsedMs < requestedElapsedMs) {
                0L
            } else {
                WorkBlockExitPolicy.WAIT_MS - (nowElapsedMs - requestedElapsedMs)
            }
        // A wall clock set back before the request restarts the full wait rather than ending it.
        val rolledBack = if (nowEpochMs < requestedEpochMs) WorkBlockExitPolicy.WAIT_MS else 0L
        return maxOf(wall, elapsed, rolledBack).coerceIn(0L, WorkBlockExitPolicy.WAIT_MS)
    }

    /** True once the wait is over and the block may end. */
    fun isReady(
        nowEpochMs: Long,
        nowElapsedMs: Long,
    ): Boolean = remainingMs(nowEpochMs, nowElapsedMs) == 0L
}

/**
 * One work block or bedtime the owner ended early, kept for the day's look back. [label] is the
 * block's name when it ended, and is empty for bedtime. Persisted as JSON; the field names are
 * stable, and entries written before [purpose] existed are all work blocks.
 */
@Serializable
data class WorkBlockExitRecord(
    val sessionId: String,
    val label: String,
    val reason: String,
    val requestedEpochMs: Long,
    val endedEpochMs: Long,
    val purpose: EnforcementPurpose = EnforcementPurpose.PROTECTED_WORK,
)

/**
 * Rules for leaving a work block early (spec A2, decision D1): type a reason, wait ten minutes,
 * and the block ends unless the owner keeps it. Bedtime has its own rule, [BedtimeStopPolicy].
 */
object WorkBlockExitPolicy {
    /** How long Curfew keeps blocking after the owner asks to leave. */
    const val WAIT_MS: Long = 10 * 60_000L

    /** Most exits kept in the log; the oldest drop off first. */
    const val HISTORY_LIMIT: Int = 60

    /** True when [reason] says something: at least one letter or digit. */
    fun isValidReason(reason: String): Boolean = reason.any(Char::isLetterOrDigit)

    /** The reason as stored: what the owner typed, without the space around it. */
    fun normalizeReason(reason: String): String = reason.trim()

    /** [history] with [record] added, keeping only the newest [HISTORY_LIMIT]. */
    fun appendRecord(
        history: List<WorkBlockExitRecord>,
        record: WorkBlockExitRecord,
    ): List<WorkBlockExitRecord> = (history + record).takeLast(HISTORY_LIMIT)
}
