package studio.hypertext.curfew.collateral

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.yearMonth
import studio.hypertext.curfew.checkpoint.Answer
import studio.hypertext.curfew.checkpoint.CheckpointDefinition
import studio.hypertext.curfew.checkpoint.CheckpointHistory
import studio.hypertext.curfew.checkpoint.CheckpointQuestion
import studio.hypertext.curfew.checkpoint.CheckpointResponse
import studio.hypertext.curfew.checkpoint.HistoryRecord
import studio.hypertext.curfew.checkpoint.ResponseStatus
import studio.hypertext.curfew.ui.checkpoints.CheckpointHistoryUiState
import studio.hypertext.curfew.ui.checkpoints.HistoryFilterState
import studio.hypertext.curfew.ui.checkpoints.HistoryMonthSummary
import studio.hypertext.curfew.ui.checkpoints.HistoryQueryEngine
import studio.hypertext.curfew.ui.checkpoints.QuestionTrend
import studio.hypertext.curfew.ui.checkpoints.toHistoryEntry
import java.util.Locale
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** One afternoon's answers. A null [rating] means the person skipped that prompt. */
private data class Afternoon(
    val rating: Int?,
    val attention: String = "",
)

/** A working month of afternoons, used in order and repeated when a month has more workdays. */
private val afternoons =
    listOf(
        Afternoon(3, "Inbox after the holiday."),
        Afternoon(4, "Planning the spring fundraiser."),
        Afternoon(3, "The volunteer schedule."),
        Afternoon(4, "Booking the reading room."),
        Afternoon(5, "First draft of the donor letter."),
        Afternoon(null),
        Afternoon(3, "Too many small requests."),
        Afternoon(4, "Photos for the fundraiser page."),
        Afternoon(4, "Budget for the author evening."),
        Afternoon(5, "The donor letter is done."),
        Afternoon(4, "Picking dates for story time."),
        Afternoon(2, "Slept badly. Moved the hard work to tomorrow."),
        Afternoon(4, "Calling the print shop."),
        Afternoon(null),
        Afternoon(4, "Fundraiser posts for next week."),
        Afternoon(5, "The posts are ready for review."),
        Afternoon(4, "Reading back the fundraiser posts."),
        Afternoon(4, "Confirming volunteers for story time."),
    )

/** Evenings on which work ran late, by day of the month. */
private val lateEvenings = setOf(7, 14, 21)

/** Evenings the person never answered, by day of the month. */
private val missedEvenings = setOf(10, 24)

/** The minute past eight at which each evening prompt arrives. */
private const val EVENING_MINUTE = 20

/** Seconds between a prompt arriving and its answer. */
private const val ANSWER_SECONDS = 40L

/**
 * The month History shows at [now], built from answers through yesterday with the app's own trend,
 * calendar and formatting code. [string] resolves a string resource with its arguments.
 */
internal fun collateralHistory(
    now: Instant,
    zone: TimeZone,
    locale: Locale,
    use24Hour: Boolean,
    string: (Int, Array<out Any>) -> String,
): CheckpointHistoryUiState {
    val today = now.toLocalDateTime(zone).date
    val month = today.yearMonth
    val records = collateralRecords(today, zone)
    val responses = records.map { it.response }
    val afternoon = CollateralStory.checkpoints.first()
    val question = afternoon.questions.first() as CheckpointQuestion.Rating
    return CheckpointHistoryUiState(
        filter =
            HistoryFilterState(
                selectedMonth = month,
                availableYearRange = today.year..today.year,
                availableCheckpoints = CollateralStory.checkpoints.map { it.id to it.name },
            ),
        summary =
            HistoryMonthSummary(
                dayActivity =
                    HistoryQueryEngine.monthDayActivity(
                        records = records,
                        month = month,
                        checkpointId = null,
                        zone = zone,
                    ),
                answeredCount = responses.count { it.status == ResponseStatus.ANSWERED },
                totalCount = responses.size,
                hasAnyHistory = true,
            ),
        trends =
            listOf(
                QuestionTrend(
                    checkpointId = afternoon.id,
                    checkpointName = afternoon.name,
                    questionId = question.id,
                    prompt = question.prompt,
                    scaleMax = question.scaleMax,
                    trend =
                        CheckpointHistory.trend(
                            responses = responses,
                            questionId = question.id,
                            days = today.day,
                            today = today,
                            zone = zone,
                            checkpointId = afternoon.id,
                        ),
                ),
            ),
        dayGroups =
            HistoryQueryEngine.groupByDay(
                records
                    .sortedByDescending { it.response.firedAt }
                    .map { toHistoryEntry(it, use24Hour, locale, zone, string) },
            ),
    )
}

/** Every prompt from the first of the month through the day before [today], oldest first. */
internal fun collateralRecords(
    today: LocalDate,
    zone: TimeZone,
): List<HistoryRecord> {
    val (afternoon, evening) = CollateralStory.checkpoints
    val days = (1 until today.day).map { LocalDate(today.year, today.month, it) }
    val afternoonRecords =
        days.filter { it.dayOfWeek in afternoon.weekdays }.mapIndexed { index, date ->
            val day = afternoons[index % afternoons.size]
            record(
                checkpoint = afternoon,
                date = date,
                time = CollateralStory.CHECKPOINT_TIME,
                zone = zone,
                status = if (day.rating == null) ResponseStatus.SKIPPED else ResponseStatus.ANSWERED,
                answers =
                    day.rating
                        ?.let {
                            mapOf(
                                CollateralStory.DAY_QUESTION to Answer.Rating(it),
                                CollateralStory.ATTENTION_QUESTION to Answer.Text(day.attention),
                            )
                        }.orEmpty(),
            )
        }
    val eveningRecords =
        days.map { date ->
            val missed = date.day in missedEvenings
            record(
                checkpoint = evening,
                date = date,
                time = LocalTime(20, EVENING_MINUTE),
                zone = zone,
                status = if (missed) ResponseStatus.MISSED else ResponseStatus.ANSWERED,
                answers =
                    if (missed) {
                        emptyMap()
                    } else {
                        mapOf(CollateralStory.STOPPED_QUESTION to Answer.YesNo(date.day !in lateEvenings))
                    },
            )
        }
    return (afternoonRecords + eveningRecords).sortedBy { it.response.firedAt }
}

/** One prompt of [checkpoint] on [date], with the question text History stores beside answers. */
private fun record(
    checkpoint: CheckpointDefinition,
    date: LocalDate,
    time: LocalTime,
    zone: TimeZone,
    status: ResponseStatus,
    answers: Map<String, Answer>,
): HistoryRecord {
    val fired = date.atTime(time).toInstant(zone, TransitionHandler.USE_OFFSET_BEFORE)
    return HistoryRecord(
        response =
            CheckpointResponse(
                id = "${checkpoint.id}-$date",
                checkpointId = checkpoint.id,
                firedAt = fired,
                status = status,
                answers = answers,
                resolvedAt = fired + ANSWER_SECONDS.seconds,
                checkpointName = checkpoint.name,
            ),
        prompts = checkpoint.questions.associate { it.id to it.prompt },
        scaleMax =
            checkpoint.questions
                .filterIsInstance<CheckpointQuestion.Rating>()
                .associate { it.id to it.scaleMax },
    )
}
