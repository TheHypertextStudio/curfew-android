package studio.hypertext.curfew.ui

import studio.hypertext.curfew.enforcement.AppCategory
import studio.hypertext.curfew.enforcement.AppSelection
import studio.hypertext.curfew.enforcement.PickableApp

/** The picker's three groups, in the order the list shows them. */
internal data class AppPickerSections(
    val chosen: List<PickableApp>,
    val mostUsed: List<PickableApp>,
    val rest: List<PickableApp>,
)

/** A category the picker offers, with the installed apps it covers, most used first. */
internal data class CategoryOption(
    val category: AppCategory,
    val members: List<PickableApp>,
)

/**
 * Grouping, search and summary rules shared by every app list (Bedtime, default work apps, work
 * profiles, always available), kept apart from Compose so they are unit tested.
 */
internal object AppPickerModel {
    /** How many apps "Most used this week" shows at most. */
    const val MOST_USED_LIMIT = 5

    /**
     * "3 h 12 min this week", "2 h this week", "45 min this week": the screen time a picker row
     * shows under the app's name. Null when the app was not used or usage is unknown.
     */
    fun usageLine(minutes: Long?): String? {
        if (minutes == null || minutes <= 0) return null
        val hours = minutes / 60
        val rest = minutes % 60
        val amount =
            when {
                hours == 0L -> "$rest min"
                rest == 0L -> "$hours h"
                else -> "$hours h $rest min"
            }
        return "$amount this week"
    }

    /** How many names a summary line spells out before "and N more". */
    const val SUMMARY_NAMES = 3

    /**
     * Groups [apps] for the picker. [hidden] apps (the ones every block leaves open) never show.
     * Chosen apps come first so the owner sees the current choice, then the apps used most this
     * week, then everything else alphabetically. [query] filters every group by name.
     */
    fun sections(
        apps: List<PickableApp>,
        selection: Set<String>,
        usageMinutes: Map<String, Long>,
        query: String,
        hidden: Set<String>,
    ): AppPickerSections {
        val needle = query.trim()
        val visible =
            apps.filter {
                it.packageName !in hidden && (needle.isEmpty() || it.name.contains(needle, ignoreCase = true))
            }
        val (chosen, others) = visible.partition { AppSelection.matches(selection, it.packageName, it.category) }
        val mostUsed =
            others
                .filter { (usageMinutes[it.packageName] ?: 0) > 0 }
                .sortedByDescending { usageMinutes[it.packageName] }
                .take(MOST_USED_LIMIT)
        val used = mostUsed.mapTo(mutableSetOf()) { it.packageName }
        return AppPickerSections(
            chosen = chosen.sortedBy { it.name.lowercase() },
            mostUsed = mostUsed,
            rest = others.filter { it.packageName !in used }.sortedBy { it.name.lowercase() },
        )
    }

    /** How many member names a category line spells out before "+N". */
    const val MEMBER_NAMES = 3

    /**
     * The categories worth offering: each with the installed apps it covers, used most first, and
     * none with no installed apps, since an empty category would be a choice that does nothing
     * today. [hidden] apps never count as members.
     */
    fun categoryOptions(
        apps: List<PickableApp>,
        usageMinutes: Map<String, Long>,
        hidden: Set<String>,
    ): List<CategoryOption> =
        AppCategory.entries.mapNotNull { category ->
            val members =
                apps
                    .filter { it.category == category && it.packageName !in hidden }
                    .sortedWith(
                        compareByDescending<PickableApp> { usageMinutes[it.packageName] ?: 0L }
                            .thenBy { it.name.lowercase() },
                    )
            if (members.isEmpty()) null else CategoryOption(category, members)
        }

    /** Names a category's members, such as "YouTube, Netflix, Twitch +2". */
    fun memberLine(
        members: List<PickableApp>,
        limit: Int = MEMBER_NAMES,
    ): String {
        val shown = members.take(limit).joinToString(", ") { it.name }
        val more = members.size - limit
        return if (more > 0) "$shown +$more" else shown
    }

    /** [selection] with [packageName] added or removed. */
    fun toggle(
        selection: Set<String>,
        packageName: String,
    ): Set<String> = if (packageName in selection) selection - packageName else selection + packageName

    /**
     * One line naming a choice, such as "Interrupting 4 apps · TikTok, YouTube, X and 1 more" or
     * "Allowing all games (Chess) and 2 apps · Docs, Slack". A chosen category names the installed
     * apps it covers, so the owner sees what "all streaming apps" means on this phone. [verb] is
     * "Interrupting" or "Allowing".
     * Packages that are not installed still count, under their package name only when no
     * installed app supplies a name.
     */
    fun summary(
        verb: String,
        selection: Set<String>,
        apps: List<PickableApp>,
    ): String {
        val categories = AppCategory.chosenIn(selection)
        val names = apps.associate { it.packageName to it.name }
        val chosenApps =
            selection
                .filterNot(AppCategory::isToken)
                .map { names[it] ?: it.substringAfterLast('.').replaceFirstChar(Char::uppercase) }
                .sortedBy { it.lowercase() }
        if (categories.isEmpty() && chosenApps.isEmpty()) return "No apps chosen yet"
        val counts =
            buildList {
                categories.forEach { category ->
                    val whole = category.wholeLabel.replaceFirstChar(Char::lowercase)
                    val members = apps.filter { it.category == category }.sortedBy { it.name.lowercase() }
                    add(if (members.isEmpty()) whole else "$whole (${memberLine(members)})")
                }
                if (chosenApps.isNotEmpty()) add(appCount(chosenApps.size))
            }
        val head = "$verb ${joinWithAnd(counts)}"
        if (chosenApps.isEmpty()) return head
        val shown = chosenApps.take(SUMMARY_NAMES)
        val more = chosenApps.size - shown.size
        val list = if (more > 0) shown.joinToString(", ") + " and $more more" else joinWithAnd(shown)
        return "$head · $list"
    }

    private fun appCount(count: Int) = if (count == 1) "1 app" else "$count apps"

    private fun joinWithAnd(items: List<String>): String =
        when (items.size) {
            0 -> ""
            1 -> items[0]
            else -> items.dropLast(1).joinToString(", ") + " and " + items.last()
        }
}
