package studio.hypertext.curfew.ui.checkpoints

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.YearMonth
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.yearMonth
import studio.hypertext.curfew.R
import studio.hypertext.curfew.protocols.UnlockRecordV1
import studio.hypertext.curfew.protocols.UnlockSubject
import java.util.Locale
import kotlin.time.Instant

/**
 * Work blocks, alarms and bedtimes the owner ended early on any of their devices, shown on the
 * day they ended beside that day's checkpoints so the look back holds both what the person answered and when they stopped.
 * They belong to no checkpoint, so a checkpoint filter hides them.
 */
internal object HistoryEarlyEnds {
    /** Keeps the records the current History filter would show, newest first. */
    fun filter(
        records: List<UnlockRecordV1>,
        month: YearMonth,
        checkpointId: String?,
        date: LocalDate?,
        query: String,
        zone: TimeZone,
    ): List<UnlockRecordV1> {
        if (checkpointId != null) return emptyList()
        val needle = query.trim().lowercase(Locale.ROOT)
        val searching = needle.isNotEmpty()
        return records
            .filter { record ->
                val day = record.endedDate(zone)
                val inView = searching || (date?.let { it == day } ?: (day.yearMonth == month))
                val matches =
                    !searching ||
                        record.reason.lowercase(Locale.ROOT).contains(needle) ||
                        record.label
                            .orEmpty()
                            .lowercase(Locale.ROOT)
                            .contains(needle)
                inView && matches
            }.sortedByDescending { it.endedAt() }
    }

    /** Formats one record as a History row: what ended, when it ended, and the typed reason. */
    fun toEntry(
        record: UnlockRecordV1,
        zone: TimeZone = TimeZoneContext.System.currentTimeZone(),
        formatTime: (LocalTime) -> String,
        resolveString: (Int) -> String,
    ): HistoryEntry {
        val ended = record.endedAt().toLocalDateTime(zone)
        return HistoryEntry(
            responseId = "early-end-${record.id}",
            checkpointId = "",
            date = ended.date,
            title = record.label ?: resolveString(titleFor(record.kind)),
            timeLabel = formatTime(ended.time),
            answers = listOf(HistoryAnswerPreview(prompt = null, value = record.reason)),
            badge = resolveString(R.string.history_ended_early),
            tone = HistoryBadgeTone.MUTED,
        )
    }

    /** When this early end took effect. */
    fun UnlockRecordV1.endedAt(): Instant = Instant.parse(startsAt)

    private fun UnlockRecordV1.endedDate(zone: TimeZone): LocalDate = endedAt().toLocalDateTime(zone).date

    private fun titleFor(kind: UnlockSubject): Int =
        when (kind) {
            UnlockSubject.Alarm -> R.string.history_alarm_title
            UnlockSubject.Lock -> R.string.history_bedtime_title
            UnlockSubject.WorkBlock -> R.string.history_work_block_title
        }
}
