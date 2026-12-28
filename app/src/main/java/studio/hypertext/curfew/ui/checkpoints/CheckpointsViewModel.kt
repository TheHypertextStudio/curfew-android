package studio.hypertext.curfew.ui.checkpoints

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.YearMonth
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.onDay
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.yearMonth
import studio.hypertext.curfew.R
import studio.hypertext.curfew.checkpoint.Answer
import studio.hypertext.curfew.checkpoint.CheckpointDefinition
import studio.hypertext.curfew.checkpoint.CheckpointDraft
import studio.hypertext.curfew.checkpoint.CheckpointHistory
import studio.hypertext.curfew.checkpoint.CheckpointQuestion
import studio.hypertext.curfew.checkpoint.CheckpointTrend
import studio.hypertext.curfew.checkpoint.DraftCodec
import studio.hypertext.curfew.checkpoint.DraftResult
import studio.hypertext.curfew.checkpoint.HistoryRecord
import studio.hypertext.curfew.checkpoint.ResponseStatus
import studio.hypertext.curfew.persistence.CheckpointRepository
import studio.hypertext.curfew.persistence.CurfewPreferences
import studio.hypertext.curfew.persistence.UnlockRepository
import studio.hypertext.curfew.platform.AndroidCheckpointAlarmGateway
import studio.hypertext.curfew.platform.CheckpointNotifier
import studio.hypertext.curfew.platform.CheckpointScheduling
import studio.hypertext.curfew.protocols.UnlockRecordV1
import studio.hypertext.curfew.sync.WakeSyncScheduler
import studio.hypertext.curfew.ui.checkpoints.HistoryEarlyEnds.endedAt
import javax.inject.Inject
import kotlin.time.Clock
import kotlin.uuid.Uuid

/** A rating question's per-day trend for the selected History month. */
internal data class QuestionTrend(
    val checkpointId: String,
    val checkpointName: String,
    val questionId: String,
    val prompt: String,
    val scaleMax: Int,
    val trend: CheckpointTrend,
)

/**
 * The ViewModel's complete state before locale formatting. [records] stay raw so the UI maps
 * them to rows once per change instead of this class depending on a Context's locale.
 */
internal data class CheckpointsModelState(
    val definitions: List<CheckpointDefinition> = emptyList(),
    val editor: CheckpointEditorUiState? = null,
    val filter: HistoryFilterState = HistoryFilterState(),
    val summary: HistoryMonthSummary = HistoryMonthSummary(),
    val trends: List<QuestionTrend> = emptyList(),
    val records: List<HistoryRecord> = emptyList(),
    val earlyEnds: List<UnlockRecordV1> = emptyList(),
)

/**
 * Owns checkpoint definitions, the open editor draft, and History filters for the whole
 * Checkpoints section. It lives at the app root because the overview, editor, and History
 * screens share it. The editor draft and filters are saved with the process so a restart
 * returns to the same screen contents.
 */
@HiltViewModel
internal class CheckpointsViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val repository: CheckpointRepository,
        private val preferences: CurfewPreferences,
        private val unlocks: UnlockRepository,
        private val savedState: SavedStateHandle,
    ) : ViewModel() {
        private val zone: TimeZone get() = TimeZoneContext.System.currentTimeZone()
        private val mutableState = MutableStateFlow(restoredState())

        /** The current state; collect it with lifecycle awareness. */
        val state: StateFlow<CheckpointsModelState> = mutableState.asStateFlow()

        init {
            refresh()
        }

        /** Reloads definitions and the current History view, for example after returning to the app. */
        fun refresh() {
            viewModelScope.launch {
                mutableState.update { it.copy(definitions = repository.definitions()) }
                loadHistory()
            }
        }

        /** Opens the editor on a new checkpoint with the starter question. */
        fun startNew() {
            setEditor(
                CheckpointEditorUiState(
                    draft =
                        CheckpointDraft.blank(
                            id = Uuid.random().toString(),
                            defaultName = context.getString(R.string.checkpoint_default_name),
                            starterPrompt = context.getString(R.string.checkpoint_default_prompt),
                            lowLabel = context.getString(R.string.checkpoint_default_low_label),
                            highLabel = context.getString(R.string.checkpoint_default_high_label),
                        ),
                    isNew = true,
                ),
            )
        }

        /** Opens the editor on an existing checkpoint. */
        fun edit(definition: CheckpointDefinition) {
            setEditor(CheckpointEditorUiState(draft = CheckpointDraft.from(definition), isNew = false))
        }

        /** Closes the editor and discards its draft. */
        fun closeEditor() = setEditor(null)

        /** Advances one editor step when the current step validates; otherwise shows its errors. */
        fun nextEditorStep() =
            updateEditor { current ->
                val stepErrors =
                    when (current.step) {
                        0 -> current.draft.validateQuestionsStep()
                        1 -> current.draft.validateScheduleStep()
                        else -> emptyList()
                    }
                if (stepErrors.isEmpty()) {
                    current.copy(step = (current.step + 1).coerceAtMost(MAX_EDITOR_STEP), errors = emptyList())
                } else {
                    current.copy(errors = stepErrors)
                }
            }

        /** Returns to the previous editor step without validating. */
        fun previousEditorStep() = updateEditor { it.copy(step = (it.step - 1).coerceAtLeast(0), errors = emptyList()) }

        /** Jumps to a step. A new checkpoint can only jump forward over steps that validate. */
        fun selectEditorStep(step: Int) =
            updateEditor { current ->
                val target = step.coerceIn(0, MAX_EDITOR_STEP)
                if (!current.isNew || target <= current.step) {
                    return@updateEditor current.copy(step = target, errors = emptyList())
                }
                val blocking =
                    buildList {
                        if (target >= 1) addAll(current.draft.validateQuestionsStep())
                        if (target >= 2) addAll(current.draft.validateScheduleStep())
                    }
                if (blocking.isEmpty()) {
                    current.copy(step = target, errors = emptyList())
                } else {
                    current
                        .copy(errors = blocking)
                }
            }

        /** Applies an edit to the draft. Clearing errors avoids complaining about a fixed field. */
        fun updateDraft(change: (CheckpointDraft) -> CheckpointDraft) =
            updateEditor { it.copy(draft = change(it.draft), errors = emptyList()) }

        /** Validates and saves the draft, reschedules alarms, and closes the editor on success. */
        fun save() {
            val current = mutableState.value.editor ?: return
            if (current.isSaving) return
            when (val result = current.draft.build()) {
                is DraftResult.Invalid -> {
                    updateEditor { it.copy(errors = result.errors) }
                }

                is DraftResult.Valid -> {
                    updateEditor { it.copy(isSaving = true, errors = emptyList()) }
                    viewModelScope.launch {
                        try {
                            repository.save(result.definition)
                            reschedule()
                            WakeSyncScheduler.accelerate(context)
                            mutableState.update { it.copy(definitions = repository.definitions()) }
                            setEditor(null)
                            loadHistory()
                        } finally {
                            updateEditor { it.copy(isSaving = false) }
                        }
                    }
                }
            }
        }

        /** Soft-deletes the checkpoint being edited and cancels its pending alarm. */
        fun deleteEditing() {
            val id =
                mutableState.value.editor
                    ?.draft
                    ?.id ?: return
            viewModelScope.launch {
                repository.delete(id)
                CheckpointNotifier.cancel(context, id)
                AndroidCheckpointAlarmGateway(context).cancel(id)
                WakeSyncScheduler.accelerate(context)
                mutableState.update { it.copy(definitions = repository.definitions()) }
                setEditor(null)
                loadHistory()
            }
        }

        /** Turns one checkpoint on or off and reschedules every alarm. */
        fun setEnabled(
            definition: CheckpointDefinition,
            enabled: Boolean,
        ) {
            viewModelScope.launch {
                repository.save(definition.copy(enabled = enabled))
                reschedule()
                WakeSyncScheduler.accelerate(context)
                mutableState.update { it.copy(definitions = repository.definitions()) }
            }
        }

        /** Shows [month], clamped to the current month, and drops a day filter from another month. */
        fun selectMonth(month: YearMonth) {
            val clamped = minOf(month, todayDate().yearMonth)
            updateFilter {
                it
                    .copy(
                        selectedMonth = clamped,
                        selectedDate = it.selectedDate?.takeIf { d -> d.yearMonth == clamped },
                    )
            }
        }

        /** Shows the month before the selected one. */
        fun previousMonth() =
            selectMonth(
                mutableState.value.filter.selectedMonth
                    .minus(1, DateTimeUnit.MONTH),
            )

        /** Shows the month after the selected one. */
        fun nextMonth() =
            selectMonth(
                mutableState.value.filter.selectedMonth
                    .plus(1, DateTimeUnit.MONTH),
            )

        /** Filters to one checkpoint; choosing the active one again clears the filter. */
        fun selectCheckpointFilter(checkpointId: String?) =
            updateFilter {
                it.copy(selectedCheckpointId = if (it.selectedCheckpointId == checkpointId) null else checkpointId)
            }

        /** Filters to one day; choosing the active day again clears the filter. */
        fun selectDateFilter(date: LocalDate?) =
            updateFilter { it.copy(selectedDate = if (it.selectedDate == date) null else date) }

        /** Searches answers across every year; a blank query returns to the month view. */
        fun updateSearchQuery(query: String) = updateFilter { it.copy(searchQuery = query) }

        /** Deletes every answer and skip on this device, keeping the checkpoint definitions. */
        fun clearHistory() {
            viewModelScope.launch {
                // Recorded first, so a sync that runs during the delete cannot bring entries back.
                preferences.recordCheckpointHistoryCleared(Clock.System.now().toEpochMilliseconds())
                repository.clearHistory()
                updateFilter { it.copy(selectedDate = null) }
            }
        }

        /** Builds the CSV for the share sheet from the complete history. */
        suspend fun exportAllCsv(): String = CheckpointHistory.csv(repository.allHistory())

        private fun updateEditor(change: (CheckpointEditorUiState) -> CheckpointEditorUiState) {
            mutableState.value.editor?.let { setEditor(change(it)) }
        }

        private fun setEditor(editor: CheckpointEditorUiState?) {
            mutableState.update { it.copy(editor = editor) }
            savedState[KEY_DRAFT] = editor?.draft?.let(DraftCodec::encode)
            savedState[KEY_DRAFT_NEW] = editor?.isNew ?: false
            savedState[KEY_EDITOR_STEP] = editor?.step ?: 0
        }

        private fun updateFilter(change: (HistoryFilterState) -> HistoryFilterState) {
            val next = change(mutableState.value.filter)
            mutableState.update { it.copy(filter = next) }
            savedState[KEY_HISTORY_MONTH] = next.selectedMonth.toString()
            savedState[KEY_HISTORY_CHECKPOINT] = next.selectedCheckpointId
            savedState[KEY_HISTORY_DATE] = next.selectedDate?.toString()
            savedState[KEY_HISTORY_QUERY] = next.searchQuery
            viewModelScope.launch { loadHistory() }
        }

        private suspend fun loadHistory() {
            val filter = mutableState.value.filter
            val definitions = repository.definitions()
            val currentYear = todayDate().year
            val earliest = repository.earliestResponseInstant()
            val earlyEnds = unlocks.all().map { it.record }
            val firstEntry = listOfNotNull(earliest, earlyEnds.minOfOrNull { it.endedAt() }).minOrNull()
            val yearRange =
                (firstEntry?.toLocalDateTime(zone)?.year ?: currentYear).coerceAtMost(currentYear)..currentYear
            val monthStart =
                filter.selectedMonth
                    .onDay(1)
                    .atStartOfDayIn(zone)
            val monthEnd =
                filter.selectedMonth
                    .plus(1, DateTimeUnit.MONTH)
                    .onDay(1)
                    .atStartOfDayIn(zone)
            val monthStored = repository.historyBetween(monthStart, monthEnd)
            val scoped =
                monthStored.filter {
                    filter.selectedCheckpointId == null || it.response.checkpointId == filter.selectedCheckpointId
                }
            val searching = filter.searchQuery.isNotBlank()
            val records =
                HistoryQueryEngine.filterRecords(
                    records = if (searching) repository.allHistory() else monthStored,
                    checkpointId = filter.selectedCheckpointId,
                    date = filter.selectedDate.takeUnless { searching },
                    query = filter.searchQuery,
                    zone = zone,
                )
            val checkpoints = availableCheckpoints(definitions, monthStored)
            mutableState.update {
                it.copy(
                    definitions = definitions,
                    filter = it.filter.copy(availableYearRange = yearRange, availableCheckpoints = checkpoints),
                    summary =
                        HistoryMonthSummary(
                            dayActivity =
                                HistoryQueryEngine.monthDayActivity(
                                    monthStored,
                                    filter.selectedMonth,
                                    filter.selectedCheckpointId,
                                    zone,
                                ),
                            answeredCount = scoped.count { r -> r.response.status == ResponseStatus.ANSWERED },
                            totalCount = scoped.size,
                            hasAnyHistory = earliest != null,
                        ),
                    trends = monthTrends(scoped, definitions, filter.selectedMonth),
                    records = records,
                    earlyEnds = matchingEarlyEnds(earlyEnds, filter),
                )
            }
        }

        /** The early ends that the current History filter shows. */
        private fun matchingEarlyEnds(
            earlyEnds: List<UnlockRecordV1>,
            filter: HistoryFilterState,
        ): List<UnlockRecordV1> =
            HistoryEarlyEnds.filter(
                records = earlyEnds,
                month = filter.selectedMonth,
                checkpointId = filter.selectedCheckpointId,
                date = filter.selectedDate,
                query = filter.searchQuery,
                zone = zone,
            )

        private fun availableCheckpoints(
            definitions: List<CheckpointDefinition>,
            monthStored: List<HistoryRecord>,
        ): List<Pair<String, String>> =
            buildMap {
                definitions.forEach { put(it.id, it.name) }
                monthStored.forEach {
                    putIfAbsent(
                        it.response.checkpointId,
                        it.response.checkpointName.ifBlank { context.getString(R.string.checkpoint_public_title) },
                    )
                }
            }.entries.map { it.key to it.value }.sortedBy { it.second.lowercase() }

        private fun monthTrends(
            scoped: List<HistoryRecord>,
            definitions: List<CheckpointDefinition>,
            month: YearMonth,
        ): List<QuestionTrend> {
            val byId = definitions.associateBy { it.id }
            val activeScale =
                definitions
                    .flatMap { def ->
                        def.questions.filterIsInstance<CheckpointQuestion.Rating>().map {
                            (def.id to it.id) to it.scaleMax
                        }
                    }.toMap()
            val keys =
                scoped
                    .flatMap { record ->
                        record.response.answers
                            .filterValues { it is Answer.Rating }
                            .keys
                            .map { record.response.checkpointId to it }
                    }.distinct()
            val today = todayDate()
            val isCurrentMonth = month == today.yearMonth
            val anchor = if (isCurrentMonth) today else month.lastDay
            val days = if (isCurrentMonth) today.day.coerceAtLeast(MIN_TREND_DAYS) else month.numberOfDays
            val responses = scoped.map { it.response }
            return keys.map { key ->
                val (checkpointId, questionId) = key
                val matching = scoped.filter { it.response.checkpointId == checkpointId }
                QuestionTrend(
                    checkpointId = checkpointId,
                    checkpointName =
                        matching.firstNotNullOfOrNull { it.response.checkpointName.takeIf(String::isNotBlank) }
                            ?: byId[checkpointId]?.name.orEmpty(),
                    questionId = questionId,
                    prompt = matching.firstNotNullOfOrNull { it.prompts[questionId] } ?: questionId,
                    scaleMax =
                        matching.firstNotNullOfOrNull { it.scaleMax[questionId] } ?: activeScale[key] ?: DEFAULT_SCALE,
                    trend = CheckpointHistory.trend(responses, questionId, days, anchor, zone, checkpointId),
                )
            }
        }

        private fun todayDate(): LocalDate =
            Clock.System
                .now()
                .toLocalDateTime(zone)
                .date

        private fun restoredState(): CheckpointsModelState {
            val editor =
                savedState.get<ArrayList<String>>(KEY_DRAFT)?.let(DraftCodec::decode)?.let { draft ->
                    CheckpointEditorUiState(
                        draft = draft,
                        isNew = savedState.get<Boolean>(KEY_DRAFT_NEW) ?: false,
                        step = (savedState.get<Int>(KEY_EDITOR_STEP) ?: 0).coerceIn(0, MAX_EDITOR_STEP),
                    )
                }
            val month =
                savedState.get<String>(KEY_HISTORY_MONTH)?.let {
                    runCatching { YearMonth.parse(it) }.getOrNull()
                }
            return CheckpointsModelState(
                editor = editor,
                filter =
                    HistoryFilterState(
                        selectedMonth = month ?: todayDate().yearMonth,
                        selectedCheckpointId = savedState.get<String>(KEY_HISTORY_CHECKPOINT),
                        selectedDate =
                            savedState.get<String>(KEY_HISTORY_DATE)?.let {
                                runCatching { LocalDate.parse(it) }.getOrNull()
                            },
                        searchQuery = savedState.get<String>(KEY_HISTORY_QUERY).orEmpty(),
                    ),
            )
        }

        private suspend fun reschedule() {
            CheckpointScheduling.rescheduleAll(
                context,
                knownIds =
                    mutableState.value.definitions
                        .map { it.id }
                        .toSet(),
            )
        }

        private companion object {
            const val MAX_EDITOR_STEP = 2
            const val MIN_TREND_DAYS = 7
            const val DEFAULT_SCALE = 5
            const val KEY_DRAFT = "checkpoints_draft"
            const val KEY_DRAFT_NEW = "checkpoints_draft_new"
            const val KEY_EDITOR_STEP = "checkpoints_editor_step"
            const val KEY_HISTORY_MONTH = "checkpoints_history_month"
            const val KEY_HISTORY_CHECKPOINT = "checkpoints_history_checkpoint"
            const val KEY_HISTORY_DATE = "checkpoints_history_date"
            const val KEY_HISTORY_QUERY = "checkpoints_history_query"
        }
    }
