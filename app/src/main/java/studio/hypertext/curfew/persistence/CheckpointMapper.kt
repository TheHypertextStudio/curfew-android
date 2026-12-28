package studio.hypertext.curfew.persistence

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import kotlinx.datetime.isoDayNumber
import studio.hypertext.curfew.checkpoint.Answer
import studio.hypertext.curfew.checkpoint.CheckpointCue
import studio.hypertext.curfew.checkpoint.CheckpointDefinition
import studio.hypertext.curfew.checkpoint.CheckpointQuestion
import studio.hypertext.curfew.checkpoint.CheckpointResponse
import studio.hypertext.curfew.checkpoint.CheckpointSchedule
import studio.hypertext.curfew.checkpoint.HistoryRecord
import studio.hypertext.curfew.checkpoint.ResponseStatus
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** Converts between domain types and Room rows. It has no Android dependency so JVM tests cover it. */
object CheckpointMapper {
    // The unit separator cannot be typed into a text field, so an option label that
    // contains a comma or a newline still splits back apart correctly.
    private const val OPTION_SEPARATOR = "\u001F"

    fun toEntities(
        definition: CheckpointDefinition,
        createdAt: Long,
        updatedAt: Long = createdAt,
        syncVersion: Long = 1L,
    ): Pair<CheckpointDefinitionEntity, List<CheckpointQuestionEntity>> {
        val (kind, start, end, every) =
            when (val schedule = definition.schedule) {
                is CheckpointSchedule.Fixed -> {
                    ScheduleColumns("fixed", minutes(schedule.time), minutes(schedule.time), 0)
                }

                is CheckpointSchedule.Window -> {
                    ScheduleColumns("window", minutes(schedule.start), minutes(schedule.end), 0)
                }

                is CheckpointSchedule.Interval -> {
                    ScheduleColumns(
                        "interval",
                        minutes(schedule.from),
                        minutes(schedule.until),
                        schedule.every.inWholeMinutes.toInt(),
                    )
                }
            }
        val entity =
            CheckpointDefinitionEntity(
                checkpointId = definition.id,
                name = definition.name,
                scheduleKind = kind,
                startMinute = start,
                endMinute = end,
                intervalMinutes = every,
                weekdayMask = definition.weekdays.fold(0) { mask, day -> mask or (1 shl (day.isoDayNumber - 1)) },
                cue = definition.cue.name,
                enabled = definition.enabled,
                createdAt = createdAt,
                updatedAt = updatedAt,
                deletedAt = null,
                syncVersion = syncVersion,
            )
        val questions =
            definition.questions.mapIndexed { position, question ->
                CheckpointQuestionEntity(
                    checkpointId = definition.id,
                    questionId = question.id,
                    position = position,
                    prompt = question.prompt,
                    kind = kindOf(question),
                    scaleMax = (question as? CheckpointQuestion.Rating)?.scaleMax ?: 0,
                    lowLabel = (question as? CheckpointQuestion.Rating)?.lowLabel.orEmpty(),
                    highLabel = (question as? CheckpointQuestion.Rating)?.highLabel.orEmpty(),
                    options =
                        (question as? CheckpointQuestion.Choice)
                            ?.options
                            ?.joinToString(OPTION_SEPARATOR)
                            .orEmpty(),
                )
            }
        return entity to questions
    }

    fun toDefinition(
        entity: CheckpointDefinitionEntity,
        questions: List<CheckpointQuestionEntity>,
    ): CheckpointDefinition {
        val schedule =
            when (entity.scheduleKind) {
                "fixed" -> {
                    CheckpointSchedule.Fixed(time(entity.startMinute))
                }

                "window" -> {
                    CheckpointSchedule.Window(time(entity.startMinute), time(entity.endMinute))
                }

                "interval" -> {
                    CheckpointSchedule.Interval(
                        time(entity.startMinute),
                        time(entity.endMinute),
                        (entity.intervalMinutes.toLong()).minutes,
                    )
                }

                else -> {
                    error("unknown schedule kind ${entity.scheduleKind}")
                }
            }
        return CheckpointDefinition(
            id = entity.checkpointId,
            name = entity.name,
            questions = questions.sortedBy { it.position }.map(::toQuestion),
            schedule = schedule,
            weekdays = DayOfWeek.entries.filter { entity.weekdayMask and (1 shl (it.isoDayNumber - 1)) != 0 }.toSet(),
            cue = CheckpointCue.valueOf(entity.cue),
            enabled = entity.enabled,
        )
    }

    fun toResponseEntity(
        response: CheckpointResponse,
        updatedAt: Long = response.resolvedAt?.toEpochMilliseconds() ?: response.firedAt.toEpochMilliseconds(),
        syncVersion: Long = 1L,
    ) = CheckpointResponseEntity(
        responseId = response.id,
        checkpointId = response.checkpointId,
        checkpointName = response.checkpointName,
        firedAt = response.firedAt.toEpochMilliseconds(),
        resolvedAt = response.resolvedAt?.toEpochMilliseconds(),
        status = response.status.name,
        updatedAt = updatedAt,
        syncVersion = syncVersion,
    )

    fun toAnswerEntities(
        responseId: String,
        questions: List<CheckpointQuestion>,
        answers: Map<String, Answer>,
    ): List<CheckpointAnswerEntity> =
        questions.mapIndexedNotNull { position, question ->
            val answer = answers[question.id] ?: return@mapIndexedNotNull null
            CheckpointAnswerEntity(
                responseId = responseId,
                questionId = question.id,
                position = position,
                prompt = question.prompt,
                kind = kindOf(question),
                intValue = intValueOf(answer),
                textValue = (answer as? Answer.Text)?.value,
                optionLabels =
                    (question as? CheckpointQuestion.Choice)
                        ?.options
                        ?.joinToString(OPTION_SEPARATOR)
                        .orEmpty(),
                scaleMax = (question as? CheckpointQuestion.Rating)?.scaleMax ?: 0,
            )
        }

    /** Rebuilds answer rows from a synced record, which carries snapshots instead of the question list. */
    fun toAnswerEntities(record: HistoryRecord): List<CheckpointAnswerEntity> =
        record.response.answers.entries.mapIndexed { position, (questionId, answer) ->
            CheckpointAnswerEntity(
                responseId = record.response.id,
                questionId = questionId,
                position = position,
                prompt = record.prompts[questionId].orEmpty(),
                kind =
                    when (answer) {
                        is Answer.Rating -> "rating"
                        is Answer.YesNo -> "yesno"
                        is Answer.Choice -> "choice"
                        is Answer.Text -> "text"
                    },
                intValue = intValueOf(answer),
                textValue = (answer as? Answer.Text)?.value,
                optionLabels = record.optionLabels[questionId]?.joinToString(OPTION_SEPARATOR).orEmpty(),
                scaleMax = record.scaleMax[questionId] ?: 0,
            )
        }

    private fun intValueOf(answer: Answer): Int? =
        when (answer) {
            is Answer.Rating -> answer.value
            is Answer.YesNo -> if (answer.value) 1 else 0
            is Answer.Choice -> answer.index
            is Answer.Text -> null
        }

    fun toRecord(
        entity: CheckpointResponseEntity,
        rows: List<CheckpointAnswerEntity>,
    ): HistoryRecord {
        val ordered = rows.sortedBy { it.position }
        val answers =
            ordered.associate { row ->
                row.questionId to
                    when (row.kind) {
                        "rating" -> Answer.Rating(requireNotNull(row.intValue))
                        "yesno" -> Answer.YesNo(requireNotNull(row.intValue) == 1)
                        "choice" -> Answer.Choice(requireNotNull(row.intValue))
                        "text" -> Answer.Text(row.textValue.orEmpty())
                        else -> error("unknown answer kind ${row.kind}")
                    }
            }
        return HistoryRecord(
            response =
                CheckpointResponse(
                    id = entity.responseId,
                    checkpointId = entity.checkpointId,
                    firedAt = Instant.fromEpochMilliseconds(entity.firedAt),
                    status = ResponseStatus.valueOf(entity.status),
                    answers = answers,
                    resolvedAt = entity.resolvedAt?.let(Instant::fromEpochMilliseconds),
                    checkpointName = entity.checkpointName,
                ),
            prompts = ordered.associate { it.questionId to it.prompt },
            optionLabels =
                ordered
                    .filter { it.optionLabels.isNotEmpty() }
                    .associate { it.questionId to it.optionLabels.split(OPTION_SEPARATOR) },
            scaleMax =
                ordered
                    .filter { it.scaleMax > 0 }
                    .associate { it.questionId to it.scaleMax },
        )
    }

    private data class ScheduleColumns(
        val kind: String,
        val start: Int,
        val end: Int,
        val every: Int,
    )

    private fun kindOf(question: CheckpointQuestion): String =
        when (question) {
            is CheckpointQuestion.Rating -> "rating"
            is CheckpointQuestion.YesNo -> "yesno"
            is CheckpointQuestion.Choice -> "choice"
            is CheckpointQuestion.Text -> "text"
        }

    private fun toQuestion(row: CheckpointQuestionEntity): CheckpointQuestion =
        when (row.kind) {
            "rating" -> CheckpointQuestion.Rating(row.questionId, row.prompt, row.scaleMax, row.lowLabel, row.highLabel)
            "yesno" -> CheckpointQuestion.YesNo(row.questionId, row.prompt)
            "choice" -> CheckpointQuestion.Choice(row.questionId, row.prompt, row.options.split(OPTION_SEPARATOR))
            "text" -> CheckpointQuestion.Text(row.questionId, row.prompt)
            else -> error("unknown question kind ${row.kind}")
        }

    private fun minutes(time: LocalTime): Int = time.hour * 60 + time.minute

    private fun time(minuteOfDay: Int): LocalTime = LocalTime(minuteOfDay / 60, minuteOfDay % 60)
}
