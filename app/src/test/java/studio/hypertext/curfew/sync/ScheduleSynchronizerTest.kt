package studio.hypertext.curfew.sync

import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.hypertext.curfew.alarm.Night
import studio.hypertext.curfew.alarm.SharedDay
import studio.hypertext.curfew.alarm.SunriseSchedule
import studio.hypertext.curfew.alarm.WeekPlan
import studio.hypertext.curfew.alarm.sharedOver
import studio.hypertext.curfew.protocols.AccountDeviceEnrollment
import studio.hypertext.curfew.protocols.EncryptedRecord
import studio.hypertext.curfew.protocols.EncryptedRecordNamespace
import studio.hypertext.curfew.security.EncryptedRecordSealer
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Runs two devices against an in-memory account that keeps the newest version of each record. */
class ScheduleSynchronizerTest {
    private val records = linkedMapOf<String, EncryptedRecord>()
    private val devices = linkedMapOf<String, AccountDeviceEnrollment>()

    // Saturday noon, more than a day before any night in these weeks.
    private var clock = Instant.parse("2026-12-26T12:00:00Z")
    private val phone = Device("dddddddd-0000-4000-8000-000000000001", week(7))
    private val tablet = Device("dddddddd-0000-4000-8000-000000000002", week(9))
    private val allOff =
        DayOfWeek.entries.associateWith {
            SharedDay(off = true, lock = LocalTime(23, 0), unlock = LocalTime(7, 0))
        }

    @Test
    fun signingInChangesNeitherDevice() =
        runBlocking {
            phone.sync()
            tablet.sync()
            phone.sync()

            assertEquals(week(7), phone.plan)
            assertEquals(week(9), tablet.plan)
            assertEquals(0, records.size)
        }

    @Test
    fun aPhoneDoesNotStartASharedWeek() =
        runBlocking {
            phone.sync()
            phone.plan = week(6)
            phone.sync()

            assertEquals(0, records.size)
        }

    @Test
    fun aWeekSharedAfterAnEarlierPhoneEditIsTaken() =
        runBlocking {
            phone.sync()
            phone.plan = week(6)
            phone.sync()
            seed(5)
            phone.sync()

            assertEquals(week(5), phone.plan)
        }

    @Test
    fun anEditReachesTheOtherDeviceEncrypted() =
        runBlocking {
            settle()
            phone.plan = week(6)
            phone.sync()
            tablet.sync()

            assertEquals(week(6), tablet.plan)
            assertFalse(
                records
                    .getValue(phone.id)
                    .toString()
                    .contains("lockTime"),
            )
        }

    @Test
    fun theLaterEditWinsAndEachRecordKeepsCounting() =
        runBlocking {
            settle()
            phone.plan = week(6)
            phone.sync()
            tablet.sync()
            tick()
            tablet.plan = week(5)
            tablet.sync()
            phone.sync()
            tick()
            phone.plan = week(4)
            phone.sync()
            tablet.sync()

            assertEquals(week(4), phone.plan)
            assertEquals(week(4), tablet.plan)
            assertEquals(2L, records.getValue(phone.id).version)
        }

    @Test
    fun aLaterAlarmWaitsWhileTheNightItWouldLoosenIsDue() =
        runBlocking {
            settle()
            phone.plan = week(8)
            phone.sync()
            // Sunday evening: Monday's alarm is less than a day away.
            clock = Instant.parse("2026-12-27T20:00:00Z")
            tablet.plan = week(7)
            tablet.agreed = AgreedWeek(week(7), Instant.fromEpochSeconds(0))
            tablet.sync()

            assertEquals(week(7), tablet.plan)

            // Monday morning after the alarm, and before the next bedtime is a day away.
            clock = Instant.parse("2026-12-31T12:00:00Z")
            tablet.sync()

            assertEquals(week(8), tablet.plan)
        }

    @Test
    fun aPhoneWithoutAWeeklyAlarmNeitherSendsNorTakesAWeek() =
        runBlocking {
            settle()
            phone.plan = week(6)
            phone.sync()
            tablet.plan = null
            tablet.sync()

            assertNull(tablet.plan)
        }

    @Test
    fun nothingIsSentWhileAnOlderRecordWaits() =
        runBlocking {
            settle()
            phone.outboxBlocked = true
            phone.plan = week(6)
            phone.sync()
            assertFalse(phone.id in records)

            phone.outboxBlocked = false
            phone.sync()
            assertTrue(phone.id in records)
        }

    @Test
    fun onlyARepeatingAlarmThatIsOnIsShared() =
        runBlocking {
            val alarm = SunriseSchedule("id", LocalTime(7, 0), null, setOf(DayOfWeek.MONDAY), enabled = false)
            var saved = alarm
            val store = AlarmSharedWeekStore({ saved }, { saved = it }, { null }, {})

            assertNull(store.localPlan())
            saved = alarm.copy(enabled = true)
            assertEquals(WeekPlan(mapOf(DayOfWeek.MONDAY to Night(LocalTime(7, 0)))), store.localPlan())
        }

    /** Stores the week another device wrote before these two signed in. */
    private fun seed(hour: Int) {
        val keys = generateRecordKeys()
        val id = "dddddddd-0000-4000-8000-00000000000a"
        devices[id] = testEnrollment(id, keys)
        val days = requireNotNull(week(hour).sharedOver(allOff))
        records[id] =
            EncryptedRecordSealer { signRecord(keys, it) }.seal(
                plaintextCanonical =
                    SharedScheduleCodec.encode(SharedScheduleCodec.schedule(days, null)).toByteArray(),
                rootKey = rootKey(),
                namespace = EncryptedRecordNamespace.AccountSettings,
                keyEpoch = TEST_KEY_EPOCH,
                recordId = id,
                updatedAt = clock.minus(60.seconds),
                version = 1,
                writerCounter = 1,
                writerDeviceId = id,
            )
    }

    private fun rootKey() = ByteArray(32) { it.toByte() }

    private suspend fun settle() {
        seed(9)
        phone.sync()
        tablet.sync()
        tick()
    }

    private fun tick() {
        clock = clock.plus(60.seconds)
    }

    /** A week of one Monday night and one Thursday night that end at [hour]. */
    private fun week(hour: Int) =
        WeekPlan(
            listOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY).associateWith {
                Night(LocalTime(hour, 0), LocalTime(23, 0))
            },
        )

    private inner class Device(
        val id: String,
        var plan: WeekPlan?,
    ) : CheckpointSyncTransport,
        SharedWeekStore {
        var agreed: AgreedWeek? = null
        var outboxBlocked = false
        private var counter = 0L
        private val keys = generateRecordKeys()
        private val synchronizer =
            ScheduleSynchronizer(
                week = this,
                transport = this,
                rootKey = ::rootKey,
                signer = { signRecord(keys, it) },
                reserveWriterCounter = { if (outboxBlocked) null else ++counter },
                now = { clock },
                zone = { TimeZone.UTC },
            )

        init {
            devices[id] = testEnrollment(id, keys)
        }

        suspend fun sync(): SyncRecordDelivery = synchronizer.sync()

        override suspend fun localPlan(): WeekPlan? = plan

        override suspend fun adopt(plan: WeekPlan) {
            this.plan = plan
        }

        override suspend fun agreed(): AgreedWeek? = agreed

        override suspend fun remember(week: AgreedWeek) {
            agreed = week
        }

        override fun currentDeviceId(): String = id

        override suspend fun listDevices(): List<AccountDeviceEnrollment> = devices.values.toList()

        override suspend fun fetch(namespace: EncryptedRecordNamespace): List<EncryptedRecord> =
            records.values.filter { it.namespace == namespace }

        override suspend fun upload(record: EncryptedRecord): Int {
            records[record.recordId] = record
            return 201
        }
    }
}
