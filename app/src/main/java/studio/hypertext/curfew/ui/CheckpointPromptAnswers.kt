package studio.hypertext.curfew.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import studio.hypertext.curfew.R
import studio.hypertext.curfew.checkpoint.Answer
import studio.hypertext.curfew.checkpoint.CheckpointQuestion

/** Maximum rating options displayed in a single horizontal row before wrapping into two rows. */
private const val SINGLE_ROW_RATING_MAX = 5

/** Row height for compact single-row rating scales and yes/no pairs. */
private val SingleRowRatingHeight = 88.dp

/** Row height when larger rating scales wrap into two rows. */
private val WrappedRatingRowHeight = 68.dp

/** Fixed height of the multi-line free-text answer box on the prompt screen. */
private val TextAnswerFieldHeight = 104.dp

/**
 * Numeric scale from 1 to `scaleMax` as connected option rows, with the low/high end labels beneath.
 * Scales above 5 wrap into two near-equal rows so each target stays at least 48 dp wide.
 * Reports the tapped value through [onAnswer].
 */
@Composable
internal fun RatingAnswer(
    question: CheckpointQuestion.Rating,
    answer: Answer.Rating?,
    onAnswer: (Answer) -> Unit,
) {
    // Ten targets in one row would each be about 33 dp wide, under the 48 dp minimum, so a
    // long scale wraps into two rows of near-equal length.
    val perRow = if (question.scaleMax <= SINGLE_ROW_RATING_MAX) question.scaleMax else (question.scaleMax + 1) / 2
    val rows = (1..question.scaleMax).chunked(perRow)
    Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight)) {
        rows.forEach { row ->
            ConnectedOptionRow(
                labels = row.map { it.toString() },
                selected = answer?.value?.let { value -> row.indexOf(value).takeIf { it >= 0 } },
                onSelect = { onAnswer(Answer.Rating(row[it])) },
                height = if (rows.size == 1) SingleRowRatingHeight else WrappedRatingRowHeight,
                textStyleBig = true,
            )
        }
        if (question.lowLabel.isNotEmpty() || question.highLabel.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(
                    start = CurfewSpacing.ActionCluster,
                    end = CurfewSpacing.ActionCluster,
                    top = CurfewSpacing.Tight,
                ),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    question.lowLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    question.highLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Free-text answer field. Keeps its own raw text, saved per question id across recreation, because the
 * session stores trimmed text and echoing it back would delete trailing spaces while typing.
 * Every edit is forwarded to [onAnswer] as [Answer.Text].
 */
@Composable
internal fun TextAnswer(
    question: CheckpointQuestion.Text,
    answer: Answer.Text?,
    onAnswer: (Answer) -> Unit,
) {
    // The session stores the trimmed text, so the field keeps its own raw copy or a
    // trailing space would vanish as the user types.
    var raw by rememberSaveable(question.id) { mutableStateOf(answer?.value.orEmpty()) }
    TextField(
        value = raw,
        onValueChange = {
            raw = it
            onAnswer(Answer.Text(it))
        },
        placeholder = { Text(stringResource(R.string.checkpoint_text_placeholder)) },
        shape = RoundedCornerShape(CurfewRadii.Sheet),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        colors =
            TextFieldDefaults.colors(
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
        modifier =
            Modifier
                .fillMaxWidth()
                .height(TextAnswerFieldHeight),
    )
}
