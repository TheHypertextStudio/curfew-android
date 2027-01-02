package studio.hypertext.curfew.alarm

import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

/** How long a looser schedule waits after it is saved. */
private val LOOSENING_WAIT = 24.hours

/**
 * One reading of the phone's clocks.
 *
 * @property now The date and time, which a person can change.
 * @property elapsedMillis Time since the phone started, which a person cannot change.
 * @property bootId Names the start that [elapsedMillis] counts from.
 */
data class DeviceClock(
    val now: Instant,
    val elapsedMillis: Long,
    val bootId: String,
) {
    /** The end of a wait that begins at this reading. */
    fun afterWait(): WaitEnd = WaitEnd(now + LOOSENING_WAIT, elapsedMillis + LOOSENING_WAIT.inWholeMilliseconds, bootId)
}

/**
 * When a wait ends. Changing the phone's date, time or time zone does not shorten it, because
 * elapsed time decides until the phone restarts. Store the result of [readOn] after the clock
 * changes, so that [at] is still right after a restart.
 */
data class WaitEnd(
    val at: Instant,
    val elapsedMillis: Long,
    val bootId: String,
) {
    /** The same end, expressed in [clock]'s date, time and restart. */
    fun readOn(clock: DeviceClock): WaitEnd {
        if (bootId == clock.bootId) return copy(at = clock.now + (elapsedMillis - clock.elapsedMillis).milliseconds)
        // A date that was wrong at the restart must not stretch the wait.
        val left = (at - clock.now).coerceAtMost(LOOSENING_WAIT)
        return WaitEnd(clock.now + left, clock.elapsedMillis + left.inWholeMilliseconds, clock.bootId)
    }

    /** True once the wait is over. */
    fun isOver(clock: DeviceClock): Boolean = readOn(clock).at <= clock.now
}
