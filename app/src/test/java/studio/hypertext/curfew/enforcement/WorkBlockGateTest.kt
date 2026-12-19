package studio.hypertext.curfew.enforcement

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.hypertext.curfew.enforcement.judge.WorkBlockDecision
import studio.hypertext.curfew.enforcement.judge.WorkBlockJudge
import studio.hypertext.curfew.enforcement.judge.WorkBlockJudgeInput
import studio.hypertext.curfew.enforcement.judge.WorkBlockJudgeRequest
import studio.hypertext.curfew.enforcement.judge.WorkBlockModelAnswer
import studio.hypertext.curfew.enforcement.judge.WorkBlockModelJudge

/**
 * Tests the hook between the enforcement host and the judge: what gets covered, with which
 * reason, and what never reaches the judge at all.
 */
class WorkBlockGateTest {
    private val now = 1_000_000L
    private val session =
        EnforcementSession(
            sessionId = "work-1",
            purpose = EnforcementPurpose.PROTECTED_WORK,
            startEpochMs = now - 60_000,
            elapsedRealtimeStartMs = 0,
            durationMinutes = 60,
            wallClockExpiryEpochMs = now + 60 * 60_000L,
            chosenAppPackages = emptySet(),
            consentRevision = 1,
            state = EnforcementSessionState.ACTIVE,
            label = "Deep work",
            allowedAppPackages = setOf("com.slack"),
        )
    private val safety = SafetyContext(curfewPackage = "studio.hypertext.curfew", homePackages = setOf("com.launcher"))

    /** A model whose answer the test releases by completing [answer]. */
    private class GatedModel : WorkBlockModelJudge {
        val answer = CompletableDeferred<WorkBlockModelAnswer>()
        override val name = "gated"

        override suspend fun isReady() = true

        override suspend fun judge(
            request: WorkBlockJudgeRequest,
            input: WorkBlockJudgeInput,
        ) = answer.await()
    }

    private fun gate(
        scope: kotlinx.coroutines.CoroutineScope,
        engine: EnforcementEngine = EnforcementEngine(),
        vararg models: WorkBlockModelJudge,
    ) = WorkBlockGate(engine, WorkBlockJudge(models.toList(), timeoutMs = 5_000), scope, { now }, { 120_000L })

    @Test
    fun `an app off the list is covered with the list-only reason when no model exists`() =
        runBlocking {
            val reasons = mutableListOf<String?>()
            gate(this)
                .onForeground("com.reddit.frontpage", session, safety, WorkBlockAppFacts("Reddit"), { true }) {
                    reasons += it
                }?.join()
            assertEquals(listOf<String?>(WorkBlockJudge.LIST_ONLY_REASON), reasons)
        }

    @Test
    fun `list apps and the safety set are never covered`() =
        runBlocking {
            val reasons = mutableListOf<String?>()
            val gate = gate(this)
            gate.onForeground("com.slack", session, safety, WorkBlockAppFacts(), { true }) { reasons += it }?.join()
            gate.onForeground("com.launcher", session, safety, WorkBlockAppFacts(), { true }) { reasons += it }?.join()
            assertTrue(reasons.isEmpty())
        }

    @Test
    fun `a call, a disarm or an expired block skips the judge`() =
        runBlocking {
            val disarmed = EnforcementEngine().apply { emergencyDisarmInMemory() }
            val app = WorkBlockAppFacts()
            assertNull(gate(this).onForeground("com.x", session, safety.copy(isInCall = true), app, { true }) {})
            assertNull(gate(this, disarmed).onForeground("com.x", session, safety, app, { true }) {})
            val expired = session.copy(wallClockExpiryEpochMs = now)
            assertNull(gate(this).onForeground("com.x", expired, safety, app, { true }) {})
        }

    @Test
    fun `a model verdict for an app the owner already left covers nothing`() =
        runBlocking {
            val model = GatedModel()
            var inFront = "com.reddit.frontpage"
            val reasons = mutableListOf<String?>()
            val job =
                gate(this, EnforcementEngine(), model)
                    .onForeground("com.reddit.frontpage", session, safety, WorkBlockAppFacts(), { it == inFront }) {
                        reasons += it
                    }
            inFront = "com.slack"
            model.answer.complete(WorkBlockModelAnswer(WorkBlockDecision.BLOCK, "Not work."))
            job?.join()
            assertTrue(reasons.isEmpty())
        }

    @Test
    fun `a model block covers the app with the model's reason`() =
        runBlocking {
            val model = GatedModel()
            val reasons = mutableListOf<String?>()
            val gate = gate(this, EnforcementEngine(), model)
            val job =
                gate.onForeground("com.reddit.frontpage", session, safety, WorkBlockAppFacts(), { true }) {
                    reasons += it
                }
            model.answer.complete(WorkBlockModelAnswer(WorkBlockDecision.BLOCK, "Not work."))
            job?.join()
            assertEquals(listOf<String?>("Not work."), reasons)
            assertEquals("com.reddit.frontpage", gate.lastVerdict?.first)
        }
}
