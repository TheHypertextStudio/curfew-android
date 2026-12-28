package studio.hypertext.curfew.ui.checkpoints

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import studio.hypertext.curfew.R
import studio.hypertext.curfew.checkpoint.CheckpointDraft
import studio.hypertext.curfew.checkpoint.CheckpointSchedule
import studio.hypertext.curfew.checkpoint.ScheduleKind
import studio.hypertext.curfew.ui.CurfewBreakpoints
import studio.hypertext.curfew.ui.CurfewPaneRatios
import studio.hypertext.curfew.ui.CurfewSpacing
import studio.hypertext.curfew.ui.curfewSpatialSpec
import studio.hypertext.curfew.ui.describeCue
import studio.hypertext.curfew.ui.describeHeroSchedule
import studio.hypertext.curfew.ui.describeWeekdays
import studio.hypertext.curfew.ui.predictiveBackSurface
import studio.hypertext.curfew.ui.safeBottomInsetPadding
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.minutes

/** Subtle surface elevation separating the slim single-action footer from scrolled editor cards. */
private val CompactActionBarTonalElevation = 2.dp

/** Width above which the Checkpoint editor pairs the accordion form beside a persistent live preview. */
private val EditorWidePreviewMinWidth = 780.dp

/** The same limit for a tablet or an unfolded screen, which is tall enough for two narrower columns. */
private val EditorRoomyPreviewMinWidth = 700.dp

/** Ratio allocated to the accordion form column when paired beside [CheckpointPromptPreviewStage]. */
private const val EDITOR_ACCORDION_PANE_WEIGHT = 0.56f

/** Ratio allocated to the persistent live preview pane on wide windows. */
private const val EDITOR_PREVIEW_PANE_WEIGHT = 0.44f

/** Which time field the time picker dialog is editing. */
internal enum class TimePickTarget { FIXED, WINDOW_START, WINDOW_END, INTERVAL_FROM, INTERVAL_UNTIL }

/**
 * Checkpoint creation and editing surface built from three collapsible vertical sections
 * (`Questions`, `Schedule`, `Alert style`), a top-bar Back and Delete header, a slim primary
 * action footer, and a side-by-side live prompt preview on wide screens (`>= 780.dp`).
 */
@Composable
internal fun CheckpointEditorScreen(
    state: CheckpointEditorUiState,
    actions: CheckpointEditorActions,
) {
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var editingQuestionIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var timeTarget by rememberSaveable { mutableStateOf<TimePickTarget?>(null) }
    var expandedStep by rememberSaveable(state.step) { mutableStateOf<Int?>(state.step) }
    var backProgress by remember { mutableFloatStateOf(0f) }
    var backSwipeEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }

    PredictiveBackHandler(enabled = state.step > 0) { progress ->
        try {
            progress.collect { event ->
                backSwipeEdge = event.swipeEdge
                backProgress = event.progress
            }
            actions.onPreviousStep()
        } catch (_: CancellationException) {
            backProgress = 0f
        } finally {
            backProgress = 0f
        }
    }

    val roomy = isRoomyEditorWindow()
    val spatialDp = curfewSpatialSpec<androidx.compose.ui.unit.Dp>()

    Column(Modifier.fillMaxSize()) {
        EditorTopBar(
            isNew = state.isNew,
            onBack = actions.onClose,
            onRequestDelete = { confirmDelete = true },
        )
        BoxWithConstraints(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .predictiveBackSurface(backProgress, backSwipeEdge),
        ) {
            val isWide = maxWidth >= if (roomy) EditorRoomyPreviewMinWidth else EditorWidePreviewMinWidth
            val horizontalPad by animateDpAsState(
                targetValue =
                    if (maxWidth <
                        CurfewBreakpoints.MediumWindow
                    ) {
                        CurfewSpacing.ScreenMargin
                    } else {
                        CurfewSpacing.Comfortable
                    },
                animationSpec = spatialDp,
                label = "editor_pad_x",
            )
            if (isWide) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .padding(horizontal = horizontalPad, vertical = CurfewSpacing.Tight),
                    horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Comfortable),
                ) {
                    Column(
                        modifier =
                            Modifier
                                .weight(EDITOR_ACCORDION_PANE_WEIGHT)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
                    ) {
                        EditorAccordionSections(
                            state = state,
                            expandedStep = expandedStep,
                            actions = actions,
                            includeCompactPreview = false,
                            onToggleStep = { target ->
                                if (expandedStep == target) {
                                    expandedStep = null
                                } else {
                                    expandedStep = target
                                    actions.onSelectStep(target)
                                }
                            },
                            onEditQuestion = { editingQuestionIndex = it },
                            onPickTime = { timeTarget = it },
                        )
                    }
                    Column(
                        modifier =
                            Modifier
                                .weight(EDITOR_PREVIEW_PANE_WEIGHT)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                    ) {
                        CheckpointPromptPreviewStage(draft = state.draft)
                    }
                }
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    Column(
                        modifier =
                            Modifier
                                .widthIn(max = CurfewPaneRatios.MaxTaskColumnWidth)
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = horizontalPad, vertical = CurfewSpacing.Tight),
                        verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
                    ) {
                        EditorAccordionSections(
                            state = state,
                            expandedStep = expandedStep,
                            actions = actions,
                            includeCompactPreview = true,
                            onToggleStep = { target ->
                                if (expandedStep == target) {
                                    expandedStep = null
                                } else {
                                    expandedStep = target
                                    actions.onSelectStep(target)
                                }
                            },
                            onEditQuestion = { editingQuestionIndex = it },
                            onPickTime = { timeTarget = it },
                        )
                        Spacer(Modifier.height(CurfewSpacing.Tight))
                    }
                }
            }
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = CompactActionBarTonalElevation,
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(
                    contentAlignment = if (roomy) Alignment.CenterEnd else Alignment.Center,
                    modifier =
                        Modifier
                            .widthIn(max = if (roomy) Dp.Unspecified else CurfewPaneRatios.MaxTaskColumnWidth)
                            .fillMaxWidth()
                            .safeBottomInsetPadding()
                            .imePadding()
                            .padding(
                                horizontal = if (roomy) CurfewSpacing.Comfortable else CurfewSpacing.ScreenMargin,
                                vertical = CurfewSpacing.Compact,
                            ),
                ) {
                    EditorActionButtons(state, actions)
                }
            }
        }
    }

    EditorOverlays(
        state = state,
        editingQuestionIndex = editingQuestionIndex,
        timeTarget = timeTarget,
        confirmDelete = confirmDelete,
        onChange = actions.onChange,
        onDismissQuestion = { editingQuestionIndex = null },
        onDismissTime = { timeTarget = null },
        onDismissDelete = { confirmDelete = false },
        onConfirmDelete = {
            confirmDelete = false
            actions.onDelete()
        },
    )
}

/** Validation banner followed by the three vertically collapsing/expanding editor sections. */
@Composable
private fun EditorAccordionSections(
    state: CheckpointEditorUiState,
    expandedStep: Int?,
    actions: CheckpointEditorActions,
    includeCompactPreview: Boolean,
    onToggleStep: (Int) -> Unit,
    onEditQuestion: (Int) -> Unit,
    onPickTime: (TimePickTarget) -> Unit,
) {
    val draft = state.draft
    val separator = stringResource(R.string.checkpoint_detail_separator)
    val questionCount =
        pluralStringResource(R.plurals.checkpoint_question_count, draft.questions.size, draft.questions.size)
    val questionsSummary =
        listOfNotNull(draft.name.trim().takeIf { it.isNotEmpty() }, questionCount).joinToString(separator)
    val scheduleSummary =
        "${describeHeroSchedule(draft.buildSchedulePreview())}$separator${describeWeekdays(draft.weekdays)}"
    val alertSummary = describeCue(draft.cue)

    EditorErrorsBanner(state.errors)
    EditorAccordionSection(
        stepIndex = 0,
        title = stringResource(R.string.checkpoint_step_questions_title),
        summary = questionsSummary,
        expanded = expandedStep == 0,
        completed = state.step > 0 || !state.isNew,
        onToggle = { onToggleStep(0) },
    ) {
        EditorStepBody(0, state, includeCompactPreview, actions.onChange, onEditQuestion, onPickTime)
    }
    EditorAccordionSection(
        stepIndex = 1,
        title = stringResource(R.string.checkpoint_step_schedule_title),
        summary = scheduleSummary,
        expanded = expandedStep == 1,
        completed = state.step > 1 || !state.isNew,
        onToggle = { onToggleStep(1) },
    ) {
        EditorStepBody(1, state, includeCompactPreview, actions.onChange, onEditQuestion, onPickTime)
    }
    EditorAccordionSection(
        stepIndex = 2,
        title = stringResource(R.string.checkpoint_step_alert_title),
        summary = alertSummary,
        expanded = expandedStep != null && expandedStep >= 2,
        completed = !state.isNew && state.step < 2,
        onToggle = { onToggleStep(2) },
    ) {
        EditorStepBody(2, state, includeCompactPreview, actions.onChange, onEditQuestion, onPickTime)
    }
}

/** Builds a lightweight preview schedule from draft fields for collapsed header summaries. */
private fun CheckpointDraft.buildSchedulePreview(): CheckpointSchedule =
    when (kind) {
        ScheduleKind.FIXED -> {
            CheckpointSchedule.Fixed(fixedTime)
        }

        ScheduleKind.WINDOW -> {
            CheckpointSchedule.Window(windowStart, windowEnd)
        }

        ScheduleKind.INTERVAL -> {
            CheckpointSchedule
                .Interval(intervalFrom, intervalUntil, (everyMinutes.toLong()).minutes)
        }
    }

/** Modal question sheet, time picker dialog, and delete confirmation dialog hosted by the editor. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorOverlays(
    state: CheckpointEditorUiState,
    editingQuestionIndex: Int?,
    timeTarget: TimePickTarget?,
    confirmDelete: Boolean,
    onChange: ((CheckpointDraft) -> CheckpointDraft) -> Unit,
    onDismissQuestion: () -> Unit,
    onDismissTime: () -> Unit,
    onDismissDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
) {
    editingQuestionIndex?.let { index ->
        state.draft.questions.getOrNull(index)?.let { question ->
            QuestionEditorSheet(
                index = index,
                question = question,
                canDelete = state.draft.questions.size > 1,
                onChange = { updated ->
                    onChange { cur ->
                        cur.copy(questions = cur.questions.mapIndexed { i, q -> if (i == index) updated else q })
                    }
                },
                onDelete = {
                    onChange { cur -> cur.copy(questions = cur.questions.filterIndexed { i, _ -> i != index }) }
                    onDismissQuestion()
                },
                onDismiss = onDismissQuestion,
            )
        }
    }

    timeTarget?.let { target ->
        val initial =
            when (target) {
                TimePickTarget.FIXED -> state.draft.fixedTime
                TimePickTarget.WINDOW_START -> state.draft.windowStart
                TimePickTarget.WINDOW_END -> state.draft.windowEnd
                TimePickTarget.INTERVAL_FROM -> state.draft.intervalFrom
                TimePickTarget.INTERVAL_UNTIL -> state.draft.intervalUntil
            }
        TimePickerDialogModal(
            initialTime = initial,
            onDismiss = onDismissTime,
            onConfirm = { picked ->
                onChange { cur ->
                    when (target) {
                        TimePickTarget.FIXED -> cur.copy(fixedTime = picked)
                        TimePickTarget.WINDOW_START -> cur.copy(windowStart = picked)
                        TimePickTarget.WINDOW_END -> cur.copy(windowEnd = picked)
                        TimePickTarget.INTERVAL_FROM -> cur.copy(intervalFrom = picked)
                        TimePickTarget.INTERVAL_UNTIL -> cur.copy(intervalUntil = picked)
                    }
                }
                onDismissTime()
            },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = onDismissDelete,
            title = { Text(stringResource(R.string.checkpoint_delete_dialog_title)) },
            text = { Text(stringResource(R.string.checkpoint_delete_dialog_body)) },
            confirmButton = {
                TextButton(onClick = onConfirmDelete) {
                    Text(stringResource(R.string.checkpoint_dialog_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissDelete) { Text(stringResource(R.string.checkpoint_dialog_keep)) }
            },
        )
    }
}
