package studio.hypertext.curfew.sync

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.hypertext.curfew.checkpoint.Answer
import studio.hypertext.curfew.checkpoint.CheckpointDefinition
import studio.hypertext.curfew.checkpoint.CheckpointQuestion
import studio.hypertext.curfew.checkpoint.CheckpointSchedule
import studio.hypertext.curfew.checkpoint.ResponseStatus
import studio.hypertext.curfew.persistence.CheckpointRepository
import studio.hypertext.curfew.persistence.FakeCheckpointDao
import studio.hypertext.curfew.protocols.AccountDeviceEnrollment
import studio.hypertext.curfew.protocols.AccountPublicKeyJWK
import studio.hypertext.curfew.protocols.Crv
import studio.hypertext.curfew.protocols.EncryptedRecord
import studio.hypertext.curfew.protocols.EncryptedRecordNamespace
import studio.hypertext.curfew.protocols.Kty
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.Base64

/** Runs two devices against an in-memory account that enforces the sync service's version and counter rules. */
class CheckpointSynchronizerTest {
    private val account = FakeAccount()
    private val phone = Device("dddddddd-0000-4000-8000-000000000001")
    private val tablet = Device("dddddddd-0000-4000-8000-000000000002")

    @Test
    fun definitionsAndAnswersReachTheOtherDevice() =
        runBlocking {
            phone.repository.save(definition())
            phone.answer(rating = 4)

            phone.sync()
            tablet.sync()

            assertEquals(listOf(definition()), tablet.repository.definitions())
            assertEquals(setOf(CHECKPOINT_ID), tablet.changedDefinitions)
            val entry = tablet.repository.allHistory().single()
            assertEquals(ResponseStatus.ANSWERED, entry.response.status)
            assertEquals(Answer.Rating(4), entry.response.answers["mood"])
            assertEquals("How was it?", entry.prompts["mood"])
            assertEquals(Answer.Choice(0), entry.response.answers["place"])
            assertEquals(listOf("Office"), entry.optionLabels["place"])
        }

    @Test
    fun receivedRecordsAreNotSentBack() =
        runBlocking {
            phone.repository.save(definition())
            phone.answer(rating = 4)
            phone.sync()
            val uploads = account.uploads

            repeat(2) {
                tablet.sync()
                phone.sync()
            }

            assertEquals(uploads, account.uploads)
        }

    @Test
    fun theNewestEditWinsOnBothDevices() =
        runBlocking {
            phone.repository.save(definition(name = "First"))
            phone.sync()
            tablet.sync()

            phone.repository.save(definition(name = "Phone edit"))
            tablet.now = phone.now.plusSeconds(60)
            tablet.repository.save(definition(name = "Tablet edit"))
            tablet.sync()
            phone.sync()
            tablet.sync()

            assertEquals(
                "Tablet edit",
                phone.repository
                    .definitions()
                    .single()
                    .name,
            )
            assertEquals(
                "Tablet edit",
                tablet.repository
                    .definitions()
                    .single()
                    .name,
            )
        }

    @Test
    fun anEditIsNewerThanACopyFromAClockThatRunsAhead() =
        runBlocking {
            tablet.now = phone.now.plusSeconds(3_600)
            tablet.repository.save(definition(name = "From the future"))
            tablet.sync()
            phone.sync()

            phone.repository.save(definition(name = "Later edit"))
            phone.sync()
            tablet.sync()

            assertEquals(
                "Later edit",
                tablet.repository
                    .definitions()
                    .single()
                    .name,
            )
        }

    @Test
    fun deletingACheckpointRemovesItFromTheOtherDevice() =
        runBlocking {
            phone.repository.save(definition())
            phone.sync()
            tablet.sync()

            phone.now = phone.now.plusSeconds(60)
            phone.repository.delete(CHECKPOINT_ID)
            phone.sync()
            tablet.changedDefinitions.clear()
            tablet.sync()

            assertTrue(tablet.repository.definitions().isEmpty())
            assertEquals(setOf(CHECKPOINT_ID), tablet.changedDefinitions)
        }

    @Test
    fun openPromptsStayOnTheDevice() =
        runBlocking {
            phone.repository.open(CHECKPOINT_ID, "Afternoon", phone.now)

            phone.sync()

            assertTrue(account.records.isEmpty())
        }

    @Test
    fun clearedHistoryDoesNotComeBack() =
        runBlocking {
            phone.answer(rating = 4)
            phone.sync()

            phone.clearedAt = phone.now.toEpochMilli()
            phone.repository.clearHistory()
            phone.sync()
            assertTrue(phone.repository.allHistory().isEmpty())

            tablet.now = phone.now.plusSeconds(60)
            tablet.answer(rating = 2)
            tablet.sync()
            phone.sync()
            assertEquals(
                Answer.Rating(2),
                phone.repository
                    .allHistory()
                    .single()
                    .response.answers["mood"],
            )
        }

    @Test
    fun recordsWaitWhileAnOlderRecordIsUndelivered() =
        runBlocking {
            phone.repository.save(definition())
            phone.outboxBlocked = true
            assertEquals(SyncRecordDelivery.DELIVERED, phone.sync())
            assertTrue(account.records.isEmpty())

            phone.outboxBlocked = false
            phone.sync()
            assertEquals(1, account.records.size)
        }

    @Test
    fun aRecordSignedByAnUnlistedKeyIsIgnoredAndNotOverwritten() =
        runBlocking {
            phone.repository.save(definition())
            phone.sync()
            account.devices[phone.id] = account.devices.getValue(tablet.id).copy(deviceId = phone.id)

            tablet.sync()

            assertTrue(tablet.repository.definitions().isEmpty())
            assertEquals(1, account.uploads)
        }

    @Test
    fun aRemovedDeviceSendsNothing() =
        runBlocking {
            phone.repository.save(definition())
            account.devices.remove(phone.id)

            assertEquals(SyncRecordDelivery.DELIVERED, phone.sync())
            assertTrue(account.records.isEmpty())
        }

    @Test
    fun serverFailuresAreReportedAndRetried() =
        runBlocking {
            phone.repository.save(definition())
            account.forcedStatus = 503
            assertEquals(SyncRecordDelivery.IO_ERROR, phone.sync())
            account.forcedStatus = 401
            assertEquals(SyncRecordDelivery.AUTH_ERROR, phone.sync())

            account.forcedStatus = null
            assertEquals(SyncRecordDelivery.DELIVERED, phone.sync())
            assertEquals(1, account.records.size)
        }

    @Test
    fun aSignedOutDeviceDoesNothing() =
        runBlocking {
            phone.repository.save(definition())
            phone.hasRootKey = false

            assertEquals(SyncRecordDelivery.DELIVERED, phone.sync())
            assertTrue(account.records.isEmpty())
        }

    @Test
    fun recordsOnTheServerAreUnreadable() =
        runBlocking {
            phone.repository.save(definition(name = "Private name"))
            phone.sync()

            val stored = account.records.values.single()
            assertFalse(stored.toString().contains("Private name"))
            assertNull(account.records[CHECKPOINT_ID]?.takeIf { it.version != 1L })
        }

    private inner class Device(
        val id: String,
    ) : CheckpointSyncTransport {
        var now: Instant = Instant.parse("2026-12-01T20:00:00Z")
        var clearedAt: Long? = null
        var outboxBlocked = false
        var hasRootKey = true
        val changedDefinitions = mutableSetOf<String>()
        val repository = CheckpointRepository(FakeCheckpointDao()) { now }
        private val keys = generateKeys()
        private var counter = 0L
        private val synchronizer =
            CheckpointSynchronizer(
                repository = repository,
                transport = this,
                rootKey = { if (hasRootKey) ByteArray(32) { it.toByte() } else null },
                signer = { input -> sign(keys, input) },
                reserveWriterCounter = { if (outboxBlocked) null else ++counter },
                historyClearedAt = { clearedAt },
                onDefinitionsChanged = { changedDefinitions += it },
                zone = { ZoneOffset.UTC },
            )

        init {
            account.devices[id] = enrollment(id, keys)
        }

        suspend fun sync(): SyncRecordDelivery = synchronizer.sync()

        suspend fun answer(rating: Int) {
            val responseId = repository.open(CHECKPOINT_ID, "Afternoon", now)
            repository.resolve(
                responseId,
                ResponseStatus.ANSWERED,
                definition().questions,
                mapOf("mood" to Answer.Rating(rating), "place" to Answer.Choice(1)),
            )
        }

        override fun currentDeviceId(): String = id

        override suspend fun listDevices(): List<AccountDeviceEnrollment> = account.devices.values.toList()

        override suspend fun fetch(namespace: EncryptedRecordNamespace): List<EncryptedRecord> =
            account.records.values.filter { it.namespace == namespace }

        override suspend fun upload(record: EncryptedRecord): Int = account.store(record)
    }

    private class FakeAccount {
        val devices = linkedMapOf<String, AccountDeviceEnrollment>()
        val records = linkedMapOf<String, EncryptedRecord>()
        var uploads = 0
        var forcedStatus: Int? = null
        private val counters = mutableMapOf<String, Long>()

        fun store(record: EncryptedRecord): Int {
            forcedStatus?.let { return it }
            val storedVersion = records[record.recordId]?.version ?: 0L
            if (record.version != storedVersion + 1L) return 409
            if (record.writerCounter <= (counters[record.writerDeviceId] ?: 0L)) return 409
            if (record.keyEpoch != devices[record.writerDeviceId]?.keyEpoch) return 409
            records[record.recordId] = record
            counters[record.writerDeviceId] = record.writerCounter
            uploads += 1
            return 201
        }
    }

    private companion object {
        const val CHECKPOINT_ID = "11111111-2222-4333-8444-555555555555"

        fun definition(name: String = "Afternoon") =
            CheckpointDefinition(
                id = CHECKPOINT_ID,
                name = name,
                questions =
                    listOf(
                        CheckpointQuestion.Rating("mood", "How was it?", 5),
                        CheckpointQuestion.Choice("place", "Where?", listOf("Home", "Office")),
                    ),
                schedule =
                    CheckpointSchedule.Interval(LocalTime.of(9, 0), LocalTime.of(17, 0), Duration.ofHours(2)),
                weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY),
            )

        fun generateKeys(): KeyPair =
            KeyPairGenerator.getInstance("EC").run {
                initialize(ECGenParameterSpec("secp256r1"))
                generateKeyPair()
            }

        fun sign(
            keys: KeyPair,
            input: ByteArray,
        ): ByteArray =
            Signature.getInstance("SHA256withECDSAinP1363Format").run {
                initSign(keys.private)
                update(input)
                sign()
            }

        // Epoch 3 proves that records carry the device's own epoch and not the default of 1.
        fun enrollment(
            id: String,
            keys: KeyPair,
        ): AccountDeviceEnrollment {
            val point = (keys.public as ECPublicKey).w
            val jwk = AccountPublicKeyJWK(Crv.P256, Kty.Ec, coordinate(point.affineX), coordinate(point.affineY))
            return AccountDeviceEnrollment(id, jwk, "2026-12-01T00:00:00Z", 3, "0.1", jwk)
        }

        fun coordinate(value: BigInteger): String {
            val bytes = value.toByteArray().takeLast(32).toByteArray()
            return Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32 - bytes.size) + bytes)
        }
    }
}
