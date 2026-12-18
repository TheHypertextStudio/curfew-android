package studio.hypertext.curfew.enforcement

/**
 * Interface abstracting accessibility service status check for testability.
 */
fun interface AccessibilityChecker {
    fun isEnabled(): Boolean
}

/**
 * Reads whether protection can run, given whether the owner already tried to turn the service
 * on. Abstracted so the view model is tested without Android.
 */
fun interface ProtectionAvailabilityChecker {
    fun read(ownerAskedToEnable: Boolean): ProtectionAvailability
}
