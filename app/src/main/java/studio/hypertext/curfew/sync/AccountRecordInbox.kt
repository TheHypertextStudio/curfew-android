package studio.hypertext.curfew.sync

import studio.hypertext.curfew.protocols.AccountDeviceEnrollment
import studio.hypertext.curfew.protocols.EncryptedRecord
import studio.hypertext.curfew.security.DeviceSignatureVerifier
import studio.hypertext.curfew.security.EncryptedRecordOpener

/**
 * Opens account records. A record counts only when a device enrolled on the account signed it
 * under that device's current key epoch, so the sync service cannot add or change one itself.
 */
internal class AccountRecordInbox(
    private val devices: List<AccountDeviceEnrollment>,
    private val rootKey: ByteArray,
) {
    /** Verifies, decrypts, and decodes [record]. Returns null when any step fails. */
    fun <T : Any> open(
        record: EncryptedRecord,
        decode: (String) -> T?,
    ): T? {
        val writer =
            devices.firstOrNull { it.deviceId == record.writerDeviceId && it.keyEpoch == record.keyEpoch }
                ?: return null
        return runCatching {
            val verifier = DeviceSignatureVerifier(writer.signingPublicKeyJwk.x, writer.signingPublicKeyJwk.y)
            decode(EncryptedRecordOpener(verifier).open(record, rootKey).toString(Charsets.UTF_8))
        }.getOrNull()
    }
}
