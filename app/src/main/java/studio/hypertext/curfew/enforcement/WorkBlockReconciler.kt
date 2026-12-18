package studio.hypertext.curfew.enforcement

/**
 * The reconciler's answer: the session to persist (unchanged when [changed] is false) and the
 * pruned set of suppressed claim keys.
 */
data class WorkBlockReconciliation(
    val session: EnforcementSession?,
    val suppressedKeys: Set<String>,
    val changed: Boolean,
)

/**
 * Merges every source's claims into at most one protected work session. It runs on each service
 * tick and is pure, so its guarantees are tested directly:
 *
 * - A new claim starts a block when no session is active; overlapping claims merge, and the
 *   allow list is the union of the claims still holding the block.
 * - A fixed claim keeps the block until its recorded end. A later report with an earlier end, or
 *   a source that stops reporting it, never shortens the block. A later end extends it.
 * - An open-ended (Docket) claim holds the block only while its source still reports it.
 * - A claim whose key is suppressed (the owner ended that occurrence) never restarts a block.
 *   Keys drop out of the suppressed set once no source reports them.
 * - An active bedtime session owns the phone; work claims wait until it ends.
 */
object WorkBlockReconciler {
    /** Longest an open-ended block may run, so a Docket timer left running cannot hold the phone forever. */
    const val OPEN_ENDED_CAP_MS = 12 * 60 * 60 * 1000L

    /** Computes the next session from [current] and the claims the sources report now. */
    fun reconcile(
        current: EnforcementSession?,
        observed: List<WorkBlockClaim>,
        suppressedKeys: Set<String>,
        nowEpochMs: Long,
        nowElapsedMs: Long,
        newSessionId: () -> String,
    ): WorkBlockReconciliation {
        val observedKeys = observed.mapTo(mutableSetOf()) { it.key }
        val suppressed = suppressedKeys.intersect(observedKeys)
        val live =
            observed.filter { it.key !in suppressed && it.startEpochMs <= nowEpochMs && !it.isOverAt(nowEpochMs) }
        val active =
            current?.takeIf {
                it.state == EnforcementSessionState.ACTIVE && !it.isExpired(nowEpochMs, nowElapsedMs)
            }

        val next =
            when {
                active?.purpose == EnforcementPurpose.BEDTIME -> {
                    current
                }

                active != null -> {
                    continueBlock(active, observed, live, nowEpochMs)
                }

                live.isNotEmpty() -> {
                    startBlock(newSessionId(), live, nowEpochMs, nowElapsedMs)
                }

                current?.state == EnforcementSessionState.ACTIVE -> {
                    current
                        .copy(state = EnforcementSessionState.EXPIRED)
                }

                else -> {
                    current
                }
            }
        return WorkBlockReconciliation(next, suppressed, changed = next != current || suppressed != suppressedKeys)
    }

    private fun continueBlock(
        active: EnforcementSession,
        observed: List<WorkBlockClaim>,
        live: List<WorkBlockClaim>,
        nowEpochMs: Long,
    ): EnforcementSession {
        val reported = observed.associateBy { it.key }
        val kept =
            active.claims.mapNotNull { held ->
                val latest = reported[held.key]
                when {
                    held.endEpochMs == null -> {
                        latest?.takeIf { it.endEpochMs == null }?.let { held }
                    }

                    held.isOverAt(nowEpochMs) -> {
                        null
                    }

                    latest?.endEpochMs != null && latest.endEpochMs > held.endEpochMs -> {
                        held
                            .copy(endEpochMs = latest.endEpochMs)
                    }

                    else -> {
                        held
                    }
                }
            }
        val heldKeys = active.claims.mapTo(mutableSetOf()) { it.key }
        val merged = kept + live.filter { it.key !in heldKeys }
        if (merged.isEmpty()) return active.copy(state = EnforcementSessionState.EXPIRED, claims = emptyList())
        return withClaims(active, merged)
    }

    private fun startBlock(
        sessionId: String,
        claims: List<WorkBlockClaim>,
        nowEpochMs: Long,
        nowElapsedMs: Long,
    ): EnforcementSession =
        withClaims(
            EnforcementSession(
                sessionId = sessionId,
                purpose = EnforcementPurpose.PROTECTED_WORK,
                startEpochMs = nowEpochMs,
                elapsedRealtimeStartMs = nowElapsedMs,
                durationMinutes = 0,
                wallClockExpiryEpochMs = nowEpochMs,
                chosenAppPackages = emptySet(),
                consentRevision = WORK_BLOCK_CONSENT_REVISION,
                state = EnforcementSessionState.ACTIVE,
            ),
            claims,
        )

    private fun withClaims(
        session: EnforcementSession,
        claims: List<WorkBlockClaim>,
    ): EnforcementSession {
        val openEnded = claims.any { it.endEpochMs == null }
        val fixedEnd = claims.latestFixedEnd() ?: session.startEpochMs
        val end = if (openEnded) maxOf(fixedEnd, session.startEpochMs + OPEN_ENDED_CAP_MS) else fixedEnd
        val durationMinutes = ((end - session.startEpochMs + MS_PER_MINUTE - 1) / MS_PER_MINUTE).toInt()
        return session.copy(
            claims = claims,
            label = claims.map { it.label }.distinct().joinToString(" · "),
            allowedAppPackages = claims.flatMapTo(mutableSetOf()) { it.allowedPackages },
            wallClockExpiryEpochMs = end,
            durationMinutes = durationMinutes,
        )
    }

    private const val MS_PER_MINUTE = 60_000L
    private const val WORK_BLOCK_CONSENT_REVISION = 1
}
