package studio.hypertext.curfew.enforcement

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import studio.hypertext.curfew.ui.WorkBlockCopy
import java.io.File

/**
 * Specifies leaving a work block early (spec A2): a reason is required, the block keeps running
 * for ten minutes, the wait survives a new process and a reboot, the owner can keep the block,
 * changing the clock cannot skip the wait, and the exit is logged. Bedtime takes a longer reason
 * and no wait.
 */
class WorkBlockExitTest {
    @get:Rule
    val directory = TemporaryFolder()

    private val start = 1_700_000_000_000L
    private val minute = 60_000L
    private val hour = 60 * minute
    private val wait = WorkBlockExitPolicy.WAIT_MS
    private val longReason = "My sister is stranded at the airport and needs a room tonight."

    private val claim =
        WorkBlockClaim(
            key = "schedule:morning:2026-12-18",
            source = WorkBlockSource.SCHEDULE,
            label = "Writing",
            startEpochMs = start,
            endEpochMs = start + 2 * hour,
            allowedPackages = setOf("com.slack"),
        )

    private val workBlock =
        EnforcementSession(
            sessionId = "work-1",
            purpose = EnforcementPurpose.PROTECTED_WORK,
            startEpochMs = start,
            elapsedRealtimeStartMs = 1_000_000L,
            durationMinutes = 120,
            wallClockExpiryEpochMs = start + 2 * hour,
            chosenAppPackages = emptySet(),
            consentRevision = 1,
            state = EnforcementSessionState.ACTIVE,
            label = "Writing",
            allowedAppPackages = setOf("com.slack"),
            claims = listOf(claim),
        )

    /**
     * Opens the shared test file as a fresh DataStore, like a new process would, and closes it
     * afterwards so the next call can open the same file.
     */
    private suspend fun <T> withStore(block: suspend (EnforcementPreferences) -> T): T {
        val job = SupervisorJob()
        val dataStore =
            PreferenceDataStoreFactory.create(
                scope = CoroutineScope(Dispatchers.Unconfined + job),
                produceFile = { File(directory.root, "exit.preferences_pb") },
            )
        return try {
            block(EnforcementPreferences(dataStore))
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun `an empty reason starts no wait`() =
        runBlocking {
            withStore { store ->
                store.saveSession(workBlock)
                assertFalse(store.requestExit("   ", start + hour, 2_000_000L))
                assertFalse(store.requestExit("...", start + hour, 2_000_000L))
                assertNull(store.readExitRequest())
            }
        }

    @Test
    fun `the block keeps running until ten minutes pass, then ends and is logged`() =
        runBlocking {
            withStore { store ->
                store.saveSession(workBlock)
                val asked = start + hour
                val askedElapsed = 2_000_000L
                assertTrue(store.requestExit("  Call from school  ", asked, askedElapsed))

                assertFalse(store.completeExitIfReady(asked + wait - 1, askedElapsed + wait - 1))
                assertEquals(EnforcementSessionState.ACTIVE, store.readSession()?.state)

                assertTrue(store.completeExitIfReady(asked + wait, askedElapsed + wait))
                assertEquals(EnforcementSessionState.CANCELLED_EMERGENCY, store.readSession()?.state)
                assertEquals(setOf(claim.key), store.readSuppressedClaimKeys())
                assertNull(store.readExitRequest())
                val log = store.exitHistoryFlow.first()
                assertEquals(1, log.size)
                assertEquals("Call from school", log.single().reason)
                assertEquals("Writing", log.single().label)
                assertEquals(asked, log.single().requestedEpochMs)
                assertEquals(asked + wait, log.single().endedEpochMs)
            }
        }

    @Test
    fun `a long reason is stored whole, without the space around it`() =
        runBlocking {
            withStore { store ->
                store.saveSession(workBlock)
                val reason = "a".repeat(500)
                store.requestExit("  $reason ", start + hour, 2_000_000L)
                assertEquals(reason, store.readExitRequest()?.reason)
            }
        }

    @Test
    fun `the wait survives a new process`() =
        runBlocking {
            val asked = start + hour
            withStore { store ->
                store.saveSession(workBlock)
                store.requestExit("Done early", asked, 2_000_000L)
            }
            withStore { store ->
                assertEquals("Done early", store.readExitRequest()?.reason)
                assertTrue(store.completeExitIfReady(asked + wait, 2_000_000L + wait))
            }
        }

    @Test
    fun `a reboot keeps the wait and the wall clock finishes it`() =
        runBlocking {
            withStore { store ->
                store.saveSession(workBlock)
                val asked = start + hour
                store.requestExit("Done early", asked, 2_000_000L)
                store.recoverAfterReboot(asked + 2 * minute, 20_000L)
                assertFalse(store.completeExitIfReady(asked + 2 * minute, 20_000L))
                assertTrue(store.completeExitIfReady(asked + wait, 20_000L + 8 * minute))
            }
        }

    @Test
    fun `keeping the block cancels the exit`() =
        runBlocking {
            withStore { store ->
                store.saveSession(workBlock)
                store.requestExit("Tired", start + hour, 2_000_000L)
                store.cancelExit()
                assertFalse(store.completeExitIfReady(start + hour + wait, 2_000_000L + wait))
                assertEquals(EnforcementSessionState.ACTIVE, store.readSession()?.state)
                assertTrue(store.exitHistoryFlow.first().isEmpty())
            }
        }

    @Test
    fun `asking again keeps the first start time`() =
        runBlocking {
            withStore { store ->
                store.saveSession(workBlock)
                store.requestExit("Tired", start + hour, 2_000_000L)
                store.requestExit("Really tired", start + hour + 9 * minute, 2_000_000L + 9 * minute)
                val request = store.readExitRequest()!!
                assertEquals(start + hour, request.requestedEpochMs)
                assertEquals("Really tired", request.reason)
            }
        }

    @Test
    fun `a request for a block that already ended is dropped`() =
        runBlocking {
            withStore { store ->
                store.saveSession(workBlock)
                store.requestExit("Tired", start + hour, 2_000_000L)
                store.saveSession(workBlock.copy(sessionId = "work-2"))
                assertFalse(store.completeExitIfReady(start + hour + wait, 2_000_000L + wait))
                assertNull(store.readExitRequest())
                assertEquals(EnforcementSessionState.ACTIVE, store.readSession()?.state)
            }
        }

    @Test
    fun `bedtime has no exit wait`() =
        runBlocking {
            withStore { store ->
                store.saveSession(workBlock.copy(purpose = EnforcementPurpose.BEDTIME, claims = emptyList()))
                assertFalse(store.requestExit(longReason, start + hour, 2_000_000L))
                assertTrue(store.endBedtime(longReason, start + hour))
                assertEquals(EnforcementSessionState.CANCELLED_EMERGENCY, store.readSession()?.state)
            }
        }

    @Test
    fun `ending bedtime keeps the reason beside earlier work block exits`() =
        runBlocking {
            withStore { store ->
                store.saveSession(workBlock.copy(purpose = EnforcementPurpose.BEDTIME, claims = emptyList()))
                assertTrue(store.endBedtime("  $longReason ", start + hour))
                assertFalse(store.endBedtime(longReason, start + 2 * hour))
                val record = store.exitHistoryFlow.first().single()
                assertEquals(EnforcementPurpose.BEDTIME, record.purpose)
                assertEquals(longReason, record.reason)
                assertEquals(start + hour, record.endedEpochMs)
            }
        }

    @Test
    fun `a reason under 50 characters leaves bedtime running and records nothing`() =
        runBlocking {
            withStore { store ->
                store.saveSession(workBlock.copy(purpose = EnforcementPurpose.BEDTIME, claims = emptyList()))
                assertFalse(store.endBedtime("a".repeat(49) + "   ", start + hour))
                assertEquals(EnforcementSessionState.ACTIVE, store.readSession()?.state)
                assertTrue(store.exitHistoryFlow.first().isEmpty())
            }
        }

    @Test
    fun `the bedtime question cannot end a work block`() =
        runBlocking {
            withStore { store ->
                store.saveSession(workBlock)
                assertFalse(store.endBedtime(longReason, start + hour))
                assertEquals(EnforcementSessionState.ACTIVE, store.readSession()?.state)
            }
        }

    @Test
    fun `moving the clock forward does not skip the wait`() {
        val request = WorkBlockExitRequest("work-1", "Tired", start, 2_000_000L)
        assertFalse(request.isReady(start + 2 * hour, 2_000_000L + minute))
        assertEquals(wait - minute, request.remainingMs(start + 2 * hour, 2_000_000L + minute))
    }

    @Test
    fun `moving the clock back restarts the wait`() {
        val request = WorkBlockExitRequest("work-1", "Tired", start, 2_000_000L)
        assertEquals(wait, request.remainingMs(start - hour, 2_000_000L + 20 * minute))
    }

    @Test
    fun `the exit log keeps only the newest entries`() {
        val records =
            (1..WorkBlockExitPolicy.HISTORY_LIMIT + 5).fold(emptyList<WorkBlockExitRecord>()) { log, i ->
                val record = WorkBlockExitRecord("s$i", "Writing", "r$i", i.toLong(), i.toLong())
                WorkBlockExitPolicy.appendRecord(log, record)
            }
        assertEquals(WorkBlockExitPolicy.HISTORY_LIMIT, records.size)
        assertEquals("s6", records.first().sessionId)
    }

    @Test
    fun `countdown reads in whole minutes`() {
        assertEquals("Ends in 10 minutes", WorkBlockCopy.exitCountdown(wait))
        assertEquals("Ends in 2 minutes", WorkBlockCopy.exitCountdown(minute + 1))
        assertEquals("Ends in 1 minute", WorkBlockCopy.exitCountdown(minute))
        assertEquals("Ends in less than a minute", WorkBlockCopy.exitCountdown(59_000L))
    }
}
