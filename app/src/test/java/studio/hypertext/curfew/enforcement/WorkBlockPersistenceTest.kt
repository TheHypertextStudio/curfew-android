package studio.hypertext.curfew.enforcement

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Tests that work blocks survive the disk and a reboot: claims, labels, allow lists, settings and
 * suppressed occurrences round-trip, a reboot resumes an in-progress work block, and bedtime
 * still disarms after a reboot.
 */
class WorkBlockPersistenceTest {
    @get:Rule
    val directory = TemporaryFolder()

    private val start = 1_700_000_000_000L
    private val hour = 60 * 60_000L

    private val claim =
        WorkBlockClaim(
            key = "schedule:morning:2026-12-16",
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
            elapsedRealtimeStartMs = 900_000L,
            durationMinutes = 120,
            wallClockExpiryEpochMs = start + 2 * hour,
            chosenAppPackages = emptySet(),
            consentRevision = 1,
            state = EnforcementSessionState.ACTIVE,
            label = "Writing",
            allowedAppPackages = setOf("com.slack"),
            claims = listOf(claim),
        )

    private suspend fun <T> withStore(block: suspend (EnforcementPreferences) -> T): T {
        val dataStore =
            PreferenceDataStoreFactory.create(
                scope = CoroutineScope(Dispatchers.Unconfined + SupervisorJob()),
                produceFile = { File(directory.root, "work.preferences_pb") },
            )
        return block(EnforcementPreferences(dataStore))
    }

    @Test
    fun `work block fields and settings round trip`() =
        runBlocking {
            withStore { store ->
                store.saveSession(workBlock)
                assertEquals(workBlock, store.readSession())
                val settings =
                    WorkBlockSettings(
                        defaultPackages = setOf("com.slack"),
                        profiles = listOf(AllowListProfile("Writing", setOf("com.google.android.apps.docs"))),
                        schedule = listOf(WeeklyWorkWindow("w", setOf(1, 2), 540, 720, "Writing")),
                        calendarId = 4L,
                        alwaysAllowedPackages = setOf("com.azure.authenticator"),
                    )
                store.saveWorkBlockSettings(settings)
                assertEquals(settings, store.readWorkBlockSettings())
            }
        }

    @Test
    fun `reboot mid block resumes the work block with a rebased elapsed anchor`() =
        runBlocking {
            withStore { store ->
                store.saveSession(workBlock)
                val now = start + hour
                val bootElapsed = 30_000L
                store.recoverAfterReboot(now, bootElapsed)
                val resumed = store.readSession()!!
                assertEquals(EnforcementSessionState.ACTIVE, resumed.state)
                assertEquals(bootElapsed - hour, resumed.elapsedRealtimeStartMs)
                assertFalse(resumed.isExpired(now, bootElapsed))
                assertEquals(
                    InterceptionDecision.INTERCEPT,
                    EnforcementSafetyPolicy
                        .evaluate(
                            "com.google.android.youtube",
                            resumed,
                            SafetyContext("studio.hypertext.curfew"),
                            now,
                            bootElapsed,
                        ),
                )
            }
        }

    @Test
    fun `reboot after the block ended expires it`() =
        runBlocking {
            withStore { store ->
                store.saveSession(workBlock)
                store.recoverAfterReboot(start + 3 * hour, 30_000L)
                assertEquals(EnforcementSessionState.EXPIRED, store.readSession()?.state)
            }
        }

    @Test
    fun `reboot still disarms bedtime`() =
        runBlocking {
            withStore { store ->
                store.saveSession(workBlock.copy(purpose = EnforcementPurpose.BEDTIME, claims = emptyList()))
                store.recoverAfterReboot(start + hour, 30_000L)
                assertEquals(EnforcementSessionState.DISARMED_AFTER_REBOOT, store.readSession()?.state)
            }
        }

    @Test
    fun `ending a work block suppresses its occurrences`() =
        runBlocking {
            withStore { store ->
                store.saveSession(workBlock)
                store.emergencyStop()
                assertEquals(EnforcementSessionState.CANCELLED_EMERGENCY, store.readSession()?.state)
                assertEquals(setOf(claim.key), store.readSuppressedClaimKeys())
            }
        }
}
