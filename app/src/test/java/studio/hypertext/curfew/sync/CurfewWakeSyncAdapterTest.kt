package studio.hypertext.curfew.sync

import kotlinx.coroutines.delay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CurfewWakeSyncAdapterTest {
    @Test
    fun aCanceledSyncEndsQuietlyAndKeepsTheInterrupt() {
        Thread.currentThread().interrupt()
        try {
            val outcome =
                CurfewWakeSyncAdapter.syncUnlessCanceled {
                    delay(60_000)
                    SyncExecutionResult.IoError
                }
            assertNull(outcome)
            assertTrue(Thread.interrupted())
        } finally {
            Thread.interrupted()
        }
    }

    @Test
    fun aSyncThatRunsReturnsItsOutcome() {
        assertEquals(
            SyncExecutionResult.ParseError,
            CurfewWakeSyncAdapter.syncUnlessCanceled { SyncExecutionResult.ParseError },
        )
    }
}
