package studio.hypertext.curfew.ui.checkpoints

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.YearMonth
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.yearMonth
import studio.hypertext.curfew.R
import studio.hypertext.curfew.checkpoint.Answer
import studio.hypertext.curfew.checkpoint.HistoryRecord
import studio.hypertext.curfew.checkpoint.ResponseStatus
import studio.hypertext.curfew.ui.formatTimeFor
import java.util.Locale

/** Visual weight of a History row's outcome badge. */
internal enum class HistoryBadgeTone { RATING, ANSWERED, WAITING, MUTED }

/** The outcome of one calendar day: answered only, answered plus gaps, or only gaps. */
internal enum class DayActivity { ANSWERED, MIXED, ATTENTION }

/** One formatted prompt-and-answer pair displayed on a History card without blind string joining. */
internal data class HistoryAnswerPreview(
    val prompt: String?,
    val value: String,
)

/**
 * One History row, already formatted for display so scrolling does no work. [responseId] is
 * the stable list key.
 */
internal data class HistoryEntry(
    val responseId: String,
    val checkpointId: String,
    val date: LocalDate,
    val title: String,
    val timeLabel: String,
    val answers: List<HistoryAnswerPreview>,
    val badge: String,
    val tone: HistoryBadgeTone,
)

/** The entries of one local calendar day, newest first. */
internal data class HistoryDayGroup(
    val date: LocalDate,
    val entries: List<HistoryEntry>,
)

/**
 * Pure History filtering, search, and grouping. It has no Android dependencies so JVM tests
 * can cover multi-year data directly.
 */
internal object HistoryQueryEngine {
    fun filterRecords(
        records: List<HistoryRecord>,
        checkpointId: String?,
        date: LocalDate?,
        query: String,
        zone: TimeZone,
    ): List<HistoryRecord> {
        val normalizedQuery = query.trim()
        return records.filter { record ->
            val checkpointMatch = checkpointId == null || record.response.checkpointId == checkpointId
            val dateMatch =
                date == null || record.response.firedAt
                    .toLocalDateTime(zone)
                    .date == date
            val queryMatch = normalizedQuery.isEmpty() || matchesQuery(record, normalizedQuery)
            checkpointMatch && dateMatch && queryMatch
        }
    }

    fun matchesQuery(
        record: HistoryRecord,
        query: String,
    ): Boolean {
        val needle = query.trim().lowercase(Locale.ROOT)
        if (needle.isEmpty()) return true
        val response = record.response
        if (response.checkpointName.lowercase(Locale.ROOT).contains(needle)) return true
        for ((questionId, answer) in response.answers) {
            val prompt = record.prompts[questionId].orEmpty()
            if (prompt.lowercase(Locale.ROOT).contains(needle)) return true
            val rendered =
                when (answer) {
                    is Answer.Text -> answer.value
                    is Answer.Choice -> record.optionLabels[questionId]?.getOrNull(answer.index).orEmpty()
                    is Answer.YesNo -> if (answer.value) "yes" else "no"
                    is Answer.Rating -> answer.value.toString()
                }
            if (rendered.lowercase(Locale.ROOT).contains(needle)) return true
        }
        return false
    }

    fun monthDayActivity(
        records: List<HistoryRecord>,
        month: YearMonth,
        checkpointId: String?,
        zone: TimeZone,
    ): Map<LocalDate, DayActivity> {
        val grouped =
            records
                .filter { checkpointId == null || it.response.checkpointId == checkpointId }
                .groupBy {
                    it.response.firedAt
                        .toLocalDateTime(zone)
                        .date
                }.filterKeys { it.yearMonth == month }
        return grouped.mapValues { (_, dayRecords) ->
            val hasAnswered = dayRecords.any { it.response.status == ResponseStatus.ANSWERED }
            val hasGap =
                dayRecords.any {
                    it.response.status == ResponseStatus.SKIPPED || it.response.status == ResponseStatus.MISSED
                }
            when {
                hasAnswered && hasGap -> DayActivity.MIXED
                hasAnswered -> DayActivity.ANSWERED
                else -> DayActivity.ATTENTION
            }
        }
    }

    fun groupByDay(entries: List<HistoryEntry>): List<HistoryDayGroup> =
        entries
            .groupBy { it.date }
            .entries
            .sortedByDescending { it.key }
            .map { (date, dayEntries) -> HistoryDayGroup(date = date, entries = dayEntries) }
}

/**
 * Formats one stored record for display using the person's locale. Called on the History
 * list's data refresh, never during scrolling.
 */
internal fun toHistoryEntry(
    record: HistoryRecord,
    use24Hour: Boolean,
    locale: Locale,
    zone: TimeZone = TimeZoneContext.System.currentTimeZone(),
    resolveString: (Int, Array<out Any>) -> String,
): HistoryEntry {
    val response = record.response
    val fired = response.firedAt.toLocalDateTime(zone)
    val timeLabel = formatTimeFor(fired.time, use24Hour, locale)
    val firstEntry = response.answers.entries.firstOrNull()
    val firstRating = firstEntry?.value as? Answer.Rating
    val leadRatingId = if (firstRating != null) firstEntry.key else null
    val (badge, tone) =
        historyBadge(
            status = response.status,
            firstRating = firstRating,
            firstRatingScale = leadRatingId?.let { record.scaleMax[it] },
            resolveString = resolveString,
        )
    val answers = answerPreviews(record, leadRatingId, resolveString)
    return HistoryEntry(
        responseId = response.id,
        checkpointId = response.checkpointId,
        date = fired.date,
        title = response.checkpointName.ifBlank { resolveString.text(R.string.checkpoint_public_title) },
        timeLabel = timeLabel,
        answers = answers,
        badge = badge,
        tone = tone,
    )
}

/** Chooses the History row's outcome badge, preferring the lead rating when one was answered. */
private fun historyBadge(
    status: ResponseStatus,
    firstRating: Answer.Rating?,
    firstRatingScale: Int?,
    resolveString: (Int, Array<out Any>) -> String,
): Pair<String, HistoryBadgeTone> =
    when (status) {
        ResponseStatus.ANSWERED -> {
            if (firstRating != null) {
                val scale = firstRatingScale
                val label =
                    if (scale != null) {
                        resolveString.text(R.string.checkpoint_rating_fraction, firstRating.value, scale)
                    } else {
                        resolveString.text(R.string.checkpoint_rating_value, firstRating.value)
                    }
                label to HistoryBadgeTone.RATING
            } else {
                resolveString.text(R.string.checkpoint_status_answered) to HistoryBadgeTone.ANSWERED
            }
        }

        ResponseStatus.SKIPPED -> {
            resolveString.text(R.string.checkpoint_status_skipped) to HistoryBadgeTone.MUTED
        }

        ResponseStatus.MISSED -> {
            resolveString.text(R.string.checkpoint_status_no_answer) to HistoryBadgeTone.MUTED
        }

        ResponseStatus.OPEN -> {
            resolveString.text(R.string.checkpoint_status_waiting) to HistoryBadgeTone.WAITING
        }
    }

/** Formats every answer except the lead rating, which the badge already shows. */
private fun answerPreviews(
    record: HistoryRecord,
    leadRatingId: String?,
    resolveString: (Int, Array<out Any>) -> String,
): List<HistoryAnswerPreview> =
    record.response.answers.entries
        .mapNotNull { (id, answer) ->
            val prompt = record.prompts[id] ?: id
            when (answer) {
                is Answer.Text -> {
                    HistoryAnswerPreview(prompt, answer.value)
                }

                is Answer.YesNo -> {
                    HistoryAnswerPreview(
                        prompt,
                        resolveString
                            .text(
                                if (answer.value) R.string.checkpoint_answer_yes else R.string.checkpoint_answer_no,
                            ),
                    )
                }

                is Answer.Choice -> {
                    record.optionLabels[id]?.getOrNull(answer.index)?.let { HistoryAnswerPreview(prompt, it) }
                }

                is Answer.Rating -> {
                    if (id == leadRatingId) {
                        null
                    } else {
                        val scale = record.scaleMax[id]
                        val formatted =
                            if (scale != null) {
                                resolveString.text(R.string.checkpoint_rating_fraction, answer.value, scale)
                            } else {
                                resolveString.text(R.string.checkpoint_rating_value, answer.value)
                            }
                        HistoryAnswerPreview(prompt, formatted)
                    }
                }
            }
        }

/** Invokes a localized resource resolver with varargs for readability inside [toHistoryEntry]. */
private fun ((Int, Array<out Any>) -> String).text(
    resId: Int,
    vararg args: Any,
): String = invoke(resId, args)
