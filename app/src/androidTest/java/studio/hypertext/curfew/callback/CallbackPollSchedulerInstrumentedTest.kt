package studio.hypertext.curfew.callback

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkInfo
import androidx.work.WorkManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

/**
 * Uses real WorkManager to check that duplicate first polls are kept and continuations append
 * to the campaign's existing work chain.
 */
class CallbackPollSchedulerInstrumentedTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val manager = WorkManager.getInstance(context)
    private val campaignId = Uuid.random().toString()
    private val name = "curfew-callback-$campaignId"
    private val delay = 10.minutes

    @After
    fun cancelFixture() {
        manager.cancelUniqueWork(name).result.get(10, TimeUnit.SECONDS)
    }

    private fun work(): List<WorkInfo> = manager.getWorkInfosForUniqueWork(name).get(10, TimeUnit.SECONDS)

    private fun awaitCount(count: Int): List<WorkInfo> {
        repeat(100) {
            val current = work()
            if (current.size == count) return current
            Thread.sleep(20)
        }
        error("Expected $count poll jobs, found ${work()}")
    }

    @Test
    fun repeatedNudgesPreserveTheExistingPollInsteadOfCancellingIt() {
        context
            .callbackPollScheduler()
            .schedule(campaignId, delay)
            .result
            .get(10, TimeUnit.SECONDS)
        val first = awaitCount(1).single()
        context
            .callbackPollScheduler()
            .schedule(campaignId, delay)
            .result
            .get(10, TimeUnit.SECONDS)
        val pending = work().filter { !it.state.isFinished }
        assertEquals(listOf(first.id), pending.map { it.id })
        assertEquals(WorkInfo.State.ENQUEUED, pending.single().state)
    }

    @Test
    fun continuationWaitsForItsPredecessorWithoutCancellingIt() {
        context
            .callbackPollScheduler()
            .schedule(campaignId, delay)
            .result
            .get(10, TimeUnit.SECONDS)
        val first = awaitCount(1).single()
        context
            .callbackPollScheduler()
            .continuePolling(campaignId, delay)
            .result
            .get(10, TimeUnit.SECONDS)
        val chain = awaitCount(2)
        assertEquals(WorkInfo.State.ENQUEUED, chain.single { it.id == first.id }.state)
        assertEquals(WorkInfo.State.BLOCKED, chain.single { it.id != first.id }.state)
        manager.cancelUniqueWork(name).result.get(10, TimeUnit.SECONDS)
        context
            .callbackPollScheduler()
            .continuePolling(campaignId, delay)
            .result
            .get(10, TimeUnit.SECONDS)
        repeat(100) {
            if (work().any { !it.state.isFinished }) return@repeat
            Thread.sleep(20)
        }
        assertTrue(work().any { it.state == WorkInfo.State.ENQUEUED })
    }
}
