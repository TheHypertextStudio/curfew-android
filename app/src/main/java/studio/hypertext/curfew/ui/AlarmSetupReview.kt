package studio.hypertext.curfew.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toJavaLocalDate
import studio.hypertext.curfew.R
import studio.hypertext.curfew.alarm.AlarmSetupDraft
import studio.hypertext.curfew.alarm.WeekPlan
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Review step shown before activating a drafted sunrise alarm.
 *
 * Uses [currentInstant] so previews and collateral captures resolve the next occurrence
 * deterministically while live use reads the device clock.
 */
@Composable
internal fun AlarmSetupReview(
    draft: AlarmSetupDraft,
    conditionLabel: String?,
    busy: Boolean,
    error: String?,
    onEdit: () -> Unit = {},
    onActivate: () -> Unit,
) {
    val locale = rememberAppLocale()
    val next =
        draft
            .toSchedule(callbackId = null)
            .nextOccurrence(currentInstant(), TimeZoneContext.System.currentTimeZone())
            ?.localDate
    val nextDay = next?.dayOfWeek ?: draft.weekdays.minOrNull() ?: DayOfWeek.MONDAY
    val nextTime = draft.times.wakeTimes[nextDay] ?: draft.wakeTime
    SetupTaskContent(
        introduction = {
            SetupIntroduction(
                R.drawable.ic_alarm_rounded,
                "Review your alarm",
                "Check your wake time and check-in before turning the alarm on.",
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !busy, role = Role.Button, onClick = onEdit)
                    .semantics { contentDescription = "Edit wake time" },
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth().curfewSharedBounds("alarm-time"),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    DailyAlarmTime(
                        nextTime,
                        modifier = Modifier.padding(24.dp),
                        maxFontSize = 76f,
                    )
                }
                draft.onceDate?.let { date ->
                    Text(
                        date
                            .toJavaLocalDate()
                            .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale)),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            if (draft.onceDate == null) {
                val plan = WeekPlan.of(draft.wakeTime, draft.weekdays, draft.times)
                WeekChart(plan, nextDay, enabled = !busy, onSelect = { onEdit() })
            }
        },
    ) {
        if (conditionLabel != null) {
            CheckInSummary(conditionLabel, verified = true)
            Text("The alarm rings until you check in.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Text(
                "Tap Stop alarm when Sunrise rings. You can add a walk-to-dismiss code later.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (error != null) TaskMessage(error, error = true)
        Button(onClick = onActivate, enabled = !busy, modifier = Modifier.taskAction()) {
            Text(if (busy) "Turning on…" else "Turn on alarm")
        }
    }
}
