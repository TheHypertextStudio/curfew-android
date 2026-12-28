package studio.hypertext.curfew.ui.checkpoints

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toJavaDayOfWeek
import kotlinx.datetime.toLocalDateTime
import studio.hypertext.curfew.R
import studio.hypertext.curfew.checkpoint.CheckpointCue
import studio.hypertext.curfew.checkpoint.CheckpointDraft
import studio.hypertext.curfew.checkpoint.ScheduleKind
import studio.hypertext.curfew.ui.currentInstant
import studio.hypertext.curfew.ui.describeMinutes
import studio.hypertext.curfew.ui.formatTime
import studio.hypertext.curfew.ui.rememberAppLocale
import java.time.format.TextStyle
import kotlin.time.Instant

/**
 * Drawable resource for the icon representing [cue].
 */
@DrawableRes
internal fun cueIconRes(cue: CheckpointCue): Int =
    when (cue) {
        CheckpointCue.CHIME -> R.drawable.ic_notifications_24
        CheckpointCue.VIBRATE -> R.drawable.ic_vibration_24
        CheckpointCue.SILENT -> R.drawable.ic_notifications_off_24
    }

/**
 * Label for the day of [instant] in [zone]: "today", "tomorrow", or the full weekday name in the
 * ambient [rememberAppLocale].
 */
@Composable
internal fun describeNextDayLabel(
    instant: Instant,
    zone: TimeZone,
): String {
    val locale = rememberAppLocale()
    val today = currentInstant().toLocalDateTime(zone).date
    val date = instant.toLocalDateTime(zone).date
    return when (date) {
        today -> stringResource(R.string.checkpoint_next_up_today)
        today.plus(1, DateTimeUnit.DAY) -> stringResource(R.string.checkpoint_next_up_tomorrow)
        else -> date.dayOfWeek.toJavaDayOfWeek().getDisplayName(TextStyle.FULL, locale)
    }
}

/**
 * Short schedule text for the preview badge of an unsaved [draft]: a time, a range, or a repeat cadence.
 */
@Composable
internal fun formatDraftScheduleBadge(draft: CheckpointDraft): String =
    when (draft.kind) {
        ScheduleKind.FIXED -> {
            formatTime(draft.fixedTime)
        }

        ScheduleKind.WINDOW -> {
            stringResource(
                R.string.checkpoint_schedule_range,
                formatTime(draft.windowStart),
                formatTime(draft.windowEnd),
            )
        }

        ScheduleKind.INTERVAL -> {
            stringResource(R.string.checkpoint_schedule_hero_interval, describeMinutes(draft.everyMinutes))
        }
    }
