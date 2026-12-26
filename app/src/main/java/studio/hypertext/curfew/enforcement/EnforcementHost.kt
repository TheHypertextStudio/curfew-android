package studio.hypertext.curfew.enforcement

import android.app.Service
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import studio.hypertext.curfew.MainActivity
import studio.hypertext.curfew.docket.DocketConnection
import studio.hypertext.curfew.enforcement.judge.OnDeviceWorkBlockModels
import studio.hypertext.curfew.enforcement.judge.WorkBlockJudge
import studio.hypertext.curfew.security.AndroidKeystoreSecretStore
import studio.hypertext.curfew.sync.CurfewHttpClient
import studio.hypertext.curfew.sync.WakeSyncScheduler
import java.util.Collections

/**
 * The enforcement work both backends share, hosted by whichever service runs: the session and
 * allow-list state, the policy engine, the work-block reconciliation loop, and the screen a
 * blocked app is replaced with. [CurfewAccessibilityService] and [UsageAccessEnforcementService]
 * differ only in how they learn the foreground package and whether they can send an app Home.
 *
 * [start] must run on the main thread from the host's `onCreate`; the host cancels [scope] in
 * `onDestroy` and then calls [stop]. [onSessionChanged] runs on the main thread after every
 * stored-session change.
 */
class EnforcementHost(
    private val service: Service,
    private val scope: CoroutineScope,
    private val onSessionChanged: (EnforcementSession?) -> Unit = {},
) {
    private val engine = EnforcementEngine()
    private val safetyResolver = SafetyContextResolver(service)
    private var alwaysAllowed: Set<String> = emptySet()
    private var lastForegroundPackage: String? = null
    private val apps = mutableMapOf<String, WorkBlockAppFacts>()
    private val categoryResolver by lazy { AppCategoryResolver(service) }
    private val workBlockGate by lazy {
        WorkBlockGate(
            engine = engine,
            judge = WorkBlockJudge(OnDeviceWorkBlockModels.create(service)),
            scope = scope,
            wallClock = System::currentTimeMillis,
            elapsedClock = SystemClock::elapsedRealtime,
        )
    }

    /** Stored settings and session, readable by the host. */
    val preferences = EnforcementPreferences(service)

    /** The current stored session, or null when none is stored. Main thread only. */
    var activeSession: EnforcementSession? = null
        private set

    /** True while a session is active and may intercept. */
    val isEnforcing: Boolean get() = activeSession?.state == EnforcementSessionState.ACTIVE

    /** Collects the session and settings, and starts the work-block loop. */
    fun start() {
        hosts += this
        EnforcementNotificationHelper.ensureChannel(service)
        preferences.sessionFlow
            .onEach { session ->
                val wasActive = isEnforcing
                activeSession = session
                if (session != null && session.state == EnforcementSessionState.ACTIVE) {
                    engine.resetDisarmedState()
                    if (session.purpose == EnforcementPurpose.PROTECTED_WORK) workBlockGate.prepareModels()
                    EnforcementNotificationHelper.showNotification(service, session)
                } else {
                    EnforcementNotificationHelper.dismissNotification(service)
                }
                onSessionChanged(session)
                // A block that starts while a blocked app is already open gets no new foreground
                // event, so check the app that was last in front.
                if (!wasActive && isEnforcing) lastForegroundPackage?.let(::onForeground)
            }.launchIn(scope)
        preferences.workBlockSettingsFlow
            .onEach {
                alwaysAllowed = it.alwaysAllowedPackages
                // Download the on-device model as soon as work blocks are set up, so the first
                // block already checks apps against its task.
                if (it.schedule.isNotEmpty() || it.calendarId != null) workBlockGate.prepareModels()
            }.launchIn(scope)
        startWorkBlockLoop()
    }

    /** Unregisters this host from [disarmAll]. */
    fun stop() {
        hosts -= this
    }

    /**
     * Reports that [packageName] is in front. When the active session intercepts it, Curfew
     * calls [sendHome] (the accessibility backend's Home action; the Usage access backend has
     * none) and opens the block screen over it.
     */
    fun onForeground(
        packageName: String,
        sendHome: () -> Unit = {},
    ) {
        lastForegroundPackage = packageName
        val session = activeSession ?: return
        if (session.state != EnforcementSessionState.ACTIVE) return
        val nowElapsed = SystemClock.elapsedRealtime()
        if (session.purpose == EnforcementPurpose.PROTECTED_WORK) {
            workBlockGate.onForeground(
                packageName = packageName,
                session = session,
                safety = safetyResolver.resolve(nowElapsed, alwaysAllowed),
                app = appFacts(packageName),
                stillInFront = { it == lastForegroundPackage },
            ) { reason ->
                sendHome()
                service.startActivity(WorkBlockActivity.intent(service, packageName, reason))
            }
            return
        }
        engine.processEvent(
            packageName = packageName,
            session = session,
            safetyContext = safetyResolver.resolve(nowElapsed, alwaysAllowed),
            currentEpochMs = System.currentTimeMillis(),
            currentElapsedRealtimeMs = nowElapsed,
            category = appFacts(packageName).category,
            onIntercept = {
                sendHome()
                service.startActivity(blockScreenIntent(session, packageName))
            },
        )
    }

    // A category choice ("All video apps") is matched by the category Android reports. Apps do
    // not change name or category while installed, so one lookup per package is enough.
    private fun appFacts(packageName: String): WorkBlockAppFacts =
        apps.getOrPut(packageName) {
            try {
                val info = service.packageManager.getApplicationInfo(packageName, 0)
                WorkBlockAppFacts(
                    name = service.packageManager.getApplicationLabel(info).toString(),
                    category = categoryResolver.categoryOf(packageName, info.category),
                    categoryTitle = ApplicationInfo.getCategoryTitle(service, info.category)?.toString(),
                )
            } catch (_: PackageManager.NameNotFoundException) {
                WorkBlockAppFacts()
            }
        }

    private fun blockScreenIntent(
        session: EnforcementSession,
        packageName: String,
    ): Intent =
        when (session.purpose) {
            EnforcementPurpose.PROTECTED_WORK -> {
                WorkBlockActivity.intent(service, packageName, reason = null)
            }

            EnforcementPurpose.BEDTIME -> {
                Intent(service, MainActivity::class.java).apply {
                    action = CurfewAccessibilityService.ACTION_SHOW_ENFORCEMENT
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP,
                    )
                    putExtra(CurfewAccessibilityService.EXTRA_INTERCEPTED_PACKAGE, packageName)
                }
            }
        }

    private fun startWorkBlockLoop() {
        val coordinator =
            WorkBlockCoordinator(
                preferences = preferences,
                calendar = CalendarInstanceReader(service),
                docket =
                    DocketConnection(
                        AndroidKeystoreSecretStore(service),
                        CurfewHttpClient.shared,
                    ),
                wallClock = System::currentTimeMillis,
                elapsedClock = SystemClock::elapsedRealtime,
                onEndedEarly = { WakeSyncScheduler.accelerate(service) },
            )
        scope.launch(Dispatchers.IO) {
            while (isActive) {
                val wait = runCatching { coordinator.tick() }.getOrDefault(RETRY_AFTER_FAILURE_MS)
                delay(wait)
            }
        }
    }

    /** Process-wide registry so an emergency stop reaches whichever backend is running. */
    companion object {
        /** A failed tick (storage or provider error) retries on the idle cadence. */
        private const val RETRY_AFTER_FAILURE_MS = 30_000L

        private val hosts: MutableSet<EnforcementHost> = Collections.synchronizedSet(mutableSetOf())

        /** Stops every running host from intercepting until its next session starts. */
        fun disarmAll() {
            synchronized(hosts) { hosts.forEach { it.engine.emergencyDisarmInMemory() } }
        }
    }
}
