package studio.hypertext.curfew.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import kotlinx.datetime.toJavaLocalDate
import studio.hypertext.curfew.R
import studio.hypertext.curfew.alarm.SavedSunriseAlarm
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Share of the stage height the wake time may use for its type. */
private const val STAGE_TIME_HEIGHT_FRACTION = 0.65f

/** Height in dp kept for the switch, days and check-in around the wake time. */
private const val STAGE_CHROME_HEIGHT_DP = 270f

/** Height of one line of the wake time as a multiple of its type size, with the font's own space. */
private const val STAGE_TIME_LINE_HEIGHT = 1.25f

/** Smallest and largest wake time type, in sp, on the stage. */
private const val STAGE_TIME_MIN_FONT_SP = 96f
private const val STAGE_TIME_MAX_FONT_SP = 480f

/**
 * The alarm beside the navigation rail: one surface that fills the pane, with the switch at the
 * top, the wake time large in the middle, and the days and check-in along the bottom. It scrolls
 * when large text or a short window leaves too little room.
 */
@Composable
internal fun DailyAlarmStage(
    alarm: SavedSunriseAlarm?,
    conditionLabel: String?,
    conditionVerified: Boolean,
    canArm: Boolean,
    busy: Boolean,
    error: String?,
    onEdit: () -> Unit,
    onCheckIn: () -> Unit,
    onSetup: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    Surface(
        modifier =
            Modifier
                .fillMaxSize()
                .safeBottomInsetPadding()
                .padding(
                    start = CurfewSpacing.RailAdjacentStart,
                    end = CurfewSpacing.Compact,
                    bottom = CurfewSpacing.Compact,
                ).imePadding(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        BoxWithConstraints {
            val stageHeight: Dp = maxHeight
            val metrics = rememberDailyLayoutMetrics(maxWidth, maxHeight)
            val timeHeight =
                minOf(stageHeight.value * STAGE_TIME_HEIGHT_FRACTION, stageHeight.value - STAGE_CHROME_HEIGHT_DP)
            val timeSize =
                (timeHeight / STAGE_TIME_LINE_HEIGHT / LocalDensity.current.fontScale)
                    .coerceIn(STAGE_TIME_MIN_FONT_SP, STAGE_TIME_MAX_FONT_SP)
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState(LocalTaskInitialScroll.current))
                    .heightIn(min = stageHeight)
                    .padding(CurfewSpacing.SectionPadding),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    DailyStageHeader(alarm, canArm, busy, onToggle)
                    BedtimesStopNotice(alarm)
                }
                DailyStageTime(alarm, timeSize, onEdit)
                Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.PaneGap)) {
                    DailyStageDays(alarm, metrics)
                    HorizontalDivider()
                    DailySecondarySection(
                        conditionLabel,
                        conditionVerified,
                        canArm,
                        error,
                        metrics,
                        onCheckIn,
                        onSetup,
                    )
                }
            }
        }
    }
}

/** True once a one-night alarm has run, when there is nothing left to switch on. */
private fun SavedSunriseAlarm.oneNightComplete(): Boolean =
    schedule.onceDate?.let { date ->
        occurrence == null && completedThrough?.let { it >= date } == true
    } ?: false

/** The attention or completion line, if any, opposite the switch. */
@Composable
private fun DailyStageHeader(
    alarm: SavedSunriseAlarm?,
    canArm: Boolean,
    busy: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val complete = alarm?.oneNightComplete() == true
        val status =
            when {
                complete -> stringResource(R.string.daily_one_night_complete)
                alarm?.schedule?.enabled == true && !canArm -> stringResource(R.string.daily_needs_attention)
                else -> ""
            }
        Text(status, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (alarm != null && !complete) DailyAlarmSwitch(alarm.schedule, canArm, busy, onToggle)
    }
}

/** The wake time, or the way to choose one. */
@Composable
private fun DailyStageTime(
    alarm: SavedSunriseAlarm?,
    maxFontSize: Float,
    onEdit: () -> Unit,
) {
    if (alarm != null) {
        DailyEditableTime(alarm, alarm.schedule, maxFontSize, onEdit, Modifier.fillMaxWidth())
        return
    }
    val editAlarmLabel = stringResource(R.string.nav_edit_alarm)
    Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.PaneGap)) {
        Text(stringResource(R.string.daily_no_alarm_set), style = MaterialTheme.typography.displaySmall)
        FilledTonalButton(
            onClick = onEdit,
            modifier = Modifier.fullWidthHeroAction().semantics { contentDescription = editAlarmLabel },
        ) {
            Text(stringResource(R.string.daily_choose_wake_time))
        }
    }
}

/** The repeating days, or the date of a one-night alarm. */
@Composable
private fun DailyStageDays(
    alarm: SavedSunriseAlarm?,
    metrics: DailyLayoutMetrics,
) {
    val schedule = alarm?.schedule ?: return
    val locale = rememberAppLocale()
    val date = schedule.onceDate
    if (date == null) {
        DailyWeekdayRow(schedule.weekdays, metrics)
    } else {
        Text(
            date.toJavaLocalDate().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
