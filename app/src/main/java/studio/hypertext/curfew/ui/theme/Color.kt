package studio.hypertext.curfew.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/** Preview swatch colors shown for each curated [ThemePalette] option in Appearance settings. */
internal data class PaletteSwatch(
    val primary: Color,
    val secondary: Color,
    val surface: Color,
)

/** Warm cream, ember, and toasted-earth light palette aligned with Curfew's desktop and web identity. */
internal val CurfewLightColorScheme =
    lightColorScheme(
        primary = Color(0xFFA83B1B),
        onPrimary = Color(0xFFFFF8F2),
        primaryContainer = Color(0xFFFFDCC9),
        onPrimaryContainer = Color(0xFF3B1003),
        secondary = Color(0xFF755745),
        onSecondary = Color(0xFFFFF8F2),
        secondaryContainer = Color(0xFFF2DFCE),
        onSecondaryContainer = Color(0xFF2C190D),
        tertiary = Color(0xFF6D5B30),
        onTertiary = Color(0xFFFFF9ED),
        tertiaryContainer = Color(0xFFF7E2B2),
        onTertiaryContainer = Color(0xFF251B02),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        surface = Color(0xFFFBF7EF),
        onSurface = Color(0xFF29221F),
        onSurfaceVariant = Color(0xFF65574F),
        outline = Color(0xFF85746A),
        outlineVariant = Color(0xFFD8CBC0),
        surfaceContainerLowest = Color(0xFFFFFDF9),
        surfaceContainerLow = Color(0xFFF4EEE4),
        surfaceContainer = Color(0xFFEEE5D9),
        surfaceContainerHigh = Color(0xFFE6DACD),
        surfaceContainerHighest = Color(0xFFDED0C1),
        background = Color(0xFFFBF7EF),
        onBackground = Color(0xFF29221F),
        surfaceVariant = Color(0xFFEEE5D9),
        surfaceTint = Color(0xFFA83B1B),
        inverseSurface = Color(0xFF1C1917),
        inverseOnSurface = Color(0xFFF6EEE3),
        inversePrimary = Color(0xFFFFB58E),
        surfaceBright = Color(0xFFFFFDF9),
        surfaceDim = Color(0xFFE6DACD),
        scrim = Color(0xFF000000),
        primaryFixed = Color(0xFFFFDCC9),
        primaryFixedDim = Color(0xFFFFDCC9),
        onPrimaryFixed = Color(0xFF3B1003),
        onPrimaryFixedVariant = Color(0xFF3B1003),
        secondaryFixed = Color(0xFFF2DFCE),
        secondaryFixedDim = Color(0xFFF2DFCE),
        onSecondaryFixed = Color(0xFF2C190D),
        onSecondaryFixedVariant = Color(0xFF2C190D),
        tertiaryFixed = Color(0xFFF7E2B2),
        tertiaryFixedDim = Color(0xFFF7E2B2),
        onTertiaryFixed = Color(0xFF251B02),
        onTertiaryFixedVariant = Color(0xFF251B02),
    )

/** Warm espresso, ember peach, and toasted cocoa dark palette without purple/plum bleed. */
internal val CurfewDarkColorScheme =
    darkColorScheme(
        primary = Color(0xFFFFB58E),
        onPrimary = Color(0xFF572009),
        primaryContainer = Color(0xFF783013),
        onPrimaryContainer = Color(0xFFFFDCC9),
        secondary = Color(0xFFE2C1AB),
        onSecondary = Color(0xFF412A1C),
        secondaryContainer = Color(0xFF4B372B),
        onSecondaryContainer = Color(0xFFF7E3D4),
        tertiary = Color(0xFFDFC486),
        onTertiary = Color(0xFF3D2F09),
        tertiaryContainer = Color(0xFF55441B),
        onTertiaryContainer = Color(0xFFF9E4B3),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        surface = Color(0xFF1C1917),
        onSurface = Color(0xFFF6EEE3),
        onSurfaceVariant = Color(0xFFC9BBB0),
        outline = Color(0xFF96867B),
        outlineVariant = Color(0xFF4A4039),
        surfaceContainerLowest = Color(0xFF161311),
        surfaceContainerLow = Color(0xFF231F1C),
        surfaceContainer = Color(0xFF2C2723),
        surfaceContainerHigh = Color(0xFF37312C),
        surfaceContainerHighest = Color(0xFF423B35),
        background = Color(0xFF1C1917),
        onBackground = Color(0xFFF6EEE3),
        surfaceVariant = Color(0xFF2C2723),
        surfaceTint = Color(0xFFFFB58E),
        inverseSurface = Color(0xFFFBF7EF),
        inverseOnSurface = Color(0xFF29221F),
        inversePrimary = Color(0xFFA83B1B),
        surfaceBright = Color(0xFF423B35),
        surfaceDim = Color(0xFF1C1917),
        scrim = Color(0xFF000000),
        primaryFixed = Color(0xFFFFDCC9),
        primaryFixedDim = Color(0xFFFFDCC9),
        onPrimaryFixed = Color(0xFF3B1003),
        onPrimaryFixedVariant = Color(0xFF3B1003),
        secondaryFixed = Color(0xFFF2DFCE),
        secondaryFixedDim = Color(0xFFF2DFCE),
        onSecondaryFixed = Color(0xFF2C190D),
        onSecondaryFixedVariant = Color(0xFF2C190D),
        tertiaryFixed = Color(0xFFF7E2B2),
        tertiaryFixedDim = Color(0xFFF7E2B2),
        onTertiaryFixed = Color(0xFF251B02),
        onTertiaryFixedVariant = Color(0xFF251B02),
    )

/** Sunset ember + twilight lavender/plum opt-in light palette ([ThemePalette.DUSK]). */
internal val DuskLightColorScheme =
    CurfewLightColorScheme.copy(
        secondary = Color(0xFF5B536D),
        onSecondary = Color(0xFFFFF8FF),
        secondaryContainer = Color(0xFFE9DEF5),
        onSecondaryContainer = Color(0xFF211B30),
        tertiary = Color(0xFF76546B),
        onTertiary = Color(0xFFFFF7FC),
        tertiaryContainer = Color(0xFFFFDAEE),
        onTertiaryContainer = Color(0xFF2E1228),
        secondaryFixed = Color(0xFFE9DEF5),
        secondaryFixedDim = Color(0xFFE9DEF5),
        onSecondaryFixed = Color(0xFF211B30),
        onSecondaryFixedVariant = Color(0xFF211B30),
        tertiaryFixed = Color(0xFFFFDAEE),
        tertiaryFixedDim = Color(0xFFFFDAEE),
        onTertiaryFixed = Color(0xFF2E1228),
        onTertiaryFixedVariant = Color(0xFF2E1228),
    )

/** Sunset ember + twilight plum opt-in dark palette ([ThemePalette.DUSK]). */
internal val DuskDarkColorScheme =
    CurfewDarkColorScheme.copy(
        secondary = Color(0xFFCDC0DF),
        onSecondary = Color(0xFF362C45),
        secondaryContainer = Color(0xFF4D435C),
        onSecondaryContainer = Color(0xFFE9DEF5),
        tertiary = Color(0xFFE5B8D3),
        onTertiary = Color(0xFF45263E),
        tertiaryContainer = Color(0xFF5D3C54),
        onTertiaryContainer = Color(0xFFFFDAEE),
        surface = Color(0xFF1E1A20),
        background = Color(0xFF1E1A20),
        surfaceDim = Color(0xFF1E1A20),
        surfaceBright = Color(0xFF3B333E),
        surfaceContainerLowest = Color(0xFF18141A),
        surfaceContainerLow = Color(0xFF252129),
        surfaceContainer = Color(0xFF302A33),
        surfaceContainerHigh = Color(0xFF3B333E),
        surfaceContainerHighest = Color(0xFF443B48),
        surfaceVariant = Color(0xFF302A33),
        outline = Color(0xFFA59498),
        outlineVariant = Color(0xFF50434B),
    )

/** Quiet pine, sage moss, and linen opt-in light palette ([ThemePalette.SAGE]). */
internal val SageLightColorScheme =
    lightColorScheme(
        primary = Color(0xFF356244),
        onPrimary = Color(0xFFF7FBF7),
        primaryContainer = Color(0xFFCDE9D4),
        onPrimaryContainer = Color(0xFF0A2414),
        secondary = Color(0xFF516354),
        onSecondary = Color(0xFFF7FBF7),
        secondaryContainer = Color(0xFFDCE8DB),
        onSecondaryContainer = Color(0xFF152319),
        tertiary = Color(0xFF705D30),
        onTertiary = Color(0xFFFFFBF0),
        tertiaryContainer = Color(0xFFF5E2B8),
        onTertiaryContainer = Color(0xFF261C04),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        surface = Color(0xFFF8F8F2),
        onSurface = Color(0xFF1E241F),
        onSurfaceVariant = Color(0xFF4D584F),
        outline = Color(0xFF778278),
        outlineVariant = Color(0xFFC9D2C8),
        surfaceContainerLowest = Color(0xFFFCFDF9),
        surfaceContainerLow = Color(0xFFF1F3EC),
        surfaceContainer = Color(0xFFE9EDE4),
        surfaceContainerHigh = Color(0xFFE0E5DD),
        surfaceContainerHighest = Color(0xFFD7DDD4),
        background = Color(0xFFF8F8F2),
        onBackground = Color(0xFF1E241F),
        surfaceVariant = Color(0xFFE9EDE4),
        surfaceTint = Color(0xFF356244),
        inverseSurface = Color(0xFF171B18),
        inverseOnSurface = Color(0xFFEFF3EC),
        inversePrimary = Color(0xFF9AD3A9),
        surfaceBright = Color(0xFFFCFDF9),
        surfaceDim = Color(0xFFE0E5DD),
        scrim = Color(0xFF000000),
    )

/** Quiet pine, sage moss, and deep forest charcoal dark palette ([ThemePalette.SAGE]). */
internal val SageDarkColorScheme =
    darkColorScheme(
        primary = Color(0xFF9AD3A9),
        onPrimary = Color(0xFF09361C),
        primaryContainer = Color(0xFF204D30),
        onPrimaryContainer = Color(0xFFCDE9D4),
        secondary = Color(0xFFB8C9BA),
        onSecondary = Color(0xFF233427),
        secondaryContainer = Color(0xFF35483A),
        onSecondaryContainer = Color(0xFFDCE8DB),
        tertiary = Color(0xFFDDC68F),
        onTertiary = Color(0xFF3D300C),
        tertiaryContainer = Color(0xFF54441F),
        onTertiaryContainer = Color(0xFFF5E2B8),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        surface = Color(0xFF171B18),
        onSurface = Color(0xFFEFF3EC),
        onSurfaceVariant = Color(0xFFBFC8BE),
        outline = Color(0xFF8A948A),
        outlineVariant = Color(0xFF3D473E),
        surfaceContainerLowest = Color(0xFF121513),
        surfaceContainerLow = Color(0xFF1D221E),
        surfaceContainer = Color(0xFF242A25),
        surfaceContainerHigh = Color(0xFF2E3530),
        surfaceContainerHighest = Color(0xFF363D37),
        background = Color(0xFF171B18),
        onBackground = Color(0xFFEFF3EC),
        surfaceVariant = Color(0xFF242A25),
        surfaceTint = Color(0xFF9AD3A9),
        inverseSurface = Color(0xFFF8F8F2),
        inverseOnSurface = Color(0xFF1E241F),
        inversePrimary = Color(0xFF356244),
        surfaceBright = Color(0xFF363D37),
        surfaceDim = Color(0xFF171B18),
        scrim = Color(0xFF000000),
    )

/** Returns the built-in static [ColorScheme] for [palette] and [darkTheme]. */
internal fun curfewColorScheme(
    palette: ThemePalette,
    darkTheme: Boolean,
): ColorScheme =
    when (palette) {
        ThemePalette.CURFEW -> if (darkTheme) CurfewDarkColorScheme else CurfewLightColorScheme
        ThemePalette.DUSK -> if (darkTheme) DuskDarkColorScheme else DuskLightColorScheme
        ThemePalette.SAGE -> if (darkTheme) SageDarkColorScheme else SageLightColorScheme
        ThemePalette.DYNAMIC -> if (darkTheme) CurfewDarkColorScheme else CurfewLightColorScheme
    }

/** Returns three representative colors rendered as preview dots for [palette] in settings. */
internal fun paletteSwatch(
    palette: ThemePalette,
    darkTheme: Boolean,
): PaletteSwatch {
    val scheme = curfewColorScheme(palette, darkTheme)
    return PaletteSwatch(
        primary = scheme.primary,
        secondary = scheme.secondary,
        surface = scheme.primaryContainer,
    )
}
