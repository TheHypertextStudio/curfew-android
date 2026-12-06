package studio.hypertext.curfew.ui

import android.content.Context
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import studio.hypertext.curfew.R
import studio.hypertext.curfew.checkpoint.CheckpointCue
import studio.hypertext.curfew.checkpoint.CheckpointDefinition
import studio.hypertext.curfew.checkpoint.CheckpointDraft
import studio.hypertext.curfew.checkpoint.CheckpointSchedule
import studio.hypertext.curfew.checkpoint.QuestionDraft
import studio.hypertext.curfew.checkpoint.QuestionKind
import studio.hypertext.curfew.checkpoint.ScheduleKind

/**
 * Formats [time] in the short localized style of [locale], such as "9:30 PM" or "21:30".
 */
internal fun formatTime(time: LocalTime, locale: Locale): String =
    // ICU puts U+202F before AM/PM, which the display typeface draws with no width at all.
    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(time).replace('\u202F', '\u00A0')

/**
 * Spells out a duration for UI text: whole hours ("2 h"), hours plus minutes when over an hour,
 * or plain minutes. Strings come from [context] resources, so the result follows the app locale.
 */
internal fun describeMinutes(context: Context, minutes: Int): String = when {
    minutes % 60 == 0 -> context.getString(R.string.checkpoint_interval_hours, minutes / 60)
    minutes > 60 -> context.getString(R.string.checkpoint_interval_hours_minutes, minutes / 60, minutes % 60)
    else -> context.getString(R.string.checkpoint_interval_minutes, minutes)
}

/**
 * One-line summary of [definition]'s schedule and active weekdays, for list rows.
 * Picks the fixed, window, or interval template by schedule type; times are formatted for [locale].
 */
internal fun describeSchedule(context: Context, definition: CheckpointDefinition, locale: Locale): String {
    val days = describeWeekdays(context, definition.weekdays, locale)
    return when (val schedule = definition.schedule) {
        is CheckpointSchedule.Fixed -> context.getString(
            R.string.checkpoint_schedule_fixed_summary,
            formatTime(schedule.time, locale),
            days,
        )
        is CheckpointSchedule.Window -> context.getString(
            R.string.checkpoint_schedule_window_summary,
            formatTime(schedule.start, locale),
            formatTime(schedule.end, locale),
            days,
        )
        is CheckpointSchedule.Interval -> context.getString(
            R.string.checkpoint_schedule_interval_summary,
            describeMinutes(context, schedule.every.toMinutes().toInt()),
            formatTime(schedule.from, locale),
            formatTime(schedule.until, locale),
            days,
        )
    }
}

/**
 * Large-format schedule text for a saved [schedule]: the time for fixed, a range for window,
 * and the repeat cadence for interval. Weekdays are deliberately omitted.
 */
internal fun describeHeroSchedule(context: Context, schedule: CheckpointSchedule, locale: Locale): String = when (schedule) {
    is CheckpointSchedule.Fixed -> formatTime(schedule.time, locale)
    is CheckpointSchedule.Window -> context.getString(
        R.string.checkpoint_schedule_range,
        formatTime(schedule.start, locale),
        formatTime(schedule.end, locale),
    )
    is CheckpointSchedule.Interval -> context.getString(
        R.string.checkpoint_schedule_hero_interval,
        describeMinutes(context, schedule.every.toMinutes().toInt()),
    )
}

/**
 * Same output as [describeHeroSchedule] but for an unsaved [draft], reading the fields that match
 * the draft's selected schedule kind. Fields of the other kinds are ignored.
 */
internal fun describeDraftHeroSchedule(context: Context, draft: CheckpointDraft, locale: Locale): String = when (draft.kind) {
    ScheduleKind.FIXED -> formatTime(draft.fixedTime, locale)
    ScheduleKind.WINDOW -> context.getString(
        R.string.checkpoint_schedule_range,
        formatTime(draft.windowStart, locale),
        formatTime(draft.windowEnd, locale),
    )
    ScheduleKind.INTERVAL -> context.getString(
        R.string.checkpoint_schedule_hero_interval,
        describeMinutes(context, draft.everyMinutes),
    )
}

/**
 * Localized display name of [cue] for the alert style picker and summaries.
 */
internal fun describeCue(context: Context, cue: CheckpointCue): String = context.getString(
    when (cue) {
        CheckpointCue.CHIME -> R.string.checkpoint_cue_chime
        CheckpointCue.VIBRATE -> R.string.checkpoint_cue_vibrate
        CheckpointCue.SILENT -> R.string.checkpoint_cue_silent
    },
)

/**
 * Short secondary line for a question row in the editor: scale size for ratings, option count for
 * choice questions (counting non-blank lines of `optionsText`), or a fixed label for yes/no and text.
 */
internal fun describeQuestionMeta(context: Context, question: QuestionDraft): String = when (question.kind) {
    QuestionKind.RATING -> context.getString(R.string.checkpoint_question_kind_rating_meta, question.scaleMax)
    QuestionKind.YES_NO -> context.getString(R.string.checkpoint_question_kind_yes_no_meta)
    QuestionKind.CHOICE -> {
        val count = question.optionsText.lines().count { it.isNotBlank() }
        val countLabel = context.resources.getQuantityString(R.plurals.checkpoint_choice_count, count, count)
        context.getString(R.string.checkpoint_question_kind_choice_meta, countLabel)
    }
    QuestionKind.TEXT -> context.getString(R.string.checkpoint_question_kind_text_meta)
}

/**
 * Describes [days] as "Every day", "Weekdays", "Weekends", or a comma-separated list of short day
 * names in [locale] for any other selection. Names are listed in [DayOfWeek] order, Monday first.
 */
internal fun describeWeekdays(context: Context, days: Set<DayOfWeek>, locale: Locale): String = when {
    days.size == 7 -> context.getString(R.string.checkpoint_weekdays_every_day)
    days == WEEKDAYS -> context.getString(R.string.checkpoint_weekdays_weekdays)
    days == setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) -> context.getString(R.string.checkpoint_weekdays_weekends)
    else -> DayOfWeek.values().filter { it in days }
        .joinToString(", ") { it.getDisplayName(TextStyle.SHORT, locale) }
}

/**
 * Monday to Friday, compared against a selection to decide when to say "Weekdays".
 */
private val WEEKDAYS = setOf(
    DayOfWeek.MONDAY,
    DayOfWeek.TUESDAY,
    DayOfWeek.WEDNESDAY,
    DayOfWeek.THURSDAY,
    DayOfWeek.FRIDAY,
)
