package studio.hypertext.curfew.ui.checkpoints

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
import androidx.compose.ui.unit.dp
import studio.hypertext.curfew.R
import studio.hypertext.curfew.checkpoint.QuestionDraft
import studio.hypertext.curfew.checkpoint.QuestionKind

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
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val kinds = listOf(
        QuestionKind.RATING to R.string.checkpoint_kind_rating,
        QuestionKind.YES_NO to R.string.checkpoint_kind_yes_no,
        QuestionKind.CHOICE to R.string.checkpoint_kind_choice,
        QuestionKind.TEXT to R.string.checkpoint_kind_text,
    )

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.checkpoint_sheet_question_title, index + 1),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    modifier = Modifier.semantics { heading() },
                )
                if (canDelete) {
                    IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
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
                                shapes = when (idx) {
                                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                    kinds.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            ) {
                                Text(stringResource(labelRes), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        },
                        menuContent = {},
                    )
                }
            }

            when (question.kind) {
                QuestionKind.RATING -> RatingQuestionOptions(question, onChange)
                QuestionKind.CHOICE -> OutlinedTextField(
                    value = question.optionsText,
                    onValueChange = { onChange(question.copy(optionsText = it)) },
                    label = { Text(stringResource(R.string.checkpoint_choice_options_label)) },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
                QuestionKind.YES_NO, QuestionKind.TEXT -> Unit
            }

            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text(stringResource(R.string.checkpoint_action_done_sheet))
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/**
 * Rating-specific options inside [QuestionEditorSheet]: a stepper for the scale maximum (3 to 10)
 * and fields for the low and high end labels. Every edit is emitted through [onChange] as a copy of [question].
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RatingQuestionOptions(question: QuestionDraft, onChange: (QuestionDraft) -> Unit) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(stringResource(R.string.checkpoint_rating_range, question.scaleMax), style = MaterialTheme.typography.titleMediumEmphasized)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { onChange(question.copy(scaleMax = (question.scaleMax - 1).coerceAtLeast(3))) },
                    enabled = question.scaleMax > 3,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("−") }
                OutlinedButton(
                    onClick = { onChange(question.copy(scaleMax = (question.scaleMax + 1).coerceAtMost(10))) },
                    enabled = question.scaleMax < 10,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("+") }
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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
