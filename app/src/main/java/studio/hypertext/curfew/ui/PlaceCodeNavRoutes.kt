package studio.hypertext.curfew.ui

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import studio.hypertext.curfew.alarm.AlarmSetupUiState
import studio.hypertext.curfew.callback.CheckInViewModel
import studio.hypertext.curfew.checkin.PlaceCheckInSetupAccess
import studio.hypertext.curfew.checkin.PlaceCodeImage
import studio.hypertext.curfew.checkin.PlaceDraft

/** The flat destinations that make one place code, in the order a person moves through them. */
internal val PlaceCodeDestinations =
    listOf(
        CurfewDestination.PlaceName,
        CurfewDestination.PlaceCode,
        CurfewDestination.PlaceScan,
        CurfewDestination.PlaceDone,
    )

/** Name the code would get if the person keeps the suggestion. */
internal const val DEFAULT_PLACE_NAME = "Bathroom"

/**
 * Reads the saved draft for one entry. The draft lives in [PlaceCheckInSetupAccess], so every
 * destination of the flow sees the same code without passing it through navigation.
 */
@Composable
private fun rememberPlaceDraft(places: PlaceCheckInSetupAccess): PlaceDraft? {
    val draft by produceState<PlaceDraft?>(null, places) { value = runCatching { places.draft() }.getOrNull() }
    return draft
}

/** Binds [CodeIntroScreen]; its one action opens the naming step. */
@Composable
internal fun CodeIntroEntry(journey: AlarmSetupJourney) {
    CodeIntroScreen(onMakeCode = { journey.navigate(CurfewDestination.PlaceName) })
}

/**
 * Binds [PlaceNameScreen]. Making the code replaces any unfinished draft, so a person who comes
 * back here and renames the place gets a fresh code that matches the new name.
 */
@Composable
internal fun PlaceNameEntry(journey: AlarmSetupJourney) {
    val places = hiltViewModel<CheckInViewModel>().placeSetup
    val draft = rememberPlaceDraft(places)
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    PlaceNameScreen(
        initialName = draft?.enrollment?.label ?: DEFAULT_PLACE_NAME,
        busy = busy,
        error = error,
        onNext = { name ->
            busy = true
            error = null
            scope.launch {
                try {
                    if (draft?.enrollment?.label != name) places.begin(name)
                    journey.navigate(CurfewDestination.PlaceCode)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    error = "Couldn't make your code. Try again."
                } finally {
                    busy = false
                }
            }
        },
    )
}

/**
 * Binds [PlaceCodeScreen] to the saved draft, Photos, and printing. A missing draft sends the
 * person back to naming, which is the only step that creates one.
 */
@Composable
internal fun PlaceCodeEntry(journey: AlarmSetupJourney) {
    val context = LocalContext.current
    val places = hiltViewModel<CheckInViewModel>().placeSetup
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    val loaded by produceState<PlaceCodeLoad>(PlaceCodeLoad.Loading, places) {
        value = runCatching { places.draft() }.getOrNull()?.let { PlaceCodeLoad.Ready(it) } ?: PlaceCodeLoad.Missing
    }
    val draft = (loaded as? PlaceCodeLoad.Ready)?.draft
    LaunchedEffect(loaded) {
        if (loaded == PlaceCodeLoad.Missing) journey.navigate(CurfewDestination.PlaceName)
    }
    val code by produceState<Bitmap?>(null, draft?.payload) {
        value = draft?.let { withContext(Dispatchers.Default) { PlaceCodeImage.create(it.payload) } }
    }
    // Capture the bitmap this effect was keyed on; reading `code` in onDispose would see the
    // new bitmap and recycle it while it is still on screen.
    val shown = code
    DisposableEffect(shown) { onDispose { shown?.recycle() } }
    PlaceCodeScreen(
        placeName = draft?.enrollment?.label.orEmpty(),
        code = code,
        error = error,
        onSave = {
            val current = draft ?: return@PlaceCodeScreen false
            savePlaceCodeToPhotos(context, current).also { saved ->
                if (saved) places.markExported(current.enrollment.id)
            }
        },
        onPrint = {
            draft?.let {
                scope.launch {
                    error =
                        try {
                            printPlaceCode(context, it)
                            null
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            "Couldn't open printing. Save it to Photos instead."
                        }
                }
            }
        },
        onScan = { journey.navigate(CurfewDestination.PlaceScan) },
    )
}

/** Load state of the draft code; Missing means no unfinished code exists. */
private sealed interface PlaceCodeLoad {
    data object Loading : PlaceCodeLoad

    data object Missing : PlaceCodeLoad

    data class Ready(
        val draft: PlaceDraft,
    ) : PlaceCodeLoad
}

/**
 * Binds [PlaceScanScreen] to enrollment. A matching scan saves the code as the alarm's check-in
 * and replaces the scanner with the done step, so Back from done returns to the code, not the
 * camera.
 */
@Composable
internal fun PlaceScanEntry(journey: AlarmSetupJourney) {
    val places = hiltViewModel<CheckInViewModel>().placeSetup
    val draft = rememberPlaceDraft(places)
    PlaceScanScreen(
        label = draft?.enrollment?.label ?: "",
        onScan = { payload ->
            val pending = requireNotNull(draft) { "No code to check." }
            places.enroll(pending.enrollment.id, payload)
            journey.navigation.backStack.remove(CurfewDestination.PlaceScan)
            journey.navigate(CurfewDestination.PlaceDone)
        },
        onClose = { journey.back(alarmBusy = false) },
    )
}

/**
 * Binds [PlaceDoneScreen]. During setup it continues to the next unfinished task; elsewhere it
 * removes the code-making screens and returns to where the person started.
 */
@Composable
internal fun PlaceDoneEntry(
    journey: AlarmSetupJourney,
    alarmState: StateFlow<AlarmSetupUiState>,
) {
    val alarm by alarmState.collectAsStateWithLifecycle()
    val places = hiltViewModel<CheckInViewModel>().placeSetup
    val label by produceState("", alarm.callbackId) {
        value = alarm.callbackId?.let { id -> runCatching { places.find(id)?.label }.getOrNull() }.orEmpty()
    }
    PlaceDoneScreen(
        placeName = label.ifEmpty { DEFAULT_PLACE_NAME },
        onContinue = {
            if (journey.setupMode) {
                journey.nextSetupTask(alarm)
            } else {
                journey.navigation.backStack.removeAll(PlaceCodeDestinations)
                if (journey.navigation.backStack.isEmpty()) journey.navigation.navigateToRoot()
            }
        },
    )
}
