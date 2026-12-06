package studio.hypertext.curfew.ui.checkpoints

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import studio.hypertext.curfew.R

/**
 * Single-line search box for the history list. Fully controlled: shows [query] and reports every edit through [onQueryChange].
 * A clear button appears only while [query] is non-empty and reports an empty string. Fills the max width of its parent.
 */
@Composable
internal fun HistorySearchField(query: String, onQueryChange: (String) -> Unit) {
    TextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        placeholder = { Text(stringResource(R.string.checkpoint_history_search_placeholder), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search_24), contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(painterResource(R.drawable.ic_close_24), contentDescription = stringResource(R.string.checkpoint_history_clear_search))
                }
            }
        },
        shape = RoundedCornerShape(28.dp),
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * Horizontally scrolling chip row for narrowing history by day and by checkpoint.
 * The day chip shows [selectedDate] and fires [onClearDate] only when a date is selected and [searching] is false, since search ignores the day filter.
 * The checkpoint chips ([checkpoints] is id to name pairs) appear only when more than one exists, and fire [onSelectCheckpoint] with the id, or null for "all".
 */
@Composable
internal fun HistoryFiltersStrip(
    selectedDate: LocalDate?,
    searching: Boolean,
    checkpoints: List<Pair<String, String>>,
    selectedCheckpointId: String?,
    locale: Locale,
    onClearDate: () -> Unit,
    onSelectCheckpoint: (String?) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selectedDate != null && !searching) {
            FilterChip(
                selected = true,
                onClick = onClearDate,
                label = { Text(formatShortDate(selectedDate, locale)) },
                trailingIcon = { Icon(painterResource(R.drawable.ic_close_24), contentDescription = stringResource(R.string.checkpoint_history_day_clear), modifier = Modifier.size(16.dp)) },
            )
        }
        if (checkpoints.size > 1) {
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

/**
 * Header card for the history screen: month stepper, month-picker button, answered count and, optionally, the dot-matrix calendar.
 * Reads [filter] for the selected month and day and [summary] for counts and per-day activity.
 * The next-month button is disabled once the selected month is the current month, so users cannot browse the future.
 * Fires [onPreviousMonth], [onNextMonth], [onOpenJumpPicker] and [onSelectDate] (null clears the day). [showCalendar] hides the grid in compact layouts that show it elsewhere.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PeriodActivityStage(
    filter: HistoryFilterState,
    summary: HistoryMonthSummary,
    showCalendar: Boolean,
    locale: Locale,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onOpenJumpPicker: () -> Unit,
    onSelectDate: (LocalDate?) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val maxMonth = remember { YearMonth.now() }
    val monthLabel = remember(filter.selectedMonth, locale) { formatYearMonthLabel(filter.selectedMonth, locale) }

    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(32.dp), color = scheme.primaryContainer.copy(alpha = 0.48f)) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                IconButton(onClick = onPreviousMonth, modifier = Modifier.size(48.dp)) {
                    Icon(painterResource(R.drawable.ic_chevron_left_24), contentDescription = stringResource(R.string.checkpoint_history_prev_month))
                }
                Surface(
                    shape = CircleShape,
                    color = scheme.surface.copy(alpha = 0.78f),
                    modifier = Modifier.weight(1f, fill = false).padding(horizontal = 4.dp).clickable(role = Role.Button, onClick = onOpenJumpPicker).semantics { contentDescription = monthLabel },
                ) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(painterResource(R.drawable.ic_calendar_month_24), contentDescription = stringResource(R.string.checkpoint_history_pick_period), tint = scheme.primary, modifier = Modifier.size(18.dp))
                        Text(monthLabel, style = MaterialTheme.typography.titleMediumEmphasized, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                IconButton(onClick = onNextMonth, enabled = filter.selectedMonth.isBefore(maxMonth), modifier = Modifier.size(48.dp)) {
                    Icon(painterResource(R.drawable.ic_chevron_right_24), contentDescription = stringResource(R.string.checkpoint_history_next_month))
                }
            }
            if (summary.totalCount > 0) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.checkpoint_history_month_answered, summary.answeredCount, summary.totalCount), style = MaterialTheme.typography.bodyMedium, color = scheme.onPrimaryContainer)
                    if (filter.selectedDate != null) {
                        TextButton(onClick = { onSelectDate(null) }) { Text(stringResource(R.string.checkpoint_history_day_clear)) }
                    }
                }
            }
            if (showCalendar) {
                MonthlyDotMatrixCalendar(filter.selectedMonth, summary.dayActivity, filter.selectedDate, locale, onSelectDate)
            }
        }
    }
}

/**
 * Monday-first grid of circular day cells for [month], padded with blanks to full weeks.
 * Cell color encodes [activity] (answered, mixed, needs attention); the selected date is filled and outlined.
 * Only days with recorded activity, or the already-selected day, are clickable, and clicks fire [onSelectDate]. Weekday letters follow [locale].
 */
@Composable
private fun MonthlyDotMatrixCalendar(
    month: YearMonth,
    activity: Map<LocalDate, DayActivity>,
    selectedDate: LocalDate?,
    locale: Locale,
    onSelectDate: (LocalDate) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val leadingBlanks = (month.atDay(1).dayOfWeek.value - DayOfWeek.MONDAY.value + 7) % 7
    val cells: List<LocalDate?> = buildList {
        repeat(leadingBlanks) { add(null) }
        for (d in 1..month.lengthOfMonth()) add(month.atDay(d))
        while (size % 7 != 0) add(null)
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth()) {
            DayOfWeek.entries.forEach { day ->
                Text(day.getDisplayName(TextStyle.NARROW, locale), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            }
        }
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                week.forEach { date ->
                    if (date == null) {
                        Spacer(Modifier.weight(1f).height(36.dp))
                    } else {
                        val dayStatus = activity[date]
                        val isSelected = date == selectedDate
                        Surface(
                            modifier = Modifier.weight(1f).height(36.dp).clip(CircleShape).clickable(enabled = dayStatus != null || isSelected) { onSelectDate(date) },
                            shape = CircleShape,
                            color = when {
                                isSelected -> scheme.primary
                                dayStatus == DayActivity.ANSWERED -> scheme.primary.copy(alpha = 0.24f)
                                dayStatus == DayActivity.MIXED -> scheme.secondaryContainer
                                dayStatus == DayActivity.ATTENTION -> scheme.tertiaryContainer
                                else -> scheme.surface.copy(alpha = 0.45f)
                            },
                            border = if (isSelected) BorderStroke(2.dp, scheme.primary) else null,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = date.dayOfMonth.toString(),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = when {
                                        isSelected -> scheme.onPrimary
                                        dayStatus == DayActivity.ANSWERED -> scheme.primary
                                        dayStatus == DayActivity.ATTENTION -> scheme.onTertiaryContainer
                                        else -> scheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Dialog for jumping to any month in [yearRange], with year chips on top and a 3-column month grid below.
 * The year being browsed is saved across rotation and starts at the year of [currentMonth]; months after the current calendar month are disabled.
 * Tapping a month fires [onConfirm] with that [YearMonth]. [onDismiss] fires on outside tap, back, or the cancel button.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MonthYearJumpDialog(
    currentMonth: YearMonth,
    yearRange: IntRange,
    locale: Locale,
    onDismiss: () -> Unit,
    onConfirm: (YearMonth) -> Unit,
) {
    val maxMonth = remember { YearMonth.now() }
    var pickedYear by rememberSaveable { mutableIntStateOf(currentMonth.year) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.checkpoint_history_pick_period)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    yearRange.reversed().forEach { year ->
                        FilterChip(selected = pickedYear == year, onClick = { pickedYear = year }, label = { Text(year.toString()) })
                    }
                }
                Month.entries.chunked(3).forEach { rowMonths ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowMonths.forEach { month ->
                            val candidate = YearMonth.of(pickedYear, month)
                            val enabled = !candidate.isAfter(maxMonth)
                            val selected = candidate == currentMonth
                            Surface(
                                modifier = Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(14.dp)).clickable(enabled = enabled) { onConfirm(candidate) },
                                shape = RoundedCornerShape(14.dp),
                                color = when {
                                    selected -> MaterialTheme.colorScheme.primaryContainer
                                    enabled -> MaterialTheme.colorScheme.surfaceContainerLow
                                    else -> MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.45f)
                                },
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 10.dp)) {
                                    Text(
                                        month.getDisplayName(TextStyle.SHORT, locale),
                                        style = MaterialTheme.typography.labelLargeEmphasized,
                                        color = if (enabled) {
                                            if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                        } else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.checkpoint_dialog_cancel)) } },
    )
}

/**
 * Section label for a day's entries in the history list. Shows "Today" or "Yesterday" relative to the device zone's date when the composable first composes, otherwise a localized medium date.
 * The label is exposed as a heading to accessibility services. It does not recompute if the date rolls over while on screen.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DayGroupHeader(date: LocalDate, locale: Locale) {
    val today = remember { LocalDate.now(ZoneId.systemDefault()) }
    val label = when (date) {
        today -> stringResource(R.string.checkpoint_history_day_today)
        today.minusDays(1) -> stringResource(R.string.checkpoint_history_day_yesterday)
        else -> formatShortDate(date, locale)
    }
    Text(label, style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp, start = 4.dp).semantics { heading() })
}

/**
 * One history row: checkpoint title, time plus answer summary, and a pill badge.
 * Badge colors come from [HistoryEntry.tone] so ratings, answers, waiting and muted (skipped or missed) states stay visually distinct.
 * Title is limited to one line and the summary to two. Not clickable; display only.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HistoryEntryRowCard(entry: HistoryEntry) {
    val scheme = MaterialTheme.colorScheme
    val (badgeContainer, badgeText) = when (entry.tone) {
        HistoryBadgeTone.RATING -> scheme.primaryContainer to scheme.onPrimaryContainer
        HistoryBadgeTone.ANSWERED -> scheme.secondaryContainer to scheme.onSecondaryContainer
        HistoryBadgeTone.WAITING -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        HistoryBadgeTone.MUTED -> scheme.surfaceContainerHighest to scheme.onSurfaceVariant
    }
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = scheme.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(entry.title, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (entry.answersSummary.isEmpty()) entry.timeLabel else "${entry.timeLabel} · ${entry.answersSummary}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Surface(shape = CircleShape, color = badgeContainer) {
                Text(entry.badge, style = MaterialTheme.typography.labelLargeEmphasized, color = badgeText, maxLines = 1, softWrap = false, modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp))
            }
        }
    }
}

/**
 * Message card shown when the history list has no rows. Picks the copy by cause: no history at all, no search matches while [isSearching], or nothing in the month named by [monthLabel].
 * The order of checks matters: [hasAnyHistory] false wins over the other two.
 */
@Composable
internal fun HistoryEmptyStateCard(hasAnyHistory: Boolean, isSearching: Boolean, monthLabel: String) {
    val scheme = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = scheme.surfaceContainerLow) {
        Text(
            text = when {
                !hasAnyHistory -> stringResource(R.string.checkpoint_history_empty)
                isSearching -> stringResource(R.string.checkpoint_history_search_empty)
                else -> stringResource(R.string.checkpoint_history_month_empty, monthLabel)
            },
            style = MaterialTheme.typography.bodyLarge,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(24.dp),
        )
    }
}

/**
 * Card summarizing one rating question's trend: checkpoint name, prompt, average text and a sparkline.
 * Summary text uses the overall average and best day (formatted in [locale]) when present, the average alone otherwise, and an empty-state string when there are no answers.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TrendCard(trend: QuestionTrend, locale: Locale) {
    val scheme = MaterialTheme.colorScheme
    val item = trend.trend
    val summary = when {
        item.overallAverage != null && item.highestDay != null ->
            stringResource(R.string.checkpoint_trend_average_best, item.overallAverage, DateTimeFormatter.ofPattern("EEE d", locale).format(item.highestDay))
        item.overallAverage != null -> stringResource(R.string.checkpoint_trend_average, item.overallAverage)
        else -> stringResource(R.string.checkpoint_trend_empty)
    }
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = scheme.surfaceContainerLow) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (trend.checkpointName.isNotBlank()) {
                Text(trend.checkpointName, style = MaterialTheme.typography.labelLarge, color = scheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(trend.prompt, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(summary, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            TrendSparkline(item.days, trend.scaleMax, scheme.primary, scheme.onSurfaceVariant)
        }
    }
}

/**
 * Canvas line chart of daily averages for [days], scaled so 1 is the bottom and [scaleMax] the top.
 * Consecutive answered days are joined by a line in [primary]. A day with no average but with skips or misses draws a dashed [muted] vertical marker and breaks the line.
 * Fixed 72dp height, full width; draws nothing when [days] is empty.
 */
@Composable
private fun TrendSparkline(
    days: List<studio.hypertext.curfew.checkpoint.TrendDay>,
    scaleMax: Int,
    primary: Color,
    muted: Color,
) {
    val max = scaleMax.toFloat().coerceAtLeast(1f)
    Canvas(Modifier.fillMaxWidth().height(72.dp).padding(top = 4.dp)) {
        if (days.isEmpty()) return@Canvas
        val step = if (days.size > 1) size.width / (days.size - 1) else size.width
        val padY = 8.dp.toPx()
        val usableHeight = (size.height - padY * 2).coerceAtLeast(1f)
        val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
        fun yFor(value: Double): Float {
            val ratio = ((value.toFloat() - 1f) / (max - 1f).coerceAtLeast(1f)).coerceIn(0f, 1f)
            return size.height - padY - usableHeight * ratio
        }
        var previous: Offset? = null
        days.forEachIndexed { idx, day ->
            val x = idx * step
            val avg = day.average
            if (avg == null) {
                if (day.skippedOrMissed > 0) {
                    drawLine(muted.copy(alpha = 0.35f), Offset(x, padY), Offset(x, size.height - padY), 2.dp.toPx(), pathEffect = dash)
                }
                previous = null
            } else {
                val pt = Offset(x, yFor(avg))
                previous?.let { drawLine(primary, it, pt, 3.dp.toPx()) }
                drawCircle(primary, 4.5.dp.toPx(), pt)
                previous = pt
            }
        }
    }
}

/**
 * Formats [month] as a full month name and year (for example "March 2026") in [locale].
 */
internal fun formatYearMonthLabel(month: YearMonth, locale: Locale): String =
    DateTimeFormatter.ofPattern("MMMM yyyy", locale).format(month)

/**
 * Formats [date] with the locale's medium date style (for example "Mar 4, 2026") in [locale].
 */
internal fun formatShortDate(date: LocalDate, locale: Locale): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(date)
