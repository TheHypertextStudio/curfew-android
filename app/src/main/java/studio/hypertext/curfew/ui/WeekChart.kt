package studio.hypertext.curfew.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import kotlinx.datetime.toJavaDayOfWeek
import kotlinx.datetime.toJavaLocalTime
import studio.hypertext.curfew.alarm.Night
import studio.hypertext.curfew.alarm.WeekAxis
import studio.hypertext.curfew.alarm.WeekPlan
import studio.hypertext.curfew.platform.formatLocalizedTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * One morning's editor shown inside the chart.
 *
 * @property open The morning whose editor shows, or null when none does.
 * @property content Draws the editor of the morning it is given.
 */
internal data class WeekChartDetail(
    val open: DayOfWeek?,
    val content: @Composable (DayOfWeek) -> Unit,
)

/**
 * The week's nights side by side on one clock, so a different bedtime or alarm is visible at a
 * glance. Wide space draws a column per morning and narrow space a row per morning.
 *
 * Dragging either end of a bar moves that time and reports the new week through [onChange] at every
 * step. Tapping a morning calls [onSelect]. With a [detail], the tap opens and closes the morning's
 * editor: under its row, or under the chart when mornings are columns. The caller owns the week, so
 * nothing here saves it.
 */
@Composable
internal fun WeekChart(
    plan: WeekPlan,
    selected: DayOfWeek,
    enabled: Boolean,
    onSelect: (DayOfWeek) -> Unit,
    onChange: (WeekPlan) -> Unit,
    modifier: Modifier = Modifier,
    onGrab: (DayOfWeek) -> Unit = {},
    detail: WeekChartDetail? = null,
) {
    val locale = rememberAppLocale()
    val use24Hour = rememberUse24HourFormat()
    // While a bar is dragged the clock only widens, so the other bars stay put.
    var dragAxis by remember { mutableStateOf<WeekAxis?>(null) }
    val axis = WeekAxis.of(plan).let { dragAxis?.including(it) ?: it }
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val effects = curfewEffectsSpec<Float>()
    val haptics = LocalHapticFeedback.current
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
                    look =
                        NightLook(
                            axis = axis,
                            vertical = vertical,
                            selected = day == selected,
                            dragging = dragAxis != null,
                            enabled = enabled,
                            use24Hour = use24Hour,
                            locale = locale,
                        ),
                    opens = detail != null,
                    onSelect = { onSelect(day) },
                    drag =
                        NightDragActions(
                            onGrab = {
                                dragAxis = axis
                                onGrab(day)
                            },
                            onMove = { moved ->
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                                onChange(plan.with(day, moved))
                            },
                            onRelease = { dragAxis = null },
                        ),
                    modifier = itemModifier,
                )
            }
            WeekNights(vertical, detail, night)
        }
    }
}

/** Places the seven mornings in a row of columns or a stack of rows, with the open editor. */
@Composable
private fun WeekNights(
    vertical: Boolean,
    detail: WeekChartDetail?,
    night: @Composable (DayOfWeek, Modifier) -> Unit,
) {
    val columns: @Composable () -> Unit = {
        Column {
            Row(horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight)) {
                DayOfWeek.entries.forEach { day -> night(day, Modifier.weight(1f)) }
            }
            DayOfWeek.entries.forEach { day -> NightDetail(detail, day) }
        }
    }
    val rows: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tiny)) {
            DayOfWeek.entries.forEach { day ->
                Column {
                    night(day, Modifier.fillMaxWidth())
                    NightDetail(detail, day)
                }
            }
        }
    }
    (columns.takeIf { vertical } ?: rows)()
}

/** The editor of [day], shown while it is the open morning of [detail]. */
@Composable
private fun NightDetail(
    detail: WeekChartDetail?,
    day: DayOfWeek,
) {
    AnimatedVisibility(detail?.open == day) {
        Column(Modifier.padding(horizontal = CurfewSpacing.Tight, vertical = CurfewSpacing.Compact)) {
            detail?.content?.invoke(day)
        }
    }
}

/** How a night is drawn, shared by its row or column and its bar. */
private data class NightLook(
    val axis: WeekAxis,
    val vertical: Boolean,
    val selected: Boolean,
    val dragging: Boolean,
    val enabled: Boolean,
    val use24Hour: Boolean,
    val locale: Locale,
)

/** The spoken form of one morning: its day, then its bedtime and alarm, or that it is off. */
internal fun nightDescription(
    day: DayOfWeek,
    night: Night?,
    use24Hour: Boolean,
    locale: Locale,
): String {
    val name = day.toJavaDayOfWeek().getDisplayName(TextStyle.FULL, locale)
    if (night == null) return "$name, off"
    val bedtime = night.bedtime?.let { "bedtime ${formatLocalizedTime(it, use24Hour, locale)}" } ?: "no bedtime"
    return "$name, $bedtime, wake ${formatLocalizedTime(night.wake, use24Hour, locale)}"
}

/**
 * One morning: its short day name and its bar, or "Off". A tap selects it, or opens its editor when
 * [opens] is true. Screen readers get an action for every step a drag can make.
 */
@Composable
private fun WeekNight(
    day: DayOfWeek,
    night: Night?,
    description: String,
    look: NightLook,
    opens: Boolean,
    onSelect: () -> Unit,
    drag: NightDragActions,
    modifier: Modifier,
) {
    val (axis, vertical, selected) = look
    val enabled = look.enabled
    val steps = night?.takeIf { enabled }?.let { nightStepActions(it, drag.onMove) }.orEmpty()
    val press =
        Modifier
            .clickable(enabled = enabled, onClickLabel = "Edit", role = Role.Button, onClick = onSelect)
            .takeIf { opens }
            ?: Modifier.selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
    val colors = MaterialTheme.colorScheme
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val container by animateColorAsState(
        colors.surfaceContainerHighest.takeIf { selected } ?: Color.Transparent,
        curfewEffectsSpec(),
    )
    Surface(
        color = container,
        shape = MaterialTheme.shapes.medium,
        modifier =
            modifier
                .then(press)
                .semantics {
                    contentDescription = description
                    customActions = steps
                },
    ) {
        val name: @Composable (Modifier) -> Unit = { labelModifier ->
            Text(
                day.toJavaDayOfWeek().getDisplayName(TextStyle.SHORT, look.locale),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                modifier = labelModifier.clearAndSetSemantics {},
            )
        }
        val track: @Composable (Modifier) -> Unit = { trackModifier ->
            val silent = trackModifier.clearAndSetSemantics {}
            NightTrack(night, look, silent)
        }
        val asColumn: @Composable () -> Unit = {
            Column(
                Modifier.padding(vertical = CurfewSpacing.Tight),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
            ) {
                name(Modifier)
                track(
                    Modifier
                        .fillMaxWidth()
                        .nightDrag(night, axis, vertical = true, enabled, drag)
                        .height(CurfewWeekChart.ColumnTrackHeight),
                )
            }
        }
        val asRow: @Composable () -> Unit = {
            Row(
                Modifier.heightIn(min = CurfewWeekChart.RowHeight).padding(horizontal = CurfewSpacing.Tight),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
            ) {
                name(Modifier.widthIn(min = CurfewWeekChart.DayLabelWidth))
                // The bar is thinner than a finger, so the space above and below it drags it too.
                track(
                    Modifier
                        .weight(1f)
                        .nightDrag(night, axis, vertical = false, enabled, drag)
                        .padding(vertical = (CurfewWeekChart.RowHeight - CurfewWeekChart.RowBarHeight) / 2)
                        .height(CurfewWeekChart.RowBarHeight * fontScale),
                )
            }
        }
        (asColumn.takeIf { vertical } ?: asRow)()
    }
}

/**
 * The bar from bedtime to alarm, placed on the week's shared [axis] and labeled with both times. A
 * night without a bedtime is a short bar holding its alarm time, and a day that is off is a dashed
 * outline where a usual night would be.
 */
@Composable
private fun NightTrack(
    night: Night?,
    look: NightLook,
    modifier: Modifier,
) {
    val (axis, vertical, selected) = look
    val colors = MaterialTheme.colorScheme
    // A dragged bar follows the finger at once. Any other change glides.
    val motion = snap<Float>().takeIf { look.dragging } ?: curfewEffectsSpec()
    val shown = night ?: Night(WeekPlan.DEFAULT_WAKE, WeekPlan.DEFAULT_BEDTIME)
    val end by animateFloatAsState(axis.wakeFraction(shown).coerceIn(0f, 1f), motion, label = "night_end")
    val start by animateFloatAsState(
        (axis.bedtimeFraction(shown) ?: end).coerceIn(0f, 1f),
        motion,
        label = "night_start",
    )
    val fill by animateColorAsState(colors.primary.takeIf { selected } ?: colors.primaryContainer, curfewEffectsSpec())
    val ink by animateColorAsState(
        colors.onPrimary.takeIf { selected } ?: colors.onPrimaryContainer,
        curfewEffectsSpec(),
    )
    val handles by animateFloatAsState(
        1f.takeIf { selected && look.enabled && night != null } ?: 0f,
        curfewEffectsSpec(),
        label = "night_handles",
    )
    val outline = colors.outline
    val bed = night?.bedtime?.let { barTime(it, look.use24Hour, look.locale) }
    val wake = night?.let { barTime(it.wake, look.use24Hour, look.locale) }
    Layout(
        content = {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = fill.takeIf { night != null } ?: Color.Transparent,
                contentColor = ink.takeIf { night != null } ?: colors.onSurfaceVariant,
                modifier =
                    Modifier
                        .dashedOutline(outline.takeIf { night == null })
                        .nightHandles(ink, vertical, hasBedtime = bed != null) { handles },
            ) {
                NightLabels(bed, wake, vertical)
            }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val length = constraints.maxHeight.takeIf { vertical } ?: constraints.maxWidth
        val bar = measurables.single()
        // The bar never shrinks below its times.
        val content =
            bar.minIntrinsicHeight(constraints.maxWidth).takeIf { vertical }
                // The minimum width of "7:00" breaks after the colon, so ask for the unwrapped width.
                ?: bar.maxIntrinsicWidth(constraints.maxHeight)
        val size = ((end - start) * length).toInt().coerceAtLeast(content).coerceAtMost(length)
        // A night without a bedtime ends at its alarm.
        val wakeOnly = night != null && bed == null
        val from = (end * length).toInt() - size.takeIf { wakeOnly }.let { it ?: 0 }
        val offset = (from.takeIf { wakeOnly } ?: (start * length).toInt()).coerceIn(0, length - size)
        val width = constraints.maxWidth.takeIf { vertical } ?: size
        val height = size.takeIf { vertical } ?: constraints.maxHeight
        val placed = bar.measure(Constraints.fixed(width, height))
        layout(constraints.maxWidth, constraints.maxHeight) {
            placed.placeRelative(0.takeIf { vertical } ?: offset, offset.takeIf { vertical } ?: 0)
        }
    }
}

/** A bar's text: bedtime at its start and alarm at its end, or "Off" in the middle. */
@Composable
private fun NightLabels(
    bedtime: String?,
    wake: String?,
    vertical: Boolean,
) {
    val labels: @Composable () -> Unit = {
        val style = MaterialTheme.typography.labelMedium
        bedtime?.let {
            Text(it, style = style, maxLines = 1)
            Spacer(Modifier.size(CurfewSpacing.Tight))
        }
        Text(
            wake ?: "Off",
            style = style,
            fontWeight = FontWeight.Bold.takeIf { wake != null },
            maxLines = 1,
        )
    }
    val spread = Arrangement.SpaceBetween.takeIf { bedtime != null && wake != null }
    val stacked: @Composable () -> Unit = {
        Column(
            Modifier.fillMaxSize().padding(vertical = CurfewSpacing.Compact),
            verticalArrangement = spread ?: Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) { labels() }
    }
    val inline: @Composable () -> Unit = {
        Row(
            Modifier.fillMaxSize().padding(horizontal = CurfewSpacing.Compact),
            horizontalArrangement = spread ?: Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) { labels() }
    }
    (stacked.takeIf { vertical } ?: inline)()
}

/** A time as a bar shows it: hours and minutes, with the half of day left to the bar's position. */
private fun barTime(
    time: LocalTime,
    use24Hour: Boolean,
    locale: Locale,
): String = time.toJavaLocalTime().format(DateTimeFormatter.ofPattern("HH:mm".takeIf { use24Hour } ?: "h:mm", locale))

/** Draws a dashed rounded outline in [color], or nothing when it is null. */
private fun Modifier.dashedOutline(color: Color?): Modifier =
    drawWithContent {
        drawContent()
        if (color != null) {
            val dash = CurfewWeekChart.OffDash.toPx()
            drawRoundRect(
                color = color,
                cornerRadius = CornerRadius(CurfewWeekChart.OffCorner.toPx()),
                style =
                    Stroke(
                        width = CurfewWeekChart.OffOutline.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash)),
                    ),
            )
        }
    }
