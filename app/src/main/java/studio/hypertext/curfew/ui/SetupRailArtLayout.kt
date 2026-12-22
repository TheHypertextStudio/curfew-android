package studio.hypertext.curfew.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp

/** True while a large symbol already stands beside the task, so its introduction skips the small one. */
internal val LocalSetupArtShown = compositionLocalOf { false }

/**
 * A setup task with little more than one decision, beside the navigation rail: its symbol fills a
 * tall panel, and the text and buttons stay together next to it, centered on the panel's height.
 */
@Composable
internal fun SetupRailArtLayout(
    art: Int,
    viewport: Dp,
    purposeSlot: @Composable () -> Unit,
    workSlot: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxSize().padding(CurfewSpacing.Compact)) {
        Surface(
            modifier = Modifier.weight(CurfewPaneRatios.SUPPORTING_SECONDARY_WEIGHT).fillMaxHeight(),
            shape = MaterialTheme.shapes.extraLarge,
            color = scheme.secondaryContainer,
            contentColor = scheme.onSecondaryContainer,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(painterResource(art), null, modifier = Modifier.size(CurfewPaneRatios.SetupArtSize))
            }
        }
        Box(Modifier.weight(CurfewPaneRatios.SUPPORTING_PRIMARY_WEIGHT).fillMaxHeight()) {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState(LocalTaskInitialScroll.current))
                    .heightIn(min = viewport - CurfewSpacing.Compact * 2),
                verticalArrangement = Arrangement.Center,
            ) {
                CompositionLocalProvider(LocalSetupArtShown provides true) { purposeSlot() }
                workSlot()
            }
        }
    }
}
