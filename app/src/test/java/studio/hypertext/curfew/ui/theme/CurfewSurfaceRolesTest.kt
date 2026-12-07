package studio.hypertext.curfew.ui.theme

import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit invariants for Curfew's color palettes and persisted appearance keys. */
class CurfewSurfaceRolesTest {
    @Test
    fun brightSurfacesHaveHigherLuminanceThanDimSurfacesInAllThemes() {
        val schemes =
            listOf(
                CurfewLightColorScheme,
                CurfewDarkColorScheme,
                DuskLightColorScheme,
                DuskDarkColorScheme,
                SageLightColorScheme,
                SageDarkColorScheme,
            )
        for (colors in schemes) {
            assertTrue(
                "surfaceBright must be lighter than surfaceDim",
                colors.surfaceBright.luminance() > colors.surfaceDim.luminance(),
            )
        }
    }

    @Test
    fun appearanceDefaultsToCurfewPaletteAndRoundTripsKeys() {
        val defaults = AppearanceSettings()
        assertEquals(ThemePalette.CURFEW, defaults.palette)

        assertEquals(ThemePalette.CURFEW, ThemePalette.fromKey(null))
        assertEquals(ThemePalette.CURFEW, ThemePalette.fromKey("unknown"))
        for (palette in ThemePalette.entries) {
            assertEquals(palette, ThemePalette.fromKey(palette.storageKey))
        }
    }
}
