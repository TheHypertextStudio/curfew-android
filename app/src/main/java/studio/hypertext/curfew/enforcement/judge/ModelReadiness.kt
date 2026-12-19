package studio.hypertext.curfew.enforcement.judge

/**
 * Remembers whether an on-device model can answer, so the judge does not ask the system on every
 * app launch. A positive or negative answer holds for [ttlMs]. [disable] turns the model off for
 * the rest of the process, for errors that a retry cannot fix, such as AICore reporting that the
 * feature does not exist on this phone.
 */
class ModelReadiness(
    private val clock: () -> Long,
    private val ttlMs: Long = DEFAULT_TTL_MS,
) {
    @Volatile private var ready: Boolean? = null

    @Volatile private var checkedAtMs: Long = Long.MIN_VALUE

    @Volatile private var disabled = false

    /** True once [disable] ran. */
    val isDisabled: Boolean get() = disabled

    /** The remembered answer, or null when it is missing or stale. */
    fun cached(): Boolean? {
        if (disabled) return false
        val now = clock()
        return ready?.takeIf { now - checkedAtMs in 0 until ttlMs }
    }

    /** Records a fresh answer. */
    fun record(isReady: Boolean) {
        ready = isReady
        checkedAtMs = clock()
    }

    /** Turns the model off until the process restarts. */
    fun disable() {
        disabled = true
        ready = false
    }

    private companion object {
        const val DEFAULT_TTL_MS = 60_000L
    }
}
