package studio.hypertext.curfew.ui.theme

/**
 * Curated surface and accent color palette persisted in DataStore preferences.
 *
 * [storageKey] is a stable persisted identifier; changing an existing value migrates user state.
 */
enum class ThemePalette(
    val storageKey: String,
) {
    /** Warm cream, ember, toasted cocoa, and charcoal — Curfew's signature default palette. */
    CURFEW("curfew"),

    /** Ember paired with twilight plum and dusty lavender accents. */
    DUSK("dusk"),

    /** Quiet pine, sage moss, and warm linen surfaces. */
    SAGE("sage"),

    /** Derives Material You colors from the device wallpaper on Android 12+. */
    DYNAMIC("dynamic"),
    ;

    companion object {
        /** Decodes a persisted [storageKey], defaulting to [CURFEW] for missing or unknown keys. */
        fun fromKey(raw: String?): ThemePalette = entries.firstOrNull { it.storageKey == raw } ?: CURFEW
    }
}

/**
 * User-selected appearance configuration applied once at [CurfewTheme] roots.
 *
 * Always follows the device's system light/dark mode and defaults to Curfew's warm
 * [ThemePalette.CURFEW] palette unless another palette is chosen in Settings.
 */
data class AppearanceSettings(
    val palette: ThemePalette = ThemePalette.CURFEW,
)
