package studio.hypertext.curfew.enforcement

/**
 * Applies the pure protection policy to foreground events and adds runtime disarm and
 * debounce. The engine invokes interception only after the safety policy permits it.
 */
class EnforcementEngine(
    private val cooldownMs: Long = DEFAULT_COOLDOWN_MS,
) {
    var isDisarmedInMemory: Boolean = false
        private set

    private var lastInterceptElapsedRealtimeMs: Long = 0L
    private var lastInterceptedPackage: String? = null

    fun emergencyDisarmInMemory() {
        isDisarmedInMemory = true
    }

    fun resetDisarmedState() {
        isDisarmedInMemory = false
    }

    fun processEvent(
        packageName: String,
        session: EnforcementSession?,
        safetyContext: SafetyContext,
        currentEpochMs: Long,
        currentElapsedRealtimeMs: Long,
        category: AppCategory? = null,
        onIntercept: () -> Unit,
    ): InterceptionDecision {
        if (isDisarmedInMemory) {
            return InterceptionDecision.ALLOW
        }

        val policyDecision =
            EnforcementSafetyPolicy.evaluate(
                packageName = packageName,
                session = session,
                safetyContext = safetyContext,
                currentEpochMs = currentEpochMs,
                currentElapsedRealtimeMs = currentElapsedRealtimeMs,
                category = category,
            )

        if (policyDecision != InterceptionDecision.INTERCEPT) {
            return InterceptionDecision.ALLOW
        }
        return intercept(packageName, currentElapsedRealtimeMs, onIntercept)
    }

    /**
     * Intercepts [packageName] after the work-block judge blocked it. The judge has already
     * applied the safety set, so only the emergency disarm and the repeat debounce apply here.
     */
    fun interceptJudged(
        packageName: String,
        currentElapsedRealtimeMs: Long,
        onIntercept: () -> Unit,
    ): InterceptionDecision {
        if (isDisarmedInMemory) return InterceptionDecision.ALLOW
        return intercept(packageName, currentElapsedRealtimeMs, onIntercept)
    }

    private fun intercept(
        packageName: String,
        currentElapsedRealtimeMs: Long,
        onIntercept: () -> Unit,
    ): InterceptionDecision {
        // One launch emits several window events, so repeats of the same package inside the
        // cooldown are one interception. A different package is a new launch: letting it through
        // would hand a work block a free second app every time the first one is sent Home.
        val timeSinceLastIntercept = currentElapsedRealtimeMs - lastInterceptElapsedRealtimeMs
        val samePackage = packageName == lastInterceptedPackage
        if (samePackage && lastInterceptElapsedRealtimeMs > 0 && timeSinceLastIntercept in 0 until cooldownMs) {
            return InterceptionDecision.ALLOW
        }

        lastInterceptElapsedRealtimeMs = currentElapsedRealtimeMs
        lastInterceptedPackage = packageName
        onIntercept()
        return InterceptionDecision.INTERCEPT
    }

    companion object {
        const val DEFAULT_COOLDOWN_MS = 1500L
    }
}
