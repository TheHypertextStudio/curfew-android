package studio.hypertext.curfew.account

import studio.hypertext.curfew.protocols.AccountDeviceEnrollment
import studio.hypertext.curfew.protocols.RootKeyEnvelope
import studio.hypertext.curfew.security.AccountRootKeyRecovery
import kotlin.time.Clock

interface PeerRootEnvelopeTransport {
    fun currentDeviceId(): String

    suspend fun listDevices(): List<AccountDeviceEnrollment>

    suspend fun putRootEnvelope(envelope: RootKeyEnvelope)
}

class PeerRootKeyDistributor(
    private val transport: PeerRootEnvelopeTransport,
    private val rootKeyProvider: () -> ByteArray?,
    private val envelopeSealer: (ByteArray, AccountDeviceEnrollment, String) -> RootKeyEnvelope =
        { rootKey, peer, createdAt ->
            AccountRootKeyRecovery.createRootEnvelope(
                rootKey = rootKey,
                recipientDeviceId = peer.deviceId,
                recipientPublicKey = peer.encryptionPublicKeyJwk,
                keyEpoch = peer.keyEpoch,
                createdAt = createdAt,
            )
        },
    private val now: () -> String = { Clock.System.now().toString() },
) {
    suspend fun distribute(): Int {
        val rootKey = rootKeyProvider() ?: return 0
        require(rootKey.size == 32) { "account root key must contain 256 bits" }
        return try {
            val currentDeviceId = transport.currentDeviceId()
            var count = 0
            for (peer in transport.listDevices()) {
                if (peer.deviceId != currentDeviceId) {
                    transport.putRootEnvelope(envelopeSealer(rootKey, peer, now()))
                    count += 1
                }
            }
            count
        } finally {
            rootKey.fill(0)
        }
    }
}
