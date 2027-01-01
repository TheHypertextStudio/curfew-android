package studio.hypertext.curfew.checkpoint
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/**
 * Lifecycle of one fired prompt. OPEN is unresolved, and the other three are terminal. Stored by name in `checkpoint_responses.status` and referenced as string literals in DAO queries, so do not rename constants.
 */
enum class ResponseStatus { OPEN, ANSWERED, SKIPPED, MISSED }

/**
 * One firing of a checkpoint and what the user did with it. [checkpointName] is a snapshot taken when it fired so history survives renames and deletion. [resolvedAt] is null while OPEN. [answers] are keyed by question id.
 */
data class CheckpointResponse(
    val id: String,
    val checkpointId: String,
    val firedAt: Instant,
    val status: ResponseStatus,
    val answers: Map<String, Answer>,
    val resolvedAt: Instant? = null,
    val checkpointName: String = "",
)

/**
 * A response joined with the prompt text, option labels, and rating scales as they were when the user answered, keyed by question id. History renders from these snapshots, not from the current definition.
 */
data class HistoryRecord(
    val response: CheckpointResponse,
    val prompts: Map<String, String>,
    val optionLabels: Map<String, List<String>> = emptyMap(),
    val scaleMax: Map<String, Int> = emptyMap(),
)

/**
 * One day of a trend. [average] is null when no rating was answered that day, and [skippedOrMissed] counts the gaps.
 */
data class TrendDay(
    val date: LocalDate,
    val average: Double?,
    val skippedOrMissed: Int,
)

/**
 * A rating trend over consecutive days, oldest first. [overallAverage] and [highestDay] are null when there are no ratings.
 */
data class CheckpointTrend(
    val days: List<TrendDay>,
    val overallAverage: Double?,
    val highestDay: LocalDate?,
)

/**
 * Pure computations over loaded responses (trends and CSV export). It holds no state and does no I/O.
 */
object CheckpointHistory {
    fun trend(
        responses: List<CheckpointResponse>,
        questionId: String,
        days: Int,
        today: LocalDate,
        zone: TimeZone,
        checkpointId: String? = null,
    ): CheckpointTrend {
        require(days > 0) { "days must be positive" }
        val dates = (days - 1 downTo 0).map { today.minus(it.toLong(), DateTimeUnit.DAY) }
        val ratings = dates.associateWith { mutableListOf<Int>() }
        val gaps = dates.associateWith { 0 }.toMutableMap()
        for (response in responses) {
            if (checkpointId != null && response.checkpointId != checkpointId) continue
            val date = response.firedAt.toLocalDateTime(zone).date
            if (date !in ratings) continue
            when (response.status) {
                ResponseStatus.ANSWERED -> {
                    (response.answers[questionId] as? Answer.Rating)
                        ?.let { ratings.getValue(date) += it.value }
                }

                ResponseStatus.SKIPPED, ResponseStatus.MISSED -> {
                    gaps[date] = gaps.getValue(date) + 1
                }

                ResponseStatus.OPEN -> {
                    Unit
                }
            }
        }
        val trendDays =
            dates.map { date ->
                val values = ratings.getValue(date)
                TrendDay(date, values.takeIf { it.isNotEmpty() }?.average(), gaps.getValue(date))
            }
        val all = ratings.values.flatten()
        return CheckpointTrend(
            days = trendDays,
            overallAverage = all.takeIf { it.isNotEmpty() }?.average(),
            highestDay = trendDays.filter { it.average != null }.maxByOrNull { it.average!! }?.date,
        )
    }

    fun csv(records: List<HistoryRecord>): String =
        buildString {
            append("fired_at,checkpoint,status,question,answer\n")
            for (record in records.sortedBy { it.response.firedAt }) {
                val response = record.response
                val fired = response.firedAt.toString()
                val checkpoint = field(response.checkpointName)
                val status = response.status.name.lowercase()
                if (response.answers.isEmpty()) {
                    append("$fired,$checkpoint,$status,,\n")
                    continue
                }
                for ((questionId, answer) in response.answers) {
                    val question = field(record.prompts[questionId] ?: questionId)
                    val rendered = field(render(answer, record.optionLabels[questionId]))
                    append("$fired,$checkpoint,$status,$question,$rendered\n")
                }
            }
        }

    private fun render(
        answer: Answer,
        options: List<String>?,
    ): String =
        when (answer) {
            is Answer.Rating -> answer.value.toString()
            is Answer.YesNo -> if (answer.value) "yes" else "no"
            is Answer.Choice -> options?.getOrNull(answer.index) ?: "option ${answer.index + 1}"
            is Answer.Text -> answer.value
        }

    // A spreadsheet runs a cell that starts with one of these as a formula, and answers
    // are free text the user may paste from anywhere.
    private fun field(raw: String): String {
        val safe = if (raw.isNotEmpty() && raw.first() in FORMULA_PREFIXES) "'$raw" else raw
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + safe.replace("\"", "\"\"") + "\""
        } else {
            safe
        }
    }

    private val FORMULA_PREFIXES = setOf('=', '+', '-', '@')
}
