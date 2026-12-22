package studio.hypertext.curfew.enforcement.judge

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import studio.hypertext.curfew.enforcement.AppSelection
import java.util.concurrent.ConcurrentHashMap

/**
 * Decides whether one foreground app belongs to the running work block. It mirrors the Mac's
 * `WorkBlockJudge` in TheHypertextStudio/curfew and answers in this order, first answer wins:
 *
 * 1. The list: the safety set, the block's required apps and profile allow list, and the apps
 *    the owner allowed until the block ends.
 * 2. Earlier model verdicts for the same block and package.
 * 3. The first ready model in [models], which must answer within [timeoutMs].
 * 4. With no ready model, the list alone: everything else is blocked.
 *
 * A model that throws or runs out of time blocks the app, because a commitment device that opens
 * on failure is no commitment. Those verdicts are never cached, so the next launch asks again.
 *
 * [isSafe] is the enforcement safety set for the current moment. The host creates one judge per
 * enforcement service and calls [verdict] from any thread. Model calls run in [modelScope], so a
 * model that ignores cancellation still cannot hold a launch past [timeoutMs], and launches of the
 * same app that arrive together share one model call.
 */
class WorkBlockJudge(
    private val models: List<WorkBlockModelJudge>,
    private val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    private val readyTimeoutMs: Long = DEFAULT_READY_TIMEOUT_MS,
    private val modelScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private val cache = ConcurrentHashMap<String, WorkBlockVerdict>()
    private val inFlight = ConcurrentHashMap<String, Deferred<WorkBlockVerdict>>()

    @Volatile private var cacheBlockKey: String? = null

    private val modelChecks = MutableStateFlow(models.isNotEmpty())

    /**
     * False once the judge found no ready model and fell back to the list, so the block screen
     * and Settings can say that this phone checks against the list only.
     */
    val checksWithModel: StateFlow<Boolean> = modelChecks.asStateFlow()

    /** Asks every model to start its download. Never throws. */
    suspend fun prepareModels() {
        models.forEach { model -> runCatchingNonCancellation { model.prepare() } }
    }

    /** The verdict for [request] during the block described by [input]. */
    suspend fun verdict(
        request: WorkBlockJudgeRequest,
        input: WorkBlockJudgeInput,
        isSafe: (String) -> Boolean,
    ): WorkBlockVerdict {
        fastPath(request, input, isSafe)?.let { return it }
        if (input.contexts.isEmpty()) return LIST_ONLY
        cachedVerdict(request, input)?.let { return it }
        val key = input.blockKey + KEY_SEPARATOR + request.packageName
        val call = inFlight.computeIfAbsent(key) { modelScope.async { askModel(request, input) } }
        return try {
            call.await()
        } finally {
            inFlight.remove(key, call)
        }
    }

    private suspend fun askModel(
        request: WorkBlockJudgeRequest,
        input: WorkBlockJudgeInput,
    ): WorkBlockVerdict {
        val model = firstReadyModel()
        modelChecks.value = model != null
        if (model == null) return LIST_ONLY
        val call = modelScope.async { runCatchingNonCancellation { model.judge(request, input) } }
        val answer = withTimeoutOrNull(timeoutMs) { call.await() }
        if (answer == null) {
            call.cancel()
            return FAIL_CLOSED
        }
        val verdict =
            WorkBlockVerdict(
                decision = answer.decision,
                decidedBy = WorkBlockDecidedBy.MODEL,
                // Android only sees whole apps, so a narrower scope still caches per app.
                scope = WorkBlockVerdictScope.APP,
                reason = answer.reason,
            )
        if (cacheBlockKey == input.blockKey) cache[request.packageName] = verdict
        return verdict
    }

    private fun cachedVerdict(
        request: WorkBlockJudgeRequest,
        input: WorkBlockJudgeInput,
    ): WorkBlockVerdict? {
        synchronized(this) {
            if (cacheBlockKey != input.blockKey) {
                cache.clear()
                cacheBlockKey = input.blockKey
            }
        }
        return cache[request.packageName]?.copy(decidedBy = WorkBlockDecidedBy.CACHE)
    }

    private suspend fun firstReadyModel(): WorkBlockModelJudge? =
        models.firstOrNull { model ->
            withTimeoutOrNull(readyTimeoutMs) { runCatchingNonCancellation { model.isReady() } } == true
        }

    /** Pure list rules, shared with tests. */
    companion object {
        /** The Mac's model budget. A launch waits at most this long for a model verdict. */
        const val DEFAULT_TIMEOUT_MS = 2_000L

        /** How long a readiness check may take before the model counts as not ready. */
        const val DEFAULT_READY_TIMEOUT_MS = 500L

        /** The reason shown when a model failed or ran out of time. Matches the Mac. */
        const val FAIL_CLOSED_REASON = "Curfew couldn't check this against your task, so it stays closed."

        /** The reason shown when no model exists and the app is not on the list. Matches the Mac. */
        const val LIST_ONLY_REASON = "This isn't on the block's list."

        private const val KEY_SEPARATOR = "\u0000"

        private val FAIL_CLOSED =
            WorkBlockVerdict(
                WorkBlockDecision.BLOCK,
                WorkBlockDecidedBy.FAIL_CLOSED,
                WorkBlockVerdictScope.EXACT,
                FAIL_CLOSED_REASON,
            )

        // The Mac reports a list-only block as fail_closed too: no judge could answer.
        private val LIST_ONLY =
            WorkBlockVerdict(
                WorkBlockDecision.BLOCK,
                WorkBlockDecidedBy.FAIL_CLOSED,
                WorkBlockVerdictScope.EXACT,
                LIST_ONLY_REASON,
            )

        /** Answers from the list alone, or returns null when only a model can decide. */
        fun fastPath(
            request: WorkBlockJudgeRequest,
            input: WorkBlockJudgeInput,
            isSafe: (String) -> Boolean,
        ): WorkBlockVerdict? {
            val pkg = request.packageName
            return when {
                isSafe(pkg) -> {
                    allow("Curfew always keeps this open.", WorkBlockDecidedBy.SAFETY_SET)
                }

                pkg in input.requiredApps ||
                    AppSelection.matches(input.profileAllowList, pkg, request.category) -> {
                    allow("This app is part of the block.", WorkBlockDecidedBy.REQUIRED)
                }

                pkg in input.ownerAllowedApps -> {
                    allow("You allowed this until the block ends.", WorkBlockDecidedBy.OWNER)
                }

                else -> {
                    null
                }
            }
        }

        private fun allow(
            reason: String,
            decidedBy: WorkBlockDecidedBy,
        ) = WorkBlockVerdict(WorkBlockDecision.ALLOW, decidedBy, WorkBlockVerdictScope.APP, reason)
    }
}

/**
 * Runs [block] and returns null when it throws, except for cancellation, which still propagates
 * so a timeout or a stopped service ends the call.
 */
internal suspend fun <T> runCatchingNonCancellation(block: suspend () -> T): T? =
    try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
