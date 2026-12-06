package studio.hypertext.curfew.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import studio.hypertext.curfew.R

/**
 * Shows the current destination title, Back, and the compact Settings action. Its labels come
 * from the same resources as navigation and accessibility.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CurfewTopBar(
    currentDestination: CurfewDestination,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    showSettingsAction: Boolean = true,
    onOpenCheckpoints: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (currentDestination == CurfewDestination.Welcome) return

    val title = stringResource(if (currentDestination == CurfewDestination.Daily) R.string.brand_name else currentDestination.paneTitle)
    val settingsLabel = stringResource(R.string.pane_settings)

    TopAppBar(
        modifier = modifier,
        windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        title = {
            if (currentDestination == CurfewDestination.Daily) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CurfewHorizonMark()
                    Text(
                        title,
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Text(
                    title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
            }
        },
        navigationIcon = {
            val isPrimary = PrimaryNavItems.any { it.destination == currentDestination }
            val showBack = if (showSettingsAction) currentDestination != CurfewDestination.Daily else !isPrimary
            if (showBack) {
                IconButton(onClick = onBack) {
                    Icon(painterResource(R.drawable.ic_arrow_back_rounded), stringResource(R.string.nav_back))
                }
            }
        },
        actions = {
            if (currentDestination == CurfewDestination.Daily && showSettingsAction) {
                if (onOpenCheckpoints != null) {
                    val checkpointsLabel = stringResource(R.string.checkpoints_title)
                    FilledTonalIconButton(
                        onClick = onOpenCheckpoints,
                        shapes = IconButtonDefaults.shapes(),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                        modifier = Modifier.padding(end = 4.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_schedule_24), checkpointsLabel)
                    }
                }
                TooltipBox(
                    positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                    tooltip = {
                        PlainTooltip(
                            Modifier.semantics {
                                liveRegion = LiveRegionMode.Assertive
                                paneTitle = settingsLabel
                            },
                        ) { Text(settingsLabel) }
                    },
                    state = rememberTooltipState(),
                ) {
                    FilledTonalIconButton(
                        onClick = onOpenSettings,
                        shapes = IconButtonDefaults.shapes(),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                        modifier = Modifier.padding(end = 8.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_settings_rounded), settingsLabel)
                    }
                }
            }
        },
    )
}
