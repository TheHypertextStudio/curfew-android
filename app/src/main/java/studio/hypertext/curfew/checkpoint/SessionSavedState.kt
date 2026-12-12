package studio.hypertext.curfew.checkpoint

/**
 * Field separator inside one saved answer string. It is a control character that users cannot type into a normal text field. Changing it invalidates saved state, which then restores as null.
 * Splitting with a limit keeps a text answer intact even if it contains this character.
 */
private const val SEPARATOR = "\u001F"

/**
 * Flattens this session to strings so Compose can keep it across rotation and process death.
 * [CheckpointSession.fromSavedState] reverses it.
 */
fun CheckpointSession.toSavedState(): List<String> =
    listOf(index.toString()) +
        answers.map { (id, answer) ->
            val (kind, value) =
                when (answer) {
                    is Answer.Rating -> "rating" to answer.value.toString()
                    is Answer.YesNo -> "yesno" to answer.value.toString()
                    is Answer.Choice -> "choice" to answer.index.toString()
                    is Answer.Text -> "text" to answer.value
                }
            listOf(id, kind, value).joinToString(SEPARATOR)
        }

/**
 * Rebuilds a session from [CheckpointSession.toSavedState] output against [questions].
 * Returns null for state it cannot trust, so the caller starts the prompt over.
 */
fun CheckpointSession.Companion.fromSavedState(
    questions: List<CheckpointQuestion>,
    saved: List<String>,
): CheckpointSession? {
    val index = saved.firstOrNull()?.toIntOrNull() ?: return null
    if (index !in 0..questions.size) return null
    val known = questions.map { it.id }.toSet()
    val answers = mutableMapOf<String, Answer>()
    for (item in saved.drop(1)) {
        val parts = item.split(SEPARATOR, limit = 3)
        if (parts.size != 3) return null
        val (id, kind, value) = parts
        val answer =
            when (kind) {
                "rating" -> Answer.Rating(value.toIntOrNull() ?: return null)
                "yesno" -> Answer.YesNo(value.toBooleanStrictOrNull() ?: return null)
                "choice" -> Answer.Choice(value.toIntOrNull() ?: return null)
                "text" -> Answer.Text(value)
                else -> return null
            }
        if (id in known) answers[id] = answer
    }
    return CheckpointSession(questions, index, answers)
}
