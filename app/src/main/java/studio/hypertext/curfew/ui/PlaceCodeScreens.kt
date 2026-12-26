package studio.hypertext.curfew.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import studio.hypertext.curfew.R

/** Longest place name the code format accepts; [studio.hypertext.curfew.checkin.PlaceEnrollment] enforces it. */
internal const val PLACE_NAME_MAX_LENGTH = 60

/**
 * First step of making a code: the person names the place the code will live. [onNext] receives
 * the trimmed name and is expected to create the draft and move to the code screen.
 */
@Composable
internal fun PlaceNameScreen(
    initialName: String,
    busy: Boolean,
    error: String?,
    onNext: (String) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    val submit = { if (!busy && name.isNotBlank()) onNext(name.trim()) }
    SetupTaskContent(centered = true, introduction = {
        SetupIntroduction(
            R.drawable.ic_qr_code_scanner_rounded,
            "Where will your code go?",
            "Pick a spot you'll have to get out of bed to reach.",
        )
    }) {
        OutlinedTextField(
            name,
            { if (it.length <= PLACE_NAME_MAX_LENGTH) name = it },
            label = { Text("Place") },
            singleLine = true,
            enabled = !busy,
            keyboardOptions =
                KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done,
                ),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            modifier = Modifier.fillMaxWidth(),
        )
        error?.let { TaskMessage(it, error = true) }
        Button(
            onClick = submit,
            enabled = !busy && name.isNotBlank(),
            modifier = Modifier.taskAction(),
        ) { Text(if (busy) "Making your code…" else "Make code") }
    }
}

/**
 * Shows the draft code large enough to check at a glance, with the ways to get it onto paper or
 * into Photos, and the step that follows. [onSave] reports success so its button can say "Saved".
 */
@Composable
internal fun PlaceCodeScreen(
    placeName: String,
    code: Bitmap?,
    error: String?,
    onSave: suspend () -> Boolean,
    onPrint: () -> Unit,
    onScan: () -> Unit,
) {
    SetupTaskContent(centered = true, introduction = {
        PlaceCodeCard(placeName, code)
    }) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
            verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
            maxItemsInEachRow = 2,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .wrapContentWidth(Alignment.CenterHorizontally)
                    .widthIn(max = CurfewControls.MaxActionWidth),
        ) {
            val half =
                Modifier
                    .weight(1f)
                    .widthIn(min = CurfewControls.PairedActionMinWidth)
                    .heightIn(min = CurfewControls.PrimaryActionHeight)
            ActionButton(
                label = "Save to Photos",
                doneLabel = "Saved",
                doneMessage = "Code saved to Photos.",
                onAction = onSave,
                style = ActionButtonStyle.Outlined,
                icon = R.drawable.ic_download_rounded,
                modifier = half,
            )
            OutlinedButton(onClick = onPrint, modifier = half) {
                ButtonLeadingIcon(R.drawable.ic_print_rounded)
                Text("Print")
            }
        }
        error?.let { TaskMessage(it, error = true) }
        Text(
            "Put it where you'll have to get up, then scan it.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
        Button(onClick = onScan, modifier = Modifier.taskAction()) {
            ButtonLeadingIcon(R.drawable.ic_qr_code_scanner_rounded)
            Text("Scan code")
        }
    }
}

/**
 * The code on a white card with the place name beneath it. The code itself stays black on white
 * in every theme so a camera can read it from the screen as well as from paper.
 */
@Composable
private fun PlaceCodeCard(
    placeName: String,
    code: Bitmap?,
) {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = Color.White,
            shadowElevation = 2.dp,
            modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth().aspectRatio(1f),
        ) {
            code?.let {
                Image(
                    it.asImageBitmap(),
                    contentDescription = null,
                    filterQuality = FilterQuality.None,
                    modifier =
                        Modifier.padding(20.dp).semantics { contentDescription = "Check-in code for $placeName" },
                )
            }
        }
        Text(
            placeName,
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * Confirms that the scanned code matched the one Curfew made. [onContinue] moves setup on to the
 * next unfinished task.
 */
@Composable
internal fun PlaceDoneScreen(
    placeName: String,
    onContinue: () -> Unit,
) {
    SetupTaskContent(railArt = R.drawable.ic_check_circle_rounded, centered = true, introduction = {
        SetupIntroduction(
            R.drawable.ic_check_circle_rounded,
            "Your code works",
            "When Sunrise rings, walk to your $placeName code and scan it to turn the alarm off.",
        )
    }) {
        Button(onClick = onContinue, modifier = Modifier.taskAction()) { Text("Continue") }
    }
}
