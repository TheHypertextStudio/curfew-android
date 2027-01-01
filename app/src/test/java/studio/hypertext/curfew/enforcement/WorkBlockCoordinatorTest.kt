package studio.hypertext.curfew.enforcement

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import studio.hypertext.curfew.docket.DocketActiveWork
import studio.hypertext.curfew.docket.DocketActiveWorkTask
import studio.hypertext.curfew.docket.DocketTrackingState
import java.io.File

/**
 * Tests one coordinator tick end to end against a real DataStore and a scripted Docket: a running
 * task starts a block, a short outage keeps it, and the poll cadence follows the macOS client.
 */
class WorkBlockCoordinatorTest {
    @get:Rule
    val directory = TemporaryFolder()

    /** Scripted Docket: returns [work] or throws when [failing]. */
    private class FakeDocket : DocketActiveWorkReader {
        var work: DocketActiveWork? = null
        var failing = false

        override suspend fun isConnected() = true

        override suspend fun readActiveWork(): DocketActiveWork =
            if (failing) error("offline") else requireNotNull(work)
    }

    private val running =
        DocketActiveWork(
            "active-work/1",
            DocketTrackingState.RUNNING,
            "r1",
            DocketActiveWorkTask("t1", "o1", "Ship it", "started"),
        )

    @Test
    fun `running Docket task starts a block that survives a short outage`() =
        runBlocking {
            val store =
                EnforcementPreferences(
                    PreferenceDataStoreFactory.create(
                        scope = CoroutineScope(Dispatchers.Unconfined + SupervisorJob()),
                        produceFile = { File(directory.root, "c.preferences_pb") },
                    ),
                )
            var now = 1_700_000_000_000L
            val docket = FakeDocket().apply { work = running }
            val coordinator = WorkBlockCoordinator(store, null, docket, { now }, { now / 1000 }, { TimeZone.UTC })

            assertEquals(5_000L, coordinator.tick())
            assertEquals(EnforcementSessionState.ACTIVE, store.readSession()?.state)
            assertEquals("Ship it", store.readSession()?.label)

            now += 60_000L
            docket.failing = true
            coordinator.tick()
            assertEquals(EnforcementSessionState.ACTIVE, store.readSession()?.state)

            now += 11 * 60_000L
            assertEquals(30_000L, coordinator.tick())
            assertEquals(EnforcementSessionState.EXPIRED, store.readSession()?.state)
        }

    @Test
    fun `observation cache drops a stale answer after its grace`() {
        val cache = DocketObservationCache(graceMs = 1_000L)
        cache.onSuccess(running, 0L)
        assertEquals(running, cache.onFailure(999L))
        assertTrue(cache.onFailure(1_000L) == null)
    }
}
