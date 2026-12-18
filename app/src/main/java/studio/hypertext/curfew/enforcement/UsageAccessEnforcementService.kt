package studio.hypertext.curfew.enforcement

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import studio.hypertext.curfew.MainActivity
import studio.hypertext.curfew.R
import studio.hypertext.curfew.platform.UserUnlock

/**
 * The enforcement backend for phones where Android refuses Curfew's accessibility service,
 * which Advanced Protection does. It runs as a foreground service, hosts the shared
 * [EnforcementHost] (so work blocks still start from the schedule, calendar and Docket), and
 * while a session is active polls usage events every [POLL_MS] to find the foreground app. An
 * intercepted app is covered by the block screen; Android lets this service open it because
 * the owner granted display over apps.
 *
 * It stops itself when the accessibility backend becomes available, so two hosts never tick
 * the work-block loop at once. [sync] starts or stops it to match [EnforcementBackendReader].
 */
class UsageAccessEnforcementService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var host: EnforcementHost
    private lateinit var tracker: ForegroundAppTracker
    private var pollJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        promote()
        tracker = ForegroundAppTracker(UsageStatsResumedEventSource(this))
        host = EnforcementHost(this, scope, ::onSessionChanged)
        // Started at LOCKED_BOOT_COMPLETED, this waits only for the unlock, which lands well
        // before the BOOT_COMPLETED broadcast; session state lives in credential storage.
        scope.launch {
            UserUnlock.awaitUnlocked(this@UsageAccessEnforcementService)
            host.start()
            watchBackend()
        }
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        promote()
        return START_STICKY
    }

    private fun promote() {
        ensureIdleChannel(this)
        ServiceCompat.startForeground(
            this,
            IDLE_NOTIFICATION_ID,
            idleNotification(this),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
        )
    }

    private fun onSessionChanged(session: EnforcementSession?) {
        val active = session?.state == EnforcementSessionState.ACTIVE
        if (active && pollJob == null) {
            pollJob = scope.launch { pollForeground() }
        } else if (!active) {
            pollJob?.cancel()
            pollJob = null
            tracker.reset()
        }
    }

    private suspend fun pollForeground() {
        while (scope.isActive) {
            val foreground = withContext(Dispatchers.IO) { tracker.poll(System.currentTimeMillis()) }
            foreground?.let { host.onForeground(it) }
            delay(POLL_MS)
        }
    }

    /** Hands enforcement back to the accessibility service, or stops when the grants go away. */
    private suspend fun watchBackend() {
        while (scope.isActive) {
            delay(BACKEND_CHECK_MS)
            if (EnforcementBackendReader.read(this) != EnforcementBackend.USAGE_ACCESS) stopSelf()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        if (::host.isInitialized) host.stop()
        super.onDestroy()
    }

    /** Start and stop entry points; safe to call from any component at any time. */
    companion object {
        /** Poll cadence during a session: blocks land within about a second. */
        const val POLL_MS = 500L

        private const val BACKEND_CHECK_MS = 30_000L

        /** Stable notification ID for the idle watcher; distinct from the session notification. */
        private const val IDLE_NOTIFICATION_ID = 4002

        /** Stable channel ID; renaming it orphans the owner's channel settings. */
        private const val IDLE_CHANNEL_ID = "curfew_enforcement_watch"

        /**
         * Starts the service when the Usage access backend is selected and stops it otherwise.
         * Called on app start, on resume of the protection screen, after boot and after an
         * update. A start Android refuses (for example from the background without an
         * exemption) is ignored; the next trigger retries.
         */
        fun sync(context: Context) {
            val intent = Intent(context, UsageAccessEnforcementService::class.java)
            if (EnforcementBackendReader.read(context) == EnforcementBackend.USAGE_ACCESS) {
                runCatching { context.startForegroundService(intent) }
            } else {
                context.stopService(intent)
            }
        }

        private fun ensureIdleChannel(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            manager.createNotificationChannel(
                NotificationChannel(
                    IDLE_CHANNEL_ID,
                    context.getString(R.string.enforcement_watch_channel_name),
                    NotificationManager.IMPORTANCE_MIN,
                ).apply { setShowBadge(false) },
            )
        }

        private fun idleNotification(context: Context): Notification =
            NotificationCompat
                .Builder(context, IDLE_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_lock_rounded)
                .setContentTitle(context.getString(R.string.enforcement_watch_title))
                .setContentText(context.getString(R.string.enforcement_watch_body))
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setContentIntent(
                    PendingIntent.getActivity(
                        context,
                        2,
                        Intent(context, MainActivity::class.java).apply {
                            action = CurfewAccessibilityService.ACTION_SHOW_ENFORCEMENT
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        },
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ),
                ).build()
    }
}
