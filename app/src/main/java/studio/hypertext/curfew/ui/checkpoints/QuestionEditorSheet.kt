package studio.hypertext.curfew.ui.checkpoints

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import studio.hypertext.curfew.R
import studio.hypertext.curfew.checkpoint.QuestionDraft
import studio.hypertext.curfew.checkpoint.QuestionKind
import studio.hypertext.curfew.ui.CurfewControls
import studio.hypertext.curfew.ui.CurfewPredictiveBack
import studio.hypertext.curfew.ui.CurfewRadii
import studio.hypertext.curfew.ui.CurfewSpacing
import studio.hypertext.curfew.ui.curfewEffectsSpec
import studio.hypertext.curfew.ui.curfewSpatialSpec
import studio.hypertext.curfew.ui.fullWidthPrimaryAction
import studio.hypertext.curfew.ui.sectionHeading

/** Minimum allowed rating scale ceiling in the question editor stepper. */
private const val RATING_SCALE_MIN = 3

/** Maximum allowed rating scale ceiling in the question editor stepper. */
private const val RATING_SCALE_MAX = 10

/** Minimum visible text lines reserved for entering multiple-choice options. */
private const val CHOICE_OPTIONS_MIN_LINES = 3

/** Maximum expanded lines before the choice-options input scrolls internally. */
private const val CHOICE_OPTIONS_MAX_LINES = 6

/**
 * Modal bottom sheet for editing one question of a checkpoint draft.
 *
 * Stateless: it displays [question] and emits every edit as a full copy through [onChange], so the
 * caller must store the new draft or the field will not update. Shows a prompt field, a kind
 * selector, and kind-specific options (rating options or choice list). The sheet can only be
 * Hidden or Expanded, and is shown for as long as it stays in composition.
 *
 * @param index Zero-based position of the question, displayed one-based in the title.
 * @param canDelete Whether the delete button is shown; false when removal would leave no questions.
 * @param onDelete Called when the delete button is pressed.
 * @param onDismiss Called when the user dismisses the sheet; the caller must remove it from composition.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun QuestionEditorSheet(
    index: Int,
    question: QuestionDraft,
    canDelete: Boolean,
    onChange: (QuestionDraft) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val effectsFloat = curfewEffectsSpec<Float>()
    val sheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
    val kinds =
        listOf(
            QuestionKind.RATING to R.string.checkpoint_kind_rating,
            QuestionKind.YES_NO to R.string.checkpoint_kind_yes_no,
            QuestionKind.CHOICE to R.string.checkpoint_kind_choice,
            QuestionKind.TEXT to R.string.checkpoint_kind_text,
        )

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = CurfewSpacing.Comfortable, vertical = CurfewSpacing.Compact),
            verticalArrangement = Arrangement.spacedBy(CurfewSpacing.PaneGap),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.checkpoint_sheet_question_title, index + 1),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    modifier = Modifier.sectionHeading(),
                )
                AnimatedVisibility(
                    visible = canDelete,
                    enter =
                        scaleIn(effectsFloat, initialScale = CurfewPredictiveBack.TOOLBAR_ACTION_ENTER_SCALE) +
                            fadeIn(effectsFloat),
                    exit =
                        scaleOut(effectsFloat, targetScale = CurfewPredictiveBack.TOOLBAR_ACTION_ENTER_SCALE) +
                            fadeOut(effectsFloat),
                ) {
                    IconButton(onClick = onDelete, modifier = Modifier.size(CurfewControls.MinTouchTarget)) {
                        Icon(
                            painter = painterResource(R.drawable.ic_delete_24),
                            contentDescription = stringResource(R.string.checkpoint_action_remove_question),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            OutlinedTextField(
                value = question.prompt,
                onValueChange = { onChange(question.copy(prompt = it)) },
                label = { Text(stringResource(R.string.checkpoint_question_prompt_label)) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )

            ButtonGroup(overflowIndicator = {}, modifier = Modifier.fillMaxWidth()) {
                kinds.forEachIndexed { idx, (kind, labelRes) ->
                    customItem(
                        buttonGroupContent = {
                            ToggleButton(
                                checked = question.kind == kind,
                                onCheckedChange = { onChange(question.copy(kind = kind)) },
                                shapes =
                                    when (idx) {
                                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                        kinds.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                    },
                                contentPadding =
                                    PaddingValues(
                                        horizontal = CurfewSpacing.Tight,
                                        vertical = CurfewSpacing.ListRowGap,
                                    ),
                                modifier = Modifier.weight(1f).heightIn(min = CurfewControls.MinTouchTarget),
                            ) {
                                Text(
                                    stringResource(labelRes),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        },
                        menuContent = {},
                    )
                }
            }

            AnimatedContent(
                targetState = question.kind,
                transitionSpec = { fadeIn(effectsFloat) togetherWith fadeOut(effectsFloat) },
                modifier = Modifier.fillMaxWidth().animateContentSize(curfewSpatialSpec()),
                label = "question_kind_options",
            ) { kind ->
                Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.PaneGap)) {
                    when (kind) {
                        QuestionKind.RATING -> {
                            RatingQuestionOptions(question, onChange)
                        }

                        QuestionKind.CHOICE -> {
                            OutlinedTextField(
                                value = question.optionsText,
                                onValueChange = { onChange(question.copy(optionsText = it)) },
                                label = { Text(stringResource(R.string.checkpoint_choice_options_label)) },
                                minLines = CHOICE_OPTIONS_MIN_LINES,
                                maxLines = CHOICE_OPTIONS_MAX_LINES,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        QuestionKind.YES_NO, QuestionKind.TEXT -> {
                            Unit
                        }
                    }
                }
            }

            Button(onClick = onDismiss, modifier = Modifier.fullWidthPrimaryAction()) {
                Text(stringResource(R.string.checkpoint_action_done_sheet))
            }
            Spacer(Modifier.height(CurfewSpacing.PaneGap))
        }
    }
}

/**
 * Rating-specific options inside [QuestionEditorSheet]: a stepper for the scale maximum (3 to 10)
 * and fields for the low and high end labels. Every edit is emitted through [onChange] as a copy of [question].
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RatingQuestionOptions(
    question: QuestionDraft,
    onChange: (QuestionDraft) -> Unit,
) {
    Surface(shape = RoundedCornerShape(CurfewRadii.Banner), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CurfewSpacing.PaneGap, vertical = CurfewSpacing.Compact),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                stringResource(R.string.checkpoint_rating_range, question.scaleMax),
                style = MaterialTheme.typography.titleMediumEmphasized,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight)) {
                OutlinedButton(
                    onClick = {
                        onChange(question.copy(scaleMax = (question.scaleMax - 1).coerceAtLeast(RATING_SCALE_MIN)))
                    },
                    enabled = question.scaleMax > RATING_SCALE_MIN,
                    modifier = Modifier.heightIn(min = CurfewControls.MinTouchTarget),
                ) { Text("−") }
                OutlinedButton(
                    onClick = {
                        onChange(question.copy(scaleMax = (question.scaleMax + 1).coerceAtMost(RATING_SCALE_MAX)))
                    },
                    enabled = question.scaleMax < RATING_SCALE_MAX,
                    modifier = Modifier.heightIn(min = CurfewControls.MinTouchTarget),
                ) { Text("+") }
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact)) {
        OutlinedTextField(
            value = question.lowLabel,
            onValueChange = { onChange(question.copy(lowLabel = it)) },
            label = { Text(stringResource(R.string.checkpoint_rating_low_label)) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
            value = question.highLabel,
            onValueChange = { onChange(question.copy(highLabel = it)) },
            label = { Text(stringResource(R.string.checkpoint_rating_high_label)) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
    }
}
