package studio.hypertext.curfew.ui.checkpoints

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import studio.hypertext.curfew.R
import studio.hypertext.curfew.checkpoint.CheckpointDraft
import studio.hypertext.curfew.checkpoint.QuestionDraft
import studio.hypertext.curfew.checkpoint.ScheduleKind
import studio.hypertext.curfew.ui.CurfewAlpha
import studio.hypertext.curfew.ui.CurfewControls
import studio.hypertext.curfew.ui.CurfewRadii
import studio.hypertext.curfew.ui.CurfewSpacing
import studio.hypertext.curfew.ui.circularBadge
import studio.hypertext.curfew.ui.curfewEffectsSpec
import studio.hypertext.curfew.ui.curfewSpatialSpec
import studio.hypertext.curfew.ui.describeMinutes
import studio.hypertext.curfew.ui.describeQuestionMeta
import studio.hypertext.curfew.ui.describeWeekdays
import studio.hypertext.curfew.ui.formatTime
import studio.hypertext.curfew.ui.fullWidthPrimaryAction

/** Maximum number of questions supported inside a single checkpoint definition. */
private const val MAX_QUESTIONS_PER_CHECKPOINT = 3

/** Repeat cadence adjustment step and floor in minutes for interval schedules. */
private const val INTERVAL_CADENCE_STEP_MINUTES = 30

/** Maximum repeat interval ceiling (12 hours) allowed for interval checkpoints. */
private const val INTERVAL_CADENCE_MAX_MINUTES = 720

/** Translucent primary-container opacity for the checkpoint title card in step 0. */
private const val NAME_CARD_CONTAINER_ALPHA = 0.52f

/** Subtle divider opacity inside the editable checkpoint title card. */
private const val NAME_CARD_DIVIDER_ALPHA = 0.35f

/** Softened secondary-container opacity for the repeat-interval stepper card. */
private const val INTERVAL_STEPPER_CONTAINER_ALPHA = 0.65f

/** Horizontal inner padding inside the checkpoint name card framing its large heading input. */
private val NameCardHorizontalPadding = 22.dp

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
    includeCompactPreview: Boolean,
    onChange: ((CheckpointDraft) -> CheckpointDraft) -> Unit,
    onEditQuestion: (Int) -> Unit,
    onPickTime: (TimePickTarget) -> Unit,
) {
    when (step) {
        0 -> {
            QuestionsAndNameStep(
                draft = state.draft,
                onNameChange = { name -> onChange { it.copy(name = name) } },
                onEditQuestion = onEditQuestion,
                onAddQuestion = {
                    val nextIndex = state.draft.questions.size
                    onChange { cur -> cur.copy(questions = cur.questions + QuestionDraft()) }
                    onEditQuestion(nextIndex)
                },
            )
        }

        1 -> {
            ScheduleStep(state.draft, onChange, onPickTime)
        }

        else -> {
            AlertStyleStep(state.draft, includeCompactPreview) { cue -> onChange { it.copy(cue = cue) } }
        }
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
    val scheme = MaterialTheme.colorScheme
    val nameFieldLabel = stringResource(R.string.checkpoint_name_field_label)

    Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.PaneGap)) {
        Surface(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(CurfewRadii.Sheet),
            color = scheme.primaryContainer.copy(alpha = NAME_CARD_CONTAINER_ALPHA),
        ) {
            Column(
                Modifier.padding(horizontal = NameCardHorizontalPadding, vertical = CurfewSpacing.CardInset),
                verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
            ) {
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
                                Text(
                                    stringResource(R.string.checkpoint_default_name),
                                    style = MaterialTheme.typography.headlineMediumEmphasized,
                                    color = scheme.onSurfaceVariant.copy(alpha = CurfewAlpha.MUTED_LABEL),
                                )
                            }
                            innerTextField()
                        }
                    },
                )
                HorizontalDivider(color = scheme.primary.copy(alpha = NAME_CARD_DIVIDER_ALPHA))
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.ListRowGap)) {
            draft.questions.forEachIndexed { index, question ->
                val editCd = stringResource(R.string.checkpoint_action_edit_question_cd, index + 1)
                Surface(
                    Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(CurfewRadii.Card),
                    color = scheme.surfaceContainerLow,
                ) {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = CheckpointMetrics.QuestionListRowMinHeight)
                                .clickable(role = Role.Button, onClick = { onEditQuestion(index) })
                                .semantics { contentDescription = editCd }
                                .padding(horizontal = CurfewSpacing.CardInset, vertical = CurfewSpacing.PaneGap),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.CardGap),
                    ) {
                        Box(
                            Modifier
                                .circularBadge(CheckpointMetrics.EditorQuestionIndexBadgeSize, scheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                (index + 1).toString(),
                                style = MaterialTheme.typography.titleMediumEmphasized,
                                color = scheme.onPrimaryContainer,
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tiny)) {
                            Text(
                                question.prompt.ifBlank {
                                    stringResource(R.string.checkpoint_question_untitled)
                                },
                                style = MaterialTheme.typography.titleMediumEmphasized,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                describeQuestionMeta(question),
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            painterResource(R.drawable.ic_chevron_right_24),
                            contentDescription = null,
                            tint = scheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (draft.questions.size < MAX_QUESTIONS_PER_CHECKPOINT) {
            FilledTonalButton(onClick = onAddQuestion, modifier = Modifier.fullWidthPrimaryAction()) {
                Icon(
                    painterResource(R.drawable.ic_add_24),
                    contentDescription = null,
                    modifier = Modifier.size(CurfewControls.SmallIconSize),
                )
                Spacer(Modifier.width(CurfewSpacing.Tight))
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
    onChange: ((CheckpointDraft) -> CheckpointDraft) -> Unit,
    onPickTime: (TimePickTarget) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val effectsFloat = curfewEffectsSpec<Float>()
    val kinds =
        listOf(
            ScheduleKind.FIXED to stringResource(R.string.checkpoint_schedule_fixed),
            ScheduleKind.WINDOW to stringResource(R.string.checkpoint_schedule_window),
            ScheduleKind.INTERVAL to stringResource(R.string.checkpoint_schedule_repeat),
        )

    Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact)) {
        ButtonGroup(overflowIndicator = {}, modifier = Modifier.fillMaxWidth()) {
            kinds.forEachIndexed { idx, (kind, label) ->
                customItem(
                    buttonGroupContent = {
                        ToggleButton(
                            checked = draft.kind == kind,
                            onCheckedChange = { onChange { it.copy(kind = kind) } },
                            shapes =
                                when (idx) {
                                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                    kinds.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                },
                            modifier = Modifier.weight(1f).heightIn(min = CurfewControls.MinTouchTarget),
                        ) { Text(label, maxLines = 1, softWrap = false) }
                    },
                    menuContent = {},
                )
            }
        }

        AnimatedContent(
            targetState = draft.kind,
            transitionSpec = { fadeIn(effectsFloat) togetherWith fadeOut(effectsFloat) },
            modifier = Modifier.fillMaxWidth().animateContentSize(curfewSpatialSpec()),
            label = "schedule_kind_controls",
        ) { kind ->
            Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact)) {
                when (kind) {
                    ScheduleKind.FIXED -> {
                        TimeStageTile(
                            label = stringResource(R.string.checkpoint_time_at),
                            timeText = formatTime(draft.fixedTime),
                            prominent = true,
                            onClick = { onPickTime(TimePickTarget.FIXED) },
                            supportingText = stringResource(R.string.checkpoint_schedule_desc_fixed),
                        )
                    }

                    ScheduleKind.WINDOW -> {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
                        ) {
                            TimeStageTile(
                                label = stringResource(R.string.checkpoint_time_from),
                                timeText = formatTime(draft.windowStart),
                                prominent = false,
                                onClick = { onPickTime(TimePickTarget.WINDOW_START) },
                                modifier = Modifier.weight(1f),
                            )
                            TimeStageTile(
                                label = stringResource(R.string.checkpoint_time_to),
                                timeText = formatTime(draft.windowEnd),
                                prominent = false,
                                onClick = { onPickTime(TimePickTarget.WINDOW_END) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Text(
                            text = stringResource(R.string.checkpoint_schedule_desc_window),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = CurfewSpacing.Tiny),
                        )
                    }

                    ScheduleKind.INTERVAL -> {
                        IntervalScheduleControls(draft, onChange, onPickTime)
                    }
                }
            }
        }

        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(CurfewRadii.Card), color = scheme.surfaceContainer) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CurfewSpacing.ScreenMargin, vertical = CurfewSpacing.CardGap),
                verticalArrangement = Arrangement.spacedBy(CurfewSpacing.ListRowGap),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.checkpoint_schedule_section_days),
                        style = MaterialTheme.typography.titleSmall,
                        color = scheme.onSurface,
                    )
                    Text(
                        text = describeWeekdays(draft.weekdays),
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                WeekdayDotStrip(
                    selectedDays = draft.weekdays,
                    onToggle = { day ->
                        onChange { cur ->
                            cur.copy(weekdays = if (day in cur.weekdays) cur.weekdays - day else cur.weekdays + day)
                        }
                    },
                )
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
    onChange: ((CheckpointDraft) -> CheckpointDraft) -> Unit,
    onPickTime: (TimePickTarget) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val decreaseLabel = stringResource(R.string.checkpoint_stepper_decrease)
    val increaseLabel = stringResource(R.string.checkpoint_stepper_increase)
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CurfewRadii.Card),
        color = scheme.secondaryContainer.copy(alpha = INTERVAL_STEPPER_CONTAINER_ALPHA),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = CurfewSpacing.CardInset, vertical = CurfewSpacing.CardGap),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                stringResource(R.string.checkpoint_interval_every, describeMinutes(draft.everyMinutes)),
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = scheme.onSecondaryContainer,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight)) {
                OutlinedButton(
                    onClick = {
                        onChange {
                            it.copy(
                                everyMinutes =
                                    (it.everyMinutes - INTERVAL_CADENCE_STEP_MINUTES).coerceAtLeast(
                                        INTERVAL_CADENCE_STEP_MINUTES,
                                    ),
                            )
                        }
                    },
                    enabled = draft.everyMinutes > INTERVAL_CADENCE_STEP_MINUTES,
                    modifier =
                        Modifier.heightIn(min = CurfewControls.MinTouchTarget).semantics {
                            contentDescription = decreaseLabel
                        },
                ) { Text("−") }
                OutlinedButton(
                    onClick = {
                        onChange {
                            it.copy(
                                everyMinutes =
                                    (it.everyMinutes + INTERVAL_CADENCE_STEP_MINUTES)
                                        .coerceAtMost(INTERVAL_CADENCE_MAX_MINUTES),
                            )
                        }
                    },
                    enabled = draft.everyMinutes < INTERVAL_CADENCE_MAX_MINUTES,
                    modifier =
                        Modifier.heightIn(min = CurfewControls.MinTouchTarget).semantics {
                            contentDescription = increaseLabel
                        },
                ) { Text("+") }
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact)) {
        TimeStageTile(stringResource(R.string.checkpoint_time_from), formatTime(draft.intervalFrom), false, {
            onPickTime(TimePickTarget.INTERVAL_FROM)
        }, Modifier.weight(1f))
        TimeStageTile(stringResource(R.string.checkpoint_time_until), formatTime(draft.intervalUntil), false, {
            onPickTime(TimePickTarget.INTERVAL_UNTIL)
        }, Modifier.weight(1f))
    }
}
