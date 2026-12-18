package studio.hypertext.curfew.enforcement

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/**
 * Reads which installed apps are calling apps (they provide a telecom ConnectionService) or
 * device companions (they provide a CompanionDeviceService), so [AppCategory.classify] can keep
 * them out of category choices. The picker and the enforcement host both use this, so a
 * category means the same apps in both places.
 */
class AppCategoryResolver(
    private val context: Context,
) {
    private val communicationPackages: Set<String> by lazy {
        services(CONNECTION_SERVICE) + services(COMPANION_SERVICE)
    }

    /** The category [packageName] counts under, or null when it counts under none. */
    fun categoryOf(
        packageName: String,
        androidCategory: Int,
    ): AppCategory? = AppCategory.classify(packageName, androidCategory, communicationPackages)

    private fun services(action: String): Set<String> =
        context.packageManager
            .queryIntentServices(Intent(action), PackageManager.MATCH_ALL)
            .mapNotNullTo(mutableSetOf()) { it.serviceInfo?.packageName }

    private companion object {
        const val CONNECTION_SERVICE = "android.telecom.ConnectionService"
        const val COMPANION_SERVICE = "android.companion.CompanionDeviceService"
    }
}
