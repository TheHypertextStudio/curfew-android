package studio.hypertext.curfew.enforcement

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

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
            val store = store().apply { setChosenApps(setOf("com.example.video")) }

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
}
