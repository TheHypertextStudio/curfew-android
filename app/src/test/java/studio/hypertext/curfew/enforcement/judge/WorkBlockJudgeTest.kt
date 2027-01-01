package studio.hypertext.curfew.enforcement.judge

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.hypertext.curfew.enforcement.AppCategory
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.incrementAndFetch

/**
 * Tests the work-block judge's order (list, cache, model, list only) and its fail-closed rule,
 * with scripted models in place of Gemini Nano and the floor model.
 */
class WorkBlockJudgeTest {
    /** A scripted model that counts its calls. [answer] runs for each call. */
    private class FakeModel(
        override val name: String = "fake",
        var ready: Boolean = true,
        val answer: suspend (WorkBlockJudgeRequest) -> WorkBlockModelAnswer = {
            WorkBlockModelAnswer(WorkBlockDecision.ALLOW, "Looks like work.")
        },
    ) : WorkBlockModelJudge {
        val calls = AtomicInt(0)

        override suspend fun isReady() = ready

        override suspend fun judge(
            request: WorkBlockJudgeRequest,
            input: WorkBlockJudgeInput,
        ): WorkBlockModelAnswer {
            calls.incrementAndFetch()
            return answer(request)
        }
    }

    private val input =
        WorkBlockJudgeInput(
            blockKey = "block-1",
            contexts =
                listOf(
                    WorkBlockContext(
                        title = "Write the launch post",
                        details = "Draft in Docs",
                        requiredApps = listOf(WorkBlockRequiredApp(WorkBlockPlatform.ANDROID, "com.figma")),
                    ),
                ),
            profileAllowList = setOf("com.google.android.apps.docs", AppCategory.GAMES.token),
            ownerAllowedApps = setOf("com.spotify.music"),
        )

    private val safe = setOf("com.android.settings")

    private fun request(
        pkg: String,
        category: AppCategory? = null,
    ) = WorkBlockJudgeRequest(
        change = WorkBlockJudgeInputs.appActivated(pkg, pkg.substringAfterLast('.'), 1_766_048_400_000L),
        category = category,
    )

    private fun judge(
        vararg models: WorkBlockModelJudge,
        timeoutMs: Long = 200,
    ) = WorkBlockJudge(models.toList(), timeoutMs = timeoutMs, readyTimeoutMs = 100)

    private fun WorkBlockJudge.decide(
        pkg: String,
        category: AppCategory? = null,
        input: WorkBlockJudgeInput = this@WorkBlockJudgeTest.input,
    ) = runBlocking { verdict(request(pkg, category), input) { it in safe } }

    @Test
    fun `the safety set passes before anything else`() {
        val model = FakeModel()
        val verdict = judge(model).decide("com.android.settings")
        assertEquals(WorkBlockDecision.ALLOW, verdict.decision)
        assertEquals(WorkBlockDecidedBy.SAFETY_SET, verdict.decidedBy)
        assertEquals(0, model.calls.load())
    }

    @Test
    fun `required apps and the profile allow list pass as required`() {
        val judge = judge(FakeModel())
        assertEquals(WorkBlockDecidedBy.REQUIRED, judge.decide("com.figma").decidedBy)
        assertEquals(WorkBlockDecidedBy.REQUIRED, judge.decide("com.google.android.apps.docs").decidedBy)
        val game = judge.decide("com.example.puzzle", AppCategory.GAMES)
        assertEquals(WorkBlockDecision.ALLOW, game.decision)
        assertEquals(WorkBlockDecidedBy.REQUIRED, game.decidedBy)
    }

    @Test
    fun `apps the owner allowed until the block ends pass as owner`() {
        val verdict = judge(FakeModel()).decide("com.spotify.music")
        assertEquals(WorkBlockDecision.ALLOW, verdict.decision)
        assertEquals(WorkBlockDecidedBy.OWNER, verdict.decidedBy)
    }

    @Test
    fun `a model verdict is cached for the block and package`() {
        val model = FakeModel(answer = { WorkBlockModelAnswer(WorkBlockDecision.BLOCK, "Not work.") })
        val judge = judge(model)
        val first = judge.decide("com.instagram.android")
        assertEquals(WorkBlockDecidedBy.MODEL, first.decidedBy)
        assertEquals(WorkBlockDecision.BLOCK, first.decision)
        assertEquals("Not work.", first.reason)
        val second = judge.decide("com.instagram.android")
        assertEquals(WorkBlockDecidedBy.CACHE, second.decidedBy)
        assertEquals(WorkBlockDecision.BLOCK, second.decision)
        assertEquals(1, model.calls.load())
    }

    @Test
    fun `a new block clears cached verdicts`() {
        val model = FakeModel()
        val judge = judge(model)
        judge.decide("com.reddit.frontpage")
        val next = judge.decide("com.reddit.frontpage", input = input.copy(blockKey = "block-2"))
        assertEquals(WorkBlockDecidedBy.MODEL, next.decidedBy)
        assertEquals(2, model.calls.load())
    }

    @Test
    fun `without any model the judge blocks from the list and says so`() {
        val judge = judge()
        val verdict = judge.decide("com.reddit.frontpage")
        assertEquals(WorkBlockDecision.BLOCK, verdict.decision)
        assertEquals(WorkBlockJudge.LIST_ONLY_REASON, verdict.reason)
        assertFalse(judge.checksWithModel.value)
    }

    @Test
    fun `a block that names no work uses only the list, even with a ready model`() {
        val model = FakeModel()
        val judge = judge(model)
        val focus = input.copy(contexts = emptyList())
        val blocked = judge.decide("com.google.android.youtube", input = focus)
        assertEquals(WorkBlockDecision.BLOCK, blocked.decision)
        assertEquals(WorkBlockJudge.LIST_ONLY_REASON, blocked.reason)
        assertEquals(WorkBlockDecision.ALLOW, judge.decide("com.google.android.apps.docs", input = focus).decision)
        assertEquals(0, model.calls.load())
    }

    @Test
    fun `a model that is not ready falls back to the list`() {
        val nano = FakeModel(name = "nano", ready = false)
        val judge = judge(nano)
        val verdict = judge.decide("com.reddit.frontpage")
        assertEquals(WorkBlockJudge.LIST_ONLY_REASON, verdict.reason)
        assertFalse(judge.checksWithModel.value)
        assertEquals(0, nano.calls.load())
    }

    @Test
    fun `the first ready model answers`() {
        val nano = FakeModel(name = "nano", ready = false)
        val floor = FakeModel(name = "floor")
        val judge = judge(nano, floor)
        assertEquals(WorkBlockDecidedBy.MODEL, judge.decide("com.reddit.frontpage").decidedBy)
        assertTrue(judge.checksWithModel.value)
        assertEquals(0, nano.calls.load())
        assertEquals(1, floor.calls.load())
    }

    @Test
    fun `a readiness check that throws counts as not ready`() {
        val broken =
            object : WorkBlockModelJudge {
                override val name = "broken"

                override suspend fun isReady(): Boolean = error("AICore error 606")

                override suspend fun judge(
                    request: WorkBlockJudgeRequest,
                    input: WorkBlockJudgeInput,
                ) = error("unreachable")
            }
        assertEquals(WorkBlockJudge.LIST_ONLY_REASON, judge(broken).decide("com.reddit.frontpage").reason)
    }

    @Test
    fun `a model error blocks the app and is not cached`() {
        val model = FakeModel(answer = { error("AICore busy") })
        val judge = judge(model)
        val verdict = judge.decide("com.reddit.frontpage")
        assertEquals(WorkBlockDecision.BLOCK, verdict.decision)
        assertEquals(WorkBlockDecidedBy.FAIL_CLOSED, verdict.decidedBy)
        assertEquals(WorkBlockJudge.FAIL_CLOSED_REASON, verdict.reason)
        assertEquals(WorkBlockDecidedBy.FAIL_CLOSED, judge.decide("com.reddit.frontpage").decidedBy)
        assertEquals(2, model.calls.load())
    }

    @Test
    fun `a slow model blocks the app once the budget runs out`() {
        val model =
            FakeModel(answer = {
                delay(10_000)
                WorkBlockModelAnswer(WorkBlockDecision.ALLOW, "late")
            })
        val started = System.nanoTime()
        val verdict = judge(model, timeoutMs = 100).decide("com.reddit.frontpage")
        assertEquals(WorkBlockDecidedBy.FAIL_CLOSED, verdict.decidedBy)
        assertTrue((System.nanoTime() - started) / 1_000_000 < 2_000)
    }

    @Test
    fun `a model that ignores cancellation still cannot hold a launch`() {
        val model =
            FakeModel(answer = {
                @Suppress("BlockingMethodInNonBlockingContext")
                Thread.sleep(1_500)
                WorkBlockModelAnswer(WorkBlockDecision.ALLOW, "late")
            })
        val started = System.nanoTime()
        val verdict = judge(model, timeoutMs = 100).decide("com.reddit.frontpage")
        assertEquals(WorkBlockDecidedBy.FAIL_CLOSED, verdict.decidedBy)
        assertTrue((System.nanoTime() - started) / 1_000_000 < 1_000)
    }

    @Test
    fun `launches of one app that arrive together share one model call`() {
        val model =
            FakeModel(answer = {
                delay(50)
                WorkBlockModelAnswer(WorkBlockDecision.BLOCK, "Not work.")
            })
        val judge = judge(model)
        val verdicts =
            runBlocking {
                (1..4).map { async { judge.verdict(request("com.reddit.frontpage"), input) { false } } }.awaitAll()
            }
        assertTrue(verdicts.all { it.decision == WorkBlockDecision.BLOCK })
        assertEquals(1, model.calls.load())
    }

    @Test
    fun `prepare reaches every model and survives a failing one`() {
        val prepared = mutableListOf<String>()
        val failing =
            object : WorkBlockModelJudge {
                override val name = "failing"

                override suspend fun isReady() = false

                override suspend fun prepare() = error("no network")

                override suspend fun judge(
                    request: WorkBlockJudgeRequest,
                    input: WorkBlockJudgeInput,
                ) = error("unreachable")
            }
        val working =
            object : WorkBlockModelJudge {
                override val name = "working"

                override suspend fun isReady() = false

                override suspend fun prepare() {
                    prepared += name
                }

                override suspend fun judge(
                    request: WorkBlockJudgeRequest,
                    input: WorkBlockJudgeInput,
                ) = error("unreachable")
            }
        runBlocking { judge(failing, working).prepareModels() }
        assertEquals(listOf("working"), prepared)
    }
}
