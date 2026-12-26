package studio.hypertext.curfew.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import studio.hypertext.curfew.enforcement.WorkBlockExitPolicy
import studio.hypertext.curfew.unlock.UnlockReason

/**
 * Which part of the block screen's panel is showing. [MAIN] is the way back to work, [ASKING]
 * asks why the owner wants to stop, and [WAITING] counts down to the end of the block.
 */
internal enum class BlockPanelMode { MAIN, ASKING, WAITING }

/**
 * A pending early exit as the block screen shows it: [countdown] is "Ends in 9 minutes" and
 * [reason] is what the owner typed.
 */
internal data class BlockExitWait(
    val countdown: String,
    val reason: String,
)

/**
 * Asks why the owner wants to end the block. The end button stays off until the reason says
 * something, and it starts the ten-minute wait rather than ending the block. The typed text
 * survives rotation.
 */
@Composable
internal fun BlockExitQuestion(
    onRequestExit: (String) -> Unit,
    onNeverMind: () -> Unit,
) {
    var reason by rememberSaveable { mutableStateOf("") }
    val canSend = WorkBlockExitPolicy.isValidReason(reason)
    Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact)) {
        Text(
            "Why do you need to stop?",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
        OutlinedTextField(
            value = reason,
            onValueChange = { reason = UnlockReason.limitTyped(it) },
            placeholder = { Text("A call came in, the task is done…") },
            minLines = 2,
            keyboardOptions =
                KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = { onRequestExit(reason) },
            enabled = canSend,
            modifier = Modifier.fillMaxWidth().heightIn(min = CurfewPaneRatios.BlockPrimaryButtonHeight),
        ) { Text("End in 10 minutes") }
        TextButton(onClick = onNeverMind, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("Keep working")
        }
    }
}

/**
 * The countdown while an exit waits. Curfew keeps blocking until it reaches zero; "Keep the
 * block" cancels the exit. The countdown is a polite live region so screen readers hear it
 * change without being interrupted.
 */
@Composable
internal fun BlockExitCountdown(
    wait: BlockExitWait,
    onBackToWork: () -> Unit,
    onKeepBlock: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact)) {
        Text(
            wait.countdown,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        Text(
            "“${wait.reason}”",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Button(
            onClick = onBackToWork,
            modifier = Modifier.fillMaxWidth().heightIn(min = CurfewPaneRatios.BlockPrimaryButtonHeight),
        ) { Text("Back to work") }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            TextButton(onClick = onKeepBlock) { Text("Keep the block") }
        }
    }
}
