package studio.hypertext.curfew.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import kotlinx.datetime.toJavaDayOfWeek
import studio.hypertext.curfew.R
import studio.hypertext.curfew.checkpoint.CheckpointCue
import studio.hypertext.curfew.checkpoint.CheckpointSchedule
import studio.hypertext.curfew.checkpoint.QuestionDraft
import studio.hypertext.curfew.checkpoint.QuestionKind
import studio.hypertext.curfew.platform.formatLocalizedTime
import java.time.format.TextStyle
import java.util.Locale

/**
 * Formats [time] using [locale] conventions and the explicit [use24Hour] clock preference via
 * [DateFormat.getBestDateTimePattern]. Non-composable callers outside the UI tree use this entry point.
 */
internal fun formatTimeFor(
    time: LocalTime,
    use24Hour: Boolean,
    locale: Locale,
): String = formatLocalizedTime(time, use24Hour, locale)

/**
 * Formats [time] with the ambient [rememberUse24HourFormat] and [rememberAppLocale]
 * `CompositionLocal` preferences instead of requiring a `Context` or explicit locale.
 */
@Composable
internal fun formatTime(time: LocalTime): String = formatTimeFor(time, rememberUse24HourFormat(), rememberAppLocale())

/**
 * Spells out a duration for UI text: whole hours ("2 h"), hours plus minutes when over an hour,
 * or plain minutes, reading localized strings from Compose resources.
 */
@Composable
internal fun describeMinutes(minutes: Int): String =
    when {
        minutes % 60 == 0 -> stringResource(R.string.checkpoint_interval_hours, minutes / 60)
        minutes > 60 -> stringResource(R.string.checkpoint_interval_hours_minutes, minutes / 60, minutes % 60)
        else -> stringResource(R.string.checkpoint_interval_minutes, minutes)
    }

/**
 * Large-format schedule text for a saved [schedule]: the time for fixed, a range for window,
 * and the repeat cadence for interval. Weekdays are deliberately omitted.
 */
@Composable
internal fun describeHeroSchedule(schedule: CheckpointSchedule): String =
    when (schedule) {
        is CheckpointSchedule.Fixed -> {
            formatTime(schedule.time)
        }

        is CheckpointSchedule.Window -> {
            stringResource(
                R.string.checkpoint_schedule_range,
                formatTime(schedule.start),
                formatTime(schedule.end),
            )
        }

        is CheckpointSchedule.Interval -> {
            stringResource(
                R.string.checkpoint_schedule_hero_interval,
                describeMinutes(schedule.every.inWholeMinutes.toInt()),
            )
        }
    }

/**
 * Localized display name of [cue] for the alert style picker and summaries.
 */
@Composable
internal fun describeCue(cue: CheckpointCue): String =
    stringResource(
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
@Composable
internal fun describeQuestionMeta(question: QuestionDraft): String =
    when (question.kind) {
        QuestionKind.RATING -> {
            stringResource(R.string.checkpoint_question_kind_rating_meta, question.scaleMax)
        }

        QuestionKind.YES_NO -> {
            stringResource(R.string.checkpoint_question_kind_yes_no_meta)
        }

        QuestionKind.CHOICE -> {
            val count = question.optionsText.lines().count { it.isNotBlank() }
            val countLabel = pluralStringResource(R.plurals.checkpoint_choice_count, count, count)
            stringResource(R.string.checkpoint_question_kind_choice_meta, countLabel)
        }

        QuestionKind.TEXT -> {
            stringResource(R.string.checkpoint_question_kind_text_meta)
        }
    }

/**
 * Describes [days] as "Every day", "Weekdays", "Weekends", or a comma-separated list of short day
 * names in the ambient [rememberAppLocale] for any other selection. Names are listed in [DayOfWeek] order, Monday first.
 */
@Composable
internal fun describeWeekdays(days: Set<DayOfWeek>): String {
    val locale = rememberAppLocale()
    return when {
        days.size == 7 -> {
            stringResource(R.string.checkpoint_weekdays_every_day)
        }

        days == WEEKDAYS -> {
            stringResource(R.string.checkpoint_weekdays_weekdays)
        }

        days == setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) -> {
            stringResource(R.string.checkpoint_weekdays_weekends)
        }

        else -> {
            DayOfWeek.entries
                .filter { it in days }
                .joinToString(", ") { it.toJavaDayOfWeek().getDisplayName(TextStyle.SHORT, locale) }
        }
    }
}

/**
 * Monday to Friday, compared against a selection to decide when to say "Weekdays".
 */
private val WEEKDAYS =
    setOf(
        DayOfWeek.MONDAY,
        DayOfWeek.TUESDAY,
        DayOfWeek.WEDNESDAY,
        DayOfWeek.THURSDAY,
        DayOfWeek.FRIDAY,
    )
