package studio.hypertext.curfew.enforcement

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import studio.hypertext.curfew.persistence.CurfewPreferences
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
 */
class WorkBlockActivity : ComponentActivity() {
    private var blockedPackage by mutableStateOf<String?>(null)
    private var blockReason by mutableStateOf<String?>(null)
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
                        state = state,
                        actions =
                            WorkBlockScreenActions(
                                onBackToWork = { backToWork(block, settings.alwaysAllowedPackages) },
                                onOpenApp = ::openApp,
                                onEndBlock = { endBlock(preferences) },
                            ),
                    )
                }
            }
        }
    }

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
        blockedPackage = intent.getStringExtra(EXTRA_BLOCKED_PACKAGE)
        blockReason = intent.getStringExtra(EXTRA_BLOCK_REASON)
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

    private fun endBlock(preferences: EnforcementPreferences) {
        EnforcementHost.disarmAll()
        lifecycleScope.launch {
            preferences.emergencyStop()
            finish()
        }
    }

    /** Intent factory used by the accessibility service. */
    companion object {
        private const val CLOCK_TICK_MS = 30_000L

        private const val EXTRA_BLOCKED_PACKAGE = "studio.hypertext.curfew.extra.BLOCKED_PACKAGE"
        private const val EXTRA_BLOCK_REASON = "studio.hypertext.curfew.extra.BLOCK_REASON"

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
