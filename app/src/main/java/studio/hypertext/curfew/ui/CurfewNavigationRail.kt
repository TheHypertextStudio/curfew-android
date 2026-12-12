package studio.hypertext.curfew.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.material3.WideNavigationRailValue
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.launch

/**
 * Primary navigation for wide windows with enough height, built on Material 3 Expressive's
 * [WideNavigationRail]. Uses a flat edge on `surfaceContainer` with an expand/collapse toggle
 * in the header and no global FAB.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CurfewNavigationRail(
    currentDestination: CurfewDestination,
    onNavigate: (CurfewDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    val railState = rememberWideNavigationRailState(initialValue = WideNavigationRailValue.Collapsed)
    val expanded = railState.targetValue == WideNavigationRailValue.Expanded
    val headerStart by animateDpAsState(
        targetValue =
            if (expanded) {
                CurfewPaneRatios.RailHeaderExpandedStart
            } else {
                CurfewPaneRatios.RailHeaderCollapsedStart
            },
        animationSpec = curfewSpatialSpec(),
        label = "rail_header_start",
    )
    val scope = rememberCoroutineScope()

    WideNavigationRail(
        modifier = modifier,
        state = railState,
        colors =
            WideNavigationRailDefaults.colors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
        arrangement = Arrangement.Center,
        windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start),
        header = {
            Column(
                horizontalAlignment = Alignment.Start,
                modifier =
                    Modifier.padding(
                        start = headerStart,
                        top = CurfewSpacing.Tight,
                        bottom = CurfewSpacing.Tight,
                    ),
            ) {
                IconButton(
                    onClick = { scope.launch { railState.toggle() } },
                    modifier = Modifier.size(CurfewControls.MinTouchTarget),
                ) {
                    CurfewHorizonMark()
                }
                Spacer(Modifier.height(CurfewSpacing.Tight))
            }
        },
    ) {
        PrimaryNavItems.forEach { item ->
            val label = stringResource(item.labelRes)
            WideNavigationRailItem(
                railExpanded = expanded,
                selected = currentDestination.belongsTo(item.destination),
                onClick = { onNavigate(item.destination) },
                icon = {
                    Icon(
                        painter = painterResource(item.iconRes),
                        contentDescription = null,
                        modifier = Modifier.size(CurfewControls.NavIconSize),
                    )
                },
                label = { Text(text = label, maxLines = 1) },
                modifier = Modifier.semantics { contentDescription = label },
            )
        }
    }
}
