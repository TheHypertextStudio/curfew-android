package studio.hypertext.curfew.enforcement

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Restarts [UsageAccessEnforcementService] after a reboot or an app update. The accessibility
 * backend needs no receiver because Android rebinds that service itself; the Usage access
 * backend is an ordinary foreground service that nothing else would restart.
 *
 * The receiver is direct-boot aware and listens for LOCKED_BOOT_COMPLETED, which Android sends
 * right after boot. BOOT_COMPLETED arrived about 70 s after boot on the Pixel, and every app
 * was usable in that gap. Both broadcasts let a `specialUse` foreground service start, and
 * [UsageAccessEnforcementService.sync] is idempotent, so the later one changes nothing.
 */
class EnforcementBootReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action in RESTART_ACTIONS) UsageAccessEnforcementService.sync(context)
    }

    private companion object {
        val RESTART_ACTIONS =
            setOf(
                Intent.ACTION_LOCKED_BOOT_COMPLETED,
                Intent.ACTION_BOOT_COMPLETED,
                Intent.ACTION_MY_PACKAGE_REPLACED,
            )
    }
}
