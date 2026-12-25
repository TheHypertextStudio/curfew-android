package studio.hypertext.curfew.sync

import studio.hypertext.curfew.di.suspendRunCatching
import studio.hypertext.curfew.persistence.CheckpointRepository
import studio.hypertext.curfew.persistence.SyncableCheckpoint
import studio.hypertext.curfew.persistence.SyncableEntry
import studio.hypertext.curfew.protocols.AccountDeviceEnrollment
import studio.hypertext.curfew.protocols.EncryptedRecord
import studio.hypertext.curfew.protocols.EncryptedRecordNamespace
import studio.hypertext.curfew.security.DeviceSignatureVerifier
import studio.hypertext.curfew.security.EncryptedRecordOpener
import studio.hypertext.curfew.security.EncryptedRecordSealer
import studio.hypertext.curfew.security.RecordSigner
import java.time.Instant
import java.time.ZoneId

/** The account side of checkpoint sync. [CheckpointSyncHttpTransport] is the production implementation. */
internal interface CheckpointSyncTransport {
    fun currentDeviceId(): String

    /** Every active device on the account, this one included, with its signing key. */
    suspend fun listDevices(): List<AccountDeviceEnrollment>

    /** Every stored record in [namespace]. Throws [CheckpointSyncException] when the server refuses. */
    suspend fun fetch(namespace: EncryptedRecordNamespace): List<EncryptedRecord>

    /** Uploads one record and returns the HTTP status. */
    suspend fun upload(record: EncryptedRecord): Int
}

/** A checkpoint sync pass that could not finish, with the [delivery] class the coordinator reports. */
internal class CheckpointSyncException(
    val delivery: SyncRecordDelivery,
) : Exception("checkpoint sync stopped: $delivery")

/**
 * Makes this device and the account agree on checkpoint definitions and finished entries.
 *
 * Each pass compares both sides by record id, and the newest change wins. Comparing state, rather than
 * queueing changes, means a record saved while signed out, or lost to a failed upload, is found again on
 * the next pass. Records are opened only when an enrolled device's key verifies them.
 */
internal class CheckpointSynchronizer(
    private val repository: CheckpointRepository,
    private val transport: CheckpointSyncTransport,
    private val rootKey: () -> ByteArray?,
    private val signer: RecordSigner,
    /** Reserves the next writer counter, or returns null while an older record still waits for delivery. */
    private val reserveWriterCounter: suspend () -> Long?,
    private val historyClearedAt: suspend () -> Long?,
    /** Runs after definitions from another device were stored, with the ids that changed. */
    private val onDefinitionsChanged: suspend (Set<String>) -> Unit,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    suspend fun sync(): SyncRecordDelivery {
        val key = rootKey() ?: return SyncRecordDelivery.DELIVERED
        return try {
            val devices = transport.listDevices()
            val self =
                devices.firstOrNull { it.deviceId == transport.currentDeviceId() }
                    ?: return SyncRecordDelivery.DELIVERED
            val inbox = Inbox(devices, key)
            val outgoing = reconcileDefinitions(inbox) + reconcileEntries(inbox)
            publish(outgoing, Writer(self, key))
            SyncRecordDelivery.DELIVERED
        } catch (failure: CheckpointSyncException) {
            failure.delivery
        } finally {
            key.fill(0)
        }
    }

    private suspend fun reconcileDefinitions(inbox: Inbox): List<Outgoing> {
        val remote = transport.fetch(EncryptedRecordNamespace.Checkpoints).associateBy { it.recordId.lowercase() }
        val local = repository.syncableDefinitions().associateBy { it.definition.id.lowercase() }
        val changed = mutableSetOf<String>()
        for ((id, record) in remote) {
            val known = local[id]
            if (known != null && !record.isNewerThan(known.updatedAt)) continue
            val incoming = inbox.definition(record, known) ?: continue
            if (repository.applyRemote(incoming)) changed += incoming.definition.id
        }
        if (changed.isNotEmpty()) onDefinitionsChanged(changed)
        return local.mapNotNull { (id, checkpoint) ->
            Outgoing.Definition(checkpoint, nextVersion(remote[id], checkpoint.updatedAt) ?: return@mapNotNull null)
        }
    }

    private suspend fun reconcileEntries(inbox: Inbox): List<Outgoing> {
        val remote =
            transport.fetch(EncryptedRecordNamespace.CheckpointEntries).associateBy { it.recordId.lowercase() }
        val local =
            repository.syncableEntries().associateBy {
                it.record.response.id
                    .lowercase()
            }
        val clearedAt = historyClearedAt()?.let(Instant::ofEpochMilli)
        for ((id, record) in remote) {
            val known = local[id]
            if (known != null && !record.isNewerThan(known.updatedAt)) continue
            val incoming = inbox.entry(record) ?: continue
            if (clearedAt != null &&
                !incoming.record.response.firedAt
                    .isAfter(clearedAt)
            ) {
                continue
            }
            repository.applyRemote(incoming)
        }
        return local.mapNotNull { (id, entry) ->
            Outgoing.Entry(entry, nextVersion(remote[id], entry.updatedAt) ?: return@mapNotNull null)
        }
    }

    private suspend fun publish(
        outgoing: List<Outgoing>,
        writer: Writer,
    ) {
        var conflicts = 0
        for (item in outgoing.take(MAX_UPLOADS_PER_PASS)) {
            val counter = reserveWriterCounter() ?: return
            val record = runCatching { writer.seal(item, counter) }.getOrNull() ?: continue
            when (val status = transport.upload(record)) {
                // Another device wrote first. The next pass reads its version and compares again.
                409 -> {
                    conflicts += 1
                    if (conflicts >= MAX_CONFLICTS_PER_PASS) return
                }

                else -> {
                    val delivery = CurfewSyncCoordinator.classifyHttpStatus(status)
                    // One record the server calls malformed must not hold back the others.
                    if (delivery != SyncRecordDelivery.DELIVERED && delivery != SyncRecordDelivery.PARSE_ERROR) {
                        throw CheckpointSyncException(delivery)
                    }
                }
            }
        }
    }

    /** The version to upload a local change as, or null when the account already has it or something newer. */
    private fun nextVersion(
        remote: EncryptedRecord?,
        localUpdatedAt: Instant,
    ): Long? {
        if (remote == null) return 1L
        val remoteUpdatedAt = remote.updatedAtOrNull() ?: return remote.version + 1L
        return (remote.version + 1L).takeIf { localUpdatedAt.toEpochMilli() > remoteUpdatedAt.toEpochMilli() }
    }

    private fun EncryptedRecord.isNewerThan(local: Instant): Boolean =
        (updatedAtOrNull() ?: return false).toEpochMilli() > local.toEpochMilli()

    private sealed interface Outgoing {
        val version: Long

        data class Definition(
            val checkpoint: SyncableCheckpoint,
            override val version: Long,
        ) : Outgoing

        data class Entry(
            val entry: SyncableEntry,
            override val version: Long,
        ) : Outgoing
    }

    private inner class Writer(
        private val self: AccountDeviceEnrollment,
        private val key: ByteArray,
    ) {
        private val sealer = EncryptedRecordSealer(signer)

        fun seal(
            item: Outgoing,
            counter: Long,
        ): EncryptedRecord? =
            when (item) {
                is Outgoing.Definition -> {
                    CheckpointRecordFactory.buildDefinitionRecord(
                        definition = item.checkpoint.definition,
                        rootKey = key,
                        writerDeviceId = self.deviceId,
                        writerCounter = counter,
                        version = item.version,
                        keyEpoch = self.keyEpoch,
                        deleted = item.checkpoint.deleted,
                        updatedAt = item.checkpoint.updatedAt,
                        sealer = sealer,
                    )
                }

                is Outgoing.Entry -> {
                    CheckpointRecordFactory.buildEntryRecord(
                        record = item.entry.record,
                        zoneId = zone(),
                        rootKey = key,
                        writerDeviceId = self.deviceId,
                        writerCounter = counter,
                        version = item.version,
                        keyEpoch = self.keyEpoch,
                        updatedAt = item.entry.updatedAt,
                        sealer = sealer,
                    )
                }
            }
    }

    /** Verifies, decrypts, and decodes account records. A record that fails any step yields null. */
    private class Inbox(
        private val devices: List<AccountDeviceEnrollment>,
        private val key: ByteArray,
    ) {
        /** [known] supplies the body for a tombstone that carries only an id. */
        fun definition(
            record: EncryptedRecord,
            known: SyncableCheckpoint?,
        ): SyncableCheckpoint? {
            val decoded = open(record) { CheckpointSyncCodec.decodeDefinition(it) } ?: return null
            val definition = decoded.definition ?: known?.definition?.takeIf { decoded.deleted } ?: return null
            if (!definition.id.equals(record.recordId, ignoreCase = true)) return null
            val updatedAt = record.updatedAtOrNull() ?: return null
            return SyncableCheckpoint(definition, decoded.deleted, updatedAt)
        }

        fun entry(record: EncryptedRecord): SyncableEntry? {
            val decoded = open(record) { CheckpointEntryCodec.decodeEntry(it) } ?: return null
            if (!decoded.response.id.equals(record.recordId, ignoreCase = true)) return null
            return SyncableEntry(decoded, record.updatedAtOrNull() ?: return null)
        }

        private fun <T> open(
            record: EncryptedRecord,
            decode: (String) -> T,
        ): T? {
            val writer =
                devices.firstOrNull { it.deviceId == record.writerDeviceId && it.keyEpoch == record.keyEpoch }
                    ?: return null
            return runCatching {
                val verifier = DeviceSignatureVerifier(writer.signingPublicKeyJwk.x, writer.signingPublicKeyJwk.y)
                decode(EncryptedRecordOpener(verifier).open(record, key).toString(Charsets.UTF_8))
            }.getOrNull()
        }
    }

    private companion object {
        // Each upload is two requests, so a long first backfill continues on the next pass.
        const val MAX_UPLOADS_PER_PASS = 200
        const val MAX_CONFLICTS_PER_PASS = 3
    }
}

internal fun EncryptedRecord.updatedAtOrNull(): Instant? = runCatching { Instant.parse(updatedAt) }.getOrNull()

/** Runs a checkpoint pass and turns an unexpected failure into a retryable result. */
internal suspend fun CheckpointSynchronizer.syncOrRetryLater(): SyncRecordDelivery =
    suspendRunCatching { sync() }.getOrDefault(SyncRecordDelivery.IO_ERROR)
