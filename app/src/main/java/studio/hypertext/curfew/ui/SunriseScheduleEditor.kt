package studio.hypertext.curfew.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import studio.hypertext.curfew.alarm.AlarmSetupDraft
import studio.hypertext.curfew.alarm.SavedSunriseAlarm
import studio.hypertext.curfew.alarm.SunriseSchedule
import java.time.DayOfWeek
import java.time.LocalTime
import java.util.UUID

private const val ALL_WEEKDAYS_MASK = 127

/** Largest wake time in sp on the editor's time button, on a phone and beside the navigation rail. */
private const val PHONE_WAKE_TIME_FONT_SP = 76f
private const val RAIL_WAKE_TIME_FONT_SP = 160f

/**
 * Edits the wake time and repeating days for the primary Sunrise alarm.
 *
 * The primary Sunrise alarm is always a recurring weekly schedule with every day selected by
 * default. Legacy one-time schedules still load through [SunriseAlarmPreferences] and save back
 * as repeating schedules when edited here.
 */
@Composable
internal fun SunriseScheduleEditor(
    alarm: SavedSunriseAlarm?,
    callbackId: String?,
    canArm: Boolean,
    busy: Boolean,
    error: String?,
    onSave: (SunriseSchedule) -> Unit,
    onFinishSetup: () -> Unit,
    setupMode: Boolean = false,
    initialDraft: AlarmSetupDraft? = null,
    onPrepare: (AlarmSetupDraft) -> Unit = {},
    initialWeekdayMask: Int? = null,
) {
    val saved = alarm?.schedule
    val locale = rememberAppLocale()
    val id = rememberSaveable { initialDraft?.id ?: saved?.id ?: UUID.randomUUID().toString() }
    var timeText by rememberSaveable {
        mutableStateOf((initialDraft?.wakeTime ?: saved?.wakeTime ?: LocalTime.of(7, 0)).toString())
    }
    var weekdays by rememberSaveable {
        mutableIntStateOf(
            initialWeekdayMask?.takeIf { it != 0 }
                ?: (initialDraft?.weekdays ?: saved?.weekdays)?.takeIf { it.isNotEmpty() }?.fold(0) { mask, day ->
                    mask or (1 shl day.ordinal)
                }
                ?: ALL_WEEKDAYS_MASK,
        )
    }
    var choosingTime by rememberSaveable { mutableStateOf(false) }
    var submitted by remember { mutableStateOf<SunriseSchedule?>(null) }
    val savedSnapshot = submitted != null && !busy && error == null && alarm?.schedule == submitted
    val selectedDays = DayOfWeek.entries.filter { weekdays and (1 shl it.ordinal) != 0 }.toSet()
    val unsavedChanges =
        submitted?.let {
            it.wakeTime.toString() != timeText || it.onceDate != null || it.weekdays != selectedDays
        } ?: false
    val isSetup = setupMode || saved == null
    val effectiveCallbackId = callbackId ?: saved?.callbackId
    val canSave = !busy && (canArm || saved?.enabled == false) && weekdays != 0
    SetupTaskContent(
        bottomBar = {
            if (error != null) TaskMessage(error, error = true)
            Button(
                onClick = {
                    if (!isSetup && !canArm && saved?.enabled != false) {
                        onFinishSetup()
                        return@Button
                    }
                    val time = LocalTime.parse(timeText)
                    if (isSetup) {
                        onPrepare(AlarmSetupDraft(id, time, null, selectedDays))
                    } else {
                        val snapshot =
                            SunriseSchedule(
                                id = id,
                                wakeTime = time,
                                onceDate = null,
                                weekdays = selectedDays,
                                enabled = saved?.enabled ?: true,
                                callbackId = effectiveCallbackId,
                            )
                        submitted = snapshot
                        onSave(snapshot)
                    }
                },
                enabled =
                    if (isSetup) {
                        !busy && weekdays != 0
                    } else if (!canArm && saved?.enabled != false) {
                        !busy
                    } else {
                        canSave
                    },
                modifier = Modifier.taskAction(),
            ) {
                Text(
                    if (busy) {
                        "Saving…"
                    } else if (isSetup) {
                        "Continue"
                    } else if (!canArm && saved?.enabled != false) {
                        "Continue alarm setup"
                    } else {
                        "Save alarm"
                    },
                )
            }
        },
        introduction = {
            SetupIntroduction(
                studio.hypertext.curfew.R.drawable.ic_alarm_rounded,
                if (isSetup) "When do you want to wake up?" else "Edit your alarm",
                "Choose a wake time and the days your alarm should ring.",
            )
            Text("Wake time", style = MaterialTheme.typography.titleMedium)
            FilledTonalButton(
                onClick = { choosingTime = true },
                enabled = !busy || !isSetup,
                modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp).curfewSharedBounds("alarm-time"),
                shape = MaterialTheme.shapes.extraLarge,
            ) {
                DailyAlarmTime(
                    LocalTime.parse(timeText),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                    maxFontSize =
                        if (LocalCurfewHasNavigationRail.current) RAIL_WAKE_TIME_FONT_SP else PHONE_WAKE_TIME_FONT_SP,
                )
            }
        },
    ) {
        Text("Repeats on", style = MaterialTheme.typography.titleMedium)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            WakeDayToggles(
                mask = weekdays,
                enabled = !busy || !isSetup,
                locale = locale,
                onToggle = { day -> weekdays = toggleWakeDay(weekdays, day) },
            )
        }
        if (savedSnapshot) {
            TaskMessage(
                if (unsavedChanges) "Previous changes saved. You have unsaved changes." else "Alarm saved.",
            )
        }
        if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }
    if (choosingTime) {
        AlarmTimePicker(LocalTime.parse(timeText), onCancel = { choosingTime = false }, onDone = { time ->
            timeText = time.toString()
            choosingTime = false
        })
    }
}

/**
 * Flips [day] in the weekday bit [mask] (bit `day.ordinal`), except that the last selected day stays on
 * so a repeating alarm always rings on at least one day.
 */
internal fun toggleWakeDay(
    mask: Int,
    day: DayOfWeek,
): Int {
    val toggled = mask xor (1 shl day.ordinal)
    return if (toggled == 0) mask else toggled
}
