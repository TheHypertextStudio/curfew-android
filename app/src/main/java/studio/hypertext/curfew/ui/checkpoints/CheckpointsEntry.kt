package studio.hypertext.curfew.ui.checkpoints

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import studio.hypertext.curfew.alarm.AlarmSetupUiState
import studio.hypertext.curfew.platform.rememberCheckpointHistorySharer
import studio.hypertext.curfew.readiness.ReadinessAction
import studio.hypertext.curfew.readiness.ReadinessDisclosure
import studio.hypertext.curfew.ui.AlarmSetupJourney
import studio.hypertext.curfew.ui.CurfewDestination
import studio.hypertext.curfew.ui.checkpoints.HistoryEarlyEnds.endedAt
import studio.hypertext.curfew.ui.formatTimeFor
import studio.hypertext.curfew.ui.rememberAppLocale
import studio.hypertext.curfew.ui.rememberUse24HourFormat

/**
 * Connects the shared [CheckpointsViewModel] to the Checkpoints overview NavEntry. Opening the
 * editor or History pushes their destinations on the app's back stack.
 */
@Composable
internal fun CheckpointsEntry(
    journey: AlarmSetupJourney,
    alarmState: StateFlow<AlarmSetupUiState>,
    model: CheckpointsViewModel,
) {
    val alarm by alarmState.collectAsStateWithLifecycle()
    val state by model.state.collectAsStateWithLifecycle()
    // An editor abandoned with the top bar's Back leaves its draft behind; drop it on return.
    LaunchedEffect(Unit) { model.closeEditor() }
    val overview =
        CheckpointsOverviewUiState(
            definitions = state.definitions,
            alertSetupNeeded = alarm.readiness.blocksCheckpoints(),
        )
    CheckpointsOverviewScreen(
        state = overview,
        actions =
            CheckpointsOverviewActions(
                onNew = {
                    model.startNew()
                    journey.navigate(CurfewDestination.CheckpointEditor)
                },
                onEdit = { definition ->
                    model.edit(definition)
                    journey.navigate(CurfewDestination.CheckpointEditor)
                },
                onToggle = model::setEnabled,
                onOpenHistory = { journey.navigate(CurfewDestination.CheckpointHistory) },
                onOpenAlertSetup = {
                    journey.setupMode = false
                    journey.navigate(CurfewDestination.Readiness)
                },
            ),
    )
}

/**
 * Connects the editor to the shared model. It leaves the editor destination as soon as the
 * model closes the draft, which happens after a save or delete.
 */
@Composable
internal fun CheckpointEditorEntry(
    journey: AlarmSetupJourney,
    model: CheckpointsViewModel,
) {
    val state by model.state.collectAsStateWithLifecycle()
    val editor = state.editor
    LaunchedEffect(editor == null) {
        if (editor == null) journey.navigation.popBack()
    }
    if (editor == null) return
    CheckpointEditorScreen(
        state = editor,
        actions =
            CheckpointEditorActions(
                onClose = { journey.navigation.popBack() },
                onNextStep = model::nextEditorStep,
                onPreviousStep = model::previousEditorStep,
                onSelectStep = model::selectEditorStep,
                onChange = model::updateDraft,
                onSave = model::save,
                onDelete = model::deleteEditing,
            ),
    )
}

/**
 * Connects History to the shared model and formats stored records for the person's locale.
 * Work blocks ended early sit among the same day's checkpoints, newest first.
 */
@Composable
internal fun CheckpointHistoryEntry(
    journey: AlarmSetupJourney,
    model: CheckpointsViewModel,
) {
    val state by model.state.collectAsStateWithLifecycle()
    val use24Hour = rememberUse24HourFormat()
    val locale = rememberAppLocale()
    val resources = LocalResources.current
    val shareHistory = rememberCheckpointHistorySharer()
    val scope = rememberCoroutineScope()
    val dayGroups =
        remember(state.records, state.earlyEnds, use24Hour, locale, resources) {
            val answered =
                state.records.map { record ->
                    record.response.firedAt.toEpochMilliseconds() to
                        toHistoryEntry(record, use24Hour, locale) { id, args ->
                            if (args.isEmpty()) resources.getString(id) else resources.getString(id, *args)
                        }
                }
            val endedEarly =
                state.earlyEnds.map { record ->
                    record.endedAt().toEpochMilliseconds() to
                        HistoryEarlyEnds.toEntry(
                            record = record,
                            formatTime = { formatTimeFor(it, use24Hour, locale) },
                            resolveString = { resources.getString(it) },
                        )
                }
            HistoryQueryEngine.groupByDay((answered + endedEarly).sortedByDescending { it.first }.map { it.second })
        }
    CheckpointHistoryScreen(
        state =
            CheckpointHistoryUiState(
                filter = state.filter,
                summary = state.summary,
                trends = state.trends,
                dayGroups = dayGroups,
            ),
        actions =
            CheckpointHistoryActions(
                onBack = { journey.navigation.popBack() },
                onPreviousMonth = model::previousMonth,
                onNextMonth = model::nextMonth,
                onSelectMonth = model::selectMonth,
                onSelectCheckpoint = model::selectCheckpointFilter,
                onSelectDate = model::selectDateFilter,
                onSearch = model::updateSearchQuery,
                onExport = { scope.launch { shareHistory(model.exportAllCsv()) } },
                onClear = model::clearHistory,
            ),
    )
}

/**
 * Whether a missing permission would stop checkpoints from arriving on time. Full-screen
 * access is optional (the same prompt arrives as a heads-up notification) but still worth
 * pointing out.
 */
private fun studio.hypertext.curfew.readiness.AlarmReadiness.blocksCheckpoints(): Boolean =
    ReadinessAction.GRANT_NOTIFICATIONS in requiredActions ||
        ReadinessAction.GRANT_EXACT_ALARM_ACCESS in requiredActions ||
        ReadinessDisclosure.FULL_SCREEN_FALLBACK in disclosures
