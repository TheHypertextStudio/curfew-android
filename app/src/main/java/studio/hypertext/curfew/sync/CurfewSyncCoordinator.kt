package studio.hypertext.curfew.sync

import android.content.Context
import io.ktor.client.HttpClient
import io.ktor.client.request.accept
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import studio.hypertext.curfew.account.AndroidAccountRecovery
import studio.hypertext.curfew.account.DeviceProofAuthException
import studio.hypertext.curfew.account.NativeDeviceProofAuthenticator
import studio.hypertext.curfew.account.OAuthTokenRefresher
import studio.hypertext.curfew.account.TokenRefreshResult
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.di.suspendRunCatching
import studio.hypertext.curfew.persistence.CurfewDatabase
import studio.hypertext.curfew.persistence.CurfewPreferences
import studio.hypertext.curfew.persistence.SyncOutboxDao
import studio.hypertext.curfew.persistence.SyncOutboxEntity
import studio.hypertext.curfew.security.AndroidKeystoreSecretStore
import studio.hypertext.curfew.security.SecretStore

/**
 * Classified outcome of one serialized wake-sync run, mapped directly onto Android `SyncResult`
 * error counters and WorkManager retry results.
 */
sealed interface SyncExecutionResult {
    /** All pending operations succeeded and the last-synced timestamp was updated. */
    data class Success(
        val syncedOperations: Int,
    ) : SyncExecutionResult

    /** Automatic background sync was skipped because system or wake auto-sync is disabled. */
    data object SkippedDisabled : SyncExecutionResult

    /** Sync was skipped because this device is not enrolled in an active Curfew account. */
    data object SkippedNotEnrolled : SyncExecutionResult

    /** Authentication failed (missing token or HTTP 401/403). */
    data object AuthError : SyncExecutionResult

    /** Transient network, timeout, redirect, or HTTP 5xx failure. */
    data object IoError : SyncExecutionResult

    /** Unrecoverable client payload failure (HTTP 400/404/422) or exceeded retry ceiling. */
    data object ParseError : SyncExecutionResult
}

/** HTTP classification returned for one encrypted outbox delivery attempt. */
internal enum class SyncRecordDelivery {
    DELIVERED,
    AUTH_ERROR,
    PARSE_ERROR,
    IO_ERROR,
}

/**
 * Single process-wide wake sync engine shared by [CurfewWakeSyncAdapter] and [WakeSyncWorker].
 * A [Mutex] serializes concurrent triggers from FCM push, WorkManager, and Settings `Sync now` so
 * outbox records are never double-posted.
 */
internal class CurfewSyncCoordinator(
    private val isEnrolled: suspend () -> Boolean,
    private val syncPolicy: SyncPolicy,
    private val distributePeerKeys: suspend () -> Unit,
    private val loadOldestOutbox: suspend (Int) -> List<SyncOutboxEntity>,
    private val acknowledgeOutbox: suspend (String) -> Unit,
    private val recordFailure: suspend (String) -> Unit,
    private val readAccessToken: () -> String?,
    private val deliverOperation: suspend (SyncOutboxEntity, String) -> SyncRecordDelivery,
    private val recordLastSyncedAt: suspend (Long) -> Unit,
    private val refreshAccessToken: suspend (String) -> TokenRefreshResult = { TokenRefreshResult.MissingCredentials },
    private val syncCheckpoints: suspend () -> SyncRecordDelivery = { SyncRecordDelivery.DELIVERED },
    private val syncUnlocks: suspend () -> SyncRecordDelivery = { SyncRecordDelivery.DELIVERED },
    private val syncSchedule: suspend () -> SyncRecordDelivery = { SyncRecordDelivery.DELIVERED },
    private val reconcileRemoteCommands: suspend () -> Boolean = { false },
    private val reportDeviceStatus: suspend () -> Unit = {},
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val syncMutex = Mutex()
    private var lastPeerKeySyncAtMs: Long? = null

    /**
     * Runs one serialized wake outbox sync pass. Automatic calls respect [SyncPolicy.isAutoSyncAllowed];
     * explicit user-triggered [manual] runs proceed whenever the device is enrolled.
     */
    suspend fun syncWake(manual: Boolean): SyncExecutionResult =
        syncMutex.withLock {
            withContext(ioDispatcher) {
                if (!isEnrolled()) return@withContext SyncExecutionResult.SkippedNotEnrolled
                if (!manual && !syncPolicy.isAutoSyncAllowed()) {
                    return@withContext SyncExecutionResult.SkippedDisabled
                }
                val now = nowMillis()
                // The outbox holds the morning unlock that opens the other devices, so it always goes first.
                val operations = loadOldestOutbox(OUTBOX_BATCH_LIMIT)
                val delivered =
                    if (operations.isEmpty()) {
                        recordLastSyncedAt(now)
                        SyncExecutionResult.Success(syncedOperations = 0)
                    } else {
                        val accessToken =
                            readAccessToken()?.takeIf(String::isNotBlank)
                                ?: return@withContext SyncExecutionResult.AuthError
                        deliverBatch(operations, accessToken)
                    }
                distributePeerKeysIfDue(now, manual)
                val result = syncHistoryAfter(delivered)
                val statusAlreadyPublished =
                    suspendRunCatching { reconcileRemoteCommands() }.getOrDefault(false)
                if (!statusAlreadyPublished) {
                    suspendRunCatching { reportDeviceStatus() }
                }
                result
            }
        }

    /** Syncs checkpoints, early unlocks, and the week even when a wake record failed, without hiding that failure. */
    private suspend fun syncHistoryAfter(delivered: SyncExecutionResult): SyncExecutionResult {
        if (delivered == SyncExecutionResult.AuthError) return delivered
        val checkpoints = syncCheckpoints()
        val unlocks = if (checkpoints == SyncRecordDelivery.AUTH_ERROR) checkpoints else syncUnlocks()
        val schedule = if (unlocks == SyncRecordDelivery.AUTH_ERROR) unlocks else syncSchedule()
        if (delivered !is SyncExecutionResult.Success) return delivered
        val history = listOf(checkpoints, unlocks, schedule)
        return when (history.firstOrNull { it != SyncRecordDelivery.DELIVERED } ?: SyncRecordDelivery.DELIVERED) {
            SyncRecordDelivery.DELIVERED -> delivered
            SyncRecordDelivery.AUTH_ERROR -> SyncExecutionResult.AuthError
            SyncRecordDelivery.PARSE_ERROR -> SyncExecutionResult.ParseError
            SyncRecordDelivery.IO_ERROR -> SyncExecutionResult.IoError
        }
    }

    private suspend fun distributePeerKeysIfDue(
        now: Long,
        manual: Boolean,
    ) {
        val last = lastPeerKeySyncAtMs
        if (!manual && last != null && now - last < PEER_KEY_DISTRIBUTION_INTERVAL_MS) return
        if (suspendRunCatching { distributePeerKeys() }.isSuccess) {
            lastPeerKeySyncAtMs = now
        }
    }

    private suspend fun deliverBatch(
        operations: List<SyncOutboxEntity>,
        initialAccessToken: String,
    ): SyncExecutionResult {
        var accessToken = initialAccessToken
        var refreshedOnce = false
        val tally = DeliveryTally()
        for (operation in operations) {
            var outcome = deliverOperation(operation, accessToken)
            if (outcome == SyncRecordDelivery.AUTH_ERROR && !refreshedOnce) {
                refreshedOnce = true
                when (val refresh = refreshAccessToken(accessToken)) {
                    is TokenRefreshResult.Refreshed -> {
                        accessToken = refresh.accessToken
                        outcome = deliverOperation(operation, accessToken)
                    }

                    TokenRefreshResult.TransientFailure -> {
                        outcome = SyncRecordDelivery.IO_ERROR
                    }

                    is TokenRefreshResult.Rejected,
                    TokenRefreshResult.MissingCredentials,
                    -> {
                        Unit
                    }
                }
            }
            if (outcome == SyncRecordDelivery.DELIVERED) {
                acknowledgeOutbox(operation.operationId)
            } else {
                recordFailure(operation.operationId)
            }
            tally.record(outcome, exhausted = operation.attemptCount + 1 >= RecordWriterOrder.MAX_ATTEMPTS)
        }
        return when {
            SyncRecordDelivery.AUTH_ERROR in tally.failures -> {
                SyncExecutionResult.AuthError
            }

            SyncRecordDelivery.PARSE_ERROR in tally.failures || tally.exceededAttempts -> {
                SyncExecutionResult.ParseError
            }

            SyncRecordDelivery.IO_ERROR in tally.failures -> {
                SyncExecutionResult.IoError
            }

            else -> {
                recordLastSyncedAt(nowMillis())
                SyncExecutionResult.Success(syncedOperations = tally.synced)
            }
        }
    }

    companion object {
        private const val OUTBOX_BATCH_LIMIT = 20

        /**
         * Most saved records one kind of history sends in a pass. Checkpoints and early unlocks each
         * have this limit, so together they stay at 20 records, or 40 requests. The service allows
         * 120 requests a minute, and an unlock made during a long first copy needs its share.
         */
        internal const val HISTORY_UPLOADS_PER_PASS = 10
        internal const val PEER_KEY_DISTRIBUTION_INTERVAL_MS = 1_800_000L

        @Volatile
        private var sharedInstance: CurfewSyncCoordinator? = null

        /** Returns the process-wide [CurfewSyncCoordinator] backed by Android persistence and HTTP. */
        fun shared(context: Context): CurfewSyncCoordinator {
            val appContext = context.applicationContext
            return sharedInstance ?: synchronized(this) {
                sharedInstance ?: createAndroid(appContext).also { sharedInstance = it }
            }
        }

        /** Creates a [CurfewSyncCoordinator] from injected persistence, crypto, and network ports. */
        internal fun create(
            context: Context,
            preferences: CurfewPreferences,
            outboxDao: SyncOutboxDao,
            secrets: SecretStore,
            proofAuthenticator: NativeDeviceProofAuthenticator,
            accountRecovery: AndroidAccountRecovery,
            tokenRefresher: OAuthTokenRefresher,
            httpClient: HttpClient,
            ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        ): CurfewSyncCoordinator {
            val appContext = context.applicationContext
            val deviceId by lazy { proofAuthenticator.deviceId() }
            val checkpoints by lazy {
                androidCheckpointSynchronizer(appContext, preferences, outboxDao, proofAuthenticator, httpClient)
            }
            val unlocks by lazy {
                androidUnlockSynchronizer(appContext, preferences, outboxDao, proofAuthenticator, httpClient)
            }
            val schedule by lazy {
                androidScheduleSynchronizer(appContext, preferences, outboxDao, proofAuthenticator, httpClient)
            }
            return CurfewSyncCoordinator(
                isEnrolled = { preferences.state.first().accountEnrolled },
                syncPolicy = AndroidSyncPolicy(appContext),
                distributePeerKeys = accountRecovery::distributeRootKeyToPeers,
                loadOldestOutbox = outboxDao::oldest,
                acknowledgeOutbox = outboxDao::acknowledge,
                recordFailure = outboxDao::recordFailure,
                readAccessToken = {
                    secrets.get(ProductionServices.ACCESS_TOKEN_KEY)?.toString(Charsets.UTF_8)
                },
                deliverOperation = { operation, accessToken ->
                    postEncryptedRecord(httpClient, proofAuthenticator, deviceId, operation, accessToken)
                },
                recordLastSyncedAt = preferences::recordWakeSync,
                refreshAccessToken = tokenRefresher::refresh,
                syncCheckpoints = { checkpoints.syncOrRetryLater() },
                syncUnlocks = { unlocks.syncOrRetryLater() },
                syncSchedule = { schedule.syncOrRetryLater() },
                reconcileRemoteCommands = { RemoteCommandReconciler(appContext, httpClient, ioDispatcher).reconcile() },
                reportDeviceStatus = { DeviceStatusPublisher(appContext, httpClient).publish() },
                ioDispatcher = ioDispatcher,
            )
        }

        private fun createAndroid(
            appContext: Context,
            httpClient: HttpClient = CurfewHttpClient.shared,
        ): CurfewSyncCoordinator =
            create(
                context = appContext,
                preferences = CurfewPreferences(appContext),
                outboxDao = CurfewDatabase.open(appContext).syncOutboxDao(),
                secrets = AndroidKeystoreSecretStore(appContext),
                proofAuthenticator = NativeDeviceProofAuthenticator(appContext, httpClient),
                accountRecovery = AndroidAccountRecovery(appContext, httpClient),
                tokenRefresher = OAuthTokenRefresher.shared(appContext),
                httpClient = httpClient,
            )

        internal fun classifyHttpStatus(status: Int): SyncRecordDelivery =
            when (status) {
                in 200..299 -> SyncRecordDelivery.DELIVERED
                401, 403 -> SyncRecordDelivery.AUTH_ERROR
                400, 404, 422 -> SyncRecordDelivery.PARSE_ERROR
                else -> SyncRecordDelivery.IO_ERROR
            }

        private suspend fun postEncryptedRecord(
            httpClient: HttpClient,
            proofAuthenticator: NativeDeviceProofAuthenticator,
            deviceId: String,
            operation: SyncOutboxEntity,
            accessToken: String,
        ): SyncRecordDelivery =
            try {
                val endpoint = "${ProductionServices.SYNC_ORIGIN}/sync/records"
                val jsonBody = operation.encryptedPayload.toString(Charsets.UTF_8)
                val proof =
                    proofAuthenticator.proof(
                        accessToken = accessToken,
                        method = "POST",
                        canonicalUrl = endpoint,
                        jsonBody = jsonBody,
                    )
                val response =
                    httpClient.post(endpoint) {
                        accept(ContentType.Application.Json)
                        contentType(ContentType.Application.Json)
                        bearerAuth(accessToken)
                        header("X-Curfew-Device-ID", deviceId)
                        header("DPoP", proof)
                        setBody(jsonBody)
                    }
                val status = response.status.value
                if (status in 300..399) SyncRecordDelivery.IO_ERROR else classifyHttpStatus(status)
            } catch (_: DeviceProofAuthException) {
                SyncRecordDelivery.AUTH_ERROR
            } catch (_: Exception) {
                SyncRecordDelivery.IO_ERROR
            }
    }
}

/** Counts one outbox batch's deliveries and the kinds of failure it saw. */
private class DeliveryTally {
    var synced = 0
        private set
    var exceededAttempts = false
        private set
    val failures = mutableSetOf<SyncRecordDelivery>()

    fun record(
        outcome: SyncRecordDelivery,
        exhausted: Boolean,
    ) {
        if (outcome == SyncRecordDelivery.DELIVERED) synced++ else failures += outcome
        if (exhausted) exceededAttempts = true
    }
}
