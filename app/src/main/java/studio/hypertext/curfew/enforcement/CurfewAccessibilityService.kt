package studio.hypertext.curfew.enforcement

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * The instant enforcement backend. Android reports every foreground-window change to it, and it
 * can send a blocked app Home before opening the block screen. It does not read window content.
 * Everything else (session state, policy, the work-block loop) lives in the shared
 * [EnforcementHost], which [UsageAccessEnforcementService] also runs when Android refuses this
 * service. Android rebinds it after a reboot, so a resumed block comes back with no step from
 * the owner.
 */
class CurfewAccessibilityService : AccessibilityService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var host: EnforcementHost

    override fun onCreate() {
        super.onCreate()
        // Two hosts would tick the work-block loop twice, so the slower backend steps aside.
        stopService(Intent(this, UsageAccessEnforcementService::class.java))
        host = EnforcementHost(this, serviceScope)
        host.start()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val packageName = event.packageName?.toString() ?: return
        host.onForeground(packageName) { performGlobalAction(GLOBAL_ACTION_HOME) }
    }

    override fun onInterrupt() {
        // Accessibility feedback interrupted
    }

    override fun onDestroy() {
        serviceScope.cancel()
        host.stop()
        EnforcementNotificationHelper.dismissNotification(this)
        super.onDestroy()
        UsageAccessEnforcementService.sync(this)
    }

    /** Intent contract shared with the block screens and notifications. */
    companion object {
        const val ACTION_SHOW_ENFORCEMENT = studio.hypertext.curfew.ACTION_SHOW_ENFORCEMENT
        const val EXTRA_INTERCEPTED_PACKAGE = "studio.hypertext.curfew.extra.INTERCEPTED_PACKAGE"

        /** Opens the Bedtime screen with the question that stopping bedtime takes. */
        const val EXTRA_ASK_TO_STOP = "studio.hypertext.curfew.extra.ASK_TO_STOP"
    }
}
