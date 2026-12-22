package studio.hypertext.curfew.ui.checkpoints

import studio.hypertext.curfew.R
import studio.hypertext.curfew.enforcement.WorkBlockExitRecord
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

/**
 * Work blocks the owner ended early (spec A2), shown on the day they ended beside that day's
 * checkpoints so the look back holds both what the person answered and when they stopped.
 * They belong to no checkpoint, so a checkpoint filter hides them.
 */
internal object HistoryEarlyEnds {
    /** Keeps the records the current History filter would show, newest first. */
    fun filter(
        records: List<WorkBlockExitRecord>,
        month: YearMonth,
        checkpointId: String?,
        date: LocalDate?,
        query: String,
        zone: ZoneId,
    ): List<WorkBlockExitRecord> {
        if (checkpointId != null) return emptyList()
        val needle = query.trim().lowercase(Locale.ROOT)
        val searching = needle.isNotEmpty()
        return records
            .filter { record ->
                val day = record.endedDate(zone)
                val inView = searching || (date?.let { it == day } ?: (YearMonth.from(day) == month))
                val matches =
                    !searching ||
                        record.reason.lowercase(Locale.ROOT).contains(needle) ||
                        record.label.lowercase(Locale.ROOT).contains(needle)
                inView && matches
            }.sortedByDescending { it.endedEpochMs }
    }

    /** Formats one record as a History row: block name, end time, and the typed reason. */
    fun toEntry(
        record: WorkBlockExitRecord,
        zone: ZoneId = ZoneId.systemDefault(),
        formatTime: (LocalTime) -> String,
        resolveString: (Int) -> String,
    ): HistoryEntry {
        val ended = Instant.ofEpochMilli(record.endedEpochMs).atZone(zone)
        return HistoryEntry(
            responseId = "early-end-${record.sessionId}-${record.endedEpochMs}",
            checkpointId = "",
            date = ended.toLocalDate(),
            title = record.label.ifBlank { resolveString(R.string.history_work_block_title) },
            timeLabel = formatTime(ended.toLocalTime()),
            answers = listOf(HistoryAnswerPreview(prompt = null, value = record.reason)),
            badge = resolveString(R.string.history_work_block_ended_early),
            tone = HistoryBadgeTone.MUTED,
        )
    }

    private fun WorkBlockExitRecord.endedDate(zone: ZoneId): LocalDate =
        Instant
            .ofEpochMilli(endedEpochMs)
            .atZone(zone)
            .toLocalDate()
}
