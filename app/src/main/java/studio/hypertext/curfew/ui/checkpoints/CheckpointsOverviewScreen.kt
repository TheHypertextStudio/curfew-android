package studio.hypertext.curfew.ui.checkpoints

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import studio.hypertext.curfew.R
import studio.hypertext.curfew.checkpoint.CheckpointDraft

/**
 * The Checkpoints overview. The app shell supplies the title and navigation, so this draws only
 * its content: one column on phones, two columns on medium windows, and a list beside a live
 * prompt preview on expanded windows.
 */
@Composable
internal fun CheckpointsOverviewScreen(
    state: CheckpointsOverviewUiState,
    actions: CheckpointsOverviewActions,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        when {
            maxWidth >= EXPANDED_WIDTH -> ExpandedOverview(state, actions)
            else -> CompactOrMediumOverview(
                state = state,
                actions = actions,
                twoColumnCards = maxWidth >= MEDIUM_WIDTH,
                horizontalPadding = if (maxWidth >= MEDIUM_WIDTH) 24.dp else 16.dp,
            )
        }
    }
}

/**
 * Available-width breakpoint at which the overview switches to two-column cards and wider padding.
 * Matches the Material medium window width class lower bound.
 */
private val MEDIUM_WIDTH = 600.dp
/**
 * Available-width breakpoint at which the overview switches to the side-by-side expanded layout.
 * Matches the Material expanded window width class lower bound.
 */
private val EXPANDED_WIDTH = 840.dp

/** Phone and tablet-portrait layout: hero stage first, then the checkpoint cards. */
@Composable
private fun CompactOrMediumOverview(
    state: CheckpointsOverviewUiState,
    actions: CheckpointsOverviewActions,
    twoColumnCards: Boolean,
    horizontalPadding: Dp,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = horizontalPadding, end = horizontalPadding, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (state.alertSetupNeeded) {
            item(key = "alert-setup") { AlertSetupCard(actions.onOpenAlertSetup) }
        }
        item(key = "hero") { NextUpHeroStage(state.definitions, actions) }
        if (twoColumnCards) {
            items(state.definitions.chunked(2), key = { row -> row.joinToString("-") { it.id } }) { rowItems ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    rowItems.forEach { definition ->
                        CheckpointSummaryCard(
                            definition = definition,
                            selected = false,
                            onClick = { actions.onEdit(definition) },
                            onToggle = { enabled -> actions.onToggle(definition, enabled) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        } else {
            items(state.definitions, key = { it.id }) { definition ->
                CheckpointSummaryCard(
                    definition = definition,
                    selected = false,
                    onClick = { actions.onEdit(definition) },
                    onToggle = { enabled -> actions.onToggle(definition, enabled) },
                )
            }
        }
    }
}

/** Expanded layout: the list on the left, the selected checkpoint's prompt preview on the right. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExpandedOverview(state: CheckpointsOverviewUiState, actions: CheckpointsOverviewActions) {
    val locale = LocalConfiguration.current.locales[0]
    var selectedId by rememberSaveable { mutableStateOf(state.definitions.firstOrNull()?.id) }
    LaunchedEffect(state.definitions) {
        if (state.definitions.none { it.id == selectedId }) selectedId = state.definitions.firstOrNull()?.id
    }
    val selected = state.definitions.firstOrNull { it.id == selectedId }

    Row(
        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        LazyColumn(
            modifier = Modifier.weight(1.05f).fillMaxHeight(),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (state.alertSetupNeeded) {
                item(key = "alert-setup") { AlertSetupCard(actions.onOpenAlertSetup) }
            }
            item(key = "hero") { NextUpHeroStage(state.definitions, actions) }
            items(state.definitions, key = { it.id }) { definition ->
                CheckpointSummaryCard(
                    definition = definition,
                    selected = definition.id == selected?.id,
                    onClick = { selectedId = definition.id },
                    onToggle = { enabled -> actions.onToggle(definition, enabled) },
                )
            }
        }
        Column(
            modifier = Modifier.weight(0.95f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (selected != null) {
                val draft = remember(selected) { CheckpointDraft.from(selected) }
                CheckpointPromptPreviewStage(draft = draft, locale = locale) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = { actions.onEdit(selected) }, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                            Icon(painterResource(R.drawable.ic_edit_24), contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.checkpoint_editor_edit_title))
                        }
                        FilledTonalButton(onClick = actions.onNew, modifier = Modifier.heightIn(min = 52.dp)) {
                            Icon(painterResource(R.drawable.ic_add_24), contentDescription = stringResource(R.string.checkpoint_action_new), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            } else {
                Surface(shape = RoundedCornerShape(36.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        DayRhythmDotMatrix(definitions = emptyList())
                        Text(stringResource(R.string.checkpoint_empty_title), style = MaterialTheme.typography.headlineSmallEmphasized)
                        Text(stringResource(R.string.checkpoint_empty_body), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Button(onClick = actions.onNew, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                            Text(stringResource(R.string.checkpoint_action_new))
                        }
                    }
                }
            }
        }
    }
}
