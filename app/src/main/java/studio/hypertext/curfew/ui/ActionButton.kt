package studio.hypertext.curfew.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import studio.hypertext.curfew.R

/** Where an [ActionButton] is in its press: resting, running, finished, or failed. */
internal enum class ActionButtonPhase { Idle, Working, Done, Failed }

/**
 * Starts every [ActionButton] below it in this phase. Only screenshot fixtures provide it, so a
 * catalog capture can show the Done face without pressing the button.
 */
internal val LocalActionButtonPreviewPhase = staticCompositionLocalOf<ActionButtonPhase?> { null }

/** Which Material button an [ActionButton] draws. */
internal enum class ActionButtonStyle { Filled, Tonal, Outlined }

/**
 * Pure state rules for [ActionButton], kept apart from Compose so the timing and labels are unit
 * tested. Follows Docket's "Action feedback" spec: the button itself says the action happened,
 * then returns to rest after [RESET_MS]; a failure reads "Try again".
 */
internal object ActionButtonRules {
    /** How long Done or Failed shows before the button returns to its resting label. */
    const val RESET_MS = 3_000L

    /** Label shown when a press failed. */
    const val FAILED_LABEL = "Try again"

    /** The text the button shows in [phase]. Working keeps the resting label beside a spinner. */
    fun label(
        phase: ActionButtonPhase,
        label: String,
        doneLabel: String,
    ): String =
        when (phase) {
            ActionButtonPhase.Idle, ActionButtonPhase.Working -> label
            ActionButtonPhase.Done -> doneLabel
            ActionButtonPhase.Failed -> FAILED_LABEL
        }

    /** Runs [action] and reports Done when it returned true, otherwise Failed; thrown errors fail. */
    suspend fun outcome(action: suspend () -> Boolean): ActionButtonPhase =
        try {
            if (action()) ActionButtonPhase.Done else ActionButtonPhase.Failed
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            ActionButtonPhase.Failed
        }
}

/**
 * A button for an action with no other visible result, such as saving a file or sending a test.
 * It shows a spinner while [onAction] runs, then a check and [doneLabel] ("Saved", "Sent") or
 * "Try again", and returns to [label] after three seconds. TalkBack hears [doneMessage] or the
 * failure through a polite live region. Every label is laid out in the same cell, so the button
 * never changes width. A button whose action navigates or visibly changes the screen uses a
 * plain [Button] instead, because that change is the feedback.
 */
@Composable
internal fun ActionButton(
    label: String,
    doneLabel: String,
    doneMessage: String,
    onAction: suspend () -> Boolean,
    modifier: Modifier = Modifier,
    style: ActionButtonStyle = ActionButtonStyle.Filled,
    enabled: Boolean = true,
    @DrawableRes icon: Int? = null,
) {
    val previewPhase = LocalActionButtonPreviewPhase.current
    var phase by remember { mutableStateOf(previewPhase ?: ActionButtonPhase.Idle) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(phase) {
        if (phase == ActionButtonPhase.Done || phase == ActionButtonPhase.Failed) {
            delay(ActionButtonRules.RESET_MS)
            phase = ActionButtonPhase.Idle
        }
    }
    val onClick: () -> Unit = {
        if (phase != ActionButtonPhase.Working) {
            phase = ActionButtonPhase.Working
            scope.launch { phase = ActionButtonRules.outcome(onAction) }
        }
    }
    val content: @Composable () -> Unit = {
        ActionButtonContent(phase, label, doneLabel, icon)
        ActionButtonAnnouncement(phase, doneMessage)
    }
    val buttonEnabled = enabled && phase != ActionButtonPhase.Working
    when (style) {
        ActionButtonStyle.Filled -> Button(onClick, modifier, buttonEnabled) { content() }
        ActionButtonStyle.Tonal -> FilledTonalButton(onClick, modifier, buttonEnabled) { content() }
        ActionButtonStyle.Outlined -> OutlinedButton(onClick, modifier, buttonEnabled) { content() }
    }
}

/**
 * Lays every label in one cell: the invisible ones hold the width, and the visible one cross-fades
 * between phases.
 */
@Composable
private fun ActionButtonContent(
    phase: ActionButtonPhase,
    label: String,
    doneLabel: String,
    @DrawableRes icon: Int?,
) {
    Box(contentAlignment = Alignment.Center) {
        listOf(label, doneLabel, ActionButtonRules.FAILED_LABEL).forEach { text ->
            ActionButtonRow(
                text,
                R.drawable.ic_check_rounded,
                working = false,
                Modifier.alpha(0f).clearAndSetSemantics {},
            )
        }
        AnimatedContent(
            targetState = phase,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "action-button",
        ) { shown ->
            ActionButtonRow(
                ActionButtonRules.label(shown, label, doneLabel),
                icon =
                    when (shown) {
                        ActionButtonPhase.Done -> R.drawable.ic_check_rounded
                        ActionButtonPhase.Failed -> R.drawable.ic_replay_rounded
                        else -> icon
                    },
                working = shown == ActionButtonPhase.Working,
            )
        }
    }
}

@Composable
private fun ActionButtonRow(
    text: String,
    @DrawableRes icon: Int?,
    working: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(ButtonDefaults.IconSpacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            working -> {
                CircularProgressIndicator(
                    Modifier.size(ButtonDefaults.IconSize),
                    strokeWidth = 2.dp,
                    color = LocalContentColor.current,
                )
            }

            icon != null -> {
                Icon(
                    painterResource(icon),
                    contentDescription = null,
                    modifier = Modifier.size(ButtonDefaults.IconSize),
                )
            }
        }
        Text(text)
    }
}

/** An invisible node whose text changes only on Done or Failed, so TalkBack speaks the result. */
@Composable
private fun ActionButtonAnnouncement(
    phase: ActionButtonPhase,
    doneMessage: String,
) {
    val message =
        when (phase) {
            ActionButtonPhase.Done -> doneMessage
            ActionButtonPhase.Failed -> "That didn’t work. ${ActionButtonRules.FAILED_LABEL}."
            else -> ""
        }
    Box(
        Modifier.size(0.dp).semantics {
            liveRegion = LiveRegionMode.Polite
            if (message.isNotEmpty()) contentDescription = message
        },
    )
}

/** A Material Symbols Rounded icon at the start of a button, sized and spaced by Material 3. */
@Composable
internal fun ButtonLeadingIcon(
    @DrawableRes icon: Int,
) {
    Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
}
