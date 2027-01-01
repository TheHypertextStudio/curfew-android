package studio.hypertext.curfew.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import kotlinx.datetime.toJavaDayOfWeek
import studio.hypertext.curfew.alarm.Night
import studio.hypertext.curfew.alarm.WeekPlan
import studio.hypertext.curfew.platform.formatLocalizedTime
import java.time.format.TextStyle

/** Which of a night's two times the picker is changing. */
private enum class NightTime(
    val label: String,
) {
    BEDTIME("Bedtime"),
    WAKE("Wake"),
}

/**
 * Changes the selected morning: its bedtime and alarm, whether it has them at all, and copying them
 * to the other weekdays. The last morning that is on cannot be turned off.
 */
@Composable
internal fun NightEditor(
    plan: WeekPlan,
    day: DayOfWeek,
    enabled: Boolean,
    onChange: (WeekPlan) -> Unit,
) {
    val locale = rememberAppLocale()
    val dayName = day.toJavaDayOfWeek().getDisplayName(TextStyle.FULL, locale)
    val night = plan.nights[day]
    var picking by rememberSaveable { mutableStateOf<NightTime?>(null) }
    val offered =
        night ?: Night(
            plan.usualWake,
            plan.times.bedtimes.values
                .firstOrNull(),
        )
    Column(
        Modifier.fillMaxWidth().animateContentSize(curfewSpatialSpec()),
        verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
    ) {
        Text("$dayName morning", style = MaterialTheme.typography.titleLarge, modifier = Modifier.sectionHeading())
        AnimatedVisibility(night != null) {
            Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight)) {
                Row(horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight)) {
                    NightTimeButton(NightTime.BEDTIME, offered.bedtime, enabled, Modifier.weight(1f)) {
                        picking = NightTime.BEDTIME
                    }
                    NightTimeButton(NightTime.WAKE, offered.wake, enabled, Modifier.weight(1f)) {
                        picking = NightTime.WAKE
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight)) {
                    TextButton(onClick = { onChange(plan.copyToWeekdays(day)) }, enabled = enabled) {
                        Text("Copy to weekdays")
                    }
                    AnimatedVisibility(night?.bedtime != null) {
                        TextButton(onClick = { onChange(plan.with(day, Night(offered.wake))) }, enabled = enabled) {
                            Text("Remove bedtime")
                        }
                    }
                    val canTurnOff = enabled && plan.days != setOf(day)
                    TextButton(onClick = { onChange(plan.without(day)) }, enabled = canTurnOff) {
                        Text("Turn off $dayName")
                    }
                }
            }
        }
        AnimatedVisibility(night == null) {
            FilledTonalButton(onClick = { onChange(plan.with(day, offered)) }, enabled = enabled) {
                Text("Turn on $dayName")
            }
        }
    }
    picking?.let { which ->
        AlarmTimePicker(
            initial =
                offered.wake.takeIf { which == NightTime.WAKE } ?: offered.bedtime ?: WeekPlan.DEFAULT_BEDTIME,
            onCancel = { picking = null },
            onDone = { time ->
                val changed =
                    offered.copy(wake = time).takeIf { which == NightTime.WAKE } ?: offered.copy(bedtime = time)
                onChange(plan.with(day, changed))
                picking = null
            },
            title = "${which.label} time",
        )
    }
}

/** A large button showing one of the night's times under its name. */
@Composable
private fun NightTimeButton(
    which: NightTime,
    time: LocalTime?,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val locale = rememberAppLocale()
    val value = time?.let { formatLocalizedTime(it, rememberUse24HourFormat(), locale) } ?: "None"
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.large,
        contentPadding = PaddingValues(CurfewSpacing.Tight),
        modifier =
            modifier
                .heightIn(min = CurfewControls.HeroActionHeight)
                .semantics { contentDescription = "${which.label} $value" },
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(which.label, style = MaterialTheme.typography.labelLarge)
            Text(value, style = MaterialTheme.typography.headlineSmall)
        }
    }
}
