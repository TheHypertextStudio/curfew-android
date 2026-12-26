package studio.hypertext.curfew.enforcement

import studio.hypertext.curfew.unlock.characterCount

/**
 * What stopping bedtime early takes: a written reason as long as the one Curfew for Mac asks for
 * before it opens a locked Mac. There is no wait, unlike a work block ([WorkBlockExitPolicy]).
 */
object BedtimeStopPolicy {
    /** Shortest reason accepted, in Unicode characters without the space around it. */
    const val MINIMUM_REASON_LENGTH: Int = 50

    /** How much of [reason] counts toward [MINIMUM_REASON_LENGTH]. */
    fun lengthOf(reason: String): Int = reason.trim().characterCount()

    /** True when [reason] is long enough to stop bedtime. */
    fun isValidReason(reason: String): Boolean = lengthOf(reason) >= MINIMUM_REASON_LENGTH
}
