package studio.hypertext.curfew.checkpoint

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * Which schedule shape the editor currently shows. Mirrors the subtypes of [CheckpointSchedule]. Persisted in `checkpoint_definitions.scheduleKind` by name and in saved editor drafts, so do not rename constants.
 */
enum class ScheduleKind { FIXED, WINDOW, INTERVAL }

/**
 * Which question shape a [QuestionDraft] builds. Stored by name in `checkpoint_questions.kind` and `checkpoint_answers.kind`, so do not rename constants.
 */
enum class QuestionKind { RATING, YES_NO, CHOICE, TEXT }

/**
 * Editable, unvalidated form of a [CheckpointQuestion].
 *
 * It keeps the fields of every [QuestionKind] so switching kinds does not discard input. Choice options live in [optionsText] as one option per line. Validation happens in [CheckpointDraft.build].
 */
data class QuestionDraft(
    val prompt: String = "",
    val kind: QuestionKind = QuestionKind.RATING,
    val scaleMax: Int = 5,
    val lowLabel: String = "",
    val highLabel: String = "",
    val optionsText: String = "",
    // A new question gets a fresh id so history for a deleted question can never merge
    // into an unrelated question that later reuses its slot.
    val id: String = Uuid.random().toString(),
) {
    companion object
}

/**
 * A reason a [CheckpointDraft] cannot become a definition. The index variants refer to the zero-based question position in the draft.
 */
sealed interface DraftError {
    data object NameBlank : DraftError

    data object NoQuestions : DraftError

    data object NoWeekdays : DraftError

    data object WindowOrder : DraftError

    data object IntervalOrder : DraftError

    data object IntervalTooShort : DraftError

    data class PromptBlank(
        val index: Int,
    ) : DraftError

    data class TooFewOptions(
        val index: Int,
    ) : DraftError

    data class TooManyOptions(
        val index: Int,
    ) : DraftError

    data class DuplicateOptions(
        val index: Int,
    ) : DraftError
}

/**
 * Outcome of building a draft: a valid definition or every error found, so the editor can show them all at once.
 */
sealed interface DraftResult {
    data class Valid(
        val definition: CheckpointDefinition,
    ) : DraftResult

    data class Invalid(
        val errors: List<DraftError>,
    ) : DraftResult
}

/**
 * The editor's working copy. It keeps the fields of every schedule kind so switching
 * kinds does not throw away what the user typed for another one.
 */
data class CheckpointDraft(
    val id: String,
    val name: String,
    val kind: ScheduleKind,
    val fixedTime: LocalTime,
    val windowStart: LocalTime,
    val windowEnd: LocalTime,
    val intervalFrom: LocalTime,
    val intervalUntil: LocalTime,
    val everyMinutes: Int,
    val weekdays: Set<DayOfWeek>,
    val cue: CheckpointCue,
    val enabled: Boolean,
    val questions: List<QuestionDraft>,
) {
    fun validateQuestionsStep(): List<DraftError> {
        val errors = mutableListOf<DraftError>()
        if (name.isBlank()) errors += DraftError.NameBlank
        if (questions.isEmpty()) errors += DraftError.NoQuestions
        questions.forEachIndexed { index, draft -> draft.build(index, errors) }
        return errors
    }

    fun validateScheduleStep(): List<DraftError> {
        val errors = mutableListOf<DraftError>()
        if (weekdays.isEmpty()) errors += DraftError.NoWeekdays
        when (kind) {
            ScheduleKind.FIXED -> {}

            ScheduleKind.WINDOW -> {
                if ((windowEnd.toSecondOfDay() - windowStart.toSecondOfDay()).seconds <
                    CheckpointSchedule.Window.MINIMUM_SPAN
                ) {
                    errors += DraftError.WindowOrder
                }
            }

            ScheduleKind.INTERVAL -> {
                if (intervalUntil < intervalFrom) errors += DraftError.IntervalOrder
                if (everyMinutes < CheckpointSchedule.Interval.MINIMUM_EVERY.inWholeMinutes) {
                    errors += DraftError.IntervalTooShort
                }
            }
        }
        return errors
    }

    fun build(): DraftResult {
        val errors = mutableListOf<DraftError>()
        if (name.isBlank()) errors += DraftError.NameBlank
        if (questions.isEmpty()) errors += DraftError.NoQuestions
        errors += validateScheduleStep()
        val built = questions.mapIndexedNotNull { index, draft -> draft.build(index, errors) }
        if (errors.isNotEmpty()) return DraftResult.Invalid(errors)
        return DraftResult.Valid(
            CheckpointDefinition(
                id = id,
                name = name.trim(),
                questions = built,
                schedule =
                    when (kind) {
                        ScheduleKind.FIXED -> {
                            CheckpointSchedule.Fixed(fixedTime)
                        }

                        ScheduleKind.WINDOW -> {
                            CheckpointSchedule.Window(windowStart, windowEnd)
                        }

                        ScheduleKind.INTERVAL -> {
                            CheckpointSchedule
                                .Interval(intervalFrom, intervalUntil, (everyMinutes.toLong()).minutes)
                        }
                    },
                weekdays = weekdays,
                cue = cue,
                enabled = enabled,
            ),
        )
    }

    companion object {
        fun blank(
            id: String,
            defaultName: String = "Afternoon checkpoint",
            starterPrompt: String = "How is your day going?",
            lowLabel: String = "Rough",
            highLabel: String = "Great",
        ): CheckpointDraft =
            from(
                CheckpointDefinition.default(
                    id = id,
                    name = defaultName,
                    starterPrompt = starterPrompt,
                    lowLabel = lowLabel,
                    highLabel = highLabel,
                ),
            )

        fun from(definition: CheckpointDefinition): CheckpointDraft {
            val base =
                CheckpointDraft(
                    id = definition.id,
                    name = definition.name,
                    kind = ScheduleKind.FIXED,
                    fixedTime = LocalTime(15, 0),
                    windowStart = LocalTime(14, 0),
                    windowEnd = LocalTime(16, 0),
                    intervalFrom = LocalTime(9, 0),
                    intervalUntil = LocalTime(18, 0),
                    everyMinutes = 180,
                    weekdays = definition.weekdays,
                    cue = definition.cue,
                    enabled = definition.enabled,
                    questions = definition.questions.map(QuestionDraft::from),
                )
            return when (val schedule = definition.schedule) {
                is CheckpointSchedule.Fixed -> {
                    base.copy(kind = ScheduleKind.FIXED, fixedTime = schedule.time)
                }

                is CheckpointSchedule.Window -> {
                    base.copy(kind = ScheduleKind.WINDOW, windowStart = schedule.start, windowEnd = schedule.end)
                }

                is CheckpointSchedule.Interval -> {
                    base.copy(
                        kind = ScheduleKind.INTERVAL,
                        intervalFrom = schedule.from,
                        intervalUntil = schedule.until,
                        everyMinutes = schedule.every.inWholeMinutes.toInt(),
                    )
                }
            }
        }
    }
}

/**
 * Validates one question draft and converts it to a [CheckpointQuestion]. Appends to [errors] and returns null when the draft is invalid. A rating scale is clamped into the allowed range rather than rejected.
 */
private fun QuestionDraft.build(
    index: Int,
    errors: MutableList<DraftError>,
): CheckpointQuestion? {
    if (prompt.isBlank()) {
        errors += DraftError.PromptBlank(index)
        return null
    }
    val text = prompt.trim()
    return when (kind) {
        QuestionKind.RATING -> {
            CheckpointQuestion.Rating(
                id = id,
                prompt = text,
                scaleMax = scaleMax.coerceIn(CheckpointQuestion.Rating.MIN_SCALE, CheckpointQuestion.Rating.MAX_SCALE),
                lowLabel = lowLabel.trim(),
                highLabel = highLabel.trim(),
            )
        }

        QuestionKind.YES_NO -> {
            CheckpointQuestion.YesNo(id, text)
        }

        QuestionKind.TEXT -> {
            CheckpointQuestion.Text(id, text)
        }

        QuestionKind.CHOICE -> {
            val options = optionsText.lines().map { it.trim() }.filter { it.isNotEmpty() }
            when {
                options.size < 2 -> errors += DraftError.TooFewOptions(index)
                options.size > 6 -> errors += DraftError.TooManyOptions(index)
                options.toSet().size != options.size -> errors += DraftError.DuplicateOptions(index)
                else -> return CheckpointQuestion.Choice(id, text, options)
            }
            null
        }
    }
}

/**
 * Converts a stored question back into editor form, keeping its id so history stays attached.
 */
fun QuestionDraft.Companion.from(question: CheckpointQuestion): QuestionDraft =
    when (question) {
        is CheckpointQuestion.Rating -> {
            QuestionDraft(
                prompt = question.prompt,
                kind = QuestionKind.RATING,
                scaleMax = question.scaleMax,
                lowLabel = question.lowLabel,
                highLabel = question.highLabel,
                id = question.id,
            )
        }

        is CheckpointQuestion.YesNo -> {
            QuestionDraft(question.prompt, QuestionKind.YES_NO, id = question.id)
        }

        is CheckpointQuestion.Text -> {
            QuestionDraft(question.prompt, QuestionKind.TEXT, id = question.id)
        }

        is CheckpointQuestion.Choice -> {
            QuestionDraft(
                prompt = question.prompt,
                kind = QuestionKind.CHOICE,
                optionsText = question.options.joinToString("\n"),
                id = question.id,
            )
        }
    }
