package studio.hypertext.curfew.checkpoint

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * One question in a checkpoint prompt.
 *
 * [id] is stored as `questionId` in Room and keys history, so it must stay stable across edits. Each subtype validates itself on construction and throws [IllegalArgumentException] for bad input.
 */
sealed interface CheckpointQuestion {
    val id: String
    val prompt: String

    data class Rating(
        override val id: String,
        override val prompt: String,
        val scaleMax: Int,
        val lowLabel: String = "",
        val highLabel: String = "",
    ) : CheckpointQuestion {
        init {
            requireValidText(id, prompt)
            require(scaleMax in MIN_SCALE..MAX_SCALE) { "rating scale must be $MIN_SCALE to $MAX_SCALE" }
        }

        companion object {
            const val MIN_SCALE = 3
            const val MAX_SCALE = 10
        }
    }

    data class YesNo(
        override val id: String,
        override val prompt: String,
    ) : CheckpointQuestion {
        init {
            requireValidText(id, prompt)
        }
    }

    data class Choice(
        override val id: String,
        override val prompt: String,
        val options: List<String>,
    ) : CheckpointQuestion {
        init {
            requireValidText(id, prompt)
            require(options.size in 2..6) { "a choice needs 2 to 6 options" }
            require(options.all { it.isNotBlank() }) { "choice options cannot be blank" }
            require(options.toSet().size == options.size) { "choice options must be distinct" }
        }
    }

    data class Text(
        override val id: String,
        override val prompt: String,
    ) : CheckpointQuestion {
        init {
            requireValidText(id, prompt)
        }
    }
}

/**
 * Shared validation for question ids and prompts. Throws [IllegalArgumentException] when either is blank.
 */
private fun requireValidText(
    id: String,
    prompt: String,
) {
    require(id.isNotBlank()) { "question id cannot be blank" }
    require(prompt.isNotBlank()) { "question prompt cannot be blank" }
}

/**
 * When a checkpoint fires on each selected weekday.
 *
 * [CheckpointScheduler] turns a schedule into concrete instants. Constructors reject spans that cannot produce a firing.
 */
sealed interface CheckpointSchedule {
    data class Fixed(
        val time: LocalTime,
    ) : CheckpointSchedule

    data class Window(
        val start: LocalTime,
        val end: LocalTime,
    ) : CheckpointSchedule {
        init {
            require((end.toSecondOfDay() - start.toSecondOfDay()).seconds >= MINIMUM_SPAN) {
                "a window must be at least 1 minute"
            }
        }

        companion object {
            val MINIMUM_SPAN: Duration = 1.minutes
        }
    }

    data class Interval(
        val from: LocalTime,
        val until: LocalTime,
        val every: Duration,
    ) : CheckpointSchedule {
        init {
            require(until >= from) { "an interval must not end before it starts" }
            require(every >= MINIMUM_EVERY) { "an interval must be at least 30 minutes" }
            require(every <= MAXIMUM_EVERY) { "an interval must be at most 12 hours" }
        }

        companion object {
            val MINIMUM_EVERY: Duration = 30.minutes
            val MAXIMUM_EVERY: Duration = 12.hours
        }
    }
}

/**
 * How a checkpoint notification alerts the user.
 *
 * The constant names are persisted in `checkpoint_definitions.cue` and name the notification channels (`curfew_checkpoint_<name>`), so renaming one breaks stored data and existing channels.
 */
enum class CheckpointCue { CHIME, VIBRATE, SILENT }

/**
 * A user-configured checkpoint: its questions, schedule, active weekdays, and alert cue.
 *
 * The constructor enforces the invariants the rest of the app relies on (non-blank id and name, 1 to [MAX_QUESTIONS] questions with distinct ids, at least one weekday) and throws [IllegalArgumentException] otherwise. [id] is the persistent key and the alarm request identity.
 */
data class CheckpointDefinition(
    val id: String,
    val name: String,
    val questions: List<CheckpointQuestion>,
    val schedule: CheckpointSchedule,
    val weekdays: Set<DayOfWeek>,
    val cue: CheckpointCue = CheckpointCue.CHIME,
    val enabled: Boolean = true,
) {
    init {
        require(id.isNotBlank()) { "checkpoint id cannot be blank" }
        require(name.isNotBlank()) { "checkpoint name cannot be blank" }
        require(questions.size in 1..MAX_QUESTIONS) { "a checkpoint has 1 to $MAX_QUESTIONS questions" }
        require(questions.map { it.id }.toSet().size == questions.size) { "question ids must be distinct" }
        require(weekdays.isNotEmpty()) { "select at least one weekday" }
    }

    companion object {
        const val MAX_QUESTIONS = 3

        fun default(
            id: String,
            name: String = "Afternoon checkpoint",
            starterQuestionId: String = Uuid.random().toString(),
            starterPrompt: String = "How is your day going?",
            lowLabel: String = "Rough",
            highLabel: String = "Great",
        ): CheckpointDefinition =
            CheckpointDefinition(
                id = id,
                name = name,
                questions =
                    listOf(
                        CheckpointQuestion.Rating(
                            id = starterQuestionId,
                            prompt = starterPrompt,
                            scaleMax = 5,
                            lowLabel = lowLabel,
                            highLabel = highLabel,
                        ),
                    ),
                schedule = CheckpointSchedule.Window(LocalTime(14, 0), LocalTime(16, 0)),
                weekdays =
                    setOf(
                        DayOfWeek.MONDAY,
                        DayOfWeek.TUESDAY,
                        DayOfWeek.WEDNESDAY,
                        DayOfWeek.THURSDAY,
                        DayOfWeek.FRIDAY,
                    ),
            )
    }
}
