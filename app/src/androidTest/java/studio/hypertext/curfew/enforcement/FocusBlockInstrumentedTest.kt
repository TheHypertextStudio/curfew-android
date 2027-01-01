package studio.hypertext.curfew.enforcement

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.hypertext.curfew.enforcement.judge.WorkBlockDecision
import studio.hypertext.curfew.enforcement.judge.WorkBlockJudge
import studio.hypertext.curfew.enforcement.judge.WorkBlockJudgeInput
import studio.hypertext.curfew.enforcement.judge.WorkBlockJudgeRequest
import studio.hypertext.curfew.enforcement.judge.WorkBlockModelAnswer
import studio.hypertext.curfew.enforcement.judge.WorkBlockModelJudge
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.fetchAndIncrement
import kotlin.concurrent.atomics.incrementAndFetch

/**
 * Runs a one-tap focus block through the same reconciler, judge, gate and engine the
 * accessibility host uses, on the device's own runtime and clocks. The model here opens every
 * app it is asked about, which is what the floor model did with a block named only "Focus": the
 * block must still cover every app that is not on the allowed list, keep the allowed and safety
 * apps open, and cover nothing once it ends.
 */
class FocusBlockInstrumentedTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val docs = "com.google.android.apps.docs"
    private val dialer = "com.android.dialer"
    private val distractions =
        listOf("com.google.android.youtube", "com.android.chrome", "com.google.android.calculator")
    private val safety = SafetyContext(curfewPackage = "studio.hypertext.curfew", defaultDialerPackage = dialer)

    /** A model that becomes ready only after its first check, like the floor model loading late. */
    private class LateLenientModel : WorkBlockModelJudge {
        override val name = "late-lenient"
        val checks = AtomicInt(0)
        val calls = AtomicInt(0)

        override suspend fun isReady() = checks.fetchAndIncrement() > 0

        override suspend fun judge(
            request: WorkBlockJudgeRequest,
            input: WorkBlockJudgeInput,
        ): WorkBlockModelAnswer {
            calls.incrementAndFetch()
            return WorkBlockModelAnswer(WorkBlockDecision.ALLOW, "Fits the focus block.")
        }
    }

    @After
    fun tearDown() = scope.cancel()

    /** The session [WorkBlocksViewModel.startManualBlock] saves for a one-tap focus block. */
    private fun oneTapFocus(nowEpochMs: Long): EnforcementSession {
        val claim =
            WorkBlockClaim(
                key = "manual:focus-test",
                source = WorkBlockSource.MANUAL,
                label = "Focus",
                startEpochMs = nowEpochMs,
                endEpochMs = nowEpochMs + FOCUS_MINUTES * MS_PER_MINUTE,
                allowedPackages = WorkBlockSettings(defaultPackages = setOf(docs)).allowListFor(null),
            )
        val result =
            WorkBlockReconciler.reconcile(
                current = null,
                observed = listOf(claim),
                suppressedKeys = emptySet(),
                nowEpochMs = nowEpochMs,
                nowElapsedMs = SystemClock.elapsedRealtime(),
                newSessionId = { "focus-test" },
            )
        return checkNotNull(result.session) { "A one-tap focus claim must start a block" }
    }

    /** Opens [packageName] during [session] and returns the block screen's reason, or null when it stays open. */
    private fun open(
        gate: WorkBlockGate,
        session: EnforcementSession,
        packageName: String,
    ): String? =
        runBlocking {
            var covered: String? = null
            var blocked = false
            gate
                .onForeground(
                    packageName = packageName,
                    session = session,
                    safety = safety,
                    app = WorkBlockAppFacts(),
                    stillInFront = { true },
                    onBlock = { reason ->
                        blocked = true
                        covered = reason
                    },
                )?.join()
            if (blocked) covered ?: "" else null
        }

    private fun gate(
        judge: WorkBlockJudge,
        offsetMs: () -> Long,
    ) = WorkBlockGate(
        engine = EnforcementEngine(cooldownMs = 0),
        judge = judge,
        scope = scope,
        wallClock = { System.currentTimeMillis() + offsetMs() },
        elapsedClock = { SystemClock.elapsedRealtime() + offsetMs() },
    )

    @Test
    fun oneTapFocusKeepsCoveringAppsOffTheListAfterTheModelLoads() {
        val model = LateLenientModel()
        var offsetMs = 0L
        val gate = gate(WorkBlockJudge(listOf(model)), offsetMs = { offsetMs })
        val session = oneTapFocus(System.currentTimeMillis())

        distractions.forEach { app ->
            assertEquals("$app at the start", WorkBlockJudge.LIST_ONLY_REASON, open(gate, session, app))
        }
        // The model is ready from here on; before the fix it started opening these about 30 s in.
        offsetMs = 60_000L
        distractions.forEach { app ->
            assertEquals("$app a minute in", WorkBlockJudge.LIST_ONLY_REASON, open(gate, session, app))
        }
        assertEquals("A block that names no work never asks a model", 0, model.calls.load())
    }

    @Test
    fun oneTapFocusKeepsAllowedAndSafetyAppsOpen() {
        val gate = gate(WorkBlockJudge(listOf(LateLenientModel())), offsetMs = { 60_000L })
        val session = oneTapFocus(System.currentTimeMillis())

        assertNull("An app on the allowed list opens", open(gate, session, docs))
        assertNull("The phone app always opens", open(gate, session, dialer))
        assertNull("Curfew itself always opens", open(gate, session, safety.curfewPackage))
    }

    @Test
    fun anEndedFocusBlockCoversNothing() {
        val gate = gate(WorkBlockJudge(listOf(LateLenientModel())), offsetMs = { 0L })
        val session = oneTapFocus(System.currentTimeMillis())
        assertNotNull(open(gate, session, distractions.first()))

        val stopped = session.copy(state = EnforcementSessionState.CANCELLED_EMERGENCY)
        distractions.forEach { app -> assertNull("$app after the block was ended", open(gate, stopped, app)) }

        var offsetMs = 0L
        val later = gate(WorkBlockJudge(listOf(LateLenientModel())), offsetMs = { offsetMs })
        offsetMs = (FOCUS_MINUTES + 1) * MS_PER_MINUTE
        distractions.forEach { app -> assertNull("$app after the block ran out", open(later, session, app)) }
        assertTrue(session.isExpired(System.currentTimeMillis() + offsetMs, SystemClock.elapsedRealtime() + offsetMs))
    }

    private companion object {
        const val FOCUS_MINUTES = 25L
        const val MS_PER_MINUTE = 60_000L
    }
}
