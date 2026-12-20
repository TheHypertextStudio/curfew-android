package studio.hypertext.curfew.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList

/**
 * Destinations that belong to first-run setup. While setup is required, the back stack root must
 * be one of these so Back from the root leaves the app instead of reaching home.
 */
internal val SetupDestinations =
    setOf(
        CurfewDestination.Welcome,
        CurfewDestination.Edit,
        CurfewDestination.CheckIn,
        CurfewDestination.Readiness,
        CurfewDestination.Review,
        CurfewDestination.CodeIntro,
        CurfewDestination.PlaceName,
        CurfewDestination.PlaceCode,
        CurfewDestination.PlaceScan,
        CurfewDestination.PlaceDone,
    )

/**
 * Owns the ordered destinations in the app's back stack. Navigating to an existing destination
 * removes entries above it so each destination has one active back-stack identity.
 *
 * While [setupRequired] is true no Sunrise alarm is saved, and [CurfewDestination.Daily] can never
 * enter the stack: [navigate] ignores it, [navigateToRoot] returns to the setup root, and only
 * [finishSetup] (called once the alarm is saved) replaces the stack with Daily. The flag is saved
 * with the stack so process death cannot reopen setup on top of home.
 */
@Stable
class CurfewNavigationState(
    val backStack: SnapshotStateList<CurfewDestination>,
    setupRequired: Boolean = false,
) {
    /** True until the first Sunrise alarm is saved. */
    var setupRequired by mutableStateOf(setupRequired)
        private set

    /** The destination Back can never leave: the first setup step during setup, else Daily. */
    val root: CurfewDestination
        get() =
            if (setupRequired) {
                backStack.firstOrNull()?.takeIf { it in SetupDestinations } ?: CurfewDestination.Welcome
            } else {
                CurfewDestination.Daily
            }

    val currentDestination: CurfewDestination
        get() = backStack.lastOrNull() ?: root

    fun navigate(destination: CurfewDestination) {
        if (setupRequired && destination == CurfewDestination.Daily) return
        val existingIndex = backStack.indexOf(destination)
        if (existingIndex >= 0) {
            while (backStack.lastIndex > existingIndex) {
                backStack.removeLastOrNull()
            }
        } else {
            backStack.add(destination)
        }
    }

    /** Pops one entry; returns false at the root so the caller lets the system finish the app. */
    fun popBack(): Boolean {
        if (backStack.size > 1) {
            backStack.removeLastOrNull()
            return true
        }
        return false
    }

    fun navigateToRoot() {
        val destination = root
        backStack.clear()
        backStack.add(destination)
    }

    /** Replaces the active scanner with the done screen so Back returns to the code. */
    fun finishPlaceScan() {
        backStack.remove(CurfewDestination.PlaceScan)
        navigate(CurfewDestination.PlaceDone)
    }

    /** Clears all place-code setup screens and falls back to the stack root when empty. */
    fun finishPlaceFlow() {
        backStack.removeAll(PlaceCodeDestinations)
        if (backStack.isEmpty()) navigateToRoot()
    }

    /** Removes the readiness screen after setup completes its permissions check. */
    fun finishReadiness() {
        backStack.remove(CurfewDestination.Readiness)
    }

    /** Ends first-run setup after the alarm is saved and makes Daily the only entry. */
    fun finishSetup() {
        setupRequired = false
        backStack.clear()
        backStack.add(CurfewDestination.Daily)
    }

    companion object {
        // The first saved string is the setup flag; older saved stacks start with a route
        // instead and restore as finished setup, which is what they were.
        private const val SETUP_MARKER = "setup-required"

        val Saver =
            listSaver<CurfewNavigationState, String>(
                save = { state ->
                    listOfNotNull(SETUP_MARKER.takeIf { state.setupRequired }) + state.backStack.map { it.route }
                },
                restore = { saved ->
                    val setup = saved.firstOrNull() == SETUP_MARKER
                    val routes = if (setup) saved.drop(1) else saved
                    val list =
                        routes
                            .map { CurfewDestination.fromRoute(it) }
                            .filterNot { setup && it == CurfewDestination.Daily }
                            .toMutableStateList()
                    if (list.isEmpty()) list.add(if (setup) CurfewDestination.Welcome else CurfewDestination.Daily)
                    CurfewNavigationState(list, setup)
                },
            )
    }
}

/**
 * Builds the cold-launch back stack. Without a saved alarm the stack starts at Welcome or the
 * first setup step and never contains Daily; a resumed draft keeps the wake-time editor beneath
 * a later task so Back can revisit it.
 */
internal fun initialBackStack(
    initialDestination: CurfewDestination,
    setupRequired: Boolean,
    hasDraft: Boolean,
): List<CurfewDestination> =
    when {
        !setupRequired -> {
            listOf(CurfewDestination.Daily) + listOfNotNull(initialDestination.takeIf { it != CurfewDestination.Daily })
        }

        initialDestination !in SetupDestinations -> {
            listOf(CurfewDestination.Welcome)
        }

        hasDraft && initialDestination != CurfewDestination.Edit && initialDestination != CurfewDestination.Welcome -> {
            listOf(CurfewDestination.Edit, initialDestination)
        }

        else -> {
            listOf(initialDestination)
        }
    }

/** Creates or restores the navigation back stack from [initialBackStack]. */
@Composable
fun rememberCurfewNavigationState(
    initialDestination: CurfewDestination = CurfewDestination.Daily,
    setupRequired: Boolean = false,
    hasDraft: Boolean = false,
): CurfewNavigationState =
    rememberSaveable(saver = CurfewNavigationState.Saver) {
        CurfewNavigationState(
            initialBackStack(initialDestination, setupRequired, hasDraft).toMutableStateList(),
            setupRequired,
        )
    }
