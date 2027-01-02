package studio.hypertext.curfew.enforcement

import android.content.pm.ApplicationInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests the allow-by-default safety rules with deterministic session and platform facts.
 */
class EnforcementSafetyPolicyTest {
    private val curfewPackage = "studio.hypertext.curfew"
    private val chosenApps = setOf("com.zhiliaoapp.musically", "com.instagram.android", "com.twitter.android")

    private val safetyContext =
        SafetyContext(
            curfewPackage = curfewPackage,
            defaultDialerPackage = "com.google.android.dialer",
            defaultSmsPackage = "com.google.android.apps.messaging",
            homePackages = setOf("com.google.android.apps.nexuslauncher"),
            activeNavigationPackages = setOf("com.google.android.apps.maps"),
            autofillServicePackages = setOf("com.1password.android"),
            isInCall = false,
        )

    private val activeSession =
        EnforcementSession(
            sessionId = "session-1",
            purpose = EnforcementPurpose.BEDTIME,
            startEpochMs = 1_000_000L,
            elapsedRealtimeStartMs = 10_000L,
            durationMinutes = 60,
            wallClockExpiryEpochMs = 1_000_000L + (60 * 60 * 1000L),
            chosenAppPackages = chosenApps,
            consentRevision = 1,
            state = EnforcementSessionState.ACTIVE,
        )

    @Test
    fun `intercepts chosen entertainment app during active session`() {
        val decision =
            EnforcementSafetyPolicy.evaluate(
                packageName = "com.zhiliaoapp.musically",
                session = activeSession,
                safetyContext = safetyContext,
                currentEpochMs = 1_100_000L,
                currentElapsedRealtimeMs = 110_000L,
            )
        assertEquals(InterceptionDecision.INTERCEPT, decision)
    }

    @Test
    fun `allows unknown package not in chosen list`() {
        val decision =
            EnforcementSafetyPolicy.evaluate(
                packageName = "com.example.unknownapp",
                session = activeSession,
                safetyContext = safetyContext,
                currentEpochMs = 1_100_000L,
                currentElapsedRealtimeMs = 110_000L,
            )
        assertEquals(InterceptionDecision.ALLOW, decision)
    }

    @Test
    fun `always allows curfew itself`() {
        val decision =
            EnforcementSafetyPolicy.evaluate(
                packageName = curfewPackage,
                session = activeSession,
                safetyContext = safetyContext,
                currentEpochMs = 1_100_000L,
                currentElapsedRealtimeMs = 110_000L,
            )
        assertEquals(InterceptionDecision.ALLOW, decision)
    }

    @Test
    fun `always allows dialer and emergency call packages`() {
        val dialerDecision =
            EnforcementSafetyPolicy.evaluate(
                packageName = "com.google.android.dialer",
                session = activeSession,
                safetyContext = safetyContext,
                currentEpochMs = 1_100_000L,
                currentElapsedRealtimeMs = 110_000L,
            )
        assertEquals(InterceptionDecision.ALLOW, dialerDecision)

        val phoneDecision =
            EnforcementSafetyPolicy.evaluate(
                packageName = "com.android.phone",
                session = activeSession,
                safetyContext = safetyContext,
                currentEpochMs = 1_100_000L,
                currentElapsedRealtimeMs = 110_000L,
            )
        assertEquals(InterceptionDecision.ALLOW, phoneDecision)
    }

    @Test
    fun `always allows messaging and navigation packages`() {
        val smsDecision =
            EnforcementSafetyPolicy.evaluate(
                packageName = "com.google.android.apps.messaging",
                session = activeSession,
                safetyContext = safetyContext,
                currentEpochMs = 1_100_000L,
                currentElapsedRealtimeMs = 110_000L,
            )
        assertEquals(InterceptionDecision.ALLOW, smsDecision)

        val mapsDecision =
            EnforcementSafetyPolicy.evaluate(
                packageName = "com.google.android.apps.maps",
                session = activeSession,
                safetyContext = safetyContext,
                currentEpochMs = 1_100_000L,
                currentElapsedRealtimeMs = 110_000L,
            )
        assertEquals(InterceptionDecision.ALLOW, mapsDecision)
    }

    @Test
    fun `always allows settings, system UI, and home launcher`() {
        val settingsDecision =
            EnforcementSafetyPolicy.evaluate(
                packageName = "com.android.settings",
                session = activeSession,
                safetyContext = safetyContext,
                currentEpochMs = 1_100_000L,
                currentElapsedRealtimeMs = 110_000L,
            )
        assertEquals(InterceptionDecision.ALLOW, settingsDecision)

        val systemUiDecision =
            EnforcementSafetyPolicy.evaluate(
                packageName = "com.android.systemui",
                session = activeSession,
                safetyContext = safetyContext,
                currentEpochMs = 1_100_000L,
                currentElapsedRealtimeMs = 110_000L,
            )
        assertEquals(InterceptionDecision.ALLOW, systemUiDecision)

        val launcherDecision =
            EnforcementSafetyPolicy.evaluate(
                packageName = "com.google.android.apps.nexuslauncher",
                session = activeSession,
                safetyContext = safetyContext,
                currentEpochMs = 1_100_000L,
                currentElapsedRealtimeMs = 110_000L,
            )
        assertEquals(InterceptionDecision.ALLOW, launcherDecision)
    }

    @Test
    fun `allows all apps when in active phone call`() {
        val inCallSafety = safetyContext.copy(isInCall = true)
        val decision =
            EnforcementSafetyPolicy.evaluate(
                packageName = "com.zhiliaoapp.musically",
                session = activeSession,
                safetyContext = inCallSafety,
                currentEpochMs = 1_100_000L,
                currentElapsedRealtimeMs = 110_000L,
            )
        assertEquals(InterceptionDecision.ALLOW, decision)
    }

    @Test
    fun `allows apps when session is cancelled via emergency stop`() {
        val cancelledSession = activeSession.copy(state = EnforcementSessionState.CANCELLED_EMERGENCY)
        val decision =
            EnforcementSafetyPolicy.evaluate(
                packageName = "com.zhiliaoapp.musically",
                session = cancelledSession,
                safetyContext = safetyContext,
                currentEpochMs = 1_100_000L,
                currentElapsedRealtimeMs = 110_000L,
            )
        assertEquals(InterceptionDecision.ALLOW, decision)
    }

    @Test
    fun `allows apps when elapsed realtime exceeds session duration`() {
        val expiredElapsedMs = activeSession.elapsedRealtimeStartMs + (61 * 60 * 1000L)
        val decision =
            EnforcementSafetyPolicy.evaluate(
                packageName = "com.zhiliaoapp.musically",
                session = activeSession,
                safetyContext = safetyContext,
                currentEpochMs = 1_100_000L,
                currentElapsedRealtimeMs = expiredElapsedMs,
            )
        assertEquals(InterceptionDecision.ALLOW, decision)
    }

    @Test
    fun `changing the date or time neither ends nor lengthens a bedtime`() {
        val hour = 60 * 60 * 1000L
        val dates = listOf(activeSession.startEpochMs - 24 * hour, activeSession.startEpochMs + 24 * hour)

        dates.forEach { date ->
            assertEquals(InterceptionDecision.INTERCEPT, decideAt(date, activeSession.elapsedRealtimeStartMs + 1_000L))
            assertEquals(InterceptionDecision.ALLOW, decideAt(date, activeSession.elapsedRealtimeStartMs + hour))
        }
    }

    @Test
    fun `a bedtime that outlived a restart blocks nothing`() {
        val afterRestart = activeSession.elapsedRealtimeStartMs - 1

        assertEquals(InterceptionDecision.ALLOW, decideAt(activeSession.startEpochMs + 1_000L, afterRestart))
    }

    @Test
    fun `a bedtime shows its real end after the time is changed`() {
        val later = activeSession.startEpochMs + 60_000L
        val elapsed = activeSession.elapsedRealtimeStartMs + 60_000L

        assertEquals(activeSession, activeSession.atClock(later, elapsed))
        val moved = activeSession.atClock(later + 7_200_000L, elapsed)
        assertEquals(activeSession.wallClockExpiryEpochMs + 7_200_000L, moved.wallClockExpiryEpochMs)
        assertEquals(moved, moved.atClock(later + 7_200_000L, elapsed))
    }

    @Test
    fun `calls and emergency apps stay open when a bedtime blocks them by name and the clock moved`() {
        val calling = setOf("com.google.android.dialer", "com.android.phone", "com.android.emergency")
        val blocksCalls = activeSession.copy(chosenAppPackages = chosenApps + calling)
        val movedClock = activeSession.startEpochMs + 86_400_000L
        val elapsed = activeSession.elapsedRealtimeStartMs + 1_000L

        calling.forEach {
            assertEquals(InterceptionDecision.ALLOW, decideAt(movedClock, elapsed, it, blocksCalls))
        }
        val inCall = safetyContext.copy(isInCall = true)
        assertEquals(InterceptionDecision.ALLOW, decideAt(movedClock, elapsed, context = inCall))
    }

    private fun decideAt(
        epochMs: Long,
        elapsedMs: Long,
        packageName: String = "com.zhiliaoapp.musically",
        session: EnforcementSession = activeSession,
        context: SafetyContext = safetyContext,
    ): InterceptionDecision = EnforcementSafetyPolicy.evaluate(packageName, session, context, epochMs, elapsedMs)

    @Test
    fun `disarmed after reboot resumes disarmed`() {
        val disarmedSession = activeSession.copy(state = EnforcementSessionState.DISARMED_AFTER_REBOOT)
        val decision =
            EnforcementSafetyPolicy.evaluate(
                packageName = "com.zhiliaoapp.musically",
                session = disarmedSession,
                safetyContext = safetyContext,
                currentEpochMs = 1_100_000L,
                currentElapsedRealtimeMs = 110_000L,
            )
        assertEquals(InterceptionDecision.ALLOW, decision)
    }

    @Test
    fun `a chosen category intercepts apps installed after it was chosen but never safety apps`() {
        val session = activeSession.copy(chosenAppPackages = setOf(AppCategory.VIDEO.token))

        fun decide(
            pkg: String,
            category: AppCategory?,
        ) = EnforcementSafetyPolicy.evaluate(pkg, session, safetyContext, 1_100_000L, 110_000L, category)
        assertEquals(InterceptionDecision.INTERCEPT, decide("com.new.video.app", AppCategory.VIDEO))
        assertEquals(InterceptionDecision.ALLOW, decide("com.new.social.app", AppCategory.SOCIAL))
        assertEquals(InterceptionDecision.ALLOW, decide("com.google.android.apps.maps", AppCategory.VIDEO))
    }

    @Test
    fun `a work block allows every app in an allowed category`() {
        val session =
            activeSession.copy(
                purpose = EnforcementPurpose.PROTECTED_WORK,
                chosenAppPackages = emptySet(),
                allowedAppPackages = setOf(AppCategory.GAMES.token),
            )
        assertEquals(
            InterceptionDecision.ALLOW,
            EnforcementSafetyPolicy
                .evaluate("com.chess", session, safetyContext, 1_100_000L, 110_000L, AppCategory.GAMES),
        )
        assertEquals(
            InterceptionDecision.INTERCEPT,
            EnforcementSafetyPolicy
                .evaluate("com.tiktok", session, safetyContext, 1_100_000L, 110_000L, AppCategory.SOCIAL),
        )
    }

    @Test
    fun alarmClockAndAuthenticatorsAlwaysStayOpen() {
        val context =
            SafetyContext(
                curfewPackage = "studio.hypertext.curfew",
                alarmClockPackages = setOf("com.google.android.deskclock"),
            )
        assertTrue(EnforcementSafetyPolicy.isPackageExempt("com.google.android.deskclock", context))
        assertTrue(EnforcementSafetyPolicy.isPackageExempt("com.google.android.apps.authenticator2", context))
        assertTrue(EnforcementSafetyPolicy.isPackageExempt("com.azure.authenticator", context))
        assertFalse(EnforcementSafetyPolicy.isPackageExempt("com.google.android.youtube", context))
    }

    @Test
    fun callingAppsAndCompanionsNeverCountUnderACategory() {
        val communication =
            setOf("com.google.android.apps.tachyon", "com.google.android.apps.wearables.maestro.companion")
        assertEquals(
            null,
            AppCategory.classify("com.google.android.apps.tachyon", ApplicationInfo.CATEGORY_SOCIAL, communication),
        )
        assertEquals(
            null,
            AppCategory
                .classify(
                    "com.google.android.apps.wearables.maestro.companion",
                    ApplicationInfo.CATEGORY_SOCIAL,
                    communication,
                ),
        )
        assertEquals(
            AppCategory.SOCIAL,
            AppCategory.classify("com.reddit.frontpage", ApplicationInfo.CATEGORY_SOCIAL, communication),
        )
        assertEquals(
            AppCategory.VIDEO,
            AppCategory.classify("com.google.android.youtube", ApplicationInfo.CATEGORY_VIDEO, communication),
        )
    }
}
