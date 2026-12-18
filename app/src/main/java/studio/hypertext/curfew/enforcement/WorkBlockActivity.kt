package studio.hypertext.curfew.enforcement

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import studio.hypertext.curfew.persistence.CurfewPreferences
import studio.hypertext.curfew.ui.WorkBlockScreen
import studio.hypertext.curfew.ui.WorkBlockScreenActions
import studio.hypertext.curfew.ui.WorkBlockScreenState
import studio.hypertext.curfew.ui.theme.AppearanceSettings
import studio.hypertext.curfew.ui.theme.CurfewTheme

/**
 * Curfew's block screen for protected work. The accessibility service opens it right after it
 * sends a blocked app Home. It names the block, says when it ends, lists the apps that still
 * work, and offers the way out. It is its own activity, excluded from recents, so it never
 * drags the rest of Curfew into the foreground and closes itself once the block is over.
 */
class WorkBlockActivity : ComponentActivity() {
    private var blockedPackage by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        blockedPackage = intent.getStringExtra(EXTRA_BLOCKED_PACKAGE)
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
            CurfewTheme(appearance = prefs?.appearance ?: AppearanceSettings()) {
                active?.let { block ->
                    WorkBlockScreen(
                        state = WorkBlockScreenState.from(this, block, blockedPackage, settings.alwaysAllowedPackages),
                        actions =
                            WorkBlockScreenActions(
                                onGoHome = ::goHome,
                                onOpenApp = ::openApp,
                                onEndBlock = { endBlock(preferences) },
                            ),
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        blockedPackage = intent.getStringExtra(EXTRA_BLOCKED_PACKAGE)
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
        CurfewAccessibilityService.disarmActiveSession()
        lifecycleScope.launch {
            preferences.emergencyStop()
            finish()
        }
    }

    /** Intent factory used by the accessibility service. */
    companion object {
        private const val EXTRA_BLOCKED_PACKAGE = "studio.hypertext.curfew.extra.BLOCKED_PACKAGE"

        /** Opens the block screen for [blockedPackage] from a service context. */
        fun intent(
            context: Context,
            blockedPackage: String,
        ): Intent =
            Intent(context, WorkBlockActivity::class.java)
                .putExtra(EXTRA_BLOCKED_PACKAGE, blockedPackage)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP,
                )
    }
}

/** Distinguishes "session not loaded yet" (null wrapper) from "no session stored" (null inside). */
private data class LoadedSession(
    val session: EnforcementSession?,
)
