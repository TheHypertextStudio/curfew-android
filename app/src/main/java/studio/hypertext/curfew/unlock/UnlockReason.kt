package studio.hypertext.curfew.unlock

/**
 * How long a typed reason for an early unlock can be. The shared unlock record refuses anything
 * longer, and a reason is never shortened after it is typed, so every reason field stops at
 * [MAX_LENGTH] through [limitTyped].
 */
object UnlockReason {
    /** Longest reason the account history accepts, in Unicode characters. */
    const val MAX_LENGTH: Int = 500

    /** What a reason field keeps of [text]: everything up to [MAX_LENGTH] characters. */
    fun limitTyped(text: String): String = text.takeCharacters(MAX_LENGTH)
}

/** The first [count] Unicode characters, so an emoji at the limit is kept whole or left out. */
internal fun String.takeCharacters(count: Int): String =
    if (characterCount() <= count) this else substring(0, offsetByCodePoints(0, count))

/** The length the shared record formats count: Unicode characters, not UTF-16 units. */
internal fun String.characterCount(): Int = codePointCount(0, length)
