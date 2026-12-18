package studio.hypertext.curfew.enforcement

/**
 * Policy result for one foreground event. Allow is the safe default when protection is
 * inactive, uncertain, or exempt.
 */
enum class InterceptionDecision {
    INTERCEPT,
    ALLOW,
}

/**
 * Snapshot of platform facts relevant to safe interception, such as the active call, launcher,
 * dialer, or navigation app. The pure policy reads it without asking Android directly.
 * [SafetyContextResolver] fills it from role holders and `<queries>`-scoped intent resolution;
 * [ownerAlwaysAllowedPackages] holds the authenticator and banking apps the owner picked.
 */
data class SafetyContext(
    val curfewPackage: String,
    val defaultDialerPackage: String? = null,
    val defaultSmsPackage: String? = null,
    val homePackages: Set<String> = emptySet(),
    val activeNavigationPackages: Set<String> = emptySet(),
    val autofillServicePackages: Set<String> = emptySet(),
    val isInCall: Boolean = false,
    val contactsPackages: Set<String> = emptySet(),
    val mapsPackages: Set<String> = emptySet(),
    val settingsPackages: Set<String> = emptySet(),
    val inputMethodPackages: Set<String> = emptySet(),
    val alarmClockPackages: Set<String> = emptySet(),
    val ownerAlwaysAllowedPackages: Set<String> = emptySet(),
)

/**
 * Decides whether a bounded active session may intercept a foreground package. Exempt system
 * apps, calls, and expired sessions are always allowed. Bedtime intercepts only its chosen
 * apps; protected work intercepts everything outside its allowed set and the safety set.
 */
object EnforcementSafetyPolicy {
    /**
     * Permanent system & emergency safety packages that must never be intercepted
     * under any circumstances, preserving user safety and system control.
     */
    private val CORE_SYSTEM_PACKAGES =
        setOf(
            "android",
            "com.android.systemui",
            "com.android.settings",
            "com.google.android.settings",
            "com.android.phone",
            "com.android.server.telecom",
            "com.android.emergency",
            "com.google.android.apps.safetyhub",
            "com.google.android.permissioncontroller",
            "com.android.permissioncontroller",
        )

    /**
     * Authenticator apps. Android has no role that names them, and locking one out at bedtime or
     * in a work block can lock the owner out of a sign-in, so these are always open.
     */
    val AUTHENTICATOR_PACKAGES =
        setOf(
            "com.google.android.apps.authenticator2",
            "com.azure.authenticator",
            "com.authy.authy",
            "com.duosecurity.duomobile",
            "com.okta.android.auth",
            "com.beemdevelopment.aegis",
            "com.twofasapp",
            "com.bitwarden.authenticator",
            "me.proton.android.authenticator",
            "com.yubico.yubioath",
            "com.lastpass.authenticator",
            "org.fedorahosted.freeotp",
        )

    fun isPackageExempt(
        packageName: String,
        safetyContext: SafetyContext,
    ): Boolean {
        if (packageName == safetyContext.curfewPackage) return true
        if (packageName.startsWith("studio.hypertext.curfew")) return true
        if (packageName in CORE_SYSTEM_PACKAGES) return true
        if (safetyContext.defaultDialerPackage != null && packageName == safetyContext.defaultDialerPackage) return true
        if (safetyContext.defaultSmsPackage != null && packageName == safetyContext.defaultSmsPackage) return true
        if (packageName in safetyContext.homePackages) return true
        if (packageName in safetyContext.activeNavigationPackages) return true
        if (packageName in safetyContext.autofillServicePackages) return true
        if (packageName in safetyContext.contactsPackages) return true
        if (packageName in safetyContext.mapsPackages) return true
        if (packageName in safetyContext.settingsPackages) return true
        if (packageName in safetyContext.inputMethodPackages) return true
        if (packageName in safetyContext.alarmClockPackages) return true
        if (packageName in AUTHENTICATOR_PACKAGES) return true
        if (packageName in safetyContext.ownerAlwaysAllowedPackages) return true
        return false
    }

    fun evaluate(
        packageName: String,
        session: EnforcementSession?,
        safetyContext: SafetyContext,
        currentEpochMs: Long,
        currentElapsedRealtimeMs: Long,
        category: AppCategory? = null,
    ): InterceptionDecision {
        if (session == null || session.state != EnforcementSessionState.ACTIVE) {
            return InterceptionDecision.ALLOW
        }

        // Active phone call always suspends interruption
        if (safetyContext.isInCall) {
            return InterceptionDecision.ALLOW
        }

        // Check expiration and rollback bounds
        if (session.isExpired(currentEpochMs, currentElapsedRealtimeMs)) {
            return InterceptionDecision.ALLOW
        }

        // Check safety allowlist
        if (isPackageExempt(packageName, safetyContext)) {
            return InterceptionDecision.ALLOW
        }

        val intercept =
            when (session.purpose) {
                // Bedtime stays a block list: unknown packages remain available.
                EnforcementPurpose.BEDTIME -> {
                    AppSelection.matches(session.chosenAppPackages, packageName, category)
                }

                EnforcementPurpose.PROTECTED_WORK -> {
                    !AppSelection.matches(session.allowedAppPackages, packageName, category)
                }
            }
        return if (intercept) InterceptionDecision.INTERCEPT else InterceptionDecision.ALLOW
    }
}
