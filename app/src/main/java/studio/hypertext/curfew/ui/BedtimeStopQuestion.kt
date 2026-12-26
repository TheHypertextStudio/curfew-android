package studio.hypertext.curfew.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import studio.hypertext.curfew.enforcement.BedtimeStopPolicy
import studio.hypertext.curfew.unlock.UnlockReason

private const val QUESTION = "What can’t wait?"

/**
 * Asks why bedtime should end now, in the words Curfew for Mac uses before it opens a locked Mac.
 * The hold stays off until the reason reaches [BedtimeStopPolicy.MINIMUM_REASON_LENGTH]
 * characters, and finishing it ends bedtime at once. The typed text survives rotation.
 */
@Composable
internal fun BedtimeStopQuestion(
    onEnd: (String) -> Unit,
    onNotNow: () -> Unit,
    initialReason: String = "",
) {
    var reason by rememberSaveable { mutableStateOf(initialReason) }
    val minimum = BedtimeStopPolicy.MINIMUM_REASON_LENGTH
    val ink = MaterialTheme.colorScheme.onPrimaryContainer
    Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact)) {
        Text(QUESTION, style = MaterialTheme.typography.titleMedium, color = ink)
        OutlinedTextField(
            value = reason,
            onValueChange = { reason = UnlockReason.limitTyped(it) },
            minLines = 3,
            supportingText = {
                Text("${BedtimeStopPolicy.lengthOf(reason).coerceAtMost(minimum)} of $minimum characters")
            },
            keyboardOptions =
                KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            colors =
                OutlinedTextFieldDefaults.colors(
                    focusedTextColor = ink,
                    unfocusedTextColor = ink,
                    focusedBorderColor = ink,
                    unfocusedBorderColor = ink,
                    cursorColor = ink,
                    focusedSupportingTextColor = ink,
                    unfocusedSupportingTextColor = ink,
                ),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = QUESTION },
        )
        // A changed reason starts the hold over.
        key(reason) {
            HoldToConfirmButton(
                label = "Hold to end bedtime",
                enabled = BedtimeStopPolicy.isValidReason(reason),
                busy = false,
                onBegin = {},
                onCancel = {},
                onConfirm = { onEnd(reason) },
            )
        }
        TextButton(onClick = onNotNow, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("Not now", color = ink)
        }
    }
}
