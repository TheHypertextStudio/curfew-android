package studio.hypertext.curfew.ui

import androidx.annotation.StringRes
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
import studio.hypertext.curfew.alarm.ChangeWait
import studio.hypertext.curfew.alarm.Loosening
import studio.hypertext.curfew.alarm.SavedSunriseAlarm
import studio.hypertext.curfew.alarm.WeekPlan
import studio.hypertext.curfew.alarm.changedTo
import java.time.format.DateTimeFormatter
import kotlin.time.Instant

/**
 * Says what in [plan] waits, if it loosens the alarm in use. Before it is saved the line names the
 * wait, and afterwards the day and time.
 */
@Composable
internal fun LooserWeekNotice(
    alarm: SavedSunriseAlarm?,
    plan: WeekPlan,
) {
    val change = alarm?.changedTo(plan)
    val loosenings = change?.loosenings.orEmpty()
    val until =
        alarm
            ?.pending
            ?.end
            ?.at
            ?.takeIf { change?.wait == ChangeWait.RUNNING }
    val startsLater = Loosening.LATER_ALARM in loosenings || Loosening.LATER_BEDTIME in loosenings
    Notice(
        waitText(R.string.schedule_later_times_wait, R.string.schedule_later_times_start, until).takeIf { startsLater },
    )
    Notice(
        waitText(R.string.schedule_bedtime_end_wait, R.string.schedule_bedtime_end_until, until)
            .takeIf { Loosening.EARLIER_END in loosenings },
    )
}

/** Says when bedtimes stop after the alarm was turned off. */
@Composable
internal fun BedtimesStopNotice(alarm: SavedSunriseAlarm?) {
    val pending = alarm?.pending?.takeIf { !alarm.schedule.enabled && it.lock != null }
    WaitNotice(R.string.daily_bedtimes_stop, pending?.end?.at)
}

/** Shows [message] with the day and time of [until], or nothing when it is null. */
@Composable
internal fun WaitNotice(
    @StringRes message: Int,
    until: Instant?,
) = Notice(until?.let { stringResource(message, weekdayAndTime(it)) })

@Composable
private fun Notice(message: String?) {
    // The last words stay up while the line leaves.
    var shown by remember { mutableStateOf("") }
    if (message != null) shown = message
    AnimatedVisibility(message != null) { TaskMessage(shown) }
}

@Composable
private fun waitText(
    @StringRes unsaved: Int,
    @StringRes saved: Int,
    until: Instant?,
): String = until?.let { stringResource(saved, weekdayAndTime(it)) } ?: stringResource(unsaved)

/** An instant less than a week away, such as "Sunday, 10:15 AM". */
@Composable
private fun weekdayAndTime(instant: Instant): String {
    val local = instant.toLocalDateTime(TimeZoneContext.System.currentTimeZone())
    val weekday = local.date.toJavaLocalDate().format(DateTimeFormatter.ofPattern("EEEE", rememberAppLocale()))
    return stringResource(R.string.daily_occurrence_state, weekday, timeLabel(local.time))
}
