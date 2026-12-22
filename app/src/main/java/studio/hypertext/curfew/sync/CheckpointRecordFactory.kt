package studio.hypertext.curfew.sync

import studio.hypertext.curfew.checkpoint.CheckpointDefinition
import studio.hypertext.curfew.checkpoint.HistoryRecord
import studio.hypertext.curfew.protocols.EncryptedRecord
import studio.hypertext.curfew.protocols.EncryptedRecordNamespace
import studio.hypertext.curfew.security.EncryptedRecordSealer
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZoneId

/** Seals checkpoint definitions and finished entries as end-to-end encrypted account records. */
internal object CheckpointRecordFactory {
    fun buildDefinitionRecord(
        definition: CheckpointDefinition,
        rootKey: ByteArray,
        writerDeviceId: String,
        writerCounter: Long,
        version: Long,
        keyEpoch: Long,
        deleted: Boolean = false,
        updatedAt: Instant,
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

    fun buildEntryRecord(
        record: HistoryRecord,
        zoneId: ZoneId,
        rootKey: ByteArray,
        writerDeviceId: String,
        writerCounter: Long,
        version: Long,
        keyEpoch: Long,
        updatedAt: Instant,
        sealer: EncryptedRecordSealer,
    ): EncryptedRecord? {
        val encoded = CheckpointEntryCodec.encodeEntry(record, zoneId) ?: return null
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
