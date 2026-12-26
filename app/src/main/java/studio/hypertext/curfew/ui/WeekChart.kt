package studio.hypertext.curfew.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import studio.hypertext.curfew.alarm.Night
import studio.hypertext.curfew.alarm.WeekAxis
import studio.hypertext.curfew.alarm.WeekPlan
import studio.hypertext.curfew.platform.formatLocalizedTime
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/**
 * The week's nights side by side on one clock, so a different bedtime or alarm is visible at a
 * glance. Wide space draws a column per morning and narrow space a row per morning. Choosing a
 * night selects it for editing.
 */
@Composable
internal fun WeekChart(
    plan: WeekPlan,
    selected: DayOfWeek,
    enabled: Boolean,
    onSelect: (DayOfWeek) -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = rememberAppLocale()
    val use24Hour = rememberUse24HourFormat()
    val axis = WeekAxis.of(plan)
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val effects = curfewEffectsSpec<Float>()
    BoxWithConstraints(modifier.fillMaxWidth().selectableGroup()) {
        val columns = maxWidth >= CurfewWeekChart.ColumnsMinWidth * fontScale
        AnimatedContent(
            targetState = columns,
            transitionSpec = { fadeIn(effects) togetherWith fadeOut(effects) },
            label = "week_chart_direction",
        ) { vertical ->
            val night: @Composable (DayOfWeek, Modifier) -> Unit = { day, itemModifier ->
                val value = plan.nights[day]
                WeekNight(
                    day = day,
                    night = value,
                    description = nightDescription(day, value, use24Hour, locale),
                    axis = axis,
                    vertical = vertical,
                    selected = day == selected,
                    enabled = enabled,
                    locale = locale,
                    onSelect = onSelect,
                    modifier = itemModifier,
                )
            }
            WeekNights(vertical, night)
        }
    }
}

/** Places the seven mornings in a row of columns or a stack of rows. */
@Composable
private fun WeekNights(
    vertical: Boolean,
    night: @Composable (DayOfWeek, Modifier) -> Unit,
) {
    val columns: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight)) {
            DayOfWeek.entries.forEach { day -> night(day, Modifier.weight(1f)) }
        }
    }
    val rows: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tiny)) {
            DayOfWeek.entries.forEach { day -> night(day, Modifier.fillMaxWidth()) }
        }
    }
    (columns.takeIf { vertical } ?: rows)()
}

/** The spoken form of one morning: its day, then its bedtime and alarm, or that it is off. */
internal fun nightDescription(
    day: DayOfWeek,
    night: Night?,
    use24Hour: Boolean,
    locale: Locale,
): String {
    val name = day.getDisplayName(TextStyle.FULL, locale)
    if (night == null) return "$name, off"
    val bedtime = night.bedtime?.let { "bedtime ${formatLocalizedTime(it, use24Hour, locale)}" } ?: "no bedtime"
    return "$name, $bedtime, wake ${formatLocalizedTime(night.wake, use24Hour, locale)}"
}

/** One selectable morning: its short day name and its bar, or "Off". */
@Composable
private fun WeekNight(
    day: DayOfWeek,
    night: Night?,
    description: String,
    axis: WeekAxis,
    vertical: Boolean,
    selected: Boolean,
    enabled: Boolean,
    locale: Locale,
    onSelect: (DayOfWeek) -> Unit,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(
        colors.surfaceContainerHighest.takeIf { selected } ?: Color.Transparent,
        curfewEffectsSpec(),
    )
    val bar by animateColorAsState(colors.primary.takeIf { selected } ?: colors.primaryContainer, curfewEffectsSpec())
    Surface(
        color = container,
        shape = MaterialTheme.shapes.medium,
        modifier =
            modifier
                .selectable(selected, enabled = enabled, role = Role.RadioButton) { onSelect(day) }
                .semantics { contentDescription = description },
    ) {
        val name: @Composable (Modifier) -> Unit = { labelModifier ->
            Text(
                day.getDisplayName(TextStyle.SHORT, locale),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                modifier = labelModifier.clearAndSetSemantics {},
            )
        }
        val track: @Composable (Modifier) -> Unit = { trackModifier ->
            NightTrack(night, axis, vertical, bar, trackModifier.clearAndSetSemantics {})
        }
        val asColumn: @Composable () -> Unit = {
            Column(
                Modifier.padding(vertical = CurfewSpacing.Tight),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
            ) {
                name(Modifier)
                track(Modifier.fillMaxWidth().height(CurfewWeekChart.ColumnTrackHeight))
            }
        }
        val asRow: @Composable () -> Unit = {
            Row(
                Modifier.heightIn(min = CurfewWeekChart.RowHeight).padding(horizontal = CurfewSpacing.Tight),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
            ) {
                name(Modifier.widthIn(min = CurfewWeekChart.DayLabelWidth))
                track(Modifier.weight(1f).height(CurfewWeekChart.RowBarHeight))
            }
        }
        (asColumn.takeIf { vertical } ?: asRow)()
    }
}

/**
 * The bar from bedtime to alarm, placed on the week's shared [axis]. A night without a bedtime
 * shows only a mark at its alarm, and a day that is off shows an outline.
 */
@Composable
private fun NightTrack(
    night: Night?,
    axis: WeekAxis,
    vertical: Boolean,
    color: Color,
    modifier: Modifier,
) {
    val motion = curfewEffectsSpec<Float>()
    val end by animateFloatAsState(night?.let(axis::wakeFraction) ?: 1f, motion, label = "night_end")
    val start by animateFloatAsState(
        night?.let { axis.bedtimeFraction(it) } ?: end.takeIf { night != null } ?: 0f,
        motion,
        label = "night_start",
    )
    val outline = BorderStroke(CurfewWeekChart.OffOutline, MaterialTheme.colorScheme.outlineVariant)
    Layout(
        content = {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = color.takeIf { night != null } ?: Color.Transparent,
                border = outline.takeIf { night == null },
            ) {}
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val length = constraints.maxHeight.takeIf { vertical } ?: constraints.maxWidth
        val mark = CurfewWeekChart.AlarmMark.roundToPx()
        val size = ((end - start) * length).toInt().coerceAtLeast(mark)
        val offset = (start * length).toInt().coerceIn(0, length - size)
        val width = constraints.maxWidth.takeIf { vertical } ?: size
        val height = size.takeIf { vertical } ?: constraints.maxHeight
        val bar = measurables.single().measure(Constraints.fixed(width, height))
        layout(constraints.maxWidth, constraints.maxHeight) {
            bar.placeRelative(0.takeIf { vertical } ?: offset, offset.takeIf { vertical } ?: 0)
        }
    }
}
