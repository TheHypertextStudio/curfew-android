package studio.hypertext.curfew.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.datetime.LocalTime
import studio.hypertext.curfew.R
import studio.hypertext.curfew.ui.theme.AppearanceSettings
import studio.hypertext.curfew.ui.theme.CurfewTheme
import studio.hypertext.curfew.ui.theme.ThemePalette

/** Previews in each row of the palette grid. */
private const val PREVIEW_COLUMNS = 2

/** Width over height of the scene inside each preview. */
private const val PREVIEW_SCENE_RATIO = 1.7f

/** Width, in dp, the scene is laid out at before it scales to its card. */
private const val PREVIEW_SCENE_WIDTH_DP = 260f

/** The wake time every preview shows, so only the colors differ between them. */
private val PreviewWakeTime = LocalTime(7, 0)

/** The palettes as two columns of small Curfew scenes, each drawn in the colors it offers. */
@Composable
internal fun PalettePreviewGrid(
    palettes: List<ThemePalette>,
    selected: ThemePalette,
    onSelect: (ThemePalette) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.PaneGap)) {
        palettes.chunked(PREVIEW_COLUMNS).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.PaneGap)) {
                row.forEach { palette ->
                    PalettePreviewCard(palette, palette == selected, { onSelect(palette) }, Modifier.weight(1f))
                }
                repeat(PREVIEW_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** One palette: its scene, its name and a check when it is the one in use. */
@Composable
private fun PalettePreviewCard(
    palette: ThemePalette,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val effectsColor = curfewEffectsSpec<Color>()
    val container by animateColorAsState(
        targetValue = if (selected) scheme.secondaryContainer else scheme.surfaceContainer,
        animationSpec = effectsColor,
        label = "palette_preview_${palette.storageKey}",
    )
    val outline by animateColorAsState(
        targetValue = if (selected) scheme.primary else scheme.outlineVariant,
        animationSpec = effectsColor,
        label = "palette_preview_outline_${palette.storageKey}",
    )
    val shape = MaterialTheme.shapes.extraLarge
    Surface(
        modifier =
            modifier
                .clip(shape)
                .semantics { this.selected = selected }
                .clickable(role = Role.RadioButton, onClick = onSelect),
        shape = shape,
        color = container,
        border = BorderStroke(if (selected) 2.dp else 1.dp, outline),
    ) {
        Column {
            CurfewTheme(appearance = AppearanceSettings(palette)) { PaletteScene() }
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = CurfewControls.MinTouchTarget)
                        .padding(horizontal = CurfewSpacing.SheetPadding, vertical = CurfewSpacing.Compact),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    appearanceSummaryLabel(AppearanceSettings(palette)),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (selected) scheme.onSecondaryContainer else scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (selected) {
                    Icon(
                        painterResource(R.drawable.ic_check_circle_rounded),
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(CurfewControls.NavIconSize),
                    )
                }
            }
        }
    }
}

/**
 * A small Curfew screen in the surrounding theme: the sunrise, a wake time and a button. It is a
 * picture, so it scales as a whole with the card, ignores the reader's text size and stays silent
 * to screen readers.
 */
@Composable
private fun PaletteScene() {
    val scheme = MaterialTheme.colorScheme
    val still = rememberSunriseMotion(enabled = false, delayMillis = 0)
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .aspectRatio(PREVIEW_SCENE_RATIO)
            .background(scheme.surface)
            .clearAndSetSemantics {},
    ) {
        SunriseLandscape(still, Modifier.matchParentSize())
        val sceneDensity = Density(constraints.maxWidth / PREVIEW_SCENE_WIDTH_DP, fontScale = 1f)
        CompositionLocalProvider(LocalDensity provides sceneDensity) {
            Column(
                Modifier.padding(CurfewSpacing.SheetPadding),
                verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
            ) {
                Text(
                    formatTime(PreviewWakeTime),
                    style = MaterialTheme.typography.headlineLarge,
                    color = scheme.onSurface,
                    maxLines = 1,
                )
                Surface(shape = MaterialTheme.shapes.extraLarge, color = scheme.primary) {
                    Text(
                        stringResource(R.string.pane_alarm),
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onPrimary,
                        modifier = Modifier.padding(horizontal = CurfewSpacing.PaneGap, vertical = CurfewSpacing.Tight),
                    )
                }
            }
        }
    }
}
