package studio.hypertext.curfew.sync

import android.content.Context
import android.os.SystemClock
import io.ktor.client.HttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import studio.hypertext.curfew.account.NativeDeviceProofAuthenticator
import studio.hypertext.curfew.account.system.AndroidSystemAccountRegistry
import studio.hypertext.curfew.enforcement.EnforcementPreferences
import studio.hypertext.curfew.enforcement.ProtectionAvailabilityReader
import studio.hypertext.curfew.persistence.CurfewPreferences
import studio.hypertext.curfew.platform.SunriseScheduler
import studio.hypertext.curfew.protocols.RejectionCode
import studio.hypertext.curfew.protocols.RemoteCommandDelivery
import studio.hypertext.curfew.protocols.RemoteCommandResult
import studio.hypertext.curfew.protocols.RemoteCommandResultStage
import studio.hypertext.curfew.protocols.RemoteDeadlinePolicyKind
import studio.hypertext.curfew.protocols.RemoteLockCommand
import studio.hypertext.curfew.protocols.SignedRemoteCommandEnvelope
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Current device identity and eligibility snapshot used when evaluating signed remote commands. */
internal data class RemoteCommandDeviceSnapshot(
    val userId: String,
    val deviceId: String,
    val publishedStatusVersion: Long?,
    val publishedScheduleDigest: String?,
    val protectionAvailable: Boolean,
    val hasChosenApps: Boolean,
)

/**
 * Pure port-based executor that verifies coordinator-signed `lock_device` commands, applies
 * strengthening-only lockouts, and retains terminal results until a signed receipt verifies.
 */
internal class RemoteCommandExecutor(
    private val storage: RemoteCommandStateStorage,
    private val transport: RemoteCommandTransport,
    private val loadDeviceSnapshot: suspend () -> RemoteCommandDeviceSnapshot?,
    private val applyLock: suspend (targetExpiryEpochMs: Long, nowEpochMs: Long, nowElapsedMs: Long) -> Long?,
    private val nextScheduledUnlock: suspend (after: Instant) -> Instant?,
    private val publishStatus: suspend () -> Unit = {},
    private val nowEpochMs: () -> Long = System::currentTimeMillis,
    private val elapsedRealtimeMs: () -> Long = SystemClock::elapsedRealtime,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    /**
     * Reconciles pending result receipts, fetches and executes queued commands, submits new
     * terminal results, and publishes updated device status if any lock was applied.
     *
     * Returns `true` if a new lock was applied and [publishStatus] was already invoked.
     */
    suspend fun reconcile(): Boolean =
        withContext(ioDispatcher) {
            val snapshot = loadDeviceSnapshot() ?: return@withContext false
            var state = bindState(storage.load(), snapshot.userId, snapshot.deviceId)
            val nowMs = nowEpochMs()
            val now = Instant.fromEpochMilliseconds(nowMs)

            state = flushPendingResults(state, now)
            storage.save(state)

            val batch = transport.fetchCommands() ?: return@withContext false
            val initialJwks = ensureJwks(state, nowMs, forceRefresh = false)
            if (initialJwks != null && initialJwks != state.cachedJwks) {
                state = state.copy(cachedJwks = initialJwks)
                storage.save(state)
            }
            if (initialJwks == null) return@withContext false

            val (verified, stateAfterVerify) = verifyDeliveries(batch.commands, state, initialJwks, snapshot, now)
            state = stateAfterVerify
            val (stateAfterApply, appliedAny) = applyDeliveries(verified, state, snapshot, now)
            state = flushPendingResults(stateAfterApply, now)
            storage.save(state)
            if (appliedAny) publishStatus()
            appliedAny
        }

    private suspend fun verifyDeliveries(
        deliveries: List<RemoteCommandDelivery>,
        initialState: RemoteCommandState,
        initialJwks: CachedRemoteCommandJwks,
        snapshot: RemoteCommandDeviceSnapshot,
        now: Instant,
    ): Pair<List<Pair<RemoteCommandDelivery, RemoteLockCommand>>, RemoteCommandState> {
        var state = initialState
        var cachedJwks = initialJwks
        var refreshedForUnknownKid = false
        val verified = mutableListOf<Pair<RemoteCommandDelivery, RemoteLockCommand>>()
        for (delivery in deliveries.take(MAX_COMMANDS_PER_PASS)) {
            val envelope = SignedRemoteCommandEnvelope(delivery.commandEnvelope.compactJws)
            var outcome =
                RemoteCommandJwsCrypto.verifyCommand(
                    envelope = envelope,
                    jwks = cachedJwks.jwks,
                    expectedUserId = snapshot.userId,
                    expectedDeviceId = snapshot.deviceId,
                    now = now,
                )
            if (outcome is RemoteCommandVerificationResult.Rejected &&
                outcome.error == RemoteCommandVerificationError.UNKNOWN_KEY &&
                !refreshedForUnknownKid
            ) {
                refreshedForUnknownKid = true
                val refreshed = ensureJwks(state, now.toEpochMilliseconds(), forceRefresh = true)
                if (refreshed != null) {
                    cachedJwks = refreshed
                    state = state.copy(cachedJwks = refreshed)
                    storage.save(state)
                    outcome =
                        RemoteCommandJwsCrypto.verifyCommand(
                            envelope = envelope,
                            jwks = refreshed.jwks,
                            expectedUserId = snapshot.userId,
                            expectedDeviceId = snapshot.deviceId,
                            now = now,
                        )
                }
            }
            when (outcome) {
                is RemoteCommandVerificationResult.Valid -> verified += delivery to outcome.command
                is RemoteCommandVerificationResult.Expired -> verified += delivery to outcome.command
                is RemoteCommandVerificationResult.Rejected -> Unit
            }
        }
        verified.sortWith(compareBy({ it.second.sequence }, { it.first.cursor }))
        return verified to state
    }

    private suspend fun applyDeliveries(
        verified: List<Pair<RemoteCommandDelivery, RemoteLockCommand>>,
        initialState: RemoteCommandState,
        snapshot: RemoteCommandDeviceSnapshot,
        now: Instant,
    ): Pair<RemoteCommandState, Boolean> {
        var state = initialState
        var appliedAny = false
        for ((_, command) in verified) {
            if (command.idempotencyKey in state.resultsByIdempotencyKey) continue
            transport.acknowledgeDelivery(
                CurfewRemoteCommandClient.deliveredAcknowledgement(
                    commandId = command.commandId,
                    deviceId = command.deviceId,
                    sequence = command.sequence,
                    acknowledgedAt = now.toString(),
                ),
            )
            val (updatedState, applied) = executeVerifiedCommand(state, snapshot, command, now)
            state = updatedState
            if (applied) appliedAny = true
            storage.save(state)
        }
        return state to appliedAny
    }

    private suspend fun executeVerifiedCommand(
        state: RemoteCommandState,
        snapshot: RemoteCommandDeviceSnapshot,
        command: RemoteLockCommand,
        now: Instant,
    ): Pair<RemoteCommandState, Boolean> {
        val expiresAt = runCatching { Instant.parse(command.expiresAt) }.getOrNull()
        val outcome: Pair<RemoteCommandResult, Long>
        var applied = false
        if (expiresAt == null || expiresAt <= now) {
            outcome = terminalResult(command, RemoteCommandResultStage.Expired, now) to state.highestSequence
        } else {
            val rejection = rejectionCode(snapshot, command, state.highestSequence)
            if (rejection != null) {
                outcome = rejectedResult(command, now, rejection) to state.highestSequence
            } else {
                val (result, highest, didApply) = applyAuthorizedCommand(state.highestSequence, command, now)
                outcome = result to highest
                applied = didApply
            }
        }
        val (result, highestSequence) = outcome
        val updated =
            state.copy(
                highestSequence = highestSequence,
                pendingResults = state.pendingResults + result,
                resultsByIdempotencyKey = state.resultsByIdempotencyKey + (command.idempotencyKey to result),
            )
        return updated to applied
    }

    private fun rejectionCode(
        snapshot: RemoteCommandDeviceSnapshot,
        command: RemoteLockCommand,
        highestSequence: Long,
    ): RejectionCode? =
        when {
            snapshot.publishedStatusVersion == null ||
                snapshot.publishedScheduleDigest == null ||
                !snapshot.hasChosenApps -> RejectionCode.Ineligible

            !snapshot.protectionAvailable -> RejectionCode.DeviceUnavailable

            snapshot.publishedStatusVersion != command.statusVersion ||
                snapshot.publishedScheduleDigest != command.scheduleDigest -> RejectionCode.StaleStatus

            command.sequence <= highestSequence -> RejectionCode.OutOfOrder

            else -> null
        }

    private suspend fun applyAuthorizedCommand(
        highestSequence: Long,
        command: RemoteLockCommand,
        now: Instant,
    ): Triple<RemoteCommandResult, Long, Boolean> {
        val targetExpiry =
            resolveTargetExpiry(command, now)
                ?: return Triple(rejectedResult(command, now, RejectionCode.InvalidDeadline), highestSequence, false)
        val effectiveExpiryMs =
            applyLock(targetExpiry.toEpochMilliseconds(), now.toEpochMilliseconds(), elapsedRealtimeMs())
                ?: return Triple(rejectedResult(command, now, RejectionCode.Ineligible), highestSequence, false)
        if (effectiveExpiryMs <= now.toEpochMilliseconds()) {
            return Triple(rejectedResult(command, now, RejectionCode.Ineligible), highestSequence, false)
        }
        val appliedResult =
            terminalResult(
                command = command,
                stage = RemoteCommandResultStage.Applied,
                now = now,
                appliedDeadline = Instant.fromEpochMilliseconds(effectiveExpiryMs).toString(),
            )
        return Triple(appliedResult, command.sequence, true)
    }

    private fun rejectedResult(
        command: RemoteLockCommand,
        now: Instant,
        rejectionCode: RejectionCode,
    ): RemoteCommandResult =
        terminalResult(
            command = command,
            stage = RemoteCommandResultStage.Rejected,
            now = now,
            rejectionCode = rejectionCode,
        )

    private suspend fun resolveTargetExpiry(
        command: RemoteLockCommand,
        now: Instant,
    ): Instant? =
        when (command.deadlinePolicy.kind) {
            RemoteDeadlinePolicyKind.FixedDuration -> {
                val seconds = command.deadlinePolicy.durationSeconds ?: return null
                if (seconds !in
                    RemoteCommandJwsCrypto.MIN_FIXED_DURATION_SECONDS..RemoteCommandJwsCrypto.MAX_FIXED_DURATION_SECONDS
                ) {
                    null
                } else {
                    now + seconds.seconds
                }
            }

            RemoteDeadlinePolicyKind.NextScheduledUnlock -> {
                nextScheduledUnlock(now)?.takeIf { it > now }
            }
        }

    private suspend fun flushPendingResults(
        initialState: RemoteCommandState,
        now: Instant,
    ): RemoteCommandState {
        if (initialState.pendingResults.isEmpty()) return initialState
        var state = initialState
        val remaining = mutableListOf<RemoteCommandResult>()
        var cachedJwks = ensureJwks(state, now.toEpochMilliseconds(), forceRefresh = false)
        if (cachedJwks != null && cachedJwks != state.cachedJwks) {
            state = state.copy(cachedJwks = cachedJwks)
        }
        var refreshedForUnknownKid = false
        for (result in state.pendingResults) {
            val receiptEnvelope = transport.submitResult(result)
            if (receiptEnvelope == null || cachedJwks == null) {
                remaining += result
                continue
            }
            var verification =
                RemoteCommandJwsCrypto.verifyResultReceipt(receiptEnvelope, result, cachedJwks.jwks, now)
            if (verification is ReceiptVerificationResult.Invalid &&
                verification.error == RemoteCommandVerificationError.UNKNOWN_KEY &&
                !refreshedForUnknownKid
            ) {
                refreshedForUnknownKid = true
                val refreshed = ensureJwks(state, now.toEpochMilliseconds(), forceRefresh = true)
                if (refreshed != null) {
                    cachedJwks = refreshed
                    state = state.copy(cachedJwks = refreshed)
                    verification =
                        RemoteCommandJwsCrypto.verifyResultReceipt(receiptEnvelope, result, refreshed.jwks, now)
                }
            }
            if (verification !is ReceiptVerificationResult.Valid) {
                remaining += result
            }
        }
        return state.copy(pendingResults = remaining)
    }

    private suspend fun ensureJwks(
        state: RemoteCommandState,
        nowMs: Long,
        forceRefresh: Boolean,
    ): CachedRemoteCommandJwks? {
        val current = state.cachedJwks
        if (!forceRefresh && current != null && current.isFresh(nowMs)) return current
        return transport.fetchJwks() ?: current.takeUnless { forceRefresh }
    }

    private fun bindState(
        loaded: RemoteCommandState,
        userId: String,
        deviceId: String,
    ): RemoteCommandState {
        val normalizedDeviceId = deviceId.lowercase()
        val sameBinding =
            loaded.bindingUserId == userId && loaded.bindingDeviceId == normalizedDeviceId
        if (sameBinding) return loaded
        return RemoteCommandState(
            bindingUserId = userId,
            bindingDeviceId = normalizedDeviceId,
            cachedJwks = loaded.cachedJwks,
        )
    }

    private fun terminalResult(
        command: RemoteLockCommand,
        stage: RemoteCommandResultStage,
        now: Instant,
        appliedDeadline: String? = null,
        rejectionCode: RejectionCode? = null,
    ): RemoteCommandResult =
        RemoteCommandResult(
            appliedDeadline = appliedDeadline,
            commandId = command.commandId,
            deviceId = command.deviceId,
            resolvedAt = now.toString(),
            sequence = command.sequence,
            stage = stage,
            rejectionCode = rejectionCode,
        )

    companion object {
        private const val MAX_COMMANDS_PER_PASS = 32
    }
}

/** Android entry point binding [RemoteCommandExecutor] to DataStore, system accounts, and enforcement state. */
class RemoteCommandReconciler(
    context: Context,
    httpClient: HttpClient = CurfewHttpClient.shared,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val appContext = context.applicationContext
    private val executor by lazy {
        val enforcement = EnforcementPreferences(appContext)
        val curfewPrefs = CurfewPreferences(appContext)
        val statusPublisher = DeviceStatusPublisher(appContext, httpClient, ioDispatcher)
        val proofAuthenticator = NativeDeviceProofAuthenticator(appContext, httpClient)
        val sunriseScheduler = SunriseScheduler(appContext, ioDispatcher = ioDispatcher)
        RemoteCommandExecutor(
            storage = DataStoreRemoteCommandStateStore(appContext),
            transport = CurfewRemoteCommandClient.forContext(appContext, httpClient),
            loadDeviceSnapshot = {
                val userId =
                    runCatching { AndroidSystemAccountRegistry(appContext).activeSnapshot()?.subject }
                        .getOrNull()
                        ?.takeIf(String::isNotBlank)
                if (userId == null) {
                    null
                } else {
                    val deviceId = proofAuthenticator.deviceId()
                    val published = curfewPrefs.publishedDeviceStatus()
                    val chosenApps = enforcement.readChosenApps()
                    val available =
                        runCatching {
                            ProtectionAvailabilityReader.read(appContext, ownerAskedToEnable = false).canBlock
                        }.getOrDefault(false)
                    RemoteCommandDeviceSnapshot(
                        userId = userId,
                        deviceId = deviceId,
                        publishedStatusVersion = published?.first,
                        publishedScheduleDigest = published?.second,
                        protectionAvailable = available,
                        hasChosenApps = chosenApps.isNotEmpty(),
                    )
                }
            },
            applyLock = { targetExpiryMs, nowMs, elapsedMs ->
                enforcement.applyRemoteLock(
                    targetExpiryEpochMs = targetExpiryMs,
                    nowEpochMs = nowMs,
                    nowElapsedMs = elapsedMs,
                )
            },
            nextScheduledUnlock = { after -> sunriseScheduler.nextScheduledUnlock(after) },
            publishStatus = { statusPublisher.publish() },
            ioDispatcher = ioDispatcher,
        )
    }

    /** Executes pending remote commands and returns true when device status was already refreshed. */
    suspend fun reconcile(): Boolean =
        try {
            executor.reconcile()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
}
