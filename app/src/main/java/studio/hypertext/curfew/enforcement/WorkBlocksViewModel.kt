package studio.hypertext.curfew.enforcement

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import studio.hypertext.curfew.docket.DocketConnection
import java.util.UUID
import javax.inject.Inject

/** A launchable app the owner can put on an allow list. */
data class PickableApp(
    val packageName: String,
    val name: String,
    val category: AppCategory? = null,
)

/**
 * Platform facts the work-block settings need beyond stored settings: calendar access, the
 * calendar list, launchable apps, and Docket's connection state. They are refreshed on resume
 * because the owner can change any of them outside Curfew.
 */
internal data class WorkBlockPlatformState(
    val apps: List<PickableApp> = emptyList(),
    val usageMinutes: Map<String, Long> = emptyMap(),
    val alwaysWorks: Set<String> = emptySet(),
    val calendarPermission: Boolean = false,
    val calendars: List<CalendarChoice> = emptyList(),
    val docketConnected: Boolean = false,
    val docketMessage: String? = null,
)

/** The work-block settings screen state. */
internal data class WorkBlocksUiState(
    val settings: WorkBlockSettings = WorkBlockSettings(),
    val session: EnforcementSession? = null,
    val platform: WorkBlockPlatformState = WorkBlockPlatformState(),
)

/**
 * Owns edits to the weekly schedule, allow-list profiles, always-allowed apps, calendar choice,
 * and the Docket connection. Every settings edit is one atomic DataStore update. The service's
 * next tick picks up the change, so this model never starts or ends blocks itself except for
 * the owner's explicit manual start.
 */
@HiltViewModel
internal class WorkBlocksViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val preferences: EnforcementPreferences,
        private val docket: DocketConnection,
        private val runtime: ProtectionRuntime,
    ) : ViewModel() {
        private val calendar = CalendarInstanceReader(context)
        private val platform = MutableStateFlow(WorkBlockPlatformState())
        private val browserRequests = Channel<String>(Channel.BUFFERED)

        /** Authorization URLs the screen should open in a browser tab. */
        val docketBrowserRequests = browserRequests.receiveAsFlow()

        val state =
            combine(preferences.workBlockSettingsFlow, preferences.sessionFlow, platform) { settings, session, facts ->
                WorkBlocksUiState(settings, session, facts)
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WorkBlocksUiState())

        /** Re-reads permission, calendars, apps and Docket state; called on every resume. */
        fun refresh() {
            viewModelScope.launch {
                val facts =
                    withContext(Dispatchers.IO) {
                        val apps = launchableApps()
                        WorkBlockPlatformState(
                            apps = apps,
                            usageMinutes = weeklyUsageMinutes(),
                            alwaysWorks = alwaysWorking(apps),
                            calendarPermission = calendar.hasPermission(),
                            calendars = calendar.calendars(),
                            docketConnected = docket.isConnected(),
                        )
                    }
                platform.update { facts.copy(docketMessage = it.docketMessage) }
            }
        }

        fun saveWindow(window: WeeklyWorkWindow) =
            edit { s -> s.copy(schedule = s.schedule.filterNot { it.id == window.id } + window) }

        fun removeWindow(id: String) = edit { s -> s.copy(schedule = s.schedule.filterNot { it.id == id }) }

        fun setDefaultApps(apps: Set<String>) = edit { it.copy(defaultPackages = apps) }

        fun setAlwaysAllowed(apps: Set<String>) = edit { it.copy(alwaysAllowedPackages = apps) }

        /** Saves [apps] under profile [name], creating it when missing. */
        fun saveProfile(
            name: String,
            apps: Set<String>,
        ) = edit { s ->
            val trimmed = name.trim()
            s
                .copy(
                    profiles =
                        s.profiles.filterNot { it.name.equals(trimmed, ignoreCase = true) } +
                            AllowListProfile(trimmed, apps),
                )
        }

        fun removeProfile(name: String) = edit { s -> s.copy(profiles = s.profiles.filterNot { it.name == name }) }

        fun chooseCalendar(id: Long?) = edit { it.copy(calendarId = id) }

        /** Starts a manual block now with the default allow list, merged into any running block. */
        fun startManualBlock(minutes: Int) {
            viewModelScope.launch {
                val now = runtime.wallClockMillis()
                val settings = preferences.readWorkBlockSettings()
                val claim =
                    WorkBlockClaim(
                        key = "manual:${UUID.randomUUID()}",
                        source = WorkBlockSource.MANUAL,
                        label = "Focus",
                        startEpochMs = now,
                        endEpochMs = now + minutes * MS_PER_MINUTE,
                        allowedPackages = settings.allowListFor(null),
                    )
                val result =
                    WorkBlockReconciler.reconcile(
                        current = preferences.readSession(),
                        observed = listOf(claim),
                        suppressedKeys = preferences.readSuppressedClaimKeys(),
                        nowEpochMs = now,
                        nowElapsedMs = runtime.elapsedRealtimeMillis(),
                        newSessionId = { UUID.randomUUID().toString() },
                    )
                preferences.saveReconciliation(result.session, result.suppressedKeys)
            }
        }

        /** Registers with Docket if needed and asks the screen to open the sign-in page. */
        fun connectDocket() {
            viewModelScope.launch {
                runCatching { withContext(Dispatchers.IO) { docket.beginConnect() } }
                    .onSuccess { browserRequests.send(it) }
                    .onFailure {
                        platform.update {
                            it.copy(docketMessage = "Docket could not be reached. Try again in a moment.")
                        }
                    }
            }
        }

        fun disconnectDocket() {
            viewModelScope.launch {
                docket.disconnect()
                refresh()
            }
        }

        private fun edit(transform: (WorkBlockSettings) -> WorkBlockSettings) {
            viewModelScope.launch { preferences.updateWorkBlockSettings(transform) }
        }

        private fun launchableApps(): List<PickableApp> {
            val pm = context.packageManager
            val categories = AppCategoryResolver(context)
            return pm
                .queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .mapNotNull { info ->
                    val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                    if (pkg == context.packageName) {
                        null
                    } else {
                        val category = info.activityInfo?.applicationInfo?.category
                        PickableApp(
                            pkg,
                            info.loadLabel(pm).toString(),
                            category?.let { categories.categoryOf(pkg, it) },
                        )
                    }
                }.distinctBy { it.packageName }
                .sortedBy { it.name.lowercase() }
        }

        /**
         * Foreground minutes per app over the last week, for the picker's "Most used" group. Empty
         * when Usage access is off, and the picker then lists apps alphabetically.
         */
        private fun weeklyUsageMinutes(): Map<String, Long> {
            val usage = context.getSystemService(UsageStatsManager::class.java) ?: return emptyMap()
            val now = System.currentTimeMillis()
            val stats =
                try {
                    usage.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - WEEK_MS, now)
                } catch (_: SecurityException) {
                    null
                }
            return stats
                .orEmpty()
                .groupBy { it.packageName }
                .mapValues { (_, days) -> days.sumOf { it.totalTimeInForeground } / MS_PER_MINUTE }
                .filterValues { it > 0 }
        }

        /** The listed apps that every block leaves open, such as the phone, messages and maps. */
        private fun alwaysWorking(apps: List<PickableApp>): Set<String> {
            val safety = SafetyContextResolver(context).resolve(runtime.elapsedRealtimeMillis(), emptySet())
            return apps.map { it.packageName }.filterTo(mutableSetOf()) {
                EnforcementSafetyPolicy.isPackageExempt(it, safety)
            }
        }

        private companion object {
            const val WEEK_MS = 7L * 24 * 60 * 60 * 1000
            const val MS_PER_MINUTE = 60_000L
        }
    }
