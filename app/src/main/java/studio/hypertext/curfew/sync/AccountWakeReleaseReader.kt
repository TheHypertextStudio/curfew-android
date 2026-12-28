package studio.hypertext.curfew.sync

import kotlinx.serialization.decodeFromString
import studio.hypertext.curfew.alarm.AlarmCampaignEngine
import studio.hypertext.curfew.alarm.AlarmCampaignState
import studio.hypertext.curfew.alarm.campaignStartedAt
import studio.hypertext.curfew.protocols.EncryptedRecordNamespace
import studio.hypertext.curfew.protocols.WakeOutcome
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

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
    private val now: () -> Instant = Clock.System::now,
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
            val inbox = AccountRecordInbox(transport.listDevices(), key)
            candidates
                .mapNotNull { inbox.open(it, ::releasedAt) }
                .filter { it in accepted }
                .minOrNull()
                ?.let { AlarmCampaignEngine().satisfy(local, maxOf(it, startedAt), CONDITION_LABEL) }
        } finally {
            key.fill(0)
        }
    }

    private fun releasedAt(plaintext: String): Instant =
        Instant.parse(checkpointWireJson.decodeFromString<WakeOutcome>(plaintext).releasedAt)

    private operator fun ClosedRange<Instant>.contains(at: Instant?): Boolean =
        at != null && at >= start && at <= endInclusive

    private companion object {
        /** Covers two devices whose clocks disagree a little when the owner unlocks one as the alarm starts. */
        val CLOCK_SKEW: Duration = 2.minutes
        const val CONDITION_LABEL = "Unlocked on another device"
    }
}
