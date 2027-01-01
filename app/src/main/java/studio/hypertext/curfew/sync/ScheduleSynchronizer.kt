package studio.hypertext.curfew.sync

import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import studio.hypertext.curfew.alarm.WeekPlan
import studio.hypertext.curfew.alarm.loosensWithin
import studio.hypertext.curfew.alarm.sharedOver
import studio.hypertext.curfew.alarm.takingTimesFrom
import studio.hypertext.curfew.di.suspendRunCatching
import studio.hypertext.curfew.protocols.AccountDeviceEnrollment
import studio.hypertext.curfew.protocols.AccountScheduleV1
import studio.hypertext.curfew.protocols.EncryptedRecord
import studio.hypertext.curfew.protocols.EncryptedRecordNamespace
import studio.hypertext.curfew.security.EncryptedRecordSealer
import studio.hypertext.curfew.security.RecordSigner
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * The week this phone and the account last agreed on.
 *
 * @property plan This phone's week at that time. A different week now means the person edited it.
 * @property updatedAt When the newest shared record read by then was written.
 */
internal data class AgreedWeek(
    val plan: WeekPlan,
    val updatedAt: Instant,
)

/** The phone's side of the shared week. */
internal interface SharedWeekStore {
    /** The repeating week of the alarm that is on, or null when there is none to share. */
    suspend fun localPlan(): WeekPlan?

    /** Saves [plan] as the alarm's week. */
    suspend fun adopt(plan: WeekPlan)

    /** What [remember] last stored. */
    suspend fun agreed(): AgreedWeek?

    /** Stores what the phone and the account now agree on. */
    suspend fun remember(week: AgreedWeek)
}

/**
 * Shares the week of bedtimes and alarms with the account's other devices.
 *
 * Signing in changes neither side: the first pass only notes what both have. After that, an edit on
 * this phone is written over the account's week, and a newer week from another device sets this
 * phone's times. Neither ever turns this phone's alarm on or off, and the phone does not start a
 * shared week where the account has none. A change that would drop or delay an alarm or a bedtime
 * due in the next 24 hours waits until it no longer would.
 */
internal class ScheduleSynchronizer(
    private val week: SharedWeekStore,
    private val transport: CheckpointSyncTransport,
    private val rootKey: () -> ByteArray?,
    private val signer: RecordSigner,
    /** Reserves the next writer counter, or returns null while an older record still waits for delivery. */
    private val reserveWriterCounter: suspend () -> Long?,
    private val now: () -> Instant = Clock.System::now,
    private val zone: () -> TimeZone = TimeZoneContext.System::currentTimeZone,
) {
    suspend fun sync(): SyncRecordDelivery {
        val local = week.localPlan() ?: return SyncRecordDelivery.DELIVERED
        val key = rootKey() ?: return SyncRecordDelivery.DELIVERED
        return try {
            val devices = transport.listDevices()
            val self = devices.firstOrNull { it.deviceId == transport.currentDeviceId() }
            if (self != null) converge(local, self, devices, key)
            SyncRecordDelivery.DELIVERED
        } catch (failure: CheckpointSyncException) {
            failure.delivery.takeUnless { it == SyncRecordDelivery.PARSE_ERROR } ?: SyncRecordDelivery.DELIVERED
        } finally {
            key.fill(0)
        }
    }

    private suspend fun converge(
        local: WeekPlan,
        self: AccountDeviceEnrollment,
        devices: List<AccountDeviceEnrollment>,
        key: ByteArray,
    ) {
        val records = transport.fetch(EncryptedRecordNamespace.AccountSettings)
        val inbox = AccountRecordInbox(devices, key)
        val newest =
            records
                .mapNotNull { record -> inbox.open(record, SharedScheduleCodec::decode)?.let { record to it } }
                .maxWithOrNull(compareBy({ Instant.parse(it.first.updatedAt) }, { it.first.version }))
        val newestAt = newest?.let { Instant.parse(it.first.updatedAt) }
        val agreed = week.agreed()
        when {
            agreed == null -> week.remember(AgreedWeek(local, newestAt ?: Instant.fromEpochSeconds(0)))

            // With no shared week yet, note the edit so it cannot later replace a week written after it.
            newest == null -> if (local != agreed.plan) week.remember(AgreedWeek(local, agreed.updatedAt))

            local != agreed.plan -> publish(local, newest.second, records, self, key)

            newestAt != null && newestAt > agreed.updatedAt -> receive(local, newest.second, newestAt)
        }
    }

    private suspend fun receive(
        local: WeekPlan,
        schedule: AccountScheduleV1,
        writtenAt: Instant,
    ) {
        val remote = local.takingTimesFrom(SharedScheduleCodec.days(schedule))
        // A week this phone cannot hold leaves its alarm alone.
        if (remote == null) {
            week.remember(AgreedWeek(local, writtenAt))
            return
        }
        if (local.loosensWithin(remote, now(), zone())) return
        // A phone that cannot arm the alarm yet, for example without its permission, asks again later.
        if (remote != local && suspendRunCatching { week.adopt(remote) }.isFailure) return
        week.remember(AgreedWeek(remote, writtenAt))
    }

    private suspend fun publish(
        local: WeekPlan,
        previous: AccountScheduleV1,
        records: List<EncryptedRecord>,
        self: AccountDeviceEnrollment,
        key: ByteArray,
    ) {
        val writtenAt = now()
        val days = local.sharedOver(SharedScheduleCodec.days(previous))
        // A week the shared format cannot hold stays on this phone.
        if (days == null) {
            week.remember(AgreedWeek(local, writtenAt))
            return
        }
        val counter = reserveWriterCounter() ?: return
        val record =
            EncryptedRecordSealer(signer).seal(
                plaintextCanonical =
                    SharedScheduleCodec
                        .encode(SharedScheduleCodec.schedule(days, previous))
                        .toByteArray(Charsets.UTF_8),
                rootKey = key,
                namespace = EncryptedRecordNamespace.AccountSettings,
                keyEpoch = self.keyEpoch,
                recordId = self.deviceId,
                updatedAt = writtenAt,
                version = (records.firstOrNull { it.recordId == self.deviceId }?.version ?: 0L) + 1L,
                writerCounter = counter,
                writerDeviceId = self.deviceId,
            )
        val status = transport.upload(record)
        // Another pass got there first. The next one reads it and tries again.
        if (status == HTTP_CONFLICT) return
        val delivery = CurfewSyncCoordinator.classifyHttpStatus(status)
        if (delivery != SyncRecordDelivery.DELIVERED) throw CheckpointSyncException(delivery)
        week.remember(AgreedWeek(local, writtenAt))
    }

    private companion object {
        const val HTTP_CONFLICT = 409
    }
}

/** Runs a schedule pass and turns an unexpected failure into a retryable result. */
internal suspend fun ScheduleSynchronizer.syncOrRetryLater(): SyncRecordDelivery =
    suspendRunCatching { sync() }.getOrDefault(SyncRecordDelivery.IO_ERROR)
