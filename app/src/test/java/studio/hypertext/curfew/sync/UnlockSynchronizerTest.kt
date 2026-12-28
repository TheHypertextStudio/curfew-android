package studio.hypertext.curfew.sync

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.hypertext.curfew.enforcement.WorkBlockExitRecord
import studio.hypertext.curfew.persistence.AlarmRecoveryAuditEntity
import studio.hypertext.curfew.persistence.FakeUnlockDao
import studio.hypertext.curfew.persistence.UnlockRepository
import studio.hypertext.curfew.protocols.AccountDeviceEnrollment
import studio.hypertext.curfew.protocols.EncryptedRecord
import studio.hypertext.curfew.protocols.EncryptedRecordNamespace
import studio.hypertext.curfew.security.EncryptedRecordSealer
import studio.hypertext.curfew.unlock.EarlyUnlocks
import studio.hypertext.curfew.unlock.UnlockRecordCodec
import kotlin.time.Instant

/** Runs two devices against an in-memory account that writes each record once, as the sync service does. */
class UnlockSynchronizerTest {
    private val account = FakeAccount()
    private val phone = Device("dddddddd-0000-4000-8000-000000000001")
    private val tablet = Device("dddddddd-0000-4000-8000-000000000002")

    @Test
    fun anEarlyUnlockReachesTheOtherDeviceWithItsReason() =
        runBlocking {
            phone.exits += exit(1)
            phone.sync()
            tablet.sync()

            val received = tablet.repository.all().single()
            assertFalse(received.madeHere)
            assertEquals("Reason 1", received.record.reason)
            assertEquals("Block 1", received.record.label)
            assertEquals(listOf(phone.id), received.record.targetDeviceIds)
            val sent = account.records.values.single()
            assertEquals(received.record.id, sent.recordId)
            assertFalse(sent.toString().contains("Reason 1"))
        }

    @Test
    fun olderHistoryIsCopiedOnceHoweverOftenItIsRead() =
        runBlocking {
            phone.exits += listOf(exit(1), exit(2))
            phone.recoveries += AlarmRecoveryAuditEntity("legacy-request", "campaign", "Broken sink", 5L)
            repeat(3) {
                phone.sync()
                tablet.sync()
            }

            assertEquals(3, phone.repository.all().size)
            assertEquals(3, tablet.repository.all().size)
            assertEquals(3, account.uploads)
        }

    @Test
    fun aLongHistoryIsSentAFewRecordsAtATimeUntilAllHaveArrived() =
        runBlocking {
            phone.exits += (1..25).map { exit(it) }

            val sent =
                List(4) {
                    phone.sync()
                    account.records.size
                }

            assertEquals(listOf(10, 20, 25, 25), sent)
        }

    @Test
    fun aReasonOverTheLimitStaysOnThePhoneWhole() =
        runBlocking {
            phone.exits += exit(1).copy(reason = "a".repeat(501))
            phone.exits += exit(2)
            phone.sync()

            assertEquals(1, account.records.size)
            assertTrue(phone.repository.all().any { it.record.reason.length == 501 })
        }

    @Test
    fun aConflictIsDroppedAndTheNextRecordStillGoes() =
        runBlocking {
            phone.exits += listOf(exit(1), exit(2))
            account.conflictOnce = true

            assertEquals(SyncRecordDelivery.DELIVERED, phone.sync())
            assertEquals(1, account.records.size)
        }

    @Test
    fun aServiceThatRefusesUnlocksIsNotAFailureAndIsAskedOncePerPass() =
        runBlocking {
            phone.exits += listOf(exit(1), exit(2))
            account.forcedStatus = 400
            assertEquals(SyncRecordDelivery.DELIVERED, phone.sync())
            assertEquals(1, account.attempts)

            account.forcedStatus = null
            phone.sync()
            assertEquals(2, account.records.size)
        }

    @Test
    fun outagesAndSignInFailuresAreReportedForARetry() =
        runBlocking {
            phone.exits += exit(1)
            account.forcedStatus = 503
            assertEquals(SyncRecordDelivery.IO_ERROR, phone.sync())
            account.forcedStatus = 401
            assertEquals(SyncRecordDelivery.AUTH_ERROR, phone.sync())
        }

    @Test
    fun nothingIsSentWhileAnOlderRecordWaits() =
        runBlocking {
            phone.exits += exit(1)
            phone.outboxBlocked = true
            phone.sync()
            assertEquals(0, account.attempts)
        }

    @Test
    fun aRecordFromAnUnlistedKeyIsIgnored() =
        runBlocking {
            phone.exits += exit(1)
            phone.sync()
            account.devices[phone.id] = account.devices.getValue(tablet.id).copy(deviceId = phone.id)
            tablet.sync()
            assertTrue(tablet.repository.all().isEmpty())
        }

    @Test
    fun aRecordFromAnotherKeyEpochIsIgnored() =
        runBlocking {
            phone.exits += exit(1)
            phone.sync()
            account.devices[phone.id] = account.devices.getValue(phone.id).copy(keyEpoch = TEST_KEY_EPOCH + 1)
            tablet.sync()
            assertTrue(tablet.repository.all().isEmpty())
        }

    @Test
    fun aRecordFiledUnderAnotherIdIsIgnored() =
        runBlocking {
            val unlock = EarlyUnlocks.fromWorkBlockExit(exit(1)).copy(targetDeviceIds = listOf(phone.id))
            val misfiled =
                EncryptedRecordSealer { signRecord(phone.keys, it) }.seal(
                    plaintextCanonical = requireNotNull(UnlockRecordCodec.encode(unlock)).toByteArray(),
                    rootKey = rootKey(),
                    namespace = EncryptedRecordNamespace.Unlocks,
                    keyEpoch = TEST_KEY_EPOCH,
                    recordId = "eeeeeeee-0000-4000-8000-000000000009",
                    updatedAt = Instant.parse(unlock.startsAt),
                    version = 1,
                    writerCounter = 1,
                    writerDeviceId = phone.id,
                )
            account.records[misfiled.recordId] = misfiled
            tablet.sync()
            assertTrue(tablet.repository.all().isEmpty())
        }

    private fun exit(number: Int) =
        WorkBlockExitRecord("session-$number", "Block $number", "Reason $number", 0L, 1_800_000_000_000L + number)

    private inner class Device(
        val id: String,
    ) : CheckpointSyncTransport {
        val exits = mutableListOf<WorkBlockExitRecord>()
        val recoveries = mutableListOf<AlarmRecoveryAuditEntity>()
        val repository = UnlockRepository(FakeUnlockDao(), { exits.toList() }, { recoveries.toList() })
        val keys = generateRecordKeys()
        var outboxBlocked = false
        private var counter = 0L
        private val synchronizer =
            UnlockSynchronizer(
                repository = repository,
                transport = this,
                rootKey = ::rootKey,
                signer = { signRecord(keys, it) },
                reserveWriterCounter = { if (outboxBlocked) null else ++counter },
            )

        init {
            account.devices[id] = testEnrollment(id, keys)
        }

        suspend fun sync(): SyncRecordDelivery = synchronizer.sync()

        override fun currentDeviceId(): String = id

        override suspend fun listDevices(): List<AccountDeviceEnrollment> = account.devices.values.toList()

        override suspend fun fetch(namespace: EncryptedRecordNamespace): List<EncryptedRecord> =
            account.records.values.filter { it.namespace == namespace }

        override suspend fun upload(record: EncryptedRecord): Int = account.store(record)
    }

    private class FakeAccount {
        val devices = linkedMapOf<String, AccountDeviceEnrollment>()
        val records = linkedMapOf<String, EncryptedRecord>()
        var attempts = 0
        var uploads = 0
        var forcedStatus: Int? = null
        var conflictOnce = false

        fun store(record: EncryptedRecord): Int {
            attempts += 1
            forcedStatus?.let { return it }
            if (conflictOnce || record.recordId in records) {
                conflictOnce = false
                return 409
            }
            records[record.recordId] = record
            uploads += 1
            return 201
        }
    }

    private companion object {
        fun rootKey() = ByteArray(32) { it.toByte() }
    }
}
