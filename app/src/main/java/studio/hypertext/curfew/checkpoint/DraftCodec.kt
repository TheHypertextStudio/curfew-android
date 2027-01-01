package studio.hypertext.curfew.checkpoint
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import kotlinx.datetime.isoDayNumber

/** Flattens a CheckpointDraft into a Bundle-safe list of strings for SavedStateHandle. */
object DraftCodec {
    private const val VERSION = "1"
    private const val HEADER_FIELDS = 14
    private const val QUESTION_FIELDS = 7

    fun encode(draft: CheckpointDraft): ArrayList<String> {
        val out = ArrayList<String>(HEADER_FIELDS + draft.questions.size * QUESTION_FIELDS)
        out += VERSION
        out += draft.id
        out += draft.name
        out += draft.kind.name
        out += minutes(draft.fixedTime).toString()
        out += minutes(draft.windowStart).toString()
        out += minutes(draft.windowEnd).toString()
        out += minutes(draft.intervalFrom).toString()
        out += minutes(draft.intervalUntil).toString()
        out += draft.everyMinutes.toString()
        out += draft.weekdays.fold(0) { mask, day -> mask or (1 shl (day.isoDayNumber - 1)) }.toString()
        out += draft.cue.name
        out += draft.enabled.toString()
        out += draft.questions.size.toString()
        for (q in draft.questions) {
            out += q.id
            out += q.prompt
            out += q.kind.name
            out += q.scaleMax.toString()
            out += q.lowLabel
            out += q.highLabel
            out += q.optionsText
        }
        return out
    }

    fun decode(encoded: List<String>): CheckpointDraft? {
        if (encoded.size < HEADER_FIELDS || encoded[0] != VERSION) return null
        val kind = runCatching { ScheduleKind.valueOf(encoded[3]) }.getOrNull() ?: return null
        val fixed = encoded[4].toIntOrNull()?.let(::time) ?: return null
        val wStart = encoded[5].toIntOrNull()?.let(::time) ?: return null
        val wEnd = encoded[6].toIntOrNull()?.let(::time) ?: return null
        val iFrom = encoded[7].toIntOrNull()?.let(::time) ?: return null
        val iUntil = encoded[8].toIntOrNull()?.let(::time) ?: return null
        val every = encoded[9].toIntOrNull() ?: return null
        val mask = encoded[10].toIntOrNull() ?: return null
        val cue = runCatching { CheckpointCue.valueOf(encoded[11]) }.getOrNull() ?: return null
        val enabled = encoded[12].toBooleanStrictOrNull() ?: return null
        val count = encoded[13].toIntOrNull() ?: return null
        if (count < 0 || encoded.size != HEADER_FIELDS + count * QUESTION_FIELDS) return null
        val questions = ArrayList<QuestionDraft>(count)
        for (index in 0 until count) {
            val base = HEADER_FIELDS + index * QUESTION_FIELDS
            val qKind = runCatching { QuestionKind.valueOf(encoded[base + 2]) }.getOrNull() ?: return null
            val scaleMax = encoded[base + 3].toIntOrNull() ?: return null
            questions +=
                QuestionDraft(
                    id = encoded[base],
                    prompt = encoded[base + 1],
                    kind = qKind,
                    scaleMax = scaleMax,
                    lowLabel = encoded[base + 4],
                    highLabel = encoded[base + 5],
                    optionsText = encoded[base + 6],
                )
        }
        return CheckpointDraft(
            id = encoded[1],
            name = encoded[2],
            kind = kind,
            fixedTime = fixed,
            windowStart = wStart,
            windowEnd = wEnd,
            intervalFrom = iFrom,
            intervalUntil = iUntil,
            everyMinutes = every,
            weekdays = DayOfWeek.entries.filter { mask and (1 shl (it.isoDayNumber - 1)) != 0 }.toSet(),
            cue = cue,
            enabled = enabled,
            questions = questions,
        )
    }

    private fun minutes(time: LocalTime): Int = time.hour * 60 + time.minute

    private fun time(minuteOfDay: Int): LocalTime? =
        if (minuteOfDay in 0 until 24 * 60) LocalTime(minuteOfDay / 60, minuteOfDay % 60) else null
}
