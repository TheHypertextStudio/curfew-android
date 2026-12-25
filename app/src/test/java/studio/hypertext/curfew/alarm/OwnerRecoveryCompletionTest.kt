package studio.hypertext.curfew.alarm

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class OwnerRecoveryCompletionTest {
    private val approval =
        AuthorizedOwnerRecovery(
            "request",
            "campaign",
            "My morning check-in is unavailable and I need to leave for work.",
        )

    @Test
    fun recoveryCommitsBeforeConsumingTheMatchingOccurrence() =
        runBlocking {
            val calls = mutableListOf<String>()
            val completion =
                OwnerRecoveryCompletion(
                    save = {
                        calls += "saved:${it.campaignId}"
                        true
                    },
                    finishOccurrence = { calls += "consumed:$it" },
                    share = { calls += "shared:$it" },
                )
            assertEquals(OwnerRecoveryResult.Recovered, completion.complete(approval))
            assertEquals(listOf("saved:campaign", "consumed:campaign", "shared:campaign"), calls)
        }

    @Test
    fun failedStorageDoesNotConsumeOrClaimRecovery() =
        runBlocking {
            var finished = false
            val completion =
                OwnerRecoveryCompletion(
                    save = { throw IOException("disk unavailable") },
                    finishOccurrence = { finished = true },
                    share = { finished = true },
                )
            assertEquals(OwnerRecoveryResult.NotSaved, completion.complete(approval))
            assertFalse(finished)
        }

    @Test
    fun anAlreadyFinishedAlarmIsNotOverwrittenOrConsumed() =
        runBlocking {
            var finished = false
            val completion =
                OwnerRecoveryCompletion(
                    save = { false },
                    finishOccurrence = { finished = true },
                    share = { finished = true },
                )
            assertEquals(OwnerRecoveryResult.NotActive, completion.complete(approval))
            assertFalse(finished)
        }

    @Test
    fun schedulingTomorrowCannotUndoTodaysCommittedRecovery() =
        runBlocking {
            var saved = false
            var shared = false
            val completion =
                OwnerRecoveryCompletion(
                    save = {
                        saved = true
                        true
                    },
                    finishOccurrence = { throw IOException("cannot schedule tomorrow") },
                    share = { shared = true },
                )
            assertEquals(OwnerRecoveryResult.RecoveredNextAlarmUnavailable, completion.complete(approval))
            assertTrue(saved)
            assertTrue("The owner's other devices still open", shared)
        }

    @Test
    fun closingTheScreenAfterConfirmationDoesNotAbandonCommittedCleanup() =
        runBlocking {
            var finished = false
            val job =
                launch {
                    val activityJob = currentCoroutineContext().job
                    OwnerRecoveryCompletion(
                        save = {
                            activityJob.cancel()
                            true
                        },
                        finishOccurrence = {
                            yield()
                            finished = true
                        },
                        share = {},
                    ).complete(approval)
                }
            job.join()
            assertTrue("A confirmed recovery must finish its local cleanup", finished)
        }

    @Test
    fun cancellationDoesNotTurnIntoAStorageFailure() =
        runBlocking {
            val completion =
                OwnerRecoveryCompletion(save = { throw CancellationException() }, finishOccurrence = {}, share = {})
            assertTrue(runCatching { completion.complete(approval) }.exceptionOrNull() is CancellationException)
        }
}
