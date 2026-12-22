package studio.hypertext.curfew.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import studio.hypertext.curfew.R
import studio.hypertext.curfew.ui.theme.AppearanceSettings
import studio.hypertext.curfew.ui.theme.PaletteSwatch
import studio.hypertext.curfew.ui.theme.ThemePalette
import studio.hypertext.curfew.ui.theme.paletteSwatch

/** Width threshold above which palette chips flow across a balanced multi-column grid. */
private val PaletteGridTwoColMinWidth = 300.dp

/** Diameter of the borderless three-tone split-circle preview swatch inside a palette tile. */
private val PaletteSwatchSize = 24.dp

/** Neutral warm tonal preview for the device-wallpaper option when another palette is active. */
private val WallpaperPreviewTint = Color(0xFF7D756D)

/**
 * Returns the localized display name for [appearance]'s active palette, suitable for Settings row
 * summaries and accessibility labels.
 */
@Composable
internal fun appearanceSummaryLabel(appearance: AppearanceSettings): String =
    when (appearance.palette) {
        ThemePalette.CURFEW -> stringResource(R.string.settings_appearance_palette_curfew)
        ThemePalette.DUSK -> stringResource(R.string.settings_appearance_palette_dusk)
        ThemePalette.SAGE -> stringResource(R.string.settings_appearance_palette_sage)
        ThemePalette.DYNAMIC -> stringResource(R.string.settings_appearance_palette_dynamic)
    }

/**
 * Dedicated Appearance destination for compact and medium windows where Preferences does not split
 * into List-Detail panes. Always follows the device light/dark mode and lets the user pick a color palette.
 */
@Composable
internal fun AppearanceSettingsScreen(
    appearance: AppearanceSettings,
    supportsWallpaperColors: Boolean,
    onThemePaletteChange: (ThemePalette) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    TaskContent {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = scheme.surfaceContainerLow) {
            AppearanceSettingsContent(
                appearance = appearance,
                supportsWallpaperColors = supportsWallpaperColors,
                onThemePaletteChange = onThemePaletteChange,
                modifier = Modifier.fillMaxWidth().padding(CurfewSpacing.SheetPadding),
            )
        }
    }
}

/**
 * Reusable palette chooser. [AppearanceSettingsScreen] lists the palettes as compact tiles, and
 * the wide Settings detail sheet has room to preview each one. Color previews track [isSystemInDarkTheme] directly.
 */
@Composable
internal fun AppearanceSettingsContent(
    appearance: AppearanceSettings,
    supportsWallpaperColors: Boolean,
    onThemePaletteChange: (ThemePalette) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val palettes =
        buildList {
            add(ThemePalette.CURFEW)
            add(ThemePalette.DUSK)
            add(ThemePalette.SAGE)
            if (supportsWallpaperColors) add(ThemePalette.DYNAMIC)
        }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(CurfewSpacing.CardGap),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tiny)) {
            SettingsSectionLabel(stringResource(R.string.settings_appearance_palette_heading))
            Text(
                text = stringResource(R.string.settings_appearance_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        }
        if (LocalInSettingsDetailPane.current) {
            PalettePreviewGrid(palettes, appearance.palette, onThemePaletteChange)
        } else {
            PaletteTileGrid(palettes, appearance.palette, onThemePaletteChange)
        }
    }
}

/** The palettes as compact tiles, two to a row where they fit. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PaletteTileGrid(
    palettes: List<ThemePalette>,
    selected: ThemePalette,
    onSelect: (ThemePalette) -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth >= PaletteGridTwoColMinWidth) 2 else 1
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            maxItemsInEachRow = columns,
            horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
            verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
        ) {
            palettes.forEach { palette ->
                PaletteOptionTile(
                    palette = palette,
                    selected = palette == selected,
                    previewDark = systemDark,
                    onSelect = { onSelect(palette) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** Palette option card showing a borderless split-circle preview swatch, name, and active checkmark. */
@Composable
private fun PaletteOptionTile(
    palette: ThemePalette,
    selected: Boolean,
    previewDark: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val effectsColor = curfewEffectsSpec<Color>()
    val bg by animateColorAsState(
        targetValue = if (selected) scheme.secondaryContainer else scheme.surfaceContainer,
        animationSpec = effectsColor,
        label = "palette_bg_${palette.storageKey}",
    )
    val border by animateColorAsState(
        targetValue = if (selected) scheme.primary else scheme.outlineVariant,
        animationSpec = effectsColor,
        label = "palette_border_${palette.storageKey}",
    )
    val label = appearanceSummaryLabel(AppearanceSettings(palette))
    val swatch =
        if (palette == ThemePalette.DYNAMIC) {
            PaletteSwatch(
                primary = if (selected) scheme.primary else WallpaperPreviewTint,
                secondary = scheme.tertiaryContainer,
                surface = scheme.secondaryContainer,
            )
        } else {
            paletteSwatch(palette, previewDark)
        }

    Surface(
        modifier =
            modifier
                .heightIn(min = CurfewControls.MinTouchTarget)
                .clip(RoundedCornerShape(CurfewRadii.Tile))
                .semantics { this.selected = selected }
                .clickable(role = Role.RadioButton, onClick = onSelect),
        shape = RoundedCornerShape(CurfewRadii.Tile),
        color = bg,
        border = BorderStroke(if (selected) 2.dp else 1.dp, border),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CurfewSpacing.Compact, vertical = CurfewSpacing.Compact),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
        ) {
            PaletteSwatchIcon(swatch)
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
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
                    modifier = Modifier.size(CurfewControls.CompactIconSize),
                )
            }
        }
    }
}

/** Borderless three-tone split-circle preview depicting one palette option (top half + bottom quadrants). */
@Composable
private fun PaletteSwatchIcon(swatch: PaletteSwatch) {
    Canvas(Modifier.size(PaletteSwatchSize).clip(CircleShape)) {
        drawArc(
            color = swatch.primary,
            startAngle = -180f,
            sweepAngle = 180f,
            useCenter = true,
        )
        drawArc(
            color = swatch.secondary,
            startAngle = 90f,
            sweepAngle = 90f,
            useCenter = true,
        )
        drawArc(
            color = swatch.surface,
            startAngle = 0f,
            sweepAngle = 90f,
            useCenter = true,
        )
    }
}
