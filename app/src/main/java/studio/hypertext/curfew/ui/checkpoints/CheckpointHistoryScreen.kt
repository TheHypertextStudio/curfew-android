package studio.hypertext.curfew.ui.checkpoints

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import studio.hypertext.curfew.R
import studio.hypertext.curfew.ui.CurfewSpacing
import studio.hypertext.curfew.ui.CurfewSupportingPaneLayout
import studio.hypertext.curfew.ui.LocalCurfewContentStartPadding
import studio.hypertext.curfew.ui.safeBottomInsetPadding
import kotlin.coroutines.cancellation.CancellationException

/**
 * The History screen. Owns a standard Material 3 [TopAppBar] with inline search in the title slot
 * plus Export and Clear actions, so search never consumes an extra row below the app bar. Composes
 * [CurfewSupportingPaneLayout] on expanded widths (scrollable filter chips and day-grouped entries
 * in the primary sheet; compact month calendar and trends in the supporting pane).
 */
@Composable
internal fun CheckpointHistoryScreen(
    state: CheckpointHistoryUiState,
    actions: CheckpointHistoryActions,
) {
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var showJumpPicker by rememberSaveable { mutableStateOf(false) }
    var searchOpen by rememberSaveable { mutableStateOf(state.filter.searchQuery.isNotEmpty()) }
    var searchBackProgress by remember { mutableFloatStateOf(0f) }
    var searchBackEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }

    val closeSearch = {
        searchOpen = false
        if (state.filter.searchQuery.isNotEmpty()) actions.onSearch("")
    }

    PredictiveBackHandler(enabled = searchOpen) { progress ->
        try {
            progress.collect { event ->
                searchBackEdge = event.swipeEdge
                searchBackProgress = event.progress
            }
            closeSearch()
        } catch (_: CancellationException) {
            searchBackProgress = 0f
        } finally {
            searchBackProgress = 0f
        }
    }

    Column(Modifier.fillMaxSize()) {
        HistoryTopBar(
            searchOpen = searchOpen,
            query = state.filter.searchQuery,
            hasHistory = state.summary.hasAnyHistory,
            searchBackProgress = searchBackProgress,
            searchBackEdge = searchBackEdge,
            onBack = { if (searchOpen) closeSearch() else actions.onBack() },
            onOpenSearch = { searchOpen = true },
            onQueryChange = actions.onSearch,
            onExport = actions.onExport,
            onRequestClear = { confirmClear = true },
        )
        CurfewSupportingPaneLayout(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            compactContent = {
                CompactHistoryPane(
                    state = state,
                    actions = actions,
                    onOpenJumpPicker = { showJumpPicker = true },
                )
            },
            primaryPane = {
                Column(
                    modifier =
                        Modifier.fillMaxSize().padding(
                            start = CurfewSpacing.ScreenMargin,
                            end = CurfewSpacing.ScreenMargin,
                            top = CurfewSpacing.Compact,
                        ),
                    verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
                ) {
                    HistoryFiltersStrip(
                        selectedDate = state.filter.selectedDate,
                        searching = state.filter.searchQuery.isNotBlank(),
                        checkpoints = state.filter.availableCheckpoints,
                        selectedCheckpointId = state.filter.selectedCheckpointId,
                        onClearDate = { actions.onSelectDate(null) },
                        onSelectCheckpoint = actions.onSelectCheckpoint,
                    )
                    HistoryEntriesList(
                        state = state,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                }
            },
            supportingPane = {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .safeBottomInsetPadding()
                            .padding(bottom = CurfewSpacing.SheetPadding),
                    verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
                ) {
                    PeriodActivityStage(
                        filter = state.filter,
                        summary = state.summary,
                        showCalendar = state.filter.searchQuery.isBlank(),
                        onPreviousMonth = actions.onPreviousMonth,
                        onNextMonth = actions.onNextMonth,
                        onOpenJumpPicker = { showJumpPicker = true },
                        onSelectDate = actions.onSelectDate,
                    )
                    state.trends.forEach { TrendCard(it) }
                }
            },
        )
    }

    if (showJumpPicker) {
        MonthYearJumpDialog(
            currentMonth = state.filter.selectedMonth,
            yearRange = state.filter.availableYearRange,
            onDismiss = { showJumpPicker = false },
            onConfirm = { picked ->
                showJumpPicker = false
                actions.onSelectMonth(picked)
            },
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.checkpoint_clear_dialog_title)) },
            text = { Text(stringResource(R.string.checkpoint_clear_dialog_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    actions.onClear()
                }) {
                    Text(stringResource(R.string.checkpoint_dialog_clear), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text(stringResource(R.string.checkpoint_dialog_cancel))
                }
            },
        )
    }
}

/** Scrollable day-grouped History entries or empty-state card used in the supporting pane. */
@Composable
private fun HistoryEntriesList(
    state: CheckpointHistoryUiState,
    modifier: Modifier = Modifier,
) {
    val bottomInset =
        WindowInsets.safeDrawing
            .only(WindowInsetsSides.Bottom)
            .asPaddingValues()
            .calculateBottomPadding()
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(bottom = CurfewSpacing.SectionPadding + bottomInset),
        verticalArrangement = Arrangement.spacedBy(CurfewSpacing.ListRowGap),
    ) {
        if (state.dayGroups.isEmpty()) {
            item(key = "empty") {
                HistoryEmptyStateCard(
                    hasAnyHistory = state.summary.hasAnyHistory,
                    isSearching = state.filter.searchQuery.isNotBlank(),
                    monthLabel = formatYearMonthLabel(state.filter.selectedMonth),
                )
            }
        } else {
            state.dayGroups.forEach { group ->
                item(key = "header-${group.date}") { DayGroupHeader(group.date) }
                items(group.entries, key = { it.responseId }) { entry ->
                    Box(Modifier.animateItem()) { HistoryEntryRowCard(entry) }
                }
            }
        }
    }
}

/** Single-column layout for compact and medium windows. */
@Composable
private fun CompactHistoryPane(
    state: CheckpointHistoryUiState,
    actions: CheckpointHistoryActions,
    onOpenJumpPicker: () -> Unit,
) {
    val bottomInset =
        WindowInsets.safeDrawing
            .only(WindowInsetsSides.Bottom)
            .asPaddingValues()
            .calculateBottomPadding()
    val startPad = LocalCurfewContentStartPadding.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                start = startPad,
                end = CurfewSpacing.ScreenMargin,
                top = CurfewSpacing.Tight,
                bottom = CurfewSpacing.ListBottomBreath + bottomInset,
            ),
        verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
    ) {
        item(key = "filters") {
            HistoryFiltersStrip(
                selectedDate = state.filter.selectedDate,
                searching = state.filter.searchQuery.isNotBlank(),
                checkpoints = state.filter.availableCheckpoints,
                selectedCheckpointId = state.filter.selectedCheckpointId,
                onClearDate = { actions.onSelectDate(null) },
                onSelectCheckpoint = actions.onSelectCheckpoint,
            )
        }
        item(key = "period") {
            PeriodActivityStage(
                filter = state.filter,
                summary = state.summary,
                showCalendar = state.filter.searchQuery.isBlank(),
                onPreviousMonth = actions.onPreviousMonth,
                onNextMonth = actions.onNextMonth,
                onOpenJumpPicker = onOpenJumpPicker,
                onSelectDate = actions.onSelectDate,
            )
        }
        if (state.trends.isNotEmpty() && state.filter.searchQuery.isBlank()) {
            items(state.trends, key = { "trend-${it.checkpointId}-${it.questionId}" }) { trend -> TrendCard(trend) }
        }
        if (state.dayGroups.isEmpty()) {
            item(key = "empty") {
                HistoryEmptyStateCard(
                    hasAnyHistory = state.summary.hasAnyHistory,
                    isSearching = state.filter.searchQuery.isNotBlank(),
                    monthLabel = formatYearMonthLabel(state.filter.selectedMonth),
                )
            }
        } else {
            state.dayGroups.forEach { group ->
                item(key = "header-${group.date}") { DayGroupHeader(group.date) }
                items(group.entries, key = { it.responseId }) { entry ->
                    Box(Modifier.animateItem()) { HistoryEntryRowCard(entry) }
                }
            }
        }
    }
}
