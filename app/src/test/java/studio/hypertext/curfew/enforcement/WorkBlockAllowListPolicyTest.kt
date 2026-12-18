package studio.hypertext.curfew.enforcement

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Tests the allow-list mode that protected work blocks use: every foreground package outside
 * the block's allowed set and the safety set is intercepted, while bedtime keeps its block list.
 */
class WorkBlockAllowListPolicyTest {
    private val curfewPackage = "studio.hypertext.curfew"
    private val start = 1_000_000L
    private val elapsedStart = 10_000L
    private val inside = start + 60_000L
    private val elapsedInside = elapsedStart + 60_000L

    private val safety =
        SafetyContext(
            curfewPackage = curfewPackage,
            defaultDialerPackage = "com.google.android.dialer",
            defaultSmsPackage = "com.google.android.apps.messaging",
            homePackages = setOf("com.google.android.apps.nexuslauncher"),
            contactsPackages = setOf("com.google.android.contacts"),
            mapsPackages = setOf("com.google.android.apps.maps"),
            settingsPackages = setOf("com.android.settings"),
            inputMethodPackages = setOf("com.google.android.inputmethod.latin"),
            ownerAlwaysAllowedPackages = setOf("com.azure.authenticator", "com.chase.sig.android"),
        )

    private val workBlock =
        EnforcementSession(
            sessionId = "work-1",
            purpose = EnforcementPurpose.PROTECTED_WORK,
            startEpochMs = start,
            elapsedRealtimeStartMs = elapsedStart,
            durationMinutes = 60,
            wallClockExpiryEpochMs = start + 60 * 60_000L,
            chosenAppPackages = emptySet(),
            consentRevision = 1,
            state = EnforcementSessionState.ACTIVE,
            label = "Deep work",
            allowedAppPackages = setOf("com.slack", "com.google.android.gm"),
        )

    private fun decide(
        packageName: String,
        session: EnforcementSession? = workBlock,
        context: SafetyContext = safety,
        now: Long = inside,
        elapsed: Long = elapsedInside,
    ) = EnforcementSafetyPolicy.evaluate(packageName, session, context, now, elapsed)

    @Test
    fun `unknown package is intercepted during a work block`() {
        assertEquals(InterceptionDecision.INTERCEPT, decide("com.google.android.youtube"))
        assertEquals(InterceptionDecision.INTERCEPT, decide("com.android.chrome"))
    }

    @Test
    fun `allowed package passes during a work block`() {
        assertEquals(InterceptionDecision.ALLOW, decide("com.slack"))
        assertEquals(InterceptionDecision.ALLOW, decide("com.google.android.gm"))
    }

    @Test
    fun `every safety set role passes during a work block`() {
        val safetyPackages =
            listOf(
                "com.google.android.dialer",
                "com.google.android.apps.messaging",
                "com.google.android.contacts",
                "com.google.android.apps.maps",
                "com.google.android.apps.nexuslauncher",
                "com.android.systemui",
                "com.android.settings",
                "com.google.android.inputmethod.latin",
                "com.azure.authenticator",
                "com.chase.sig.android",
                curfewPackage,
                "android",
                "com.google.android.permissioncontroller",
            )
        safetyPackages.forEach { packageName ->
            assertEquals(packageName, InterceptionDecision.ALLOW, decide(packageName))
        }
    }

    @Test
    fun `active navigation app passes during a work block`() {
        val navigating = safety.copy(activeNavigationPackages = setOf("com.waze"))
        assertEquals(InterceptionDecision.ALLOW, decide("com.waze", context = navigating))
    }

    @Test
    fun `in call context passes during a work block`() {
        val inCall = safety.copy(isInCall = true)
        assertEquals(InterceptionDecision.ALLOW, decide("com.google.android.youtube", context = inCall))
    }

    @Test
    fun `no session passes`() {
        assertEquals(InterceptionDecision.ALLOW, decide("com.google.android.youtube", session = null))
    }

    @Test
    fun `expired session passes`() {
        val afterEnd = workBlock.wallClockExpiryEpochMs
        assertEquals(
            InterceptionDecision.ALLOW,
            decide("com.google.android.youtube", now = afterEnd, elapsed = elapsedStart + 60 * 60_000L),
        )
    }

    @Test
    fun `cancelled work block passes`() {
        val cancelled = workBlock.copy(state = EnforcementSessionState.CANCELLED_EMERGENCY)
        assertEquals(InterceptionDecision.ALLOW, decide("com.google.android.youtube", session = cancelled))
    }

    @Test
    fun `bedtime keeps block list behavior for unknown packages`() {
        val bedtime =
            workBlock.copy(
                purpose = EnforcementPurpose.BEDTIME,
                chosenAppPackages = setOf("com.google.android.youtube"),
                allowedAppPackages = emptySet(),
            )
        assertEquals(InterceptionDecision.ALLOW, decide("com.android.chrome", session = bedtime))
        assertEquals(InterceptionDecision.INTERCEPT, decide("com.google.android.youtube", session = bedtime))
    }
}
