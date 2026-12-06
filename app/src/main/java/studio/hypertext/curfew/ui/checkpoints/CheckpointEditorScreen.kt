package studio.hypertext.curfew.ui.checkpoints

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import studio.hypertext.curfew.R
import studio.hypertext.curfew.checkpoint.DraftError

/** Which time field the time picker dialog is editing. */
internal enum class TimePickTarget { FIXED, WINDOW_START, WINDOW_END, INTERVAL_FROM, INTERVAL_UNTIL }

/**
 * The checkpoint editor body. The app shell supplies the title and Back. Phones step through
 * Questions, Schedule, and Alert style; wider windows keep the form beside a live prompt preview.
 */
@Composable
internal fun CheckpointEditorScreen(
    state: CheckpointEditorUiState,
    actions: CheckpointEditorActions,
) {
    val locale = LocalConfiguration.current.locales[0]
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var editingQuestionIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var timeTarget by rememberSaveable { mutableStateOf<TimePickTarget?>(null) }

    BackHandler(enabled = state.step > 0) { actions.onPreviousStep() }

    BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val onRequestDelete = { confirmDelete = true }
        if (maxWidth >= 600.dp) {
            WideEditorLayout(state, actions, locale, { editingQuestionIndex = it }, { timeTarget = it }, onRequestDelete)
        } else {
            CompactEditorLayout(state, actions, locale, { editingQuestionIndex = it }, { timeTarget = it }, onRequestDelete)
        }
    }

    editingQuestionIndex?.let { index ->
        state.draft.questions.getOrNull(index)?.let { question ->
            QuestionEditorSheet(
                index = index,
                question = question,
                canDelete = state.draft.questions.size > 1,
                onChange = { updated ->
                    actions.onChange { cur -> cur.copy(questions = cur.questions.mapIndexed { i, q -> if (i == index) updated else q }) }
                },
                onDelete = {
                    actions.onChange { cur -> cur.copy(questions = cur.questions.filterIndexed { i, _ -> i != index }) }
                    editingQuestionIndex = null
                },
                onDismiss = { editingQuestionIndex = null },
            )
        }
    }

    timeTarget?.let { target ->
        val initial = when (target) {
            TimePickTarget.FIXED -> state.draft.fixedTime
            TimePickTarget.WINDOW_START -> state.draft.windowStart
            TimePickTarget.WINDOW_END -> state.draft.windowEnd
            TimePickTarget.INTERVAL_FROM -> state.draft.intervalFrom
            TimePickTarget.INTERVAL_UNTIL -> state.draft.intervalUntil
        }
        TimePickerDialogModal(
            initialTime = initial,
            onDismiss = { timeTarget = null },
            onConfirm = { picked ->
                actions.onChange { cur ->
                    when (target) {
                        TimePickTarget.FIXED -> cur.copy(fixedTime = picked)
                        TimePickTarget.WINDOW_START -> cur.copy(windowStart = picked)
                        TimePickTarget.WINDOW_END -> cur.copy(windowEnd = picked)
                        TimePickTarget.INTERVAL_FROM -> cur.copy(intervalFrom = picked)
                        TimePickTarget.INTERVAL_UNTIL -> cur.copy(intervalUntil = picked)
                    }
                }
                timeTarget = null
            },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.checkpoint_delete_dialog_title)) },
            text = { Text(stringResource(R.string.checkpoint_delete_dialog_body)) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; actions.onDelete() }) {
                    Text(stringResource(R.string.checkpoint_dialog_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.checkpoint_dialog_keep)) }
            },
        )
    }
}

/**
 * Two-pane editor layout for wide windows, capped at 1120 dp. The left pane holds the step switcher,
 * errors, the active step body, and the action buttons; the right pane shows the live prompt preview.
 * Each pane scrolls independently. Edits go through [actions]; the other callbacks open the question sheet,
 * the time picker, and the delete confirmation owned by the caller.
 */
@Composable
private fun WideEditorLayout(
    state: CheckpointEditorUiState,
    actions: CheckpointEditorActions,
    locale: Locale,
    onEditQuestion: (Int) -> Unit,
    onPickTime: (TimePickTarget) -> Unit,
    onRequestDelete: () -> Unit,
) {
    Row(
        modifier = Modifier.widthIn(max = 1120.dp).fillMaxSize().padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Column(
            modifier = Modifier.weight(1.1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            EditorStepSwitcher(state.step, actions.onSelectStep)
            EditorErrorsBanner(state.errors)
            EditorStepBody(state.step, state, locale, includeCompactPreview = false, actions.onChange, onEditQuestion, onPickTime)
            Spacer(Modifier.height(4.dp))
            EditorActionButtons(state, actions, onRequestDelete)
        }
        Column(Modifier.weight(0.9f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 28.dp)) {
            CheckpointPromptPreviewStage(draft = state.draft, locale = locale)
        }
    }
}

/**
 * Single-column editor layout for narrow windows: progress header, errors, and the animated step body
 * scroll above an action bar pinned at the bottom. The preview is embedded in the step body
 * instead of a side pane. Callbacks are the same as in [WideEditorLayout].
 */
@Composable
private fun CompactEditorLayout(
    state: CheckpointEditorUiState,
    actions: CheckpointEditorActions,
    locale: Locale,
    onEditQuestion: (Int) -> Unit,
    onPickTime: (TimePickTarget) -> Unit,
    onRequestDelete: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            EditorStepHeaderCompact(state.step)
            EditorErrorsBanner(state.errors)
            AnimatedContent(targetState = state.step, label = "editor_step") { activeStep ->
                EditorStepBody(activeStep, state, locale, includeCompactPreview = true, actions.onChange, onEditQuestion, onPickTime)
            }
            Spacer(Modifier.height(12.dp))
        }
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 2.dp) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
                EditorActionButtons(state, actions, onRequestDelete)
            }
        }
    }
}

/**
 * Three-segment progress bar and heading for the compact layout. Segments up to and including
 * [editorStep] (zero-based) are filled. [editorStep] must be a valid index into the three step titles.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EditorStepHeaderCompact(editorStep: Int) {
    val titles = listOf(R.string.checkpoint_step_questions_title, R.string.checkpoint_step_schedule_title, R.string.checkpoint_step_alert_title)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            titles.indices.forEach { step ->
                Box(
                    Modifier.weight(1f).height(4.dp).clip(CircleShape)
                        .background(if (step <= editorStep) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest),
                )
            }
        }
        Text(stringResource(titles[editorStep]), style = MaterialTheme.typography.headlineSmallEmphasized, modifier = Modifier.semantics { heading() })
    }
}

/**
 * Connected toggle group for jumping directly between the three editor steps in the wide layout.
 * Highlights [editorStep] and calls [onSelectStep] with the tapped index.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EditorStepSwitcher(editorStep: Int, onSelectStep: (Int) -> Unit) {
    val labels = listOf(
        stringResource(R.string.checkpoint_step_questions_title),
        stringResource(R.string.checkpoint_step_schedule_title),
        stringResource(R.string.checkpoint_step_alert_title),
    )
    ButtonGroup(overflowIndicator = {}, modifier = Modifier.fillMaxWidth()) {
        labels.forEachIndexed { index, label ->
            customItem(
                buttonGroupContent = {
                    ToggleButton(
                        checked = editorStep == index,
                        onCheckedChange = { onSelectStep(index) },
                        shapes = when (index) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            labels.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                },
                menuContent = {},
            )
        }
    }
}

/**
 * Error-colored banner listing each validation problem in [errors]; emits nothing when the list is empty.
 */
@Composable
private fun EditorErrorsBanner(errors: List<DraftError>) {
    if (errors.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = scheme.errorContainer) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            errors.forEach { Text(draftErrorMessage(it), style = MaterialTheme.typography.bodyMedium, color = scheme.onErrorContainer) }
        }
    }
}

/**
 * Localized message for [error]. Question-specific errors carry a zero-based index, shown one-based.
 */
@Composable
private fun draftErrorMessage(error: DraftError): String = when (error) {
    DraftError.NameBlank -> stringResource(R.string.checkpoint_error_name_blank)
    DraftError.NoQuestions -> stringResource(R.string.checkpoint_error_no_questions)
    DraftError.NoWeekdays -> stringResource(R.string.checkpoint_error_no_weekdays)
    DraftError.WindowOrder -> stringResource(R.string.checkpoint_error_window_order)
    DraftError.IntervalOrder -> stringResource(R.string.checkpoint_error_interval_order)
    DraftError.IntervalTooShort -> stringResource(R.string.checkpoint_error_interval_short)
    is DraftError.PromptBlank -> stringResource(R.string.checkpoint_error_prompt_blank, error.index + 1)
    is DraftError.TooFewOptions -> stringResource(R.string.checkpoint_error_too_few_options, error.index + 1)
    is DraftError.TooManyOptions -> stringResource(R.string.checkpoint_error_too_many_options, error.index + 1)
    is DraftError.DuplicateOptions -> stringResource(R.string.checkpoint_error_duplicate_options, error.index + 1)
}

/**
 * Back and primary action buttons at the bottom of the editor, plus delete when editing an existing checkpoint.
 * The primary button reads Next on early steps of a new checkpoint, Create on the last step, and Save changes
 * for an existing one, which saves from any step. It is disabled while [CheckpointEditorUiState.isSaving].
 * Delete does not act directly; it calls [onRequestDelete] so the caller can confirm first.
 */
@Composable
private fun EditorActionButtons(state: CheckpointEditorUiState, actions: CheckpointEditorActions, onRequestDelete: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state.step > 0) {
            FilledTonalButton(onClick = actions.onPreviousStep, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                Text(stringResource(R.string.checkpoint_action_back_step))
            }
        }
        val isLastStep = state.step >= 2
        Button(
            onClick = { if (isLastStep || !state.isNew) actions.onSave() else actions.onNextStep() },
            enabled = !state.isSaving,
            modifier = Modifier.weight(1.4f).heightIn(min = 52.dp),
        ) {
            Text(
                stringResource(
                    when {
                        !state.isNew -> R.string.checkpoint_action_save_changes
                        isLastStep -> R.string.checkpoint_action_create
                        else -> R.string.checkpoint_action_next_step
                    },
                ),
            )
        }
    }
    if (!state.isNew) {
        TextButton(onClick = onRequestDelete, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Icon(painterResource(R.drawable.ic_delete_24), contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.checkpoint_action_delete_cd), color = MaterialTheme.colorScheme.error)
        }
    }
    }
}
