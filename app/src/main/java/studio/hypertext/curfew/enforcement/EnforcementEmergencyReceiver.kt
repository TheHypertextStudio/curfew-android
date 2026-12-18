package studio.hypertext.curfew.enforcement

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Handles bedtime's notification stop action. It disarms in memory and persists the stop
 * without requiring the app's screens to be open. Work blocks never end here; their
 * notification opens the exit question on the block screen.
 */
class EnforcementEmergencyReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != ACTION_EMERGENCY_STOP) return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val preferences = EnforcementPreferences(context.applicationContext)
                // A notification posted by an older build can still carry this action during a
                // work block; work blocks end only after their wait, so it does nothing then.
                if (preferences.readSession()?.purpose == EnforcementPurpose.PROTECTED_WORK) return@launch
                EnforcementHost.disarmAll()
                EnforcementNotificationHelper.dismissNotification(context)
                preferences.emergencyStop()
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_EMERGENCY_STOP = "studio.hypertext.curfew.action.EMERGENCY_STOP"
    }
}
