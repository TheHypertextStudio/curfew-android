package studio.hypertext.curfew.ui.checkpoints

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.onDay
import kotlinx.datetime.toJavaDayOfWeek
import kotlinx.datetime.yearMonth
import studio.hypertext.curfew.R
import studio.hypertext.curfew.ui.CurfewControls
import studio.hypertext.curfew.ui.CurfewRadii
import studio.hypertext.curfew.ui.CurfewSpacing
import studio.hypertext.curfew.ui.curfewEffectsSpec
import studio.hypertext.curfew.ui.curfewSpatialSpec
import studio.hypertext.curfew.ui.rememberAppLocale
import studio.hypertext.curfew.ui.rememberToday
import java.time.format.TextStyle

/** Days per calendar week rendering seven centered columns in the history matrix calendar. */
private const val CALENDAR_COLUMNS = 7

/** Circular/squircle diameter of each day cell inside [MonthlyDotMatrixCalendar]. */
private val CalendarCellDiameter = 36.dp

/** Selected corner radius morphing the calendar day cell into a soft squircle when chosen. */
private val SelectedCalendarCornerRadius = 11.dp

/** Unselected corner radius forming a true circle around each day cell. */
private val CircularCalendarCornerRadius = 18.dp

/** Diameter of the status indicator dot below day numbers and in the calendar legend. */
private val CalendarStatusDotSize = 5.dp

/** Vertical gap between day numeral and mixed/attention dot inside a calendar day cell. */
private val DayDotGap = 1.dp

/** Inactive day number opacity so recorded days stand out clearly against upcoming/empty dates. */
private const val INACTIVE_DAY_ALPHA = 0.55f

/**
 * Horizontally scrolling chip row for narrowing history by day and by checkpoint.
 */
@Composable
internal fun HistoryFiltersStrip(
    selectedDate: LocalDate?,
    searching: Boolean,
    checkpoints: List<Pair<String, String>>,
    selectedCheckpointId: String?,
    onClearDate: () -> Unit,
    onSelectCheckpoint: (String?) -> Unit,
) {
    val spatialIntSize = curfewSpatialSpec<IntSize>()
    val effectsFloat = curfewEffectsSpec<Float>()
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedVisibility(
            visible = selectedDate != null && !searching,
            enter = expandHorizontally(spatialIntSize) + fadeIn(effectsFloat),
            exit = shrinkHorizontally(spatialIntSize) + fadeOut(effectsFloat),
        ) {
            selectedDate?.let { date ->
                FilterChip(
                    selected = true,
                    onClick = onClearDate,
                    label = { Text(formatShortDate(date)) },
                    trailingIcon = {
                        Icon(
                            painterResource(R.drawable.ic_close_24),
                            contentDescription = stringResource(R.string.checkpoint_history_day_clear),
                            modifier = Modifier.size(CurfewControls.CompactIconSize),
                        )
                    },
                )
            }
        }
        AnimatedVisibility(
            visible = checkpoints.size > 1,
            enter = expandHorizontally(spatialIntSize) + fadeIn(effectsFloat),
            exit = shrinkHorizontally(spatialIntSize) + fadeOut(effectsFloat),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight)) {
                FilterChip(
                    selected = selectedCheckpointId == null,
                    onClick = { onSelectCheckpoint(null) },
                    label = { Text(stringResource(R.string.checkpoint_history_all_checkpoints)) },
                )
                checkpoints.forEach { (id, name) ->
                    FilterChip(
                        selected = selectedCheckpointId == id,
                        onClick = { onSelectCheckpoint(id) },
                        label = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
        }
    }
}

/**
 * Header card for the History screen: month stepper, completion progress meter, circular
 * calendar matrix, and status legend.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PeriodActivityStage(
    filter: HistoryFilterState,
    summary: HistoryMonthSummary,
    showCalendar: Boolean,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onOpenJumpPicker: () -> Unit,
    onSelectDate: (LocalDate?) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val maxMonth = rememberToday().yearMonth
    val monthLabel = formatYearMonthLabel(filter.selectedMonth)
    val spatialIntSize = curfewSpatialSpec<IntSize>()
    val effectsFloat = curfewEffectsSpec<Float>()

    Surface(
        Modifier.fillMaxWidth().animateContentSize(curfewSpatialSpec()),
        shape = RoundedCornerShape(CurfewRadii.Card),
        color = scheme.surfaceContainerLow,
    ) {
        Column(
            Modifier.padding(horizontal = CurfewSpacing.CardGap, vertical = CurfewSpacing.Compact),
            verticalArrangement = Arrangement.spacedBy(CurfewSpacing.ListRowGap),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(onClick = onPreviousMonth, modifier = Modifier.size(CurfewControls.MinTouchTarget)) {
                    Icon(
                        painterResource(R.drawable.ic_chevron_left_24),
                        contentDescription = stringResource(R.string.checkpoint_history_prev_month),
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = scheme.surfaceContainerHigh,
                    modifier =
                        Modifier
                            .weight(1f, fill = false)
                            .padding(horizontal = CurfewSpacing.Tiny)
                            .clickable(role = Role.Button, onClick = onOpenJumpPicker)
                            .semantics { contentDescription = monthLabel },
                ) {
                    Row(
                        Modifier.padding(horizontal = CurfewSpacing.ScreenMargin, vertical = CurfewSpacing.Tight),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_calendar_month_24),
                            contentDescription = stringResource(R.string.checkpoint_history_pick_period),
                            tint = scheme.primary,
                            modifier = Modifier.size(CurfewControls.SmallIconSize),
                        )
                        Text(
                            monthLabel,
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(
                    onClick = onNextMonth,
                    enabled = filter.selectedMonth < maxMonth,
                    modifier = Modifier.size(CurfewControls.MinTouchTarget),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_chevron_right_24),
                        contentDescription = stringResource(R.string.checkpoint_history_next_month),
                    )
                }
            }
            AnimatedVisibility(
                visible = summary.totalCount > 0,
                enter = expandVertically(spatialIntSize) + fadeIn(effectsFloat),
                exit = shrinkVertically(spatialIntSize) + fadeOut(effectsFloat),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.ActionCluster)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(
                                R.string.checkpoint_history_month_answered,
                                summary.answeredCount,
                                summary.totalCount,
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = scheme.onSurfaceVariant,
                        )
                        AnimatedVisibility(
                            visible = filter.selectedDate != null,
                            enter = fadeIn(effectsFloat),
                            exit = fadeOut(effectsFloat),
                        ) {
                            TextButton(onClick = { onSelectDate(null) }) {
                                Text(stringResource(R.string.checkpoint_history_day_clear))
                            }
                        }
                    }
                    LinearProgressIndicator(
                        progress = {
                            if (summary.totalCount > 0) summary.answeredCount.toFloat() / summary.totalCount else 0f
                        },
                        modifier = Modifier.fillMaxWidth().height(CurfewControls.ProgressBarHeight),
                        color = scheme.primary,
                        trackColor = scheme.surfaceContainerHighest,
                        strokeCap = StrokeCap.Round,
                    )
                }
            }
            AnimatedVisibility(
                visible = showCalendar,
                enter = expandVertically(spatialIntSize) + fadeIn(effectsFloat),
                exit = shrinkVertically(spatialIntSize) + fadeOut(effectsFloat),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.ListRowGap)) {
                    MonthlyDotMatrixCalendar(
                        filter.selectedMonth,
                        summary.dayActivity,
                        filter.selectedDate,
                        onSelectDate,
                    )
                    CalendarLegendRow()
                }
            }
        }
    }
}

/** Monday-first grid of crisp circular day cells for [month] with animated selection squircles. */
@Composable
private fun MonthlyDotMatrixCalendar(
    month: YearMonth,
    activity: Map<LocalDate, DayActivity>,
    selectedDate: LocalDate?,
    onSelectDate: (LocalDate) -> Unit,
) {
    val locale = rememberAppLocale()
    val scheme = MaterialTheme.colorScheme
    val today = rememberToday()
    val leadingBlanks =
        (month.onDay(1).dayOfWeek.isoDayNumber - DayOfWeek.MONDAY.isoDayNumber + CALENDAR_COLUMNS) % CALENDAR_COLUMNS
    val cells: List<LocalDate?> =
        buildList {
            repeat(leadingBlanks) { add(null) }
            for (d in 1..month.numberOfDays) add(month.onDay(d))
            while (size % CALENDAR_COLUMNS != 0) add(null)
        }
    Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tiny)) {
        Row(Modifier.fillMaxWidth()) {
            DayOfWeek.entries.forEach { day ->
                Text(
                    day.toJavaDayOfWeek().getDisplayName(TextStyle.NARROW, locale),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        cells.chunked(CALENDAR_COLUMNS).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { date ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        if (date == null) {
                            Spacer(Modifier.size(CalendarCellDiameter))
                        } else {
                            CalendarDayCell(
                                date = date,
                                dayStatus = activity[date],
                                isSelected = date == selectedDate,
                                isToday = date == today,
                                onSelect = { onSelectDate(date) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Single circular/morphing day tile with activity fill, indicator dot, and today border ring. */
@Composable
private fun CalendarDayCell(
    date: LocalDate,
    dayStatus: DayActivity?,
    isSelected: Boolean,
    isToday: Boolean,
    onSelect: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val corner by animateDpAsState(
        targetValue = if (isSelected) SelectedCalendarCornerRadius else CircularCalendarCornerRadius,
        animationSpec = curfewSpatialSpec(),
        label = "calendar_day_corner",
    )
    val cellColor by animateColorAsState(
        targetValue =
            when {
                isSelected -> scheme.primary
                dayStatus == DayActivity.ANSWERED -> scheme.primaryContainer
                dayStatus == DayActivity.MIXED -> scheme.secondaryContainer
                dayStatus == DayActivity.ATTENTION -> scheme.surfaceContainerHighest
                else -> Color.Transparent
            },
        animationSpec = curfewEffectsSpec(),
        label = "calendar_day_bg",
    )
    val textColor by animateColorAsState(
        targetValue =
            when {
                isSelected -> scheme.onPrimary
                dayStatus == DayActivity.ANSWERED -> scheme.onPrimaryContainer
                dayStatus == DayActivity.MIXED -> scheme.onSecondaryContainer
                dayStatus == DayActivity.ATTENTION -> scheme.onSurface
                else -> scheme.onSurfaceVariant.copy(alpha = INACTIVE_DAY_ALPHA)
            },
        animationSpec = curfewEffectsSpec(),
        label = "calendar_day_fg",
    )
    val borderWidth by animateDpAsState(
        targetValue =
            if (isToday &&
                !isSelected
            ) {
                CurfewControls.ActiveBorderWidth
            } else {
                CheckpointMetrics.FlatSurfaceElevation
            },
        animationSpec = curfewSpatialSpec(),
        label = "calendar_day_border",
    )
    val cellShape = RoundedCornerShape(corner)

    Surface(
        modifier =
            Modifier
                .size(CalendarCellDiameter)
                .clip(cellShape)
                .clickable(enabled = dayStatus != null || isSelected, onClick = onSelect),
        shape = cellShape,
        color = cellColor,
        border =
            if (borderWidth > CheckpointMetrics.FlatSurfaceElevation) {
                BorderStroke(borderWidth, scheme.primary)
            } else {
                null
            },
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(DayDotGap, Alignment.CenterVertically),
        ) {
            Text(
                text = date.day.toString(),
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = if (dayStatus != null || isSelected || isToday) FontWeight.SemiBold else FontWeight.Normal,
                color = textColor,
                maxLines = 1,
            )
            if (!isSelected && (dayStatus == DayActivity.MIXED || dayStatus == DayActivity.ATTENTION)) {
                Box(
                    Modifier
                        .size(CalendarStatusDotSize)
                        .clip(CircleShape)
                        .background(if (dayStatus == DayActivity.MIXED) scheme.primary else scheme.error),
                )
            }
        }
    }
}

/** Compact color key explaining answered, mixed, and missed day encodings beneath the calendar. */
@Composable
private fun CalendarLegendRow() {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.CardGap, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LegendKey(scheme.primaryContainer, stringResource(R.string.checkpoint_history_legend_answered))
        LegendKey(
            scheme.secondaryContainer,
            stringResource(R.string.checkpoint_history_legend_mixed),
            indicatorDot = scheme.primary,
        )
        LegendKey(
            scheme.surfaceContainerHighest,
            stringResource(R.string.checkpoint_history_legend_missed),
            indicatorDot = scheme.error,
        )
    }
}

/** Single swatch + label entry in [CalendarLegendRow]. */
@Composable
private fun LegendKey(
    fill: Color,
    label: String,
    indicatorDot: Color? = null,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.ActionCluster),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(CurfewSpacing.Compact).clip(CircleShape).background(fill),
            contentAlignment = Alignment.Center,
        ) {
            if (indicatorDot != null) {
                Box(Modifier.size(CalendarStatusDotSize).clip(CircleShape).background(indicatorDot))
            }
        }
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
