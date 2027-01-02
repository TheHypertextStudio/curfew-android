package studio.hypertext.curfew.enforcement

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Exercises strengthening-only remote lock persistence in [EnforcementPreferences]. */
class EnforcementPreferencesRemoteLockTest {
    @get:Rule
    val directory = TemporaryFolder()

    private suspend fun <T> withStore(
        file: File,
        block: suspend (EnforcementPreferences) -> T,
    ): T {
        val dataStore =
            PreferenceDataStoreFactory.create(
                scope = CoroutineScope(Dispatchers.Unconfined + SupervisorJob()),
                produceFile = { file },
            )
        return block(EnforcementPreferences(dataStore))
    }

    @Test
    fun startsBedtimeSessionExtendsShorterSessionAndNeverShortensLongerSession() =
        runBlocking {
            val file = File(directory.root, "remote_lock.preferences_pb")
            val nowMs = 1_700_000_000_000L
            val elapsedMs = 10_000L
            withStore(file) { prefs ->
                assertNull(prefs.applyRemoteLock(nowMs + 1_800_000L, nowMs, elapsedMs))

                prefs.setChosenApps(setOf("com.example.social"), 0L, 0L)
                val firstExpiry = prefs.applyRemoteLock(nowMs + 1_800_000L, nowMs, elapsedMs)
                assertEquals(nowMs + 1_800_000L, firstExpiry)
                val started = prefs.readSession()
                assertNotNull(started)
                assertEquals(EnforcementPurpose.BEDTIME, started!!.purpose)
                assertEquals(EnforcementSessionState.ACTIVE, started.state)
                assertEquals(30, started.durationMinutes)

                // A shorter lock never shortens the active session.
                val unchanged = prefs.applyRemoteLock(nowMs + 600_000L, nowMs + 1_000L, elapsedMs + 1_000L)
                assertEquals(nowMs + 1_800_000L, unchanged)
                assertEquals(nowMs + 1_800_000L, prefs.readSession()!!.wallClockExpiryEpochMs)

                // A longer lock extends both wall-clock expiry and elapsed durationMinutes.
                val extended = prefs.applyRemoteLock(nowMs + 3_600_000L, nowMs + 2_000L, elapsedMs + 2_000L)
                assertEquals(nowMs + 3_600_000L, extended)
                assertEquals(60, prefs.readSession()!!.durationMinutes)
            }
        }

    @Test
    fun `a longer remote lock adds no time for a clock that was moved ahead`() =
        runBlocking {
            val nowMs = 1_700_000_000_000L
            withStore(File(directory.root, "moved_clock.preferences_pb")) { prefs ->
                prefs.setChosenApps(setOf("com.example.social"), 0L, 0L)
                prefs.applyRemoteLock(nowMs + 1_800_000L, nowMs, 0L)

                // A day ahead on the clock, one minute later in fact.
                val movedMs = nowMs + 86_400_000L
                prefs.applyRemoteLock(movedMs + 3_600_000L, movedMs, 60_000L)

                val session = prefs.readSession()!!
                assertEquals(false, session.isExpired(movedMs, 60_000L))
                assertEquals(true, session.isExpired(movedMs, 60_000L + 3_600_000L))
            }
        }
}
