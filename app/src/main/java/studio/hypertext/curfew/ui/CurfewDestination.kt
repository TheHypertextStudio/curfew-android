package studio.hypertext.curfew.ui

/**
 * The app's stable navigation keys. The route string is saved with the back stack, so existing
 * values should remain readable across upgrades.
 */
enum class CurfewDestination(
    val route: String,
) {
    Daily("daily"),
    Edit("edit"),
    CheckIn("check-in"),
    Readiness("readiness"),
    Review("review"),
    Settings("settings"),
    Appearance("appearance"),
    Account("account"),
    Enforcement("enforcement"),
    Checkpoints("checkpoints"),
    CheckpointHistory("checkpoint-history"),
    CheckpointEditor("checkpoint-editor"),
    Welcome("welcome"),
    CodeIntro("code-intro"),
    PlaceName("place-name"),
    PlaceCode("place-code"),
    PlaceScan("place-scan"),
    PlaceDone("place-done"),
    ;

    companion object {
        fun fromRoute(route: String): CurfewDestination = entries.firstOrNull { it.route == route } ?: Daily
    }
}

/**
 * Destinations that draw edge to edge with no top bar or navigation: the Sunrise sky screens and
 * the camera. Each provides its own way back (system Back or a close control).
 */
internal val FullBleedDestinations =
    setOf(CurfewDestination.Welcome, CurfewDestination.CodeIntro, CurfewDestination.PlaceScan)
