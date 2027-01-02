package studio.hypertext.curfew.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toJavaDayOfWeek
import kotlinx.datetime.toJavaLocalDate
import studio.hypertext.curfew.R
import studio.hypertext.curfew.alarm.AlarmSetupDraft
import studio.hypertext.curfew.alarm.WeekPlan
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle

/**
 * The last setup step: when the alarm next rings, the week behind it, how it is turned off, and a
 * way to hear it before turning it on. Every part is changed in place. [onChange] receives each
 * change to the draft, and only [onActivate] turns the alarm on. [onEdit] opens the schedule editor
 * for a one-time alarm, which has no week to change here.
 */
@Composable
internal fun AlarmSetupReview(
    draft: AlarmSetupDraft,
    conditionLabel: String?,
    busy: Boolean,
    error: String?,
    onEdit: () -> Unit = {},
    onChange: (AlarmSetupDraft) -> Unit = {},
    onCheckIn: () -> Unit = {},
    onPlaySound: () -> Unit = {},
    onActivate: () -> Unit,
) {
    val plan = draft.plan
    var opened by rememberSaveable { mutableStateOf<DayOfWeek?>(null) }
    var pickingTime by rememberSaveable { mutableStateOf(false) }
    val locale = rememberAppLocale()
    val next =
        draft
            .toSchedule(callbackId = null)
            .nextOccurrence(currentInstant(), TimeZoneContext.System.currentTimeZone())
            ?.localDate
    val nextDay = next?.dayOfWeek ?: draft.weekdays.minOrNull() ?: DayOfWeek.MONDAY
    val nextTime = draft.times.wakeTimes[nextDay] ?: draft.wakeTime
    val nextLabel =
        draft.onceDate?.toJavaLocalDate()?.format(
            DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale),
        )
            ?: "Next alarm, ${nextDay.toJavaDayOfWeek().getDisplayName(TextStyle.FULL, locale)}"
    SetupTaskContent(
        centered = true,
        introduction = {
            SetupIntroduction(
                R.drawable.ic_alarm_rounded,
                "Your alarm",
                null,
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !busy, role = Role.Button) {
                        if (plan == null) {
                            onEdit()
                        } else {
                            pickingTime = true
                        }
                    }.semantics { contentDescription = "Edit wake time" },
            ) {
                DailyAlarmTime(
                    nextTime,
                    modifier = Modifier.curfewSharedBounds("alarm-time"),
                    maxFontSize = 76f,
                )
                Text(nextLabel, style = MaterialTheme.typography.bodyLarge)
            }
        },
    ) {
        plan?.let { week ->
            val change = { changed: WeekPlan -> onChange(draft.with(changed)) }
            Text("Schedule", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.sectionHeading())
            WeekChart(
                plan = week,
                selected = opened ?: nextDay,
                enabled = !busy,
                onSelect = { day -> opened = day.takeIf { it != opened } },
                onChange = change,
                detail = WeekChartDetail(opened) { day -> NightEditor(week, day, enabled = !busy, onChange = change) },
            )
        }
        ReviewRow("Check-in") {
            val action = "Add check-in".takeIf { conditionLabel == null } ?: "Change check-in, $conditionLabel"
            TextButton(
                onClick = onCheckIn,
                enabled = !busy,
                modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = action },
            ) {
                Text(conditionLabel ?: "Add")
            }
        }
        ReviewRow("Alarm sound") {
            TextButton(onClick = onPlaySound, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(painterResource(R.drawable.ic_play_arrow_rounded), contentDescription = null)
                Text("Play", Modifier.padding(start = 4.dp))
            }
        }
        if (error != null) TaskMessage(error, error = true)
        Button(onClick = onActivate, enabled = !busy, modifier = Modifier.taskAction()) {
            Text(if (busy) "Turning on…" else "Turn on alarm")
        }
    }
    plan?.nights?.get(nextDay)?.takeIf { pickingTime }?.let { night ->
        AlarmTimePicker(
            initial = night.wake,
            onCancel = { pickingTime = false },
            onDone = { time ->
                onChange(draft.with(plan.with(nextDay, night.copy(wake = time))))
                pickingTime = false
            },
            title = "${nextDay.toJavaDayOfWeek().getDisplayName(TextStyle.FULL, locale)} wake time",
        )
    }
}

/** One fact about the alarm: its name at the start and its value or action at the end. */
@Composable
private fun ReviewRow(
    label: String,
    value: @Composable () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.semantics { heading() })
        value()
    }
}
