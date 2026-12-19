package studio.hypertext.curfew.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import studio.hypertext.curfew.checkin.PlaceCodeImage
import studio.hypertext.curfew.checkin.PlaceEnrollment
import studio.hypertext.curfew.ui.ActionButtonPhase
import studio.hypertext.curfew.ui.CodeIntroScreen
import studio.hypertext.curfew.ui.LocalActionButtonPreviewPhase
import studio.hypertext.curfew.ui.PlaceCheckInSetup
import studio.hypertext.curfew.ui.PlaceCodeScreen
import studio.hypertext.curfew.ui.PlaceDoneScreen
import studio.hypertext.curfew.ui.PlaceNameScreen

/**
 * Renders the code-making catalog states: the intro, each flat step of making a code, and the
 * saved-code screen in Settings. The code is a fixed, well-formed payload so every render matches
 * its reference while still showing a real pattern.
 */
@Composable
internal fun PlaceCodeCatalogFixture(id: String) {
    val enrollment = PlaceEnrollment("00000000-0000-4000-8000-000000000001", "Bathroom", "A".repeat(43))
    when (id) {
        "code_intro" -> {
            CodeIntroScreen(onMakeCode = {}, motionEnabled = false)
        }

        "place_name", "place_busy" -> {
            PlaceNameScreen("Bathroom", busy = id == "place_busy", error = null, onNext = {})
        }

        "place_code", "place_code_saved", "place_error" -> {
            CompositionLocalProvider(
                LocalActionButtonPreviewPhase provides ActionButtonPhase.Done.takeIf { id == "place_code_saved" },
            ) {
                PlaceCodeScreen(
                    placeName = "Bathroom",
                    code = PlaceCodeImage.create("curfew:place:1:${enrollment.id}:${enrollment.digest}", 600),
                    error = "Couldn't open printing. Save it to Photos instead.".takeIf { id == "place_error" },
                    onSave = { true },
                    onPrint = {},
                    onScan = {},
                )
            }
        }

        "place_done" -> {
            PlaceDoneScreen("Bathroom", onContinue = {})
        }

        else -> {
            PlaceCheckInSetup(
                draft = null,
                enrollment = enrollment.takeIf { id != "place_intro" },
                busy = false,
                error = null,
                onMakeCode = {},
                onFinishCode = {},
                onReplace = {},
                onRemove = {},
                onAdvanced = {},
                onDone = {},
                onUseForAlarm = null,
                cameraReady = id != "place_camera_required",
            )
        }
    }
}
