package studio.hypertext.curfew.enforcement

import android.app.AppOpsManager
import android.content.Context
import android.os.Process
import android.provider.Settings

/**
 * How Curfew sees which app is in front during a session. Both backends share
 * [EnforcementSafetyPolicy] and [EnforcementEngine]; they differ only in how they learn about
 * the foreground app and how fast they react.
 */
enum class EnforcementBackend {
    /** Curfew's accessibility service is on: Android reports every window change instantly. */
    ACCESSIBILITY,

    /**
     * Accessibility is off (Advanced Protection refuses it), but Usage access and display over
     * apps are granted. [UsageAccessEnforcementService] polls usage events and blocks within
     * about a second.
     */
    USAGE_ACCESS,

    /** Neither path is available, so Curfew cannot block apps. */
    NONE,
    ;

    /** Pure selection so every combination is tested without a device. */
    companion object {
        /**
         * Prefers the accessibility service whenever Android lets it run. The Usage access
         * backend needs both grants: Usage access to see the foreground app, and display over
         * apps so Android lets a background service open the block screen.
         */
        fun select(
            accessibilityEnabled: Boolean,
            usageAccessGranted: Boolean,
            overlayGranted: Boolean,
        ): EnforcementBackend =
            when {
                accessibilityEnabled -> ACCESSIBILITY
                usageAccessGranted && overlayGranted -> USAGE_ACCESS
                else -> NONE
            }
    }
}

/**
 * Reads the grants behind [EnforcementBackend]. Usage access is the `GET_USAGE_STATS` app op,
 * which the owner grants in Settings > Usage access (or `appops set`); display over apps is
 * [Settings.canDrawOverlays]. Advanced Protection restricts neither.
 */
object EnforcementBackendReader {
    /** True when the owner granted Curfew Usage access. */
    fun usageAccessGranted(context: Context): Boolean {
        val appOps = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode =
            runCatching {
                appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            }.getOrDefault(AppOpsManager.MODE_ERRORED)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** True when the owner let Curfew display over other apps. */
    fun overlayGranted(context: Context): Boolean = Settings.canDrawOverlays(context)

    /** True when both fallback grants are in place. */
    fun fallbackGranted(context: Context): Boolean = usageAccessGranted(context) && overlayGranted(context)

    /** Resolves the backend for this phone now. */
    fun read(context: Context): EnforcementBackend =
        EnforcementBackend.select(
            accessibilityEnabled = AccessibilityServiceStatus.isEnabled(context),
            usageAccessGranted = usageAccessGranted(context),
            overlayGranted = overlayGranted(context),
        )
}
