package studio.hypertext.curfew.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationItemIconPosition
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarArrangement
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/**
 * Primary navigation for short landscape windows, such as a phone turned sideways, built on
 * Material 3 Expressive's [ShortNavigationBar]. It shares destination labels and selection
 * behavior with the rail. Labels sit beside their icons and the items are centered, which is the
 * short bar's arrangement for wide windows.
 */
@Composable
fun CurfewNavigationBar(
    currentDestination: CurfewDestination,
    onNavigate: (CurfewDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    ShortNavigationBar(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
        arrangement = ShortNavigationBarArrangement.Centered,
    ) {
        PrimaryNavItems.forEach { item ->
            val label = stringResource(item.labelRes)
            ShortNavigationBarItem(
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
                iconPosition = NavigationItemIconPosition.Start,
                modifier = Modifier.semantics { contentDescription = label },
            )
        }
    }
}
