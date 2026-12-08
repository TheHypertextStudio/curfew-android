package studio.hypertext.curfew.sync

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Receives optional FCM wake-sync acceleration ticks in `gms` builds and triggers WorkManager sync
 * only while the user's Android sync controls allow auto-sync.
 */
class GmsWakeMessagingService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        if (message.data["kind"] != "wake-record-available") return
        if (!AndroidSyncPolicy(this).isAutoSyncAllowed()) return
        WakeSyncScheduler.accelerate(this)
        message.data["campaignId"]?.let { campaignId ->
            WakeStatusPollScheduler.schedule(this, campaignId)
        }
    }
}
