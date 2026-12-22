package studio.hypertext.curfew.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import studio.hypertext.curfew.R

/** Side of the tile that stands for the printed code. */
private val CodeTileSize = 128.dp

/** Side of the code symbol inside its tile. */
private val CodeSymbolSize = 72.dp

/**
 * The saved place code inside the Settings detail sheet: its name, whether it is ready, and the
 * two things a person can do with it. Curfew keeps only a digest of the printed code, so the tile
 * shows a symbol and never the code itself.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SavedPlaceCodeCard(
    label: String,
    cameraReady: Boolean,
    busy: Boolean,
    error: String?,
    onReplace: () -> Unit,
    onRemove: () -> Unit,
    onUseForAlarm: (() -> Unit)?,
) {
    val scheme = MaterialTheme.colorScheme
    TaskContent {
        error?.let { TaskMessage(it, error = true) }
        Surface(shape = MaterialTheme.shapes.extraLarge, color = scheme.secondaryContainer) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(CurfewSpacing.SectionPadding),
                verticalArrangement = Arrangement.spacedBy(CurfewSpacing.SectionPadding),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.SectionPadding),
                    verticalArrangement = Arrangement.spacedBy(CurfewSpacing.SheetPadding),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    CodeTile()
                    SavedCodeSummary(label, cameraReady)
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
                    verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tiny),
                ) {
                    onUseForAlarm?.let { Button(onClick = it, enabled = !busy) { Text("Use for alarm") } }
                    OutlinedButton(
                        onClick = onReplace,
                        enabled = !busy,
                        // The default outline and label disappear against secondaryContainer in dark mode.
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = scheme.onSecondaryContainer),
                        border = BorderStroke(1.dp, scheme.outline),
                    ) { Text("Replace code") }
                    TextButton(onClick = onRemove, enabled = !busy) { Text("Remove code") }
                }
            }
        }
    }
}

/** The tile that stands for the printed code. */
@Composable
private fun CodeTile() {
    val scheme = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.extraLarge, color = scheme.surface, contentColor = scheme.onSurface) {
        Box(Modifier.size(CodeTileSize), contentAlignment = Alignment.Center) {
            Icon(
                painterResource(R.drawable.ic_qr_code_scanner_rounded),
                contentDescription = null,
                modifier = Modifier.size(CodeSymbolSize),
            )
        }
    }
}

/** The code's name, its state and what it is for. */
@Composable
private fun SavedCodeSummary(
    label: String,
    cameraReady: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight)) {
        Text(
            label,
            style = MaterialTheme.typography.displaySmall,
            color = scheme.onSecondaryContainer,
            modifier = Modifier.sectionHeading(),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
        ) {
            Icon(
                painterResource(
                    if (cameraReady) R.drawable.ic_check_circle_rounded else R.drawable.ic_photo_camera_rounded,
                ),
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.size(CurfewControls.CompactIconSize),
            )
            Text(
                if (cameraReady) "Ready for your alarm" else "Allow the camera to scan your code.",
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSecondaryContainer,
            )
        }
        Text(
            "Scan it when Sunrise rings. No internet connection needed.",
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSecondaryContainer,
        )
    }
}
