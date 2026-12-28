package studio.hypertext.curfew.nearby

import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import studio.hypertext.curfew.alarm.AlarmCampaignState
import studio.hypertext.curfew.protocols.AccountDeviceEnrollment
import studio.hypertext.curfew.protocols.EncryptedRecord
import studio.hypertext.curfew.protocols.EncryptedRecordNamespace
import studio.hypertext.curfew.sync.AccountWakeReleaseReader
import studio.hypertext.curfew.sync.CheckpointSyncTransport
import studio.hypertext.curfew.sync.checkpointWireJson
import java.io.IOException
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Checks an unlock heard over the local network by the same rules as one from the account service.
 *
 * The device list comes from the service when it answers, so a removed device stops counting at once.
 * The saved list is used only when the service can't be reached, never when it refuses this phone.
 */
internal class NearbyWakeReleaseReader(
    private val account: CheckpointSyncTransport,
    private val savedDevices: () -> List<AccountDeviceEnrollment>?,
    private val rootKey: () -> ByteArray?,
    private val now: () -> Instant = Clock.System::now,
    private val serviceTimeout: Duration = 4.seconds,
) {
    /** The state [local] ends in because of [recordJson], or null when it keeps going. */
    suspend fun release(
        recordJson: String,
        local: AlarmCampaignState,
    ): AlarmCampaignState? {
        val record =
            try {
                checkpointWireJson.decodeFromString<EncryptedRecord>(recordJson)
            } catch (_: SerializationException) {
                return null
            }
        val nearby =
            object : CheckpointSyncTransport by account {
                override suspend fun fetch(namespace: EncryptedRecordNamespace) =
                    listOf(record).filter { it.namespace == namespace }

                override suspend fun listDevices() = trustedDevices()
            }
        return AccountWakeReleaseReader(nearby, rootKey, now).release(local)
    }

    private suspend fun trustedDevices(): List<AccountDeviceEnrollment> =
        try {
            withTimeoutOrNull(serviceTimeout) { account.listDevices() }
        } catch (_: IOException) {
            null
        } ?: savedDevices().orEmpty()
}
