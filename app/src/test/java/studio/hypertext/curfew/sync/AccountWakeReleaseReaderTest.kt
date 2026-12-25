package studio.hypertext.curfew.sync

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.hypertext.curfew.alarm.AlarmCampaignState
import studio.hypertext.curfew.alarm.AlarmRecurrencePolicy
import studio.hypertext.curfew.protocols.AccountDeviceEnrollment
import studio.hypertext.curfew.protocols.EncryptedRecord
import studio.hypertext.curfew.protocols.EncryptedRecordNamespace
import studio.hypertext.curfew.security.EncryptedRecordSealer
import java.security.KeyPair
import java.time.Instant

/** Unlocking the Mac in the morning stops the phone's alarm, and nothing weaker does. */
class AccountWakeReleaseReaderTest {
    private val macKeys = generateRecordKeys()
    private val phoneKeys = generateRecordKeys()
    private val account = FakeRecords()
    private val rootKey = ByteArray(32) { it.toByte() }
    private val reader =
        AccountWakeReleaseReader(account, rootKey = { rootKey.copyOf() }, now = { START.plusSeconds(300) })

    @Test
    fun anUnlockOnAnotherDeviceStopsTheRingingAlarm() =
        runBlocking {
            account.records += release(at = START.plusSeconds(40))

            val released = reader.release(ringing()) as AlarmCampaignState.Satisfied

            assertEquals(CAMPAIGN, released.campaignId)
            assertEquals(START.plusSeconds(40), released.satisfiedAt)
        }

    @Test
    fun anUnlockStopsTheAlarmBetweenRings() =
        runBlocking {
            account.records += release(at = START.plusSeconds(130))

            assertTrue(reader.release(quiet()) is AlarmCampaignState.Satisfied)
        }

    @Test
    fun aClockSlightlyBehindStillStopsTheAlarm() =
        runBlocking {
            account.records += release(at = START.minusSeconds(20))

            val released = reader.release(ringing()) as AlarmCampaignState.Satisfied

            assertEquals(START, released.satisfiedAt)
        }

    @Test
    fun yesterdaysUnlockDoesNotStopTodaysAlarm() =
        runBlocking {
            account.records += release(at = START.minusSeconds(86_400))

            assertNull(reader.release(ringing()))
        }

    @Test
    fun anUnlockDatedInTheFutureIsIgnored() =
        runBlocking {
            account.records += release(at = START.plusSeconds(3_600))

            assertNull(reader.release(ringing()))
        }

    @Test
    fun anAlarmThatHasNotStartedIsLeftAlone() =
        runBlocking {
            account.records += release(at = START.minusSeconds(20))

            assertNull(reader.release(AlarmCampaignState.Scheduled(CAMPAIGN, START, POLICY, setOf(PHONE))))
            assertEquals(0, account.fetches)
        }

    @Test
    fun thisPhonesOwnRecordDoesNotCount() =
        runBlocking {
            account.records += release(at = START.plusSeconds(40), device = PHONE, keys = phoneKeys)

            assertNull(reader.release(ringing()))
        }

    @Test
    fun aRecordTheAccountsDevicesDidNotSignIsIgnored() =
        runBlocking {
            account.records += release(at = START.plusSeconds(40), keys = generateRecordKeys())
            account.records += release(at = START.plusSeconds(41), key = ByteArray(32))
            account.records += release(at = START.plusSeconds(42), device = "dddddddd-0000-4000-8000-000000000009")

            assertNull(reader.release(ringing()))
        }

    @Test
    fun aRemovedDeviceCannotStopTheAlarm() =
        runBlocking {
            account.records += release(at = START.plusSeconds(40))
            account.devices.removeAll { it.deviceId == MAC }

            assertNull(reader.release(ringing()))
        }

    private fun release(
        at: Instant,
        device: String = MAC,
        keys: KeyPair = macKeys,
        key: ByteArray = rootKey,
    ): EncryptedRecord =
        EncryptedRecordSealer { signRecord(keys, it) }.seal(
            plaintextCanonical =
                """{"campaignId":"$OTHER_CAMPAIGN","releasedAt":"$at","result":"satisfied","satisfyingDeviceId":"$device"}"""
                    .toByteArray(),
            rootKey = key,
            namespace = EncryptedRecordNamespace.Campaigns,
            keyEpoch = TEST_KEY_EPOCH,
            recordId = "33333333-2222-4333-8444-555555555555",
            updatedAt = at,
            version = 1,
            writerCounter = 1,
            writerDeviceId = device,
        )

    private fun ringing() =
        AlarmCampaignState.Ringing(
            CAMPAIGN,
            attempt = 1,
            ringStartedAt = START,
            ringEndsAt = START.plus(POLICY.ringDuration),
            policy = POLICY,
            selectedDeviceIds = setOf(PHONE),
        )

    private fun quiet() =
        AlarmCampaignState.Quiet(
            CAMPAIGN,
            completedAttempt = 1,
            nextAttemptAt = START.plus(POLICY.ringDuration).plus(POLICY.quietDuration),
            policy = POLICY,
            selectedDeviceIds = setOf(PHONE),
        )

    private inner class FakeRecords : CheckpointSyncTransport {
        val devices = mutableListOf(testEnrollment(MAC, macKeys), testEnrollment(PHONE, phoneKeys))
        val records = mutableListOf<EncryptedRecord>()
        var fetches = 0

        override fun currentDeviceId(): String = PHONE

        override suspend fun listDevices(): List<AccountDeviceEnrollment> = devices

        override suspend fun fetch(namespace: EncryptedRecordNamespace): List<EncryptedRecord> {
            fetches += 1
            return records.filter { it.namespace == namespace }
        }

        override suspend fun upload(record: EncryptedRecord): Int = error("Reading a release never uploads")
    }

    private companion object {
        const val CAMPAIGN = "11111111-2222-4333-8444-555555555555"
        const val OTHER_CAMPAIGN = "22222222-2222-4333-8444-555555555555"
        const val MAC = "dddddddd-0000-4000-8000-000000000001"
        const val PHONE = "dddddddd-0000-4000-8000-000000000002"
        val START: Instant = Instant.parse("2026-12-28T15:00:00Z")
        val POLICY = AlarmRecurrencePolicy.default()
    }
}
