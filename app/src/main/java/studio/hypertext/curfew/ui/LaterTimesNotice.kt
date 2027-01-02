package studio.hypertext.curfew.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toLocalDateTime
import studio.hypertext.curfew.R
import studio.hypertext.curfew.alarm.SavedSunriseAlarm
import studio.hypertext.curfew.alarm.WeekPlan
import studio.hypertext.curfew.alarm.changedTo
import java.time.format.DateTimeFormatter
import kotlin.time.Instant

/**
 * Says when the later times and days off in [plan] start, if it has any the alarm in use does not.
 * Before they are saved it names the wait, and afterwards the day and time.
 */
@Composable
internal fun LaterTimesNotice(
    alarm: SavedSunriseAlarm?,
    plan: WeekPlan,
) {
    val startsAt = alarm?.changedTo(plan, currentInstant())?.pending?.startsAt
    val message =
        startsAt?.let {
            if (it == alarm?.pending?.startsAt) {
                stringResource(R.string.schedule_later_times_start, weekdayAndTime(it))
            } else {
                stringResource(R.string.schedule_later_times_wait)
            }
        }
    // The last words stay up while the line leaves.
    var shown by remember { mutableStateOf("") }
    if (message != null) shown = message
    AnimatedVisibility(message != null) { TaskMessage(shown) }
}

/** An instant less than a week away, such as "Sunday, 10:15 AM". */
@Composable
private fun weekdayAndTime(instant: Instant): String {
    val local = instant.toLocalDateTime(TimeZoneContext.System.currentTimeZone())
    val weekday = local.date.toJavaLocalDate().format(DateTimeFormatter.ofPattern("EEEE", rememberAppLocale()))
    return stringResource(R.string.daily_occurrence_state, weekday, timeLabel(local.time))
}
