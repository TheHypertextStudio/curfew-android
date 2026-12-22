package studio.hypertext.curfew.ui.theme

import android.provider.Settings
import android.text.format.DateFormat
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import studio.hypertext.curfew.ui.LocalAppLocale
import studio.hypertext.curfew.ui.LocalMotionEnabled
import studio.hypertext.curfew.ui.LocalUse24HourFormat

/**
 * Returns whether Android dynamic wallpaper theming is supported (always `true` at minSdk 33+).
 * Keeps capability queries at the theme boundary so Settings composables stay pure.
 */
internal fun supportsDynamicWallpaperColor(): Boolean = true

/**
 * Applies Curfew's Material 3 expressive theme using [appearance] (defaulting to Curfew's own
 * warm palette and system light/dark mode) and bridges system display preferences into ambient
 * composition locals once at the UI root. Text and icons outside a Surface use the scheme's
 * onSurface color. Compose's own default there is black, which can't be read in dark mode.
 */
@Composable
fun CurfewTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    appearance: AppearanceSettings = AppearanceSettings(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val useDynamic = dynamicColor || (appearance.palette == ThemePalette.DYNAMIC && supportsDynamicWallpaperColor())
    val colorScheme =
        when {
            useDynamic -> {
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            }

            else -> {
                curfewColorScheme(appearance.palette, darkTheme)
            }
        }
    val use24Hour = LocalUse24HourFormat.current ?: DateFormat.is24HourFormat(context)
    val appLocale = LocalAppLocale.current ?: configuration.locales[0]
    val motionEnabled =
        LocalMotionEnabled.current ?: (
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) != 0f
        )
    CompositionLocalProvider(
        LocalUse24HourFormat provides use24Hour,
        LocalAppLocale provides appLocale,
        LocalMotionEnabled provides motionEnabled,
    ) {
        MaterialExpressiveTheme(colorScheme = colorScheme, typography = Typography) {
            CompositionLocalProvider(LocalContentColor provides colorScheme.onSurface, content = content)
        }
    }
}
