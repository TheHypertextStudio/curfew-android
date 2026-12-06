package studio.hypertext.curfew.ui.checkpoints

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import studio.hypertext.curfew.R
import studio.hypertext.curfew.checkpoint.CheckpointCue
import studio.hypertext.curfew.checkpoint.CheckpointDraft
import studio.hypertext.curfew.checkpoint.QuestionDraft
import studio.hypertext.curfew.checkpoint.ScheduleKind
import studio.hypertext.curfew.ui.describeMinutes
import studio.hypertext.curfew.ui.describeQuestionMeta
import studio.hypertext.curfew.ui.describeWeekdays
import studio.hypertext.curfew.ui.formatTime
import studio.hypertext.curfew.ui.rememberMotionEnabled

/**
 * Content of editor step [step]: 0 is name and questions, 1 is schedule, and any other value is alert style.
 * Stateless: every edit is reported through [onChange] as a transform of the draft in [state].
 * Adding a question appends a blank one and immediately asks the caller to edit it via [onEditQuestion].
 * [includeCompactPreview] embeds the preview in the alert step, for layouts with no side preview pane.
 */
@Composable
internal fun EditorStepBody(
    step: Int,
    state: CheckpointEditorUiState,
    locale: Locale,
    includeCompactPreview: Boolean,
    onChange: ((CheckpointDraft) -> CheckpointDraft) -> Unit,
    onEditQuestion: (Int) -> Unit,
    onPickTime: (TimePickTarget) -> Unit,
) {
    when (step) {
        0 -> QuestionsAndNameStep(
            draft = state.draft,
            onNameChange = { name -> onChange { it.copy(name = name) } },
            onEditQuestion = onEditQuestion,
            onAddQuestion = {
                val nextIndex = state.draft.questions.size
                onChange { cur -> cur.copy(questions = cur.questions + QuestionDraft()) }
                onEditQuestion(nextIndex)
            },
        )
        1 -> ScheduleStep(state.draft, locale, onChange, onPickTime)
        else -> AlertStyleStep(state.draft, locale, includeCompactPreview) { cue -> onChange { it.copy(cue = cue) } }
    }
}

/**
 * Step 0: editable checkpoint name and the list of questions with an add button.
 * Reports name edits through [onNameChange], opens a question through [onEditQuestion] by index, and calls [onAddQuestion] for a new one.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun QuestionsAndNameStep(
    draft: CheckpointDraft,
    onNameChange: (String) -> Unit,
    onEditQuestion: (Int) -> Unit,
    onAddQuestion: () -> Unit,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val nameFieldLabel = stringResource(R.string.checkpoint_name_field_label)

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp), color = scheme.primaryContainer.copy(alpha = 0.52f)) {
            Column(Modifier.padding(horizontal = 22.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(nameFieldLabel, style = MaterialTheme.typography.labelLarge, color = scheme.primary)
                BasicTextField(
                    value = draft.name,
                    onValueChange = onNameChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.headlineMediumEmphasized.copy(color = scheme.onSurface),
                    cursorBrush = SolidColor(scheme.primary),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = nameFieldLabel },
                    decorationBox = { innerTextField ->
                        Box {
                            if (draft.name.isBlank()) {
                                Text(stringResource(R.string.checkpoint_default_name), style = MaterialTheme.typography.headlineMediumEmphasized, color = scheme.onSurfaceVariant.copy(alpha = 0.45f))
                            }
                            innerTextField()
                        }
                    },
                )
                HorizontalDivider(color = scheme.primary.copy(alpha = 0.35f))
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            draft.questions.forEachIndexed { index, question ->
                val editCd = stringResource(R.string.checkpoint_action_edit_question_cd, index + 1)
                Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = scheme.surfaceContainerLow) {
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp)
                            .clickable(role = Role.Button, onClick = { onEditQuestion(index) })
                            .semantics { contentDescription = editCd }
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(Modifier.size(38.dp).clip(CircleShape).background(scheme.primaryContainer), contentAlignment = Alignment.Center) {
                            Text((index + 1).toString(), style = MaterialTheme.typography.titleMediumEmphasized, color = scheme.onPrimaryContainer)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(question.prompt.ifBlank { stringResource(R.string.checkpoint_question_untitled) }, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(describeQuestionMeta(context, question), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                        }
                        Icon(painterResource(R.drawable.ic_chevron_right_24), contentDescription = null, tint = scheme.onSurfaceVariant)
                    }
                }
            }
        }

        if (draft.questions.size < 3) {
            FilledTonalButton(onClick = onAddQuestion, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Icon(painterResource(R.drawable.ic_add_24), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.checkpoint_action_add_question))
            }
        }
    }
}

/**
 * Step 1: choose the schedule kind (fixed, window, or repeat) and edit the fields for that kind,
 * plus the active weekdays. Time fields do not edit inline; they call [onPickTime] with the field to pick,
 * and the caller shows the dialog. Other edits go through [onChange].
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ScheduleStep(
    draft: CheckpointDraft,
    locale: Locale,
    onChange: ((CheckpointDraft) -> CheckpointDraft) -> Unit,
    onPickTime: (TimePickTarget) -> Unit,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val kinds = listOf(
        ScheduleKind.FIXED to stringResource(R.string.checkpoint_schedule_fixed),
        ScheduleKind.WINDOW to stringResource(R.string.checkpoint_schedule_window),
        ScheduleKind.INTERVAL to stringResource(R.string.checkpoint_schedule_repeat),
    )

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ButtonGroup(overflowIndicator = {}, modifier = Modifier.fillMaxWidth()) {
            kinds.forEachIndexed { idx, (kind, label) ->
                customItem(
                    buttonGroupContent = {
                        ToggleButton(
                            checked = draft.kind == kind,
                            onCheckedChange = { onChange { it.copy(kind = kind) } },
                            shapes = when (idx) {
                                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                kinds.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) { Text(label, maxLines = 1, softWrap = false) }
                    },
                    menuContent = {},
                )
            }
        }

        Text(
            text = stringResource(
                when (draft.kind) {
                    ScheduleKind.FIXED -> R.string.checkpoint_schedule_desc_fixed
                    ScheduleKind.WINDOW -> R.string.checkpoint_schedule_desc_window
                    ScheduleKind.INTERVAL -> R.string.checkpoint_schedule_desc_repeat
                },
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        when (draft.kind) {
            ScheduleKind.FIXED -> TimeStageTile(stringResource(R.string.checkpoint_time_at), formatTime(draft.fixedTime, locale), prominent = true, onClick = { onPickTime(TimePickTarget.FIXED) })
            ScheduleKind.WINDOW -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TimeStageTile(stringResource(R.string.checkpoint_time_from), formatTime(draft.windowStart, locale), false, { onPickTime(TimePickTarget.WINDOW_START) }, Modifier.weight(1f))
                TimeStageTile(stringResource(R.string.checkpoint_time_to), formatTime(draft.windowEnd, locale), false, { onPickTime(TimePickTarget.WINDOW_END) }, Modifier.weight(1f))
            }
            ScheduleKind.INTERVAL -> IntervalScheduleControls(draft, locale, onChange, onPickTime)
        }

        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = scheme.surfaceContainerLow) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                WeekdayDotStrip(
                    selectedDays = draft.weekdays,
                    locale = locale,
                    onToggle = { day ->
                        onChange { cur -> cur.copy(weekdays = if (day in cur.weekdays) cur.weekdays - day else cur.weekdays + day) }
                    },
                )
                Text(describeWeekdays(context, draft.weekdays, locale), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * Controls for a repeating schedule: a stepper for the interval and tiles for the from and until times.
 * The interval moves in 30 minute steps between 30 and 720 minutes. Times are picked through [onPickTime].
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun IntervalScheduleControls(
    draft: CheckpointDraft,
    locale: Locale,
    onChange: ((CheckpointDraft) -> CheckpointDraft) -> Unit,
    onPickTime: (TimePickTarget) -> Unit,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val decreaseLabel = stringResource(R.string.checkpoint_stepper_decrease)
    val increaseLabel = stringResource(R.string.checkpoint_stepper_increase)
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = scheme.secondaryContainer.copy(alpha = 0.65f)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(R.string.checkpoint_interval_every, describeMinutes(context, draft.everyMinutes)), style = MaterialTheme.typography.titleMediumEmphasized, color = scheme.onSecondaryContainer)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { onChange { it.copy(everyMinutes = (it.everyMinutes - 30).coerceAtLeast(30)) } },
                    enabled = draft.everyMinutes > 30,
                    modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = decreaseLabel },
                ) { Text("−") }
                OutlinedButton(
                    onClick = { onChange { it.copy(everyMinutes = (it.everyMinutes + 30).coerceAtMost(720)) } },
                    enabled = draft.everyMinutes < 720,
                    modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = increaseLabel },
                ) { Text("+") }
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TimeStageTile(stringResource(R.string.checkpoint_time_from), formatTime(draft.intervalFrom, locale), false, { onPickTime(TimePickTarget.INTERVAL_FROM) }, Modifier.weight(1f))
        TimeStageTile(stringResource(R.string.checkpoint_time_until), formatTime(draft.intervalUntil, locale), false, { onPickTime(TimePickTarget.INTERVAL_UNTIL) }, Modifier.weight(1f))
    }
}

/**
 * Tappable tile showing [label] above [timeText]; [onClick] should open the time picker.
 * The [prominent] variant is larger and centered for single-time schedules.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TimeStageTile(label: String, timeText: String, prominent: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Surface(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp), color = scheme.primaryContainer.copy(alpha = 0.72f)) {
        Column(
            modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 20.dp, vertical = if (prominent) 24.dp else 18.dp),
            horizontalAlignment = if (prominent) Alignment.CenterHorizontally else Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = scheme.primary)
            Text(timeText, style = if (prominent) MaterialTheme.typography.displayMediumEmphasized else MaterialTheme.typography.headlineMediumEmphasized, color = scheme.onPrimaryContainer, maxLines = 1, softWrap = false)
        }
    }
}

/**
 * Step 2: choose how the checkpoint alerts (chime, vibrate, or silent), with a description of the choice.
 * The selected tile's shape is animated unless motion is disabled. When [includePreview] is true it also shows
 * the live prompt preview for [draft]. Selection is reported through [onSelectCue].
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AlertStyleStep(
    draft: CheckpointDraft,
    locale: Locale,
    includePreview: Boolean,
    onSelectCue: (CheckpointCue) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val motion = rememberMotionEnabled()
    val cues = listOf(
        Triple(CheckpointCue.CHIME, R.string.checkpoint_cue_chime, R.string.checkpoint_cue_chime_desc),
        Triple(CheckpointCue.VIBRATE, R.string.checkpoint_cue_vibrate, R.string.checkpoint_cue_vibrate_desc),
        Triple(CheckpointCue.SILENT, R.string.checkpoint_cue_silent, R.string.checkpoint_cue_silent_desc),
    )
    val selectedDescRes = cues.first { it.first == draft.cue }.third

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            cues.forEach { (cue, labelRes, _) ->
                val isSelected = draft.cue == cue
                val radius by animateDpAsState(if (isSelected) 28.dp else 16.dp, if (motion) MaterialTheme.motionScheme.defaultSpatialSpec() else snap(), label = "cue_shape")
                val bg by animateColorAsState(if (isSelected) scheme.primaryContainer else scheme.surfaceContainerLow, label = "cue_bg")
                Surface(
                    modifier = Modifier.weight(1f).heightIn(min = 104.dp),
                    shape = RoundedCornerShape(radius),
                    color = bg,
                    border = if (isSelected) BorderStroke(1.5.dp, scheme.primary) else null,
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().clickable(role = Role.RadioButton) { onSelectCue(cue) }
                            .semantics { selected = isSelected }
                            .padding(horizontal = 10.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                    ) {
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).background(if (isSelected) scheme.primary else scheme.surfaceContainerHighest),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(painterResource(cueIconRes(cue)), contentDescription = null, tint = if (isSelected) scheme.onPrimary else scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        }
                        Text(stringResource(labelRes), style = MaterialTheme.typography.titleSmallEmphasized, color = if (isSelected) scheme.onPrimaryContainer else scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }
                }
            }
        }
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = scheme.surfaceContainerLow) {
            Text(stringResource(selectedDescRes), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp))
        }
        if (includePreview) {
            CheckpointPromptPreviewStage(draft = draft, locale = locale)
        }
    }
}
