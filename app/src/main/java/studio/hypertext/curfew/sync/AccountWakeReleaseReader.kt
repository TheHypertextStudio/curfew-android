package studio.hypertext.curfew.sync

import kotlinx.serialization.decodeFromString
import studio.hypertext.curfew.alarm.AlarmCampaignEngine
import studio.hypertext.curfew.alarm.AlarmCampaignState
import studio.hypertext.curfew.alarm.campaignStartedAt
import studio.hypertext.curfew.protocols.AccountDeviceEnrollment
import studio.hypertext.curfew.protocols.EncryptedRecord
import studio.hypertext.curfew.protocols.EncryptedRecordNamespace
import studio.hypertext.curfew.protocols.WakeOutcome
import studio.hypertext.curfew.security.DeviceSignatureVerifier
import studio.hypertext.curfew.security.EncryptedRecordOpener
import java.time.Duration
import java.time.Instant

/**
 * Finds a morning unlock made on another of the owner's devices, so this phone's alarm can stop.
 *
 * Only a record that an enrolled device signed and that opens with the account key counts, so the
 * sync service cannot stop an alarm by itself. An alarm that has not started is never stopped: a
 * wrongly canceled alarm is worse than one the owner has to stop.
 */
internal class AccountWakeReleaseReader(
    private val transport: CheckpointSyncTransport,
    private val rootKey: () -> ByteArray?,
    private val now: () -> Instant = Instant::now,
) {
    /** The state [local] ends in because of an unlock elsewhere, or null when it keeps going. */
    suspend fun release(local: AlarmCampaignState): AlarmCampaignState? {
        if (local !is AlarmCampaignState.Ringing && local !is AlarmCampaignState.Quiet) return null
        val key = rootKey() ?: return null
        return try {
            val startedAt = local.campaignStartedAt()
            val accepted = startedAt.minus(CLOCK_SKEW)..now().plus(CLOCK_SKEW)
            val self = transport.currentDeviceId()
            val candidates =
                transport
                    .fetch(EncryptedRecordNamespace.Campaigns)
                    .filter { it.writerDeviceId != self && it.updatedAtOrNull() in accepted }
            if (candidates.isEmpty()) return null
            val devices = transport.listDevices()
            candidates
                .mapNotNull { open(it, devices, key) }
                .filter { it in accepted }
                .minOrNull()
                ?.let { AlarmCampaignEngine().satisfy(local, maxOf(it, startedAt), CONDITION_LABEL) }
        } finally {
            key.fill(0)
        }
    }

    private fun open(
        record: EncryptedRecord,
        devices: List<AccountDeviceEnrollment>,
        key: ByteArray,
    ): Instant? {
        val writer =
            devices.firstOrNull { it.deviceId == record.writerDeviceId && it.keyEpoch == record.keyEpoch }
                ?: return null
        return runCatching {
            val verifier = DeviceSignatureVerifier(writer.signingPublicKeyJwk.x, writer.signingPublicKeyJwk.y)
            val plaintext = EncryptedRecordOpener(verifier).open(record, key).toString(Charsets.UTF_8)
            Instant.parse(checkpointWireJson.decodeFromString<WakeOutcome>(plaintext).releasedAt)
        }.getOrNull()
    }

    private operator fun ClosedRange<Instant>.contains(at: Instant?): Boolean =
        at != null && at >= start && at <= endInclusive

    private companion object {
        /** Covers two devices whose clocks disagree a little when the owner unlocks one as the alarm starts. */
        val CLOCK_SKEW: Duration = Duration.ofMinutes(2)
        const val CONDITION_LABEL = "Unlocked on another device"
    }
}
