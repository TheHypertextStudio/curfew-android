package studio.hypertext.curfew.sync

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import studio.hypertext.curfew.account.AndroidAccountRecovery
import studio.hypertext.curfew.account.NativeDeviceProofAuthenticator
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.persistence.CurfewDatabase
import studio.hypertext.curfew.persistence.CurfewPreferences
import studio.hypertext.curfew.persistence.SyncOutboxEntity
import studio.hypertext.curfew.security.AndroidKeystoreSecretStore
import java.net.HttpURLConnection
import java.net.URI

/**
 * Classified outcome of one serialized wake-sync run, mapped directly onto Android `SyncResult`
 * error counters and WorkManager retry results.
 */
sealed interface SyncExecutionResult {
    /** All pending operations succeeded and the last-synced timestamp was updated. */
    data class Success(val syncedOperations: Int) : SyncExecutionResult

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
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    private val syncMutex = Mutex()

    /**
     * Runs one serialized wake outbox sync pass. Automatic calls respect [SyncPolicy.isAutoSyncAllowed];
     * explicit user-triggered [manual] runs proceed whenever the device is enrolled.
     */
    suspend fun syncWake(manual: Boolean): SyncExecutionResult =
        syncMutex.withLock {
            withContext(Dispatchers.IO) {
                if (!isEnrolled()) return@withContext SyncExecutionResult.SkippedNotEnrolled
                if (!manual && !syncPolicy.isAutoSyncAllowed()) {
                    return@withContext SyncExecutionResult.SkippedDisabled
                }
                runCatching { distributePeerKeys() }
                val operations = loadOldestOutbox(OUTBOX_BATCH_LIMIT)
                if (operations.isEmpty()) {
                    recordLastSyncedAt(nowMillis())
                    return@withContext SyncExecutionResult.Success(syncedOperations = 0)
                }
                val accessToken = readAccessToken()?.takeIf(String::isNotBlank)
                    ?: return@withContext SyncExecutionResult.AuthError
                var synced = 0
                var sawAuthError = false
                var sawParseError = false
                var sawIoError = false
                var exceededAttempts = false
                for (operation in operations) {
                    when (deliverOperation(operation, accessToken)) {
                        SyncRecordDelivery.DELIVERED -> {
                            acknowledgeOutbox(operation.operationId)
                            synced++
                        }

                        SyncRecordDelivery.AUTH_ERROR -> {
                            recordFailure(operation.operationId)
                            sawAuthError = true
                        }

                        SyncRecordDelivery.PARSE_ERROR -> {
                            recordFailure(operation.operationId)
                            sawParseError = true
                        }

                        SyncRecordDelivery.IO_ERROR -> {
                            recordFailure(operation.operationId)
                            sawIoError = true
                        }
                    }
                    if (operation.attemptCount + 1 >= MAX_ATTEMPTS) exceededAttempts = true
                }
                when {
                    sawAuthError -> SyncExecutionResult.AuthError
                    sawParseError || exceededAttempts -> SyncExecutionResult.ParseError
                    sawIoError -> SyncExecutionResult.IoError
                    else -> {
                        recordLastSyncedAt(nowMillis())
                        SyncExecutionResult.Success(syncedOperations = synced)
                    }
                }
            }
        }

    companion object {
        private const val OUTBOX_BATCH_LIMIT = 20
        private const val MAX_ATTEMPTS = 10
        private const val CONNECT_TIMEOUT_MS = 5_000
        private const val READ_TIMEOUT_MS = 5_000

        @Volatile
        private var sharedInstance: CurfewSyncCoordinator? = null

        /** Returns the process-wide [CurfewSyncCoordinator] backed by Android persistence and HTTP. */
        fun shared(context: Context): CurfewSyncCoordinator {
            val appContext = context.applicationContext
            return sharedInstance ?: synchronized(this) {
                sharedInstance ?: createAndroid(appContext).also { sharedInstance = it }
            }
        }

        private fun createAndroid(appContext: Context): CurfewSyncCoordinator {
            val preferences = CurfewPreferences(appContext)
            val dao = CurfewDatabase.open(appContext).syncOutboxDao()
            return CurfewSyncCoordinator(
                isEnrolled = { preferences.state.first().accountEnrolled },
                syncPolicy = AndroidSyncPolicy(appContext),
                distributePeerKeys = { AndroidAccountRecovery(appContext).distributeRootKeyToPeers() },
                loadOldestOutbox = dao::oldest,
                acknowledgeOutbox = dao::acknowledge,
                recordFailure = dao::recordFailure,
                readAccessToken = {
                    AndroidKeystoreSecretStore(appContext)
                        .get(ProductionServices.ACCESS_TOKEN_KEY)
                        ?.toString(Charsets.UTF_8)
                },
                deliverOperation = { operation, accessToken ->
                    postEncryptedRecord(appContext, operation, accessToken)
                },
                recordLastSyncedAt = preferences::recordWakeSync,
            )
        }

        internal fun classifyHttpStatus(status: Int): SyncRecordDelivery =
            when (status) {
                in 200..299 -> SyncRecordDelivery.DELIVERED
                401, 403 -> SyncRecordDelivery.AUTH_ERROR
                400, 404, 422 -> SyncRecordDelivery.PARSE_ERROR
                else -> SyncRecordDelivery.IO_ERROR
            }

        private fun postEncryptedRecord(
            appContext: Context,
            operation: SyncOutboxEntity,
            accessToken: String,
        ): SyncRecordDelivery =
            runCatching {
                val proofAuthenticator = NativeDeviceProofAuthenticator(appContext)
                val endpoint = URI("${ProductionServices.SYNC_ORIGIN}/sync/records")
                val jsonBody = operation.encryptedPayload.toString(Charsets.UTF_8)
                val connection = endpoint.toURL().openConnection() as HttpURLConnection
                try {
                    connection.instanceFollowRedirects = false
                    connection.requestMethod = "POST"
                    connection.connectTimeout = CONNECT_TIMEOUT_MS
                    connection.readTimeout = READ_TIMEOUT_MS
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json")
                    connection.setRequestProperty("Authorization", "Bearer $accessToken")
                    connection.setRequestProperty("X-Curfew-Device-ID", proofAuthenticator.deviceId())
                    connection.setRequestProperty(
                        "DPoP",
                        proofAuthenticator.proof(
                            accessToken = accessToken,
                            method = "POST",
                            canonicalUrl = endpoint.toASCIIString(),
                            jsonBody = jsonBody,
                        ),
                    )
                    connection.outputStream.use { it.write(jsonBody.toByteArray()) }
                    val status = connection.responseCode
                    if (status in 300..399) SyncRecordDelivery.IO_ERROR else classifyHttpStatus(status)
                } finally {
                    connection.disconnect()
                }
            }.getOrDefault(SyncRecordDelivery.IO_ERROR)
    }
}
