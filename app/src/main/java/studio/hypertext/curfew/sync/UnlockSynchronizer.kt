package studio.hypertext.curfew.sync

import studio.hypertext.curfew.di.suspendRunCatching
import studio.hypertext.curfew.persistence.UnlockRepository
import studio.hypertext.curfew.protocols.AccountDeviceEnrollment
import studio.hypertext.curfew.protocols.EncryptedRecord
import studio.hypertext.curfew.protocols.EncryptedRecordNamespace
import studio.hypertext.curfew.protocols.UnlockRecordV1
import studio.hypertext.curfew.security.EncryptedRecordSealer
import studio.hypertext.curfew.security.RecordSigner
import studio.hypertext.curfew.unlock.UnlockRecordCodec
import java.time.Instant

/**
 * Shares early unlocks between the account's devices.
 *
 * Each pass compares both sides by record ID, keeps what other devices wrote, and sends what this
 * phone wrote. A record is written once and never changed. Nothing is queued, so a record the
 * account does not take cannot hold up the wake and checkpoint records.
 */
internal class UnlockSynchronizer(
    private val repository: UnlockRepository,
    private val transport: CheckpointSyncTransport,
    private val rootKey: () -> ByteArray?,
    private val signer: RecordSigner,
    /** Reserves the next writer counter, or returns null while an older record still waits for delivery. */
    private val reserveWriterCounter: suspend () -> Long?,
) {
    suspend fun sync(): SyncRecordDelivery {
        val key = rootKey() ?: return SyncRecordDelivery.DELIVERED
        return try {
            val devices = transport.listDevices()
            val self =
                devices.firstOrNull { it.deviceId == transport.currentDeviceId() }
                    ?: return SyncRecordDelivery.DELIVERED
            val remote = transport.fetch(EncryptedRecordNamespace.Unlocks).associateBy { it.recordId }
            val known = repository.all()
            receive(remote - known.map { it.record.id }.toSet(), AccountRecordInbox(devices, key))
            send(known.filter { it.madeHere && it.record.id !in remote }.map { it.record }, self, key)
            SyncRecordDelivery.DELIVERED
        } catch (failure: CheckpointSyncException) {
            // A service that does not know this kind of record yet says so. The next pass asks again.
            failure.delivery.takeUnless { it == SyncRecordDelivery.PARSE_ERROR } ?: SyncRecordDelivery.DELIVERED
        } finally {
            key.fill(0)
        }
    }

    private suspend fun receive(
        unseen: Map<String, EncryptedRecord>,
        inbox: AccountRecordInbox,
    ) = repository.keepFromAccount(
        unseen.mapNotNull { (id, record) -> inbox.open(record, UnlockRecordCodec::decode)?.takeIf { it.id == id } },
    )

    private suspend fun send(
        unsent: List<UnlockRecordV1>,
        self: AccountDeviceEnrollment,
        key: ByteArray,
    ) {
        val sealer = EncryptedRecordSealer(signer)
        // A record outside the shared format, such as an old reason over the limit, stays on this phone.
        val sendable =
            unsent.mapNotNull { unlock ->
                val targets = unlock.targetDeviceIds.ifEmpty { listOf(self.deviceId) }
                UnlockRecordCodec.encode(unlock.copy(targetDeviceIds = targets))?.let { unlock to it }
            }
        for ((unlock, plaintext) in sendable.take(MAX_UPLOADS_PER_PASS)) {
            val counter = reserveWriterCounter() ?: return
            val record =
                sealer.seal(
                    plaintextCanonical = plaintext.toByteArray(Charsets.UTF_8),
                    rootKey = key,
                    namespace = EncryptedRecordNamespace.Unlocks,
                    keyEpoch = self.keyEpoch,
                    recordId = unlock.id,
                    updatedAt = Instant.parse(unlock.startsAt),
                    version = 1L,
                    writerCounter = counter,
                    writerDeviceId = self.deviceId,
                )
            val status = transport.upload(record)
            // The account already has this record, so there is nothing left to send for it.
            if (status == HTTP_CONFLICT) continue
            val delivery = CurfewSyncCoordinator.classifyHttpStatus(status)
            if (delivery != SyncRecordDelivery.DELIVERED) throw CheckpointSyncException(delivery)
        }
    }

    private companion object {
        const val HTTP_CONFLICT = 409

        // Each upload is two requests, so a long first copy continues on the next pass.
        const val MAX_UPLOADS_PER_PASS = 200
    }
}

/** Runs an unlock pass and turns an unexpected failure into a retryable result. */
internal suspend fun UnlockSynchronizer.syncOrRetryLater(): SyncRecordDelivery =
    suspendRunCatching { sync() }.getOrDefault(SyncRecordDelivery.IO_ERROR)
