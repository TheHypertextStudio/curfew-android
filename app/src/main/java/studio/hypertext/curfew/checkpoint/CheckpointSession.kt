package studio.hypertext.curfew.checkpoint
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * A user's answer to one question. The subtype must match the question kind. [Choice.index] points into the question's options.
 */
sealed interface Answer {
    data class Rating(
        val value: Int,
    ) : Answer

    data class YesNo(
        val value: Boolean,
    ) : Answer

    data class Choice(
        val index: Int,
    ) : Answer

    data class Text(
        val value: String,
    ) : Answer
}

/**
 * The state of one open prompt. It is immutable so Compose can hold it as state and
 * a rotation or process restore cannot leave it half-updated.
 */
data class CheckpointSession(
    val questions: List<CheckpointQuestion>,
    val index: Int = 0,
    val answers: Map<String, Answer> = emptyMap(),
) {
    init {
        require(questions.isNotEmpty()) { "a session needs at least one question" }
    }

    val isComplete: Boolean get() = index >= questions.size
    val currentOrNull: CheckpointQuestion? get() = questions.getOrNull(index)
    val current: CheckpointQuestion get() = checkNotNull(currentOrNull) { "session is complete" }

    val canAdvance: Boolean
        get() {
            val question = currentOrNull ?: return false
            return when (val answer = answers[question.id]) {
                null -> false
                is Answer.Text -> answer.value.isNotEmpty()
                else -> true
            }
        }

    fun answer(answer: Answer): CheckpointSession {
        val question = current
        val stored =
            when (question) {
                is CheckpointQuestion.Rating -> {
                    require(answer is Answer.Rating) { "expected a rating" }
                    require(answer.value in 1..question.scaleMax) { "rating is outside the scale" }
                    answer
                }

                is CheckpointQuestion.YesNo -> {
                    require(answer is Answer.YesNo) { "expected yes or no" }
                    answer
                }

                is CheckpointQuestion.Choice -> {
                    require(answer is Answer.Choice) { "expected a choice" }
                    require(answer.index in question.options.indices) { "choice is not an option" }
                    answer
                }

                is CheckpointQuestion.Text -> {
                    require(answer is Answer.Text) { "expected text" }
                    Answer.Text(answer.value.trim())
                }
            }
        return copy(answers = answers + (question.id to stored))
    }

    /** Ignores taps arriving from an outgoing slide after the session already moved on. */
    fun answerFor(
        questionId: String,
        answer: Answer,
    ): CheckpointSession = if (currentOrNull?.id == questionId) answer(answer) else this

    fun advance(): CheckpointSession {
        check(canAdvance) { "answer the question before advancing" }
        return copy(index = index + 1)
    }

    fun advanceIfReady(): CheckpointSession = if (!isComplete && canAdvance) advance() else this

    fun skipAvailable(elapsed: Duration): Boolean = elapsed >= SKIP_DELAY

    fun secondsUntilSkip(elapsed: Duration): Int {
        val remainingMillis = (SKIP_DELAY - elapsed).inWholeMilliseconds
        if (remainingMillis <= 0) return 0
        return ((remainingMillis + 999) / 1000).toInt()
    }

    companion object {
        val SKIP_DELAY: Duration = 30.seconds
    }
}

/**
 * The rule for how long a fired prompt stays answerable. After [TIMEOUT] a prompt is recorded as missed.
 */
object CheckpointExpiry {
    val TIMEOUT: Duration = 30.minutes

    fun isExpired(sinceFired: Duration): Boolean = sinceFired >= TIMEOUT
}
