package studio.hypertext.curfew.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import studio.hypertext.curfew.R

@Composable
internal fun CheckInSummary(
    label: String,
    verified: Boolean,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().curfewSharedBounds("check-in-summary"),
        shape = MaterialTheme.shapes.extraLarge,
        // The sheet beside the rail is already surfaceContainerLow, where this card would disappear.
        color =
            if (LocalCurfewHasNavigationRail.current) {
                MaterialTheme.colorScheme.surfaceContainerHigh
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
    ) {
        Row(
            Modifier.padding(20.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painterResource(if (verified) R.drawable.ic_check_circle_rounded else R.drawable.ic_link_rounded),
                null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SettingsCardHeading(label)
                SettingsRowDetail(if (verified) "Connected" else "Connection not tested")
            }
        }
    }
}
