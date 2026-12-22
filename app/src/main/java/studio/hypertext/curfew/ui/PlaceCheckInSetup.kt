package studio.hypertext.curfew.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import studio.hypertext.curfew.R
import studio.hypertext.curfew.checkin.PlaceCheckInSetupAccess
import studio.hypertext.curfew.checkin.PlaceDraft
import studio.hypertext.curfew.checkin.PlaceEnrollment

/**
 * Owns the setup screen's draft, loaded enrollment, and short-lived form work. It uses the
 * injected setup interface for durable changes and delegates platform actions to the host.
 */
@Composable
internal fun PlaceCheckInDestination(
    selectedId: String?,
    repository: PlaceCheckInSetupAccess,
    refresh: Int,
    onMakeCode: () -> Unit,
    onFinishCode: () -> Unit,
    onAdvanced: () -> Unit,
    onDone: () -> Unit,
    onUseForAlarm: (() -> Unit)?,
) {
    var draft by remember { mutableStateOf<PlaceDraft?>(null) }
    var enrollment by remember { mutableStateOf<PlaceEnrollment?>(null) }
    var busy by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmation by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    suspend fun load() {
        draft = repository.draft()
        enrollment = selectedId?.let { repository.find(it) }
    }
    LaunchedEffect(selectedId, refresh) {
        try {
            load()
        } catch (
            cancelled: kotlinx.coroutines.CancellationException,
        ) {
            throw cancelled
        } catch (
            _: Exception,
        ) {
            error = "Couldn’t read this code. Replace it or use an advanced integration."
        } finally {
            loading = false
        }
    }

    fun action(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                block()
                load()
            } catch (
                cancelled: kotlinx.coroutines.CancellationException,
            ) {
                throw cancelled
            } catch (_: Exception) {
                error = "Couldn’t save this change. Try again."
            } finally {
                busy = false
            }
        }
    }
    if (loading) {
        CircularProgressIndicator()
        return
    }
    PlaceCheckInSetup(
        draft,
        enrollment,
        busy,
        error,
        onMakeCode = onMakeCode,
        onFinishCode = onFinishCode,
        onReplace = { confirmation = "replace" },
        onRemove = { confirmation = "remove" },
        onAdvanced = onAdvanced,
        onDone = onDone,
        onUseForAlarm = onUseForAlarm,
        cameraReady = repository.cameraReady(),
        onRemoveUnavailable =
            if (error != null && selectedId != null &&
                enrollment == null
            ) {
                ({ confirmation = "remove" })
            } else {
                null
            },
    )
    confirmation?.let { operation ->
        AlertDialog(
            onDismissRequest = { if (!busy) confirmation = null },
            title = { Text(if (operation == "replace") "Replace this code?" else "Remove this code?") },
            text = {
                Text(
                    "Future alarms using this code will turn off. A ringing alarm stays active and may need Alarm recovery. The old code will no longer work.",
                )
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    val id = enrollment?.id ?: selectedId
                    confirmation = null
                    action {
                        if (id != null) repository.remove(id)
                        enrollment = null
                    }
                    if (operation == "replace") onMakeCode()
                }) { Text(if (operation == "replace") "Replace code" else "Remove code") }
            },
            dismissButton = { TextButton(onClick = { confirmation = null }) { Text("Keep code") } },
        )
    }
}

/**
 * Shows the saved place code, an unfinished one, or the way to make one. Making and finishing a
 * code open their own destinations; this screen only starts them and manages the saved code.
 */
@Composable
internal fun PlaceCheckInSetup(
    draft: PlaceDraft?,
    enrollment: PlaceEnrollment?,
    busy: Boolean,
    error: String?,
    onMakeCode: () -> Unit,
    onFinishCode: () -> Unit,
    onReplace: () -> Unit,
    onRemove: () -> Unit,
    onAdvanced: () -> Unit,
    onDone: () -> Unit,
    onUseForAlarm: (() -> Unit)?,
    cameraReady: Boolean,
    onRemoveUnavailable: (() -> Unit)? = null,
) {
    if (enrollment != null && (LocalInSettingsDetailPane.current || LocalCurfewHasNavigationRail.current)) {
        Box(Modifier.fillMaxSize().setupRailSheet()) {
            // Opened from the alarm, this page gets the same sheet as Settings, so the card may fill it.
            CompositionLocalProvider(LocalInSettingsDetailPane provides true) {
                SavedPlaceCodeCard(enrollment.label, cameraReady, busy, error, onReplace, onRemove, onUseForAlarm)
            }
        }
        return
    }
    SetupTaskContent(pairedMinWidth = 640.dp, railArt = R.drawable.ic_qr_code_scanner_rounded, introduction = {
        SetupIntroduction(
            R.drawable.ic_qr_code_scanner_rounded,
            enrollment?.label ?: "Get up to turn it off",
            if (enrollment != null) {
                "Scan this code when Sunrise rings. No internet connection needed."
            } else {
                CodeIntroCopy.BODY
            },
        )
    }) {
        error?.let { TaskMessage(it, error = true) }
        when {
            enrollment != null -> {
                SettingsCardHeading(if (cameraReady) "Ready for your alarm" else "Allow the camera to scan your code.")
                Button(onClick = onDone, enabled = !busy, modifier = Modifier.taskAction()) {
                    Text("Continue")
                }
                onUseForAlarm?.let {
                    Button(
                        onClick = it,
                        enabled = !busy,
                        modifier = Modifier.taskAction(),
                    ) { Text("Use for alarm") }
                }
                OutlinedButton(onClick = onReplace, enabled = !busy) { Text("Replace code") }
                TextButton(onClick = onRemove, enabled = !busy) { Text("Remove code") }
            }

            draft != null -> {
                Button(
                    onClick = onFinishCode,
                    enabled = !busy,
                    modifier = Modifier.taskAction(),
                ) {
                    Text("Finish your ${draft.enrollment.label} code")
                }
            }

            else -> {
                Button(
                    onClick = onMakeCode,
                    enabled = !busy,
                    modifier = Modifier.taskAction(),
                ) {
                    Text(CodeIntroCopy.ACTION)
                }
            }
        }
        onRemoveUnavailable?.let { TextButton(onClick = it, enabled = !busy) { Text("Remove unavailable code") } }
        if (enrollment == null) TextButton(onClick = onAdvanced, enabled = !busy) { Text("Advanced integration") }
    }
}
