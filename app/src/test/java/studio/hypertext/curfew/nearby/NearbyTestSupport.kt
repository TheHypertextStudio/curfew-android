package studio.hypertext.curfew.nearby

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import studio.hypertext.curfew.protocols.AccountDeviceEnrollment
import studio.hypertext.curfew.protocols.EncryptedRecord
import studio.hypertext.curfew.protocols.EncryptedRecordNamespace
import studio.hypertext.curfew.sync.CheckpointSyncTransport
import kotlin.io.encoding.Base64

/** Samples from curfew-protocols that Curfew for Mac tests against too. */
@Serializable
internal class NearbyUnlockSamples(
    val description: String,
    val accountRootKey: String,
    val releasedAt: String,
    val devices: List<AccountDeviceEnrollment>,
    val cases: List<Case>,
) {
    @Serializable
    internal class Case(
        val id: String,
        val description: String,
        val packet: String,
        val opens: String,
        val unlocks: Boolean,
        val record: String? = null,
    ) {
        val packetBytes: ByteArray get() = decode(packet)
    }

    val rootKey: ByteArray get() = decode(accountRootKey)

    fun case(id: String): Case = cases.single { it.id == id }

    internal companion object {
        val shared: NearbyUnlockSamples =
            Json.decodeFromString(
                checkNotNull(NearbyUnlockSamples::class.java.getResource("/nearby-unlock.json")).readText(),
            )

        private fun decode(value: String): ByteArray =
            Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL).decode(value)
    }
}

/** Every carrier made by one of these hears what the others send, like devices on one Wi-Fi. */
internal class FakeWifi {
    private val listeners = mutableMapOf<NearbyUnlockCarrier, (ByteArray) -> Unit>()
    val sent = mutableListOf<ByteArray>()

    val connected: Int get() = listeners.size

    fun carrier(): NearbyUnlockCarrier =
        object : NearbyUnlockCarrier {
            override fun open(onPacket: (ByteArray) -> Unit) {
                listeners[this] = onPacket
            }

            override fun send(packet: ByteArray) {
                sent += packet
                listeners.values.toList().forEach { it(packet) }
            }

            override fun close() {
                listeners.remove(this)
            }
        }
}

/** The account service, as far as checking a nearby unlock needs it. */
internal class FakeAccount(
    private val deviceId: String,
    private val devices: suspend () -> List<AccountDeviceEnrollment>,
) : CheckpointSyncTransport {
    override fun currentDeviceId(): String = deviceId

    override suspend fun listDevices(): List<AccountDeviceEnrollment> = devices()

    override suspend fun fetch(namespace: EncryptedRecordNamespace): List<EncryptedRecord> =
        error("a nearby unlock must not read the account's records")

    override suspend fun upload(record: EncryptedRecord): Int = error("a nearby unlock must not upload")
}
