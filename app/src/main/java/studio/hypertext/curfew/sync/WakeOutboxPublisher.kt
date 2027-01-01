package studio.hypertext.curfew.sync

import android.content.Context
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import studio.hypertext.curfew.nearby.NearbyUnlockWorker
import studio.hypertext.curfew.persistence.CurfewDatabase
import studio.hypertext.curfew.persistence.CurfewPreferences
import studio.hypertext.curfew.persistence.SyncOutboxEntity
import studio.hypertext.curfew.protocols.EncryptedRecordNamespace
import studio.hypertext.curfew.protocols.WakeOutcome
import studio.hypertext.curfew.security.AccountKeyMaterialStore
import studio.hypertext.curfew.security.AndroidDeviceSigner
import studio.hypertext.curfew.security.EncryptedRecordSealer
import studio.hypertext.curfew.security.canonicalJson
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Seals wake outcomes into encrypted campaign records, enqueues them in the Room sync outbox, and
 * offers them to the account's other devices on the same Wi-Fi.
 */
class WakeOutboxPublisher(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val appContext = context.applicationContext

    suspend fun publish(
        outcome: WakeOutcome,
        writerDeviceId: String,
        version: Long,
    ): Boolean =
        withContext(ioDispatcher) {
            val rootKey =
                AccountKeyMaterialStore(appContext).accountRootKey()
                    ?: return@withContext false
            RecordWriterOrder.numberAndEnqueue {
                val recordId = Uuid.random().toString()
                val preferences = CurfewPreferences(appContext)
                val writerCounter = preferences.nextWriterCounter()
                val keyEpoch = preferences.accountKeyEpoch()
                val fields =
                    buildList<Pair<String, Any>> {
                        outcome.attemptsCompleted?.let { add("attemptsCompleted" to it) }
                        add("campaignId" to outcome.campaignId)
                        add("releasedAt" to outcome.releasedAt)
                        add("result" to outcome.result.value)
                        outcome.satisfyingDeviceId?.let { add("satisfyingDeviceId" to it) }
                    }
                val record =
                    EncryptedRecordSealer(AndroidDeviceSigner()).seal(
                        plaintextCanonical = canonicalJson(*fields.toTypedArray()).toByteArray(),
                        rootKey = rootKey,
                        namespace = EncryptedRecordNamespace.Campaigns,
                        keyEpoch = keyEpoch,
                        recordId = recordId,
                        updatedAt = Instant.parse(outcome.releasedAt),
                        version = version,
                        writerCounter = writerCounter,
                        writerDeviceId = writerDeviceId,
                    )
                val sealed = Json.encodeToString(record)
                CurfewDatabase.open(appContext).syncOutboxDao().enqueue(
                    SyncOutboxEntity(
                        operationId = recordId,
                        namespace = EncryptedRecordNamespace.Campaigns.value,
                        encryptedPayload = sealed.toByteArray(),
                        createdAt = System.currentTimeMillis(),
                        attemptCount = 0,
                    ),
                )
                if (AndroidSyncPolicy(appContext).isAutoSyncAllowed()) {
                    NearbyUnlockWorker.offer(appContext, sealed, Instant.parse(outcome.releasedAt))
                }
            }
            true
        }
}
