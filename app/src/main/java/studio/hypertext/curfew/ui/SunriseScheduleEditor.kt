package studio.hypertext.curfew.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.datetime.DayOfWeek
import studio.hypertext.curfew.alarm.AlarmSetupDraft
import studio.hypertext.curfew.alarm.Night
import studio.hypertext.curfew.alarm.SavedSunriseAlarm
import studio.hypertext.curfew.alarm.SunriseSchedule
import studio.hypertext.curfew.alarm.WeekPlan
import studio.hypertext.curfew.alarm.editableWeek
import studio.hypertext.curfew.alarm.week
import studio.hypertext.curfew.alarm.withWeek
import kotlin.uuid.Uuid

/**
 * Edits the bedtime and wake time of each morning for the primary Sunrise alarm.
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
    val id = rememberSaveable { initialDraft?.id ?: saved?.id ?: Uuid.random().toString() }
    var planText by rememberSaveable { mutableStateOf(startingPlan(initialDraft, alarm, initialWeekdayMask).encode()) }
    val plan = WeekPlan.decode(planText)
    // The last step can change the draft while this editor waits behind it in the back stack.
    val draftText = initialDraft?.plan?.encode()
    var seenDraft by rememberSaveable { mutableStateOf(draftText) }
    LaunchedEffect(draftText) {
        if (draftText != null && draftText != seenDraft) planText = draftText
        seenDraft = draftText
    }
    var selected by rememberSaveable { mutableStateOf(DayOfWeek.entries.first { it in plan.days }) }
    var submitted by remember { mutableStateOf<SunriseSchedule?>(null) }
    val savedSnapshot =
        submitted != null && !busy && error == null &&
            alarm?.editableWeek?.let { alarm.schedule.withWeek(it) } == submitted
    val unsavedChanges =
        submitted?.let { it.week != plan } ?: false
    val isSetup = setupMode || saved == null
    val effectiveCallbackId = callbackId ?: saved?.callbackId
    val editable = !busy || !isSetup
    SetupTaskContent(
        centered = isSetup,
        bottomBar = {
            if (error != null) TaskMessage(error, error = true)
            Button(
                onClick = {
                    if (!isSetup && !canArm && saved?.enabled != false) {
                        onFinishSetup()
                        return@Button
                    }
                    if (isSetup) {
                        onPrepare(AlarmSetupDraft(id, plan.usualWake, null, plan.days, plan.times))
                    } else {
                        val snapshot =
                            SunriseSchedule(
                                id = id,
                                wakeTime = plan.usualWake,
                                onceDate = null,
                                weekdays = plan.days,
                                enabled = saved?.enabled ?: true,
                                callbackId = effectiveCallbackId,
                                times = plan.times,
                            )
                        submitted = snapshot
                        onSave(snapshot)
                    }
                },
                enabled = !busy,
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
            Text(
                if (isSetup) "Set your week" else "Schedule",
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.sectionHeading(),
            )
            WeekChart(
                plan = plan,
                selected = selected,
                enabled = editable,
                onSelect = { selected = it },
                onChange = { planText = it.encode() },
                onGrab = { selected = it },
            )
        },
    ) {
        NightEditor(plan, selected, editable, onChange = { planText = it.encode() })
        if (!isSetup) LaterTimesNotice(alarm, plan)
        if (savedSnapshot) {
            TaskMessage(
                if (unsavedChanges) "Previous changes saved. You have unsaved changes." else "Alarm saved.",
            )
        }
        if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }
}

/**
 * The week the editor opens on: the draft in progress, else the saved alarm, else a new week. A
 * day mask from a shortcut chooses which mornings are on.
 */
private fun startingPlan(
    draft: AlarmSetupDraft?,
    alarm: SavedSunriseAlarm?,
    weekdayMask: Int?,
): WeekPlan {
    val stored =
        draft?.takeIf { it.weekdays.isNotEmpty() }?.let { WeekPlan.of(it.wakeTime, it.weekdays, it.times) }
            ?: alarm?.editableWeek
    val wake = draft?.wakeTime ?: alarm?.schedule?.wakeTime
    val base =
        stored
            ?: wake?.let { time -> WeekPlan(DayOfWeek.entries.associateWith { Night(time) }) }
            ?: WeekPlan.NEW
    if (weekdayMask == null || weekdayMask == 0) return base
    val template = base.nights.values.first()
    return WeekPlan(
        DayOfWeek.entries
            .filter { weekdayMask and (1 shl it.ordinal) != 0 }
            .associateWith { base.nights[it] ?: template },
    )
}
