package studio.hypertext.curfew.ui.checkpoints

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.Locale
import studio.hypertext.curfew.R

/**
 * The History screen. The app shell supplies the title and Back. It scales to years of answers
 * with a month navigator, a jump dialog, a calendar of day outcomes, cross-year search, and a
 * day-grouped list; expanded windows put the calendar beside the list.
 */
@Composable
internal fun CheckpointHistoryScreen(
    state: CheckpointHistoryUiState,
    actions: CheckpointHistoryActions,
) {
    val locale = LocalConfiguration.current.locales[0]
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var showJumpPicker by rememberSaveable { mutableStateOf(false) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= 840.dp) {
            ExpandedHistoryPane(state, actions, locale, onOpenJumpPicker = { showJumpPicker = true }, onRequestClear = { confirmClear = true })
        } else {
            CompactHistoryPane(
                state = state,
                actions = actions,
                locale = locale,
                horizontalPadding = if (maxWidth >= 600.dp) 24.dp else 16.dp,
                onOpenJumpPicker = { showJumpPicker = true },
                onRequestClear = { confirmClear = true },
            )
        }
    }

    if (showJumpPicker) {
        MonthYearJumpDialog(
            currentMonth = state.filter.selectedMonth,
            yearRange = state.filter.availableYearRange,
            locale = locale,
            onDismiss = { showJumpPicker = false },
            onConfirm = { picked -> showJumpPicker = false; actions.onSelectMonth(picked) },
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.checkpoint_clear_dialog_title)) },
            text = { Text(stringResource(R.string.checkpoint_clear_dialog_body)) },
            confirmButton = {
                TextButton(onClick = { confirmClear = false; actions.onClear() }) {
                    Text(stringResource(R.string.checkpoint_dialog_clear), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.checkpoint_dialog_cancel)) } },
        )
    }
}

/** Search plus Export and Clear, which live here because the shell's top bar has no actions. */
@Composable
private fun HistoryToolbar(state: CheckpointHistoryUiState, actions: CheckpointHistoryActions, onRequestClear: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.weight(1f)) { HistorySearchField(state.filter.searchQuery, actions.onSearch) }
        IconButton(onClick = actions.onExport, enabled = state.summary.hasAnyHistory, modifier = Modifier.size(48.dp)) {
            Icon(painterResource(R.drawable.ic_share_24), contentDescription = stringResource(R.string.checkpoint_action_export_cd))
        }
        IconButton(onClick = onRequestClear, enabled = state.summary.hasAnyHistory, modifier = Modifier.size(48.dp)) {
            Icon(painterResource(R.drawable.ic_delete_24), contentDescription = stringResource(R.string.checkpoint_action_clear_cd))
        }
    }
}

/** Expanded layout: the calendar and trends on the left, search and the list on the right. */
@Composable
private fun ExpandedHistoryPane(
    state: CheckpointHistoryUiState,
    actions: CheckpointHistoryActions,
    locale: Locale,
    onOpenJumpPicker: () -> Unit,
    onRequestClear: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Column(
            modifier = Modifier.weight(0.45f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            PeriodActivityStage(
                filter = state.filter,
                summary = state.summary,
                showCalendar = state.filter.searchQuery.isBlank(),
                locale = locale,
                onPreviousMonth = actions.onPreviousMonth,
                onNextMonth = actions.onNextMonth,
                onOpenJumpPicker = onOpenJumpPicker,
                onSelectDate = actions.onSelectDate,
            )
            state.trends.forEach { TrendCard(it, locale) }
        }
        Column(modifier = Modifier.weight(0.55f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            HistoryToolbar(state, actions, onRequestClear)
            HistoryFiltersStrip(
                selectedDate = state.filter.selectedDate,
                searching = state.filter.searchQuery.isNotBlank(),
                checkpoints = state.filter.availableCheckpoints,
                selectedCheckpointId = state.filter.selectedCheckpointId,
                locale = locale,
                onClearDate = { actions.onSelectDate(null) },
                onSelectCheckpoint = actions.onSelectCheckpoint,
            )
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (state.dayGroups.isEmpty()) {
                    item(key = "empty") {
                        HistoryEmptyStateCard(state.summary.hasAnyHistory, state.filter.searchQuery.isNotBlank(), formatYearMonthLabel(state.filter.selectedMonth, locale))
                    }
                } else {
                    state.dayGroups.forEach { group ->
                        item(key = "hdr_${group.date}") { DayGroupHeader(group.date, locale) }
                        items(group.entries, key = { it.responseId }) { HistoryEntryRowCard(it) }
                    }
                }
            }
        }
    }
}

/** Phone and tablet-portrait layout: toolbar, filters, calendar, trends, then the day list. */
@Composable
private fun CompactHistoryPane(
    state: CheckpointHistoryUiState,
    actions: CheckpointHistoryActions,
    locale: Locale,
    horizontalPadding: Dp,
    onOpenJumpPicker: () -> Unit,
    onRequestClear: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = horizontalPadding, end = horizontalPadding, top = 4.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "search") { HistoryToolbar(state, actions, onRequestClear) }
        if (state.filter.availableCheckpoints.size > 1 || (state.filter.selectedDate != null && state.filter.searchQuery.isBlank())) {
            item(key = "filters") {
                HistoryFiltersStrip(
                    selectedDate = state.filter.selectedDate,
                    searching = state.filter.searchQuery.isNotBlank(),
                    checkpoints = state.filter.availableCheckpoints,
                    selectedCheckpointId = state.filter.selectedCheckpointId,
                    locale = locale,
                    onClearDate = { actions.onSelectDate(null) },
                    onSelectCheckpoint = actions.onSelectCheckpoint,
                )
            }
        }
        if (state.filter.searchQuery.isBlank()) {
            item(key = "period_stage") {
                PeriodActivityStage(
                    filter = state.filter,
                    summary = state.summary,
                    showCalendar = true,
                    locale = locale,
                    onPreviousMonth = actions.onPreviousMonth,
                    onNextMonth = actions.onNextMonth,
                    onOpenJumpPicker = onOpenJumpPicker,
                    onSelectDate = actions.onSelectDate,
                )
            }
            items(state.trends, key = { "trend_${it.checkpointId}_${it.questionId}" }) { TrendCard(it, locale) }
        }
        if (state.dayGroups.isEmpty()) {
            item(key = "empty") {
                HistoryEmptyStateCard(state.summary.hasAnyHistory, state.filter.searchQuery.isNotBlank(), formatYearMonthLabel(state.filter.selectedMonth, locale))
            }
        } else {
            state.dayGroups.forEach { group ->
                item(key = "hdr_${group.date}") { DayGroupHeader(group.date, locale) }
                items(group.entries, key = { it.responseId }) { HistoryEntryRowCard(it) }
            }
        }
    }
}
