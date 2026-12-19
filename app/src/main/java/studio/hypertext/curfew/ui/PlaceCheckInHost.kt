package studio.hypertext.curfew.ui

import androidx.compose.runtime.Composable
import studio.hypertext.curfew.checkin.PlaceCheckInSetupAccess

/**
 * Shows the saved place code inside the check-in destination. Making, saving, printing, and
 * scanning a code happen on their own back-stack destinations: [onMakeCode] opens naming and
 * [onFinishCode] reopens an unfinished code.
 */
@Composable
internal fun PlaceCheckInHost(
    selectedId: String?,
    places: PlaceCheckInSetupAccess,
    onAdvanced: () -> Unit,
    onDone: () -> Unit,
    onUseForAlarm: (() -> Unit)?,
    onMakeCode: () -> Unit,
    onFinishCode: () -> Unit,
) {
    PlaceCheckInDestination(
        selectedId = selectedId,
        repository = places,
        refresh = 0,
        onMakeCode = onMakeCode,
        onFinishCode = onFinishCode,
        onAdvanced = onAdvanced,
        onDone = onDone,
        onUseForAlarm = onUseForAlarm,
    )
}
