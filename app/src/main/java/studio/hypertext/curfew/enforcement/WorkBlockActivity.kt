package studio.hypertext.curfew.enforcement

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import studio.hypertext.curfew.persistence.CurfewPreferences
import studio.hypertext.curfew.sync.WakeSyncScheduler
import studio.hypertext.curfew.ui.BlockExitWait
import studio.hypertext.curfew.ui.WorkBlockCopy
import studio.hypertext.curfew.ui.WorkBlockScreen
import studio.hypertext.curfew.ui.WorkBlockScreenActions
import studio.hypertext.curfew.ui.WorkBlockScreenState
import studio.hypertext.curfew.ui.theme.AppearanceSettings
import studio.hypertext.curfew.ui.theme.CurfewTheme

/**
 * Curfew's block screen for protected work. Either enforcement backend opens it over an app it
 * blocked. It names the block, shows the time left, lists the apps that still work, and leads
 * back to work. It is its own activity, excluded from recents, so it never
 * drags the rest of Curfew into the foreground and closes itself once the block is over.
 * "End this block" asks for a reason and starts a ten-minute wait ([WorkBlockExitPolicy]);
 * the screen counts it down and ends the block when it runs out unless the owner keeps it.
 */
class WorkBlockActivity : ComponentActivity() {
    private var blockedPackage by mutableStateOf<String?>(null)
    private var blockReason by mutableStateOf<String?>(null)

    /** Bumped when a new intent asks for the exit question, so an open screen shows it too. */
    private var askRequests by mutableIntStateOf(0)
    private val loader by lazy { WorkBlockScreenLoader(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        blockedPackage = intent.getStringExtra(EXTRA_BLOCKED_PACKAGE)
        blockReason = intent.getStringExtra(EXTRA_BLOCK_REASON)
        val preferences = EnforcementPreferences(this)
        val appearance = CurfewPreferences(this).state
        enableEdgeToEdge()
        setContent {
            val prefs by appearance.collectAsStateWithLifecycle(initialValue = null)
            val loaded by remember {
                preferences.sessionFlow.map { LoadedSession(it) }
            }.collectAsStateWithLifecycle(initialValue = null)
            val session = loaded?.session
            val settings by preferences.workBlockSettingsFlow
                .collectAsStateWithLifecycle(initialValue = WorkBlockSettings())
            val active =
                session?.takeIf {
                    it.state == EnforcementSessionState.ACTIVE && it.purpose == EnforcementPurpose.PROTECTED_WORK
                }
            LaunchedEffect(loaded) { if (loaded != null && active == null) finish() }
            var asking by rememberSaveable { mutableStateOf(intent.getBooleanExtra(EXTRA_ASK_EXIT, false)) }
            LaunchedEffect(askRequests) { if (askRequests > 0) asking = true }
            val exitWait = rememberExitWait(preferences, active?.sessionId)
            val now by produceState(System.currentTimeMillis()) {
                while (true) {
                    delay(CLOCK_TICK_MS)
                    value = System.currentTimeMillis()
                }
            }
            val screen by produceState<WorkBlockScreenState?>(
                null,
                active,
                blockedPackage,
                blockReason,
                settings,
                now,
            ) {
                value =
                    active?.let { block ->
                        withContext(Dispatchers.IO) {
                            loader.load(block, blockedPackage, blockReason, settings.alwaysAllowedPackages, now)
                        }
                    }
            }
            CurfewTheme(appearance = prefs?.appearance ?: AppearanceSettings()) {
                val block = active
                val state = screen
                if (block != null && state != null) {
                    WorkBlockScreen(
                        state = state.copy(asking = asking, exitWait = exitWait),
                        actions = actionsFor(block, settings, preferences) { asking = it },
                    )
                }
            }
        }
    }

    /**
     * The pending early exit for the block [sessionId], counted down once a second, or null.
     * When the countdown reaches zero it ends the block; the service tick may get there first.
     */
    @Composable
    private fun rememberExitWait(
        preferences: EnforcementPreferences,
        sessionId: String?,
    ): BlockExitWait? {
        val exitRequest by preferences.exitRequestFlow.collectAsStateWithLifecycle(initialValue = null)
        val request = exitRequest?.takeIf { it.sessionId == sessionId } ?: return null
        val remainingNow = { request.remainingMs(System.currentTimeMillis(), SystemClock.elapsedRealtime()) }
        val remaining by produceState(remainingNow(), request) {
            while (value > 0L) {
                delay(EXIT_TICK_MS)
                value = remainingNow()
            }
        }
        if (remaining == 0L) LaunchedEffect(request) { completeExit(preferences) }
        return BlockExitWait(WorkBlockCopy.exitCountdown(remaining), request.reason)
    }

    /** The block screen's callbacks for [block]; [setAsking] shows or hides the exit question. */
    private fun actionsFor(
        block: EnforcementSession,
        settings: WorkBlockSettings,
        preferences: EnforcementPreferences,
        setAsking: (Boolean) -> Unit,
    ) = WorkBlockScreenActions(
        onBackToWork = { backToWork(block, settings.alwaysAllowedPackages) },
        onOpenApp = ::openApp,
        onEndBlock = { setAsking(true) },
        onRequestExit = { reason ->
            setAsking(false)
            requestExit(preferences, reason)
        },
        onNeverMind = { setAsking(false) },
        onKeepBlock = { lifecycleScope.launch { preferences.cancelExit() } },
    )

    // Covering a video app can push it into picture-in-picture, where it keeps playing over this
    // screen and only an accessibility service could close it. Taking audio focus makes players
    // pause, so the blocked video stops even when its window stays.
    private val pauseOtherPlayers by lazy {
        AudioFocusRequest
            .Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes
                    .Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build(),
            ).setOnAudioFocusChangeListener {}
            .build()
    }

    override fun onResume() {
        super.onResume()
        getSystemService(AudioManager::class.java)?.requestAudioFocus(pauseOtherPlayers)
    }

    override fun onPause() {
        getSystemService(AudioManager::class.java)?.abandonAudioFocusRequest(pauseOtherPlayers)
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_BLOCKED_PACKAGE)?.let { blockedPackage = it }
        if (intent.hasExtra(EXTRA_BLOCK_REASON)) blockReason = intent.getStringExtra(EXTRA_BLOCK_REASON)
        if (intent.getBooleanExtra(EXTRA_ASK_EXIT, false)) askRequests++
    }

    /** Returns to the allowed app used most recently, or Home when there is none to return to. */
    private fun backToWork(
        block: EnforcementSession,
        alwaysAllowed: Set<String>,
    ) {
        lifecycleScope.launch {
            val recent =
                withContext(Dispatchers.IO) {
                    loader.recentAllowedPackage(block, alwaysAllowed, System.currentTimeMillis())
                }
            if (recent != null) openApp(recent) else goHome()
        }
    }

    private fun goHome() {
        startActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        finish()
    }

    private fun openApp(packageName: String) {
        packageManager.getLaunchIntentForPackage(packageName)?.let {
            startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            finish()
        }
    }

    /** Starts the ten-minute wait to end the block, keeping Curfew blocking meanwhile. */
    private fun requestExit(
        preferences: EnforcementPreferences,
        reason: String,
    ) {
        lifecycleScope.launch {
            preferences.requestExit(reason, System.currentTimeMillis(), SystemClock.elapsedRealtime())
        }
    }

    /**
     * Ends the block once its wait has passed. The service tick does the same, so whichever runs
     * first ends it; the session flow then closes this screen.
     */
    private suspend fun completeExit(preferences: EnforcementPreferences) {
        if (preferences.completeExitIfReady(System.currentTimeMillis(), SystemClock.elapsedRealtime())) {
            EnforcementHost.disarmAll()
            WakeSyncScheduler.accelerate(this)
        }
    }

    /** Intent factories used by the enforcement backends, the notification and the Bedtime screen. */
    companion object {
        private const val CLOCK_TICK_MS = 30_000L
        private const val EXIT_TICK_MS = 1_000L

        private const val EXTRA_BLOCKED_PACKAGE = "studio.hypertext.curfew.extra.BLOCKED_PACKAGE"
        private const val EXTRA_BLOCK_REASON = "studio.hypertext.curfew.extra.BLOCK_REASON"

        /** Opens the screen with the "Why do you need to stop?" question showing. */
        private const val EXTRA_ASK_EXIT = "studio.hypertext.curfew.extra.ASK_EXIT"

        /**
         * Opens the block screen at the exit question, for "End early" outside the block screen.
         * An enforcing work block always ends through this wait, never instantly.
         */
        fun exitIntent(context: Context): Intent =
            Intent(context, WorkBlockActivity::class.java)
                .putExtra(EXTRA_ASK_EXIT, true)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP,
                )

        /**
         * Opens the block screen for [blockedPackage] from a service context. [reason] is the
         * work-block judge's sentence for why the app is blocked, when the judge gave one.
         */
        fun intent(
            context: Context,
            blockedPackage: String,
            reason: String? = null,
        ): Intent =
            Intent(context, WorkBlockActivity::class.java)
                .putExtra(EXTRA_BLOCKED_PACKAGE, blockedPackage)
                .putExtra(EXTRA_BLOCK_REASON, reason)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP,
                )
    }
}

/** Distinguishes "session not loaded yet" (null wrapper) from "no session stored" (null inside). */
private data class LoadedSession(
    val session: EnforcementSession?,
)
