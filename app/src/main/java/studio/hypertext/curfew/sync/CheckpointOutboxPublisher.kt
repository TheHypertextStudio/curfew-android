package studio.hypertext.curfew.sync

import android.content.Context
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import studio.hypertext.curfew.checkpoint.CheckpointDefinition
import studio.hypertext.curfew.checkpoint.HistoryRecord
import studio.hypertext.curfew.persistence.CurfewDatabase
import studio.hypertext.curfew.persistence.CurfewPreferences
import studio.hypertext.curfew.persistence.SyncOutboxEntity
import studio.hypertext.curfew.protocols.EncryptedRecord
import studio.hypertext.curfew.protocols.EncryptedRecordNamespace
import studio.hypertext.curfew.security.AccountKeyMaterialStore
import studio.hypertext.curfew.security.AndroidDeviceSigner
import studio.hypertext.curfew.security.EncryptedRecordSealer
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZoneId

/**
 * Seals checkpoint definitions and resolved history entries into the shared `checkpoints` and
 * `checkpoint_entries` encrypted namespaces and enqueues them in the Room sync outbox.
 */
class CheckpointOutboxPublisher(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val appContext = context.applicationContext

    suspend fun publishDefinition(
        definition: CheckpointDefinition,
        writerDeviceId: String,
        version: Long,
        keyEpoch: Long = 1,
        deleted: Boolean = false,
        updatedAt: Instant = Instant.now(),
    ): Boolean =
        withContext(ioDispatcher) {
            val rootKey =
                AccountKeyMaterialStore(appContext).accountRootKey()
                    ?: return@withContext false
            val writerCounter = CurfewPreferences(appContext).nextWriterCounter()
            val record =
                buildDefinitionRecord(
                    definition = definition,
                    rootKey = rootKey,
                    writerDeviceId = writerDeviceId,
                    writerCounter = writerCounter,
                    version = version,
                    keyEpoch = keyEpoch,
                    deleted = deleted,
                    updatedAt = updatedAt,
                    sealer = EncryptedRecordSealer(AndroidDeviceSigner()),
                )
            enqueue(record)
            true
        }

    suspend fun publishEntry(
        record: HistoryRecord,
        zoneId: ZoneId,
        writerDeviceId: String,
        version: Long,
        keyEpoch: Long = 1,
        updatedAt: Instant = record.response.resolvedAt ?: record.response.firedAt,
    ): Boolean =
        withContext(ioDispatcher) {
            val rootKey =
                AccountKeyMaterialStore(appContext).accountRootKey()
                    ?: return@withContext false
            val writerCounter = CurfewPreferences(appContext).nextWriterCounter()
            val sealed =
                buildEntryRecord(
                    record = record,
                    zoneId = zoneId,
                    rootKey = rootKey,
                    writerDeviceId = writerDeviceId,
                    writerCounter = writerCounter,
                    version = version,
                    keyEpoch = keyEpoch,
                    updatedAt = updatedAt,
                    sealer = EncryptedRecordSealer(AndroidDeviceSigner()),
                ) ?: return@withContext false
            enqueue(sealed)
            true
        }

    private suspend fun enqueue(record: EncryptedRecord) {
        CurfewDatabase.open(appContext).syncOutboxDao().enqueue(
            SyncOutboxEntity(
                operationId = record.recordId,
                namespace = record.namespace.value,
                encryptedPayload = Json.encodeToString(record).toByteArray(StandardCharsets.UTF_8),
                createdAt = System.currentTimeMillis(),
                attemptCount = 0,
            ),
        )
    }

    companion object {
        internal fun buildDefinitionRecord(
            definition: CheckpointDefinition,
            rootKey: ByteArray,
            writerDeviceId: String,
            writerCounter: Long,
            version: Long,
            keyEpoch: Long = 1,
            deleted: Boolean = false,
            updatedAt: Instant = Instant.now(),
            sealer: EncryptedRecordSealer,
        ): EncryptedRecord {
            val plaintext =
                CheckpointSyncCodec
                    .encodeDefinition(definition, deleted = deleted)
                    .toByteArray(StandardCharsets.UTF_8)
            return sealer.seal(
                plaintextCanonical = plaintext,
                rootKey = rootKey,
                namespace = EncryptedRecordNamespace.Checkpoints,
                keyEpoch = keyEpoch,
                recordId = definition.id.lowercase(),
                updatedAt = updatedAt,
                version = version,
                writerCounter = writerCounter,
                writerDeviceId = writerDeviceId,
            )
        }

        internal fun buildEntryRecord(
            record: HistoryRecord,
            zoneId: ZoneId,
            rootKey: ByteArray,
            writerDeviceId: String,
            writerCounter: Long,
            version: Long,
            keyEpoch: Long = 1,
            updatedAt: Instant = record.response.resolvedAt ?: record.response.firedAt,
            sealer: EncryptedRecordSealer,
        ): EncryptedRecord? {
            val encoded = CheckpointSyncCodec.encodeEntry(record, zoneId) ?: return null
            return sealer.seal(
                plaintextCanonical = encoded.toByteArray(StandardCharsets.UTF_8),
                rootKey = rootKey,
                namespace = EncryptedRecordNamespace.CheckpointEntries,
                keyEpoch = keyEpoch,
                recordId = record.response.id.lowercase(),
                updatedAt = updatedAt,
                version = version,
                writerCounter = writerCounter,
                writerDeviceId = writerDeviceId,
            )
        }
    }
}
