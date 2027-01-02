package studio.hypertext.curfew.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toJavaDayOfWeek
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toLocalDateTime
import studio.hypertext.curfew.R
import studio.hypertext.curfew.alarm.SavedSunriseAlarm
import studio.hypertext.curfew.alarm.SunriseOccurrence
import studio.hypertext.curfew.alarm.SunriseSchedule
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle

/**
 * Resolved layout measurements and animated spacings for [SunriseDailyScreen].
 */
internal data class DailyLayoutMetrics(
    val isTablet: Boolean,
    val timeSizeLimit: Float,
    val startPad: Dp,
    val endPad: Dp,
    val verticalPad: Dp,
    val columnGap: Dp,
    val cardPadX: Dp,
    val cardPadY: Dp,
    val cardGap: Dp,
    val timeMinHeight: Dp,
    val dayChipHeight: Dp,
    val secondaryGap: Dp,
)

/**
 * Computes smoothly animated dimensions for [SunriseDailyScreen] from live container bounds.
 */
@Composable
internal fun rememberDailyLayoutMetrics(
    maxWidth: Dp,
    maxHeight: Dp,
): DailyLayoutMetrics {
    val isTablet = maxWidth >= CurfewBreakpoints.DailyTwoColumn
    // A phone on its side is wide enough for two columns but too short for tablet-sized content.
    val isRoomy = isTablet && maxHeight >= CurfewBreakpoints.NavigationRailMinHeight
    val spatialDp = curfewSpatialSpec<Dp>()
    val compactGutter =
        if (maxWidth <
            CurfewBreakpoints.NarrowContent
        ) {
            CurfewSpacing.ScreenMargin
        } else {
            CurfewSpacing.Comfortable
        }
    val timeSizeLimit =
        if (isRoomy) {
            140f
        } else {
            (maxHeight.value * 0.30f / LocalDensity.current.fontScale)
                .coerceIn(48f, 100f)
        }
    val startPad by animateDpAsState(
        if (isTablet) CurfewSpacing.ListBottomBreath else compactGutter,
        spatialDp,
        label = "daily_start",
    )
    val endPad by animateDpAsState(
        if (isTablet) CurfewSpacing.ListBottomBreath else compactGutter,
        spatialDp,
        label = "daily_end",
    )
    val verticalPad by animateDpAsState(
        if (isRoomy) CurfewSpacing.Comfortable else CurfewSpacing.Compact,
        spatialDp,
        label = "daily_vertical",
    )
    val columnGap by animateDpAsState(
        if (isTablet) CurfewSpacing.Comfortable else CurfewSpacing.Compact,
        spatialDp,
        label = "daily_col_gap",
    )
    val cardPadX by animateDpAsState(
        if (isTablet) CurfewSpacing.SectionPadding else CurfewSpacing.SheetPadding,
        spatialDp,
        label = "daily_card_x",
    )
    val cardPadY by animateDpAsState(
        if (isRoomy) CurfewSpacing.Comfortable else CurfewSpacing.Compact,
        spatialDp,
        label = "daily_card_y",
    )
    val cardGap by animateDpAsState(
        if (isRoomy) CurfewSpacing.SheetPadding else CurfewSpacing.Compact,
        spatialDp,
        label = "daily_card_gap",
    )
    val timeMinHeight by animateDpAsState(
        if (isRoomy) CurfewControls.ExpandedTimeHeight else CurfewControls.CompactTimeHeight,
        spatialDp,
        label = "daily_time_h",
    )
    val dayChipHeight by animateDpAsState(
        if (isRoomy) CurfewControls.ExpandedDayChipHeight else CurfewControls.CompactDayChipHeight,
        spatialDp,
        label = "daily_day_h",
    )
    val secondaryGap by animateDpAsState(
        if (isTablet) CurfewSpacing.PaneGap else CurfewSpacing.Compact,
        spatialDp,
        label = "daily_sec_gap",
    )
    return DailyLayoutMetrics(
        isTablet,
        timeSizeLimit,
        startPad,
        endPad,
        verticalPad,
        columnGap,
        cardPadX,
        cardPadY,
        cardGap,
        timeMinHeight,
        dayChipHeight,
        secondaryGap,
    )
}

/** Primary Sunrise alarm summary card shared across stacked and two-column layouts. */
@Composable
internal fun DailyAlarmCard(
    alarm: SavedSunriseAlarm?,
    canArm: Boolean,
    busy: Boolean,
    metrics: DailyLayoutMetrics,
    onEdit: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    val locale = rememberAppLocale()
    val saved = alarm?.schedule
    val complete =
        saved?.onceDate?.let { date ->
            alarm.occurrence == null && alarm.completedThrough?.let { it >= date } == true
        } ?: false
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = metrics.cardPadX, vertical = metrics.cardPadY),
            verticalArrangement = Arrangement.spacedBy(metrics.cardGap),
        ) {
            if (saved == null) {
                val editAlarmLabel = stringResource(R.string.nav_edit_alarm)
                Text(
                    stringResource(R.string.daily_no_alarm_set),
                    style =
                        if (metrics.isTablet) {
                            MaterialTheme.typography.headlineMedium
                        } else {
                            MaterialTheme.typography.titleLarge
                        },
                )
                FilledTonalButton(
                    onClick = onEdit,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(
                                min =
                                    if (metrics.isTablet) {
                                        CurfewControls.HeroActionHeight
                                    } else {
                                        CurfewControls.PrimaryActionHeight
                                    },
                            ).semantics { contentDescription = editAlarmLabel },
                ) {
                    Text(stringResource(R.string.daily_choose_wake_time))
                }
            } else {
                if (complete || (saved.enabled && !canArm)) {
                    Text(
                        stringResource(
                            if (complete) R.string.daily_one_night_complete else R.string.daily_needs_attention,
                        ),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                DailyAlarmTimeRow(alarm, saved, complete, canArm, busy, metrics, onEdit, onToggle)
                BedtimesStopNotice(alarm)
                if (saved.onceDate == null) {
                    DailyWeekdayRow(saved.weekdays, metrics)
                }
                saved.onceDate?.let { date ->
                    Text(
                        date
                            .toJavaLocalDate()
                            .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)),
                        style =
                            if (metrics.isTablet) {
                                MaterialTheme.typography.bodyLarge
                            } else {
                                MaterialTheme.typography.bodyMedium
                            },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Large wake time trigger paired with the alarm enabled switch. */
@Composable
internal fun DailyAlarmTimeRow(
    alarm: SavedSunriseAlarm,
    schedule: SunriseSchedule,
    complete: Boolean,
    canArm: Boolean,
    busy: Boolean,
    metrics: DailyLayoutMetrics,
    onEdit: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement =
            Arrangement
                .spacedBy(if (metrics.isTablet) CurfewSpacing.PaneGap else CurfewSpacing.Compact),
    ) {
        DailyEditableTime(
            alarm = alarm,
            schedule = schedule,
            maxFontSize = metrics.timeSizeLimit,
            onEdit = onEdit,
            modifier = Modifier.weight(1f).heightIn(min = metrics.timeMinHeight),
        )
        if (!complete) DailyAlarmSwitch(schedule, canArm, busy, onToggle)
    }
}

/** The wake time as the button that opens its editor. */
@Composable
internal fun DailyEditableTime(
    alarm: SavedSunriseAlarm,
    schedule: SunriseSchedule,
    maxFontSize: Float,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val occurrenceLabel = alarm.occurrence?.let { formatOccurrenceStateDescription(it) }
    val editAlarmLabel = stringResource(R.string.nav_edit_alarm)
    Box(
        modifier
            .curfewSharedBounds("alarm-time")
            .clickable(role = Role.Button, onClick = onEdit)
            .semantics {
                contentDescription = editAlarmLabel
                occurrenceLabel?.let { stateDescription = it }
            },
    ) {
        val wakeTime =
            alarm.occurrence?.let { schedule.wakeTimeOn(it.localDate.dayOfWeek) }
                ?: schedule.upcomingWakeTime(currentInstant(), TimeZoneContext.System.currentTimeZone())
        DailyAlarmTime(wakeTime, Modifier.fillMaxWidth(), maxFontSize)
    }
}

/** The alarm's on/off switch. Turning it on needs a ready setup. */
@Composable
internal fun DailyAlarmSwitch(
    schedule: SunriseSchedule,
    canArm: Boolean,
    busy: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    val alarmSwitchLabel = stringResource(R.string.pane_alarm)
    Switch(
        checked = schedule.enabled,
        onCheckedChange = onToggle,
        enabled = !busy && (schedule.enabled || canArm),
        modifier = Modifier.semantics { contentDescription = alarmSwitchLabel },
    )
}

/** Seven-day recurrence strip with animated active/inactive chip colors. */
@Composable
internal fun DailyWeekdayRow(
    weekdays: Set<DayOfWeek>,
    metrics: DailyLayoutMetrics,
) {
    val locale = rememberAppLocale()
    val effectsColor = curfewEffectsSpec<Color>()
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement =
            Arrangement
                .spacedBy(if (metrics.isTablet) CurfewSpacing.Tight else CurfewSpacing.RailAdjacentStart),
    ) {
        DayOfWeek.entries.forEach { day ->
            val selected = day in weekdays
            val chipBg by animateColorAsState(
                targetValue =
                    when {
                        selected -> MaterialTheme.colorScheme.primaryContainer
                        metrics.isTablet -> MaterialTheme.colorScheme.surfaceContainer
                        else -> Color.Transparent
                    },
                animationSpec = effectsColor,
                label = "daily_day_bg",
            )
            val chipFg by animateColorAsState(
                targetValue =
                    if (selected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                animationSpec = effectsColor,
                label = "daily_day_fg",
            )
            val dayCd =
                stringResource(
                    if (selected) R.string.daily_weekday_selected else R.string.daily_weekday_not_selected,
                    day.toJavaDayOfWeek().getDisplayName(TextStyle.FULL, locale),
                )
            Surface(modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.extraLarge, color = chipBg) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = metrics.dayChipHeight)
                        .padding(vertical = if (metrics.isTablet) CurfewSpacing.Tight else CurfewSpacing.ActionCluster),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        day
                            .toJavaDayOfWeek()
                            .getDisplayName(if (metrics.isTablet) TextStyle.SHORT else TextStyle.NARROW, locale),
                        style = MaterialTheme.typography.labelLarge,
                        color = chipFg,
                        textAlign = TextAlign.Center,
                        modifier =
                            Modifier.fillMaxWidth().semantics {
                                contentDescription = dayCd
                            },
                    )
                }
            }
        }
    }
}

/** Secondary column holding the check-in connection row, error feedback, and setup action. */
@Composable
internal fun DailySecondarySection(
    conditionLabel: String?,
    conditionVerified: Boolean,
    canArm: Boolean,
    error: String?,
    metrics: DailyLayoutMetrics,
    onCheckIn: () -> Unit,
    onSetup: () -> Unit,
) {
    val spatialIntSize = curfewSpatialSpec<IntSize>()
    val effectsFloat = curfewEffectsSpec<Float>()
    val cardCorner by animateDpAsState(
        if (metrics.isTablet) CurfewRadii.Sheet else CurfewRadii.Tile,
        curfewSpatialSpec(),
        label = "daily_secondary_card_radius",
    )
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(metrics.secondaryGap)) {
        Surface(
            shape = RoundedCornerShape(cardCorner),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            SettingRow(
                conditionLabel ?: stringResource(R.string.check_in_label),
                if (conditionLabel == null) {
                    stringResource(R.string.daily_add_walk_to_dismiss_code)
                } else if (!conditionVerified) {
                    stringResource(R.string.daily_check_in_not_tested)
                } else {
                    null
                },
                R.drawable.ic_link_rounded,
                onCheckIn,
            )
        }
        AnimatedVisibility(
            visible = error != null,
            enter = expandVertically(spatialIntSize) + fadeIn(effectsFloat),
            exit = shrinkVertically(spatialIntSize) + fadeOut(effectsFloat),
        ) {
            error?.let { TaskMessage(it, error = true) }
        }
        AnimatedVisibility(
            visible = !canArm,
            enter = expandVertically(spatialIntSize) + fadeIn(effectsFloat),
            exit = shrinkVertically(spatialIntSize) + fadeOut(effectsFloat),
        ) {
            Button(onClick = onSetup, modifier = Modifier.fullWidthHeroAction()) {
                Text(stringResource(R.string.daily_finish_setup))
            }
        }
    }
}

/** Formats the next scheduled [SunriseOccurrence] date and time for TalkBack state descriptions. */
@Composable
private fun formatOccurrenceStateDescription(occurrence: SunriseOccurrence): String {
    val locale = rememberAppLocale()
    val zoned = occurrence.startsAt.toLocalDateTime(TimeZoneContext.System.currentTimeZone())
    val dateText =
        zoned.date.toJavaLocalDate().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
    return stringResource(R.string.daily_occurrence_state, dateText, timeLabel(zoned.time))
}
