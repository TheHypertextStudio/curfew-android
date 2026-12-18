package studio.hypertext.curfew.ui

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import studio.hypertext.curfew.R
import studio.hypertext.curfew.enforcement.EnforcementSession
import studio.hypertext.curfew.enforcement.latestFixedEnd
import studio.hypertext.curfew.enforcement.openEndedLabel
import java.util.Date

/** An app the owner can still open during the block. */
internal data class AllowedAppEntry(
    val packageName: String,
    val name: String,
)

/**
 * Everything the block screen shows, resolved from the active block once per composition so the
 * composable stays free of PackageManager and clock calls.
 */
internal data class WorkBlockScreenState(
    val label: String,
    val untilText: String,
    val blockedAppName: String?,
    val allowedApps: List<AllowedAppEntry>,
) {
    /** Resolves names and the end time for [block]. */
    companion object {
        /** Builds the state for [block], naming [blockedPackage] and listing launchable allowed apps. */
        fun from(
            context: Context,
            block: EnforcementSession,
            blockedPackage: String?,
            alwaysAllowed: Set<String>,
        ): WorkBlockScreenState {
            val pm = context.packageManager
            val nameOf = { pkg: String ->
                runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrNull()
            }
            val allowed =
                (block.allowedAppPackages + alwaysAllowed)
                    .filter { it != context.packageName && pm.getLaunchIntentForPackage(it) != null }
                    .mapNotNull { pkg -> nameOf(pkg)?.let { AllowedAppEntry(pkg, it) } }
                    .sortedBy { it.name.lowercase() }
                    .take(MAX_ALLOWED_SHOWN)
            return WorkBlockScreenState(
                label = block.label.ifBlank { "Work block" },
                untilText = untilText(context, block),
                blockedAppName = blockedPackage?.let(nameOf),
                allowedApps = allowed,
            )
        }

        private fun untilText(
            context: Context,
            block: EnforcementSession,
        ): String {
            val end = block.claims.latestFixedEnd()?.let { DateFormat.getTimeFormat(context).format(Date(it)) }
            val task = block.claims.openEndedLabel()
            return when {
                end != null && task != null -> "Until $end, and longer while “$task” is running"
                task != null -> "Until you finish “$task” in Docket"
                end != null -> "Until $end"
                else -> "Until the block ends"
            }
        }

        private const val MAX_ALLOWED_SHOWN = 8
    }
}

/** Callbacks for the block screen; the activity owns navigation and the stop write. */
internal data class WorkBlockScreenActions(
    val onGoHome: () -> Unit,
    val onOpenApp: (String) -> Unit,
    val onEndBlock: () -> Unit,
)

/**
 * The full-screen notice shown after Curfew sends an app Home during a work block. It leads with
 * the block's name and end, says plainly what still works, and keeps the way out visible but
 * quiet.
 */
@Composable
internal fun WorkBlockScreen(
    state: WorkBlockScreenState,
    actions: WorkBlockScreenActions,
) {
    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(CurfewSpacing.SheetPadding),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
                modifier = Modifier.widthIn(max = CurfewPaneRatios.MaxBlockColumnWidth),
            ) {
                WorkBlockHeader(state)
                WorkBlockExplanation(state, actions)
                Button(onClick = actions.onGoHome, modifier = Modifier.fillMaxWidth()) { Text("Back to Home") }
                TextButton(onClick = actions.onEndBlock) { Text("End this block now") }
            }
        }
    }
}

/** Badge, block name and end time. */
@Composable
private fun WorkBlockHeader(state: WorkBlockScreenState) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.size(CurfewPaneRatios.BlockBadgeSize),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(R.drawable.ic_lock_rounded),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
    Text("Work block", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    Text(state.label, style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center)
    Text(
        state.untilText,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

/** What was blocked, what still works, and shortcuts to the allowed apps. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkBlockExplanation(
    state: WorkBlockScreenState,
    actions: WorkBlockScreenActions,
) {
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(
            verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(CurfewSpacing.SheetPadding),
        ) {
            Text(
                text = "${state.blockedAppName ?: "That app"} isn’t on this block’s list, so Curfew sent you Home.",
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = "Calls, messages, maps and Settings still work, along with these:",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight)) {
                state.allowedApps.forEach { app ->
                    SuggestionChip(onClick = { actions.onOpenApp(app.packageName) }, label = { Text(app.name) })
                }
            }
        }
    }
}
