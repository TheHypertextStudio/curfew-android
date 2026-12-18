package studio.hypertext.curfew.platform

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.UserManager
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Waits for credential-encrypted storage. A direct-boot-aware component (the enforcement boot
 * receiver and service) can run right after a reboot, before the owner unlocks the phone; any
 * DataStore or WorkManager access before then throws. ACTION_USER_UNLOCKED reaches only
 * runtime-registered receivers, so this registers one for the call's lifetime.
 */
object UserUnlock {
    /** True once the owner has unlocked the phone since boot. */
    fun isUnlocked(context: Context): Boolean =
        context.getSystemService(UserManager::class.java)?.isUserUnlocked != false

    /** Runs [block] now if unlocked, otherwise once, on the main thread, when the phone unlocks. */
    fun runWhenUnlocked(
        context: Context,
        block: () -> Unit,
    ) {
        if (isUnlocked(context)) return block()
        val app = context.applicationContext
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    receiverContext: Context,
                    intent: Intent,
                ) {
                    app.unregisterReceiver(this)
                    block()
                }
            }
        app.registerReceiver(receiver, IntentFilter(Intent.ACTION_USER_UNLOCKED), Context.RECEIVER_NOT_EXPORTED)
        // The unlock may land between the check and the registration.
        if (isUnlocked(app)) receiver.onReceive(app, Intent(Intent.ACTION_USER_UNLOCKED))
    }

    /** Suspends until the phone is unlocked. */
    suspend fun awaitUnlocked(context: Context) {
        if (isUnlocked(context)) return
        suspendCancellableCoroutine { cont -> runWhenUnlocked(context) { if (cont.isActive) cont.resume(Unit) } }
    }
}
