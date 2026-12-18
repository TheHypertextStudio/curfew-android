package studio.hypertext.curfew.enforcement

import android.content.pm.ApplicationInfo

/**
 * An Android app category that an owner can choose as a whole. A chosen category is stored in the
 * same package set as single apps, as [token], so it also covers apps installed later.
 */
enum class AppCategory(
    val androidCategory: Int,
    val label: String,
    val wholeLabel: String,
) {
    VIDEO(ApplicationInfo.CATEGORY_VIDEO, "Streaming", "All streaming apps"),
    SOCIAL(ApplicationInfo.CATEGORY_SOCIAL, "Social media", "All social media apps"),
    GAMES(ApplicationInfo.CATEGORY_GAME, "Games", "All games"),
    ;

    /** The entry stored in a package set when the whole category is chosen. */
    val token: String get() = TOKEN_PREFIX + name.lowercase()

    companion object {
        private const val TOKEN_PREFIX = "category:"

        /** The category Android reports for an app, or null when Curfew offers no chip for it. */
        fun fromAndroid(category: Int): AppCategory? = entries.firstOrNull { it.androidCategory == category }

        /**
         * The category Curfew counts an app under. Calling apps and device companions are left
         * out even when their makers file them as social, so "Social media" means feeds and
         * not Meet or a watch's app.
         */
        fun classify(
            packageName: String,
            androidCategory: Int,
            communicationPackages: Set<String>,
        ): AppCategory? = if (packageName in communicationPackages) null else fromAndroid(androidCategory)

        /** The categories chosen in [selection]. */
        fun chosenIn(selection: Set<String>): List<AppCategory> = entries.filter { it.token in selection }

        /** True when [entry] is a category token rather than a package name. */
        fun isToken(entry: String): Boolean = entry.startsWith(TOKEN_PREFIX)
    }
}

/** How a stored package set, which may hold category tokens, matches one app. */
object AppSelection {
    fun matches(
        selection: Set<String>,
        packageName: String,
        category: AppCategory?,
    ): Boolean = packageName in selection || (category != null && category.token in selection)
}
