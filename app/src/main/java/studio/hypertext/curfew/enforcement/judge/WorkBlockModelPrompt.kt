package studio.hypertext.curfew.enforcement.judge

/**
 * The prompt and answer format every Android model shares. Small on-device models answer best
 * from a short prompt that asks for one word, so the prompt holds only the block's titles, its
 * details trimmed to [DETAILS_LIMIT] characters, and the app's name, package and category.
 */
object WorkBlockModelPrompt {
    /** How much of the block's details the model reads. */
    const val DETAILS_LIMIT = 600

    /** GBNF for llama.cpp models: the answer is exactly one of the two words. */
    const val GRAMMAR = "root ::= \"allow\" | \"block\""

    /** The prompt for [request] during the block described by [input]. */
    fun build(
        request: WorkBlockJudgeRequest,
        input: WorkBlockJudgeInput,
    ): String {
        val titles =
            input.contexts
                .map { it.title.trim() }
                .filter(String::isNotEmpty)
                .distinct()
        val details =
            input.contexts
                .map { it.details.trim() }
                .filter(String::isNotEmpty)
                .joinToString("\n")
                .let(::trimDetails)
        val change = request.change
        return buildString {
            appendLine("Decide if a phone app belongs to a focused work block.")
            appendLine("Work block: ${titles.joinToString("; ").ifEmpty { "Work" }}")
            if (details.isNotEmpty()) appendLine("Details: $details")
            appendLine("App: ${change.appName?.takeIf(String::isNotBlank) ?: change.appID}")
            appendLine("Package: ${change.appID}")
            request.categoryTitle?.takeIf(String::isNotBlank)?.let { appendLine("Category: $it") }
            appendLine("Answer allow if the app helps with this work. Answer block if it is a distraction.")
            append("Answer with one word, allow or block:")
        }
    }

    /**
     * Reads a model's raw text. The first word decides; anything else throws, so the judge blocks
     * the app instead of guessing.
     */
    fun parse(
        text: String,
        input: WorkBlockJudgeInput,
    ): WorkBlockModelAnswer {
        val word =
            text
                .trim()
                .lowercase()
                .takeWhile { it.isLetter() }
        val title =
            input.contexts
                .firstOrNull()
                ?.title
                ?.trim()
                .orEmpty()
        return when (word) {
            "allow" -> {
                WorkBlockModelAnswer(WorkBlockDecision.ALLOW, "This looks like part of the block.")
            }

            "block" -> {
                WorkBlockModelAnswer(
                    WorkBlockDecision.BLOCK,
                    if (title.isEmpty()) {
                        "This doesn't look like part of the block."
                    } else {
                        "This doesn't look like part of “$title”."
                    },
                )
            }

            else -> {
                throw IllegalArgumentException("Model answered neither allow nor block")
            }
        }
    }

    private fun trimDetails(details: String): String {
        if (details.length <= DETAILS_LIMIT) return details
        val cut = details.take(DETAILS_LIMIT)
        val lastSpace = cut.lastIndexOf(' ')
        return (if (lastSpace > DETAILS_LIMIT / 2) cut.take(lastSpace) else cut).trimEnd() + "…"
    }
}
