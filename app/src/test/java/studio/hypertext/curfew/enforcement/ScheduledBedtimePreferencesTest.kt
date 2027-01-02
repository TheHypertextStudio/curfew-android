package studio.hypertext.curfew.enforcement

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.time.Instant

/** Covers when a scheduled night may start a session in the real DataStore. */
class ScheduledBedtimePreferencesTest {
    @get:Rule
    val directory = TemporaryFolder()

    private val morning = LocalDate(2026, 10, 23)

    /** A night's session that runs for eight hours from time zero. */
    private val night =
        EnforcementSession(
            sessionId = "night",
            purpose = EnforcementPurpose.BEDTIME,
            startEpochMs = 0L,
            elapsedRealtimeStartMs = 0L,
            durationMinutes = 480,
            wallClockExpiryEpochMs = 480 * 60_000L,
            chosenAppPackages = emptySet(),
            consentRevision = 1,
            state = EnforcementSessionState.ACTIVE,
        )

    private fun store() =
        EnforcementPreferences(
            PreferenceDataStoreFactory.create(
                scope = CoroutineScope(Dispatchers.Unconfined + SupervisorJob()),
                produceFile = { File(directory.root, "bedtime.preferences_pb") },
            ),
        )

    @Test
    fun `a night that was ended early does not start again`() =
        runBlocking {
            val store = store().apply { setChosenApps(setOf("com.example.video"), 0L, 0L) }

            assertTrue(store.startScheduledBedtime(morning, night))
            store.emergencyStop()

            assertFalse(store.startScheduledBedtime(morning, night))
            assertTrue(store.startScheduledBedtime(morning.plus(1, DateTimeUnit.DAY), night))
        }

    @Test
    fun `a night with no chosen apps starts nothing`() =
        runBlocking {
            assertFalse(store().startScheduledBedtime(morning, night))
        }

    @Test
    fun `a night still blocks an app removed just before it`() =
        runBlocking {
            val store = store()
            store.setChosenApps(setOf("com.example.video"), 0L, 0L)
            store.setChosenApps(emptySet(), 0L, 0L)

            assertTrue(store.startScheduledBedtime(morning, night))
            assertEquals(setOf("com.example.video"), store.readSession()?.chosenAppPackages)
        }

    @Test
    fun `a night kept out by another session is tried again when that session ends`() =
        runBlocking {
            val store = store().apply { setChosenApps(setOf("com.example.video"), 0L, 0L) }
            val now = Instant.fromEpochMilliseconds(0L)
            store.saveSession(night.copy(sessionId = "focus", durationMinutes = 60, wallClockExpiryEpochMs = 3_600_000L))

            assertFalse(store.startScheduledBedtime(morning, night))
            assertEquals(Instant.fromEpochMilliseconds(3_600_000L), store.bedtimeRetryAt(morning, now))
            store.emergencyStop()
            assertTrue(store.startScheduledBedtime(morning, night))
            assertNull(store.bedtimeRetryAt(morning, now))
        }

    @Test
    fun `a written reason still ends a night that the wait keeps going, and it stays ended`() =
        runBlocking {
            val store = store()
            store.setChosenApps(setOf("com.example.video"), 0L, 0L)
            store.setChosenApps(emptySet(), 0L, 0L)
            assertTrue(store.startScheduledBedtime(morning, night))
            // The phone's date was moved a day ahead while the night ran.
            val movedMs = 86_400_000L + 60_000L
            store.settleClock(movedMs, 60_000L)
            assertEquals(false, store.readSession()?.isExpired(movedMs, 60_000L))

            val reason = "My sister is at the airport and I have to find her a ride home."
            assertTrue(store.endBedtime(reason, movedMs))

            assertEquals(EnforcementSessionState.CANCELLED_EMERGENCY, store.readSession()?.state)
            assertFalse(store.startScheduledBedtime(morning, night))
            assertNull(store.bedtimeRetryAt(morning, Instant.fromEpochMilliseconds(movedMs)))
        }
}
