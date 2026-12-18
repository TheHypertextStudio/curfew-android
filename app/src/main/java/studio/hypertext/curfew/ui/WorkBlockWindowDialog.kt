package studio.hypertext.curfew.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import studio.hypertext.curfew.enforcement.ScheduleWorkSource
import studio.hypertext.curfew.enforcement.WeeklyWorkWindow
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.UUID

/**
 * Edits one weekly work window: its days, start and end, and which allow-list profile it uses.
 * Save stays disabled until the window can actually produce a block.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WorkBlockWindowDialog(
    profileNames: List<String>,
    onDismiss: () -> Unit,
    onSave: (WeeklyWorkWindow) -> Unit,
) {
    var days by rememberSaveable { mutableStateOf(ScheduleWorkSource.WEEKDAYS.toList()) }
    var start by rememberSaveable { mutableIntStateOf(DEFAULT_START) }
    var end by rememberSaveable { mutableIntStateOf(DEFAULT_END) }
    var profile by rememberSaveable { mutableStateOf<String?>(null) }
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    val draft = WeeklyWorkWindow(UUID.randomUUID().toString(), days.toSet(), start, end, profile)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a work window") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tiny)) {
                    DayOfWeek.entries.forEach { day ->
                        val on = day.value in days
                        FilterChip(
                            selected = on,
                            onClick = { days = if (on) days - day.value else days + day.value },
                            label = { Text(day.getDisplayName(TextStyle.SHORT, LocalLocale.current.platformLocale)) },
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    TimeField("Starts", start, Modifier.weight(1f)) { picking = "start" }
                    TimeField("Ends", end, Modifier.weight(1f)) { picking = "end" }
                }
                Text("Allowed apps", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tiny)) {
                    FilterChip(selected = profile == null, onClick = { profile = null }, label = { Text("Default") })
                    profileNames.forEach { name ->
                        FilterChip(selected = profile == name, onClick = { profile = name }, label = { Text(name) })
                    }
                }
                if (!draft.isValid) {
                    Text("Pick at least one day and an end after the start.", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(draft) }, enabled = draft.isValid) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    picking?.let { which ->
        AlarmTimePicker(
            initial =
                LocalTime
                    .of((if (which == "start") start else end) / 60 % 24, (if (which == "start") start else end) % 60),
            onCancel = { picking = null },
            onDone = { time ->
                val minute = time.hour * 60 + time.minute
                if (which == "start") start = minute else end = if (minute == 0) MINUTES_PER_DAY else minute
                picking = null
            },
        )
    }
}

/** A labelled time button; the label sits outside so the time never wraps. */
@Composable
private fun TimeField(
    label: String,
    minute: Int,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tiny)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
            Text(minuteLabel(minute), maxLines = 1)
        }
    }
}

/** Formats minutes since midnight for the window editor and schedule list, 24:00 as midnight. */
internal fun minuteLabel(minute: Int): String =
    if (minute >= MINUTES_PER_DAY) {
        "midnight"
    } else {
        LocalTime.of(minute / 60, minute % 60).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
    }

private const val DEFAULT_START = 9 * 60
private const val DEFAULT_END = 12 * 60
private const val MINUTES_PER_DAY = 1440
