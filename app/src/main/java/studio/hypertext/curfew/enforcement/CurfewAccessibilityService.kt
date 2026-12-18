package studio.hypertext.curfew.enforcement

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import studio.hypertext.curfew.BuildConfig
import studio.hypertext.curfew.MainActivity
import studio.hypertext.curfew.docket.DocketConnection
import studio.hypertext.curfew.security.AndroidKeystoreSecretStore
import studio.hypertext.curfew.sync.CurfewHttpClient

/**
 * Receives Android foreground-window events and applies the opt-in protection policy. It
 * delegates allow and intercept decisions to the policy engine and does not read window
 * content.
 *
 * While Android keeps the service bound it also runs the work-block loop: every few seconds the
 * [WorkBlockCoordinator] asks the schedule, calendar and Docket whether a block should be
 * running and persists the answer. Android rebinds the service after a reboot, so the loop and
 * a resumed block come back without any step from the owner.
 */
class CurfewAccessibilityService : AccessibilityService() {
    private val engine = EnforcementEngine()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var activeSession: EnforcementSession? = null
    private var alwaysAllowed: Set<String> = emptySet()
    private var lastForegroundPackage: String? = null
    private lateinit var preferences: EnforcementPreferences
    private lateinit var safetyResolver: SafetyContextResolver

    override fun onCreate() {
        super.onCreate()
        instance = this
        preferences = EnforcementPreferences(this)
        safetyResolver = SafetyContextResolver(this)
        EnforcementNotificationHelper.ensureChannel(this)

        preferences.sessionFlow
            .onEach { session ->
                val wasActive = activeSession?.state == EnforcementSessionState.ACTIVE
                activeSession = session
                if (session != null && session.state == EnforcementSessionState.ACTIVE) {
                    engine.resetDisarmedState()
                    EnforcementNotificationHelper.showNotification(this, session)
                    // A block that starts while a blocked app is already open gets no new window
                    // event, so check the app that was last in front.
                    if (!wasActive) lastForegroundPackage?.let(::evaluate)
                } else {
                    EnforcementNotificationHelper.dismissNotification(this)
                }
            }.launchIn(serviceScope)
        preferences.workBlockSettingsFlow
            .onEach { alwaysAllowed = it.alwaysAllowedPackages }
            .launchIn(serviceScope)
        startWorkBlockLoop()
    }

    private fun startWorkBlockLoop() {
        val coordinator =
            WorkBlockCoordinator(
                preferences = preferences,
                calendar = CalendarInstanceReader(this),
                docket =
                    DocketConnection(
                        AndroidKeystoreSecretStore(this),
                        CurfewHttpClient.shared,
                        BuildConfig.OAUTH_REDIRECT_SCHEME,
                    ),
                wallClock = System::currentTimeMillis,
                elapsedClock = SystemClock::elapsedRealtime,
            )
        serviceScope.launch(Dispatchers.IO) {
            while (isActive) {
                val wait = runCatching { coordinator.tick() }.getOrDefault(RETRY_AFTER_FAILURE_MS)
                delay(wait)
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val packageName = event.packageName?.toString() ?: return
        lastForegroundPackage = packageName
        evaluate(packageName)
    }

    private fun evaluate(packageName: String) {
        val session = activeSession ?: return
        if (session.state != EnforcementSessionState.ACTIVE) return
        val nowElapsed = SystemClock.elapsedRealtime()
        engine.processEvent(
            packageName = packageName,
            session = session,
            safetyContext = safetyResolver.resolve(nowElapsed, alwaysAllowed),
            currentEpochMs = System.currentTimeMillis(),
            currentElapsedRealtimeMs = nowElapsed,
            onIntercept = { intercept(session, packageName) },
        )
    }

    private fun intercept(
        session: EnforcementSession,
        packageName: String,
    ) {
        performGlobalAction(GLOBAL_ACTION_HOME)
        val screen =
            when (session.purpose) {
                EnforcementPurpose.PROTECTED_WORK -> {
                    WorkBlockActivity.intent(this, packageName)
                }

                EnforcementPurpose.BEDTIME -> {
                    Intent(this, MainActivity::class.java).apply {
                        action = ACTION_SHOW_ENFORCEMENT
                        addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                Intent.FLAG_ACTIVITY_CLEAR_TOP,
                        )
                        putExtra(EXTRA_INTERCEPTED_PACKAGE, packageName)
                    }
                }
            }
        startActivity(screen)
    }

    override fun onInterrupt() {
        // Accessibility feedback interrupted
    }

    override fun onDestroy() {
        instance = null
        serviceScope.cancel()
        EnforcementNotificationHelper.dismissNotification(this)
        super.onDestroy()
    }

    companion object {
        const val ACTION_SHOW_ENFORCEMENT = studio.hypertext.curfew.ACTION_SHOW_ENFORCEMENT
        const val EXTRA_INTERCEPTED_PACKAGE = "studio.hypertext.curfew.extra.INTERCEPTED_PACKAGE"

        /** A failed tick (storage or provider error) retries on the idle cadence. */
        private const val RETRY_AFTER_FAILURE_MS = 30_000L

        @Volatile
        private var instance: CurfewAccessibilityService? = null

        fun disarmActiveSession() {
            instance?.engine?.emergencyDisarmInMemory()
        }
    }
}
