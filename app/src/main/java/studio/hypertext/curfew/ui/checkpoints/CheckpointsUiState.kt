package studio.hypertext.curfew.ui.checkpoints

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.YearMonth
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.yearMonth
import studio.hypertext.curfew.checkpoint.CheckpointDefinition
import studio.hypertext.curfew.checkpoint.CheckpointDraft
import studio.hypertext.curfew.checkpoint.DraftError
import kotlin.time.Clock

/**
 * What the Checkpoints overview shows: the saved definitions and whether checkpoint alerts
 * are blocked by a missing permission. The alarm journey owns the permissions themselves.
 */
internal data class CheckpointsOverviewUiState(
    val definitions: List<CheckpointDefinition> = emptyList(),
    val alertSetupNeeded: Boolean = false,
)

/**
 * The working copy of one checkpoint while its editor is open. A null editor in
 * [CheckpointsUiState] means the editor is closed.
 */
internal data class CheckpointEditorUiState(
    val draft: CheckpointDraft,
    val isNew: Boolean,
    val step: Int = 0,
    val errors: List<DraftError> = emptyList(),
    val isSaving: Boolean = false,
)

/**
 * The History filters the person chose. They are saved with the ViewModel's state so a
 * rotation or process restart returns to the same month, checkpoint, day, and search.
 */
internal data class HistoryFilterState(
    val selectedMonth: YearMonth =
        Clock.System
            .now()
            .toLocalDateTime(TimeZoneContext.System.currentTimeZone())
            .date.yearMonth,
    val availableYearRange: IntRange =
        Clock.System
            .now()
            .toLocalDateTime(TimeZoneContext.System.currentTimeZone())
            .year
            .let { it..it },
    val availableCheckpoints: List<Pair<String, String>> = emptyList(),
    val selectedCheckpointId: String? = null,
    val selectedDate: LocalDate? = null,
    val searchQuery: String = "",
)

/** Counts and per-day outcomes for the selected History month. */
internal data class HistoryMonthSummary(
    val dayActivity: Map<LocalDate, DayActivity> = emptyMap(),
    val answeredCount: Int = 0,
    val totalCount: Int = 0,
    val hasAnyHistory: Boolean = false,
)

/** Everything the History screen renders, grouped by what changes it. */
internal data class CheckpointHistoryUiState(
    val filter: HistoryFilterState = HistoryFilterState(),
    val summary: HistoryMonthSummary = HistoryMonthSummary(),
    val trends: List<QuestionTrend> = emptyList(),
    val dayGroups: List<HistoryDayGroup> = emptyList(),
)

/** The three Checkpoints screens' state. Each screen takes only its own part. */
internal data class CheckpointsUiState(
    val overview: CheckpointsOverviewUiState = CheckpointsOverviewUiState(),
    val editor: CheckpointEditorUiState? = null,
    val history: CheckpointHistoryUiState = CheckpointHistoryUiState(),
)

/** Events the overview can send to its owner. */
internal data class CheckpointsOverviewActions(
    val onNew: () -> Unit = {},
    val onEdit: (CheckpointDefinition) -> Unit = {},
    val onToggle: (CheckpointDefinition, Boolean) -> Unit = { _, _ -> },
    val onOpenHistory: () -> Unit = {},
    val onOpenAlertSetup: () -> Unit = {},
)

/** Events the editor can send to its owner. */
internal data class CheckpointEditorActions(
    val onClose: () -> Unit = {},
    val onNextStep: () -> Unit = {},
    val onPreviousStep: () -> Unit = {},
    val onSelectStep: (Int) -> Unit = {},
    val onChange: ((CheckpointDraft) -> CheckpointDraft) -> Unit = {},
    val onSave: () -> Unit = {},
    val onDelete: () -> Unit = {},
)

/** Events History can send to its owner. */
internal data class CheckpointHistoryActions(
    val onBack: () -> Unit = {},
    val onPreviousMonth: () -> Unit = {},
    val onNextMonth: () -> Unit = {},
    val onSelectMonth: (YearMonth) -> Unit = {},
    val onSelectCheckpoint: (String?) -> Unit = {},
    val onSelectDate: (LocalDate?) -> Unit = {},
    val onSearch: (String) -> Unit = {},
    val onExport: () -> Unit = {},
    val onClear: () -> Unit = {},
)
