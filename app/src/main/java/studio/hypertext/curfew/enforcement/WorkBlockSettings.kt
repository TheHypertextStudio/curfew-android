package studio.hypertext.curfew.enforcement

import kotlinx.serialization.Serializable

/**
 * A named allow list. A calendar event whose title equals [name] (ignoring case and outer
 * whitespace) uses [packages] instead of the default profile.
 */
@Serializable
data class AllowListProfile(
    val name: String,
    val packages: Set<String>,
)

/**
 * One recurring window in the weekly work schedule. [days] holds ISO day numbers (Monday is 1,
 * Sunday is 7). Minutes count from local midnight; [endMinute] must be greater than
 * [startMinute] and may be 1440 for a window that runs to midnight. [id] is part of every
 * occurrence key, so it must stay stable while the window exists.
 */
@Serializable
data class WeeklyWorkWindow(
    val id: String,
    val days: Set<Int>,
    val startMinute: Int,
    val endMinute: Int,
    val profileName: String? = null,
) {
    /** False for a window that can never produce a block, which the editor refuses to save. */
    val isValid: Boolean
        get() =
            days.isNotEmpty() && days.all { it in 1..7 } && startMinute in 0 until endMinute &&
                endMinute <= MINUTES_PER_DAY

    private companion object {
        const val MINUTES_PER_DAY = 1440
    }
}

/**
 * Everything the owner configures for automatic work blocks. It is stored as one JSON value so
 * a schedule edit and a profile edit can never be half-applied.
 *
 * [alwaysAllowedPackages] is the owner-chosen safety addition (authenticator and banking apps)
 * that stays usable in every block. [calendarId] names the one Android calendar whose events
 * become blocks, and null turns the calendar source off.
 */
@Serializable
data class WorkBlockSettings(
    val defaultPackages: Set<String> = emptySet(),
    val profiles: List<AllowListProfile> = emptyList(),
    val schedule: List<WeeklyWorkWindow> = emptyList(),
    val calendarId: Long? = null,
    val alwaysAllowedPackages: Set<String> = emptySet(),
) {
    /**
     * Resolves the allow list for a block named [name]: the saved profile with that name, or the
     * default profile when none matches.
     */
    fun allowListFor(name: String?): Set<String> {
        val wanted = name?.trim().orEmpty()
        if (wanted.isEmpty()) return defaultPackages
        return profiles.firstOrNull { it.name.trim().equals(wanted, ignoreCase = true) }?.packages ?: defaultPackages
    }
}
