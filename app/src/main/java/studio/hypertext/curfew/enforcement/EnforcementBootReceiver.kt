package studio.hypertext.curfew.enforcement

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Restarts [UsageAccessEnforcementService] after a reboot or an app update. The accessibility
 * backend needs no receiver because Android rebinds that service itself; the Usage access
 * backend is an ordinary foreground service that nothing else would restart. BOOT_COMPLETED is
 * one of the broadcasts Android allows a `specialUse` foreground service to start from.
 */
class EnforcementBootReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action in RESTART_ACTIONS) UsageAccessEnforcementService.sync(context)
    }

    private companion object {
        val RESTART_ACTIONS = setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED)
    }
}
