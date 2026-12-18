package studio.hypertext.curfew.enforcement

import android.content.Context
import android.os.Build
import android.os.UserManager
import android.security.advancedprotection.AdvancedProtectionManager

/**
 * Whether Curfew can block apps on this phone right now. Every protection surface shows the
 * reason when it is anything but [READY], so a block that cannot enforce never looks active.
 */
enum class ProtectionAvailability {
    /** The accessibility service is on and interception works. */
    READY,

    /** The owner has not turned the service on yet. */
    NEEDS_ACCESS,

    /** Advanced Protection is on, and Android refuses accessibility services that are not accessibility tools. */
    BLOCKED_BY_ADVANCED_PROTECTION,

    /** The owner tried to turn the service on and Android refused, for a reason Curfew cannot name. */
    REFUSED_BY_ANDROID,
    ;

    /** Pure decision so every combination is tested without a device. */
    companion object {
        /**
         * Resolves availability. [advancedProtectionOn] is null where AdvancedProtectionManager
         * is unavailable. [nonToolRestriction] is the user restriction Advanced Protection sets,
         * read as a backstop. [ownerAskedToEnable] records that the owner opened Accessibility
         * settings from Curfew, so a service that is still off afterwards was refused.
         */
        fun resolve(
            serviceEnabled: Boolean,
            advancedProtectionOn: Boolean?,
            nonToolRestriction: Boolean,
            ownerAskedToEnable: Boolean,
        ): ProtectionAvailability =
            when {
                serviceEnabled -> READY
                advancedProtectionOn == true -> BLOCKED_BY_ADVANCED_PROTECTION
                nonToolRestriction && advancedProtectionOn == null -> BLOCKED_BY_ADVANCED_PROTECTION
                nonToolRestriction || ownerAskedToEnable -> REFUSED_BY_ANDROID
                else -> NEEDS_ACCESS
            }
    }
}

/**
 * Reads the platform facts behind [ProtectionAvailability]. AdvancedProtectionManager exists from
 * Android 16 (API 36) and needs the normal QUERY_ADVANCED_PROTECTION_MODE permission. The user
 * restriction string is the platform's hidden `DISALLOW_NON_TOOL_ACCESSIBILITY_SERVICE` key;
 * `hasUserRestriction` accepts any key, so reading it needs no permission.
 */
object ProtectionAvailabilityReader {
    private const val NON_TOOL_ACCESSIBILITY_RESTRICTION = "no_non_tool_accessibility_service"

    /** Returns null when the API is unavailable or the query fails. */
    fun advancedProtectionOn(context: Context): Boolean? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            runCatching { context.getSystemService(AdvancedProtectionManager::class.java)?.isAdvancedProtectionEnabled }
                .getOrNull()
        } else {
            null
        }

    /** True when a policy forbids non-tool accessibility services for this user. */
    fun nonToolRestriction(context: Context): Boolean =
        runCatching {
            context.getSystemService(UserManager::class.java)?.hasUserRestriction(NON_TOOL_ACCESSIBILITY_RESTRICTION) ==
                true
        }.getOrDefault(false)

    /** Resolves availability for this phone now. */
    fun read(
        context: Context,
        ownerAskedToEnable: Boolean,
    ): ProtectionAvailability =
        ProtectionAvailability.resolve(
            serviceEnabled = AccessibilityServiceStatus.isEnabled(context),
            advancedProtectionOn = advancedProtectionOn(context),
            nonToolRestriction = nonToolRestriction(context),
            ownerAskedToEnable = ownerAskedToEnable,
        )
}
