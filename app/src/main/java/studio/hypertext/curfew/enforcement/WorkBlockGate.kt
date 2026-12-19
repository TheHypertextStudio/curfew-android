package studio.hypertext.curfew.enforcement

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import studio.hypertext.curfew.enforcement.judge.WorkBlockJudge
import studio.hypertext.curfew.enforcement.judge.WorkBlockJudgeInputs
import studio.hypertext.curfew.enforcement.judge.WorkBlockJudgeRequest
import studio.hypertext.curfew.enforcement.judge.WorkBlockVerdict
import java.util.concurrent.atomic.AtomicBoolean

/** What Curfew knows about an installed app when it judges it: its label and categories. */
data class WorkBlockAppFacts(
    val name: String? = null,
    val category: AppCategory? = null,
    val categoryTitle: String? = null,
)

/**
 * Runs every foreground app of a protected work block through [judge] and covers the ones it
 * blocks. [EnforcementHost] calls [onForeground] on the main thread in place of the allow-list
 * policy. List answers arrive before [onForeground] returns; a model answer arrives up to two
 * seconds later and is dropped when the owner already left the app.
 *
 * Bedtime never comes here: it stays a block list in [EnforcementSafetyPolicy].
 */
class WorkBlockGate(
    private val engine: EnforcementEngine,
    private val judge: WorkBlockJudge,
    private val scope: CoroutineScope,
    private val wallClock: () -> Long,
    private val elapsedClock: () -> Long,
) {
    private val prepared = AtomicBoolean(false)

    /** The latest verdict per package, for logs and a future status line. Main thread only. */
    var lastVerdict: Pair<String, WorkBlockVerdict>? = null
        private set

    /** Starts the on-device model downloads once per process. */
    fun prepareModels() {
        if (prepared.compareAndSet(false, true)) scope.launch { judge.prepareModels() }
    }

    /**
     * Judges [packageName] for the active [session]. When the verdict blocks and the app is
     * still in front by [stillInFront], [onBlock] runs with the verdict's reason.
     */
    fun onForeground(
        packageName: String,
        session: EnforcementSession,
        safety: SafetyContext,
        app: WorkBlockAppFacts,
        stillInFront: (String) -> Boolean,
        onBlock: (reason: String?) -> Unit,
    ): Job? {
        if (engine.isDisarmedInMemory || safety.isInCall) return null
        if (session.isExpired(wallClock(), elapsedClock())) return null
        val request =
            WorkBlockJudgeRequest(
                change = WorkBlockJudgeInputs.appActivated(packageName, app.name, wallClock()),
                category = app.category,
                categoryTitle = app.categoryTitle,
            )
        val input = WorkBlockJudgeInputs.from(session)
        // Undispatched, so a list answer covers the app before this event returns.
        return scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val verdict = judge.verdict(request, input) { EnforcementSafetyPolicy.isPackageExempt(it, safety) }
            lastVerdict = packageName to verdict
            if (!verdict.blocks || !stillInFront(packageName)) return@launch
            engine.interceptJudged(packageName, elapsedClock()) { onBlock(verdict.reason) }
        }
    }
}
