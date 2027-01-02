package studio.hypertext.curfew.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import studio.hypertext.curfew.R
import studio.hypertext.curfew.enforcement.CuratedEntertainmentApps
import studio.hypertext.curfew.enforcement.EnforcementPurpose
import studio.hypertext.curfew.enforcement.EnforcementSession
import studio.hypertext.curfew.enforcement.EnforcementSessionState
import studio.hypertext.curfew.enforcement.PickableApp
import studio.hypertext.curfew.enforcement.ProtectionAvailability
import kotlin.time.Instant

/** Largest text scale at which an unfolded phone still has room for both Bedtime columns. */
private const val SIDE_BY_SIDE_MAX_FONT_SCALE = 1.3f

/**
 * Displays opt-in protection, chosen apps, and the active session. It uses the supplied
 * controls for starting and stopping rather than issuing platform commands itself. [stopQuestion]
 * takes the place of the stop button once the owner asks to stop bedtime. Beside the navigation
 * rail, [workBlocks] fills the wide sheet and everything else stays in view next to it.
 */
@Composable
internal fun BedtimeProtectionScreen(
    isAccessibilityReady: Boolean,
    activeSession: EnforcementSession?,
    chosenApps: Set<String>,
    onSetChosenApps: (Set<String>) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onStartSession: (EnforcementPurpose, Int) -> Unit,
    onEmergencyStop: () -> Unit,
    interceptedPackage: String? = null,
    onDismissInterceptionBanner: () -> Unit = {},
    workBlocks: @Composable ColumnScope.() -> Unit = {},
    availability: ProtectionAvailability =
        if (isAccessibilityReady) ProtectionAvailability.READY else ProtectionAvailability.NEEDS_ACCESS,
    onAllowSlowerMode: () -> Unit = {},
    pickerSource: AppPickerSource = AppPickerSource(emptyList()),
    stopQuestion: (@Composable () -> Unit)? = null,
    removedAppsHeldUntil: Instant? = null,
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    if (picking) {
        AppPicker(
            AppPickerTitles.BEDTIME,
            pickerSource,
            chosenApps,
            { picking = false },
            chosenHeading = "Blocked at bedtime",
        ) {
            onSetChosenApps(it)
            picking = false
        }
    }
    val beside = LocalCurfewHasNavigationRail.current && !LocalInSettingsDetailPane.current
    val now: @Composable ColumnScope.() -> Unit = {
        BedtimeNowCards(
            besideRail = beside,
            activeSession = activeSession,
            chosenApps = chosenApps,
            onPickApps = { picking = true },
            onOpenAccessibilitySettings = onOpenAccessibilitySettings,
            onStartSession = onStartSession,
            onEmergencyStop = onEmergencyStop,
            interceptedPackage = interceptedPackage,
            onDismissInterceptionBanner = onDismissInterceptionBanner,
            availability = availability,
            onAllowSlowerMode = onAllowSlowerMode,
            pickerSource = pickerSource,
            stopQuestion = stopQuestion,
            removedAppsHeldUntil = removedAppsHeldUntil,
        )
    }
    CurfewSupportingPaneLayout(
        compactContent = {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                TaskContent {
                    now()
                    workBlocks()
                }
            }
        },
        primaryPane = { BedtimePane(CurfewSpacing.ScreenMargin, workBlocks) },
        supportingPane = { BedtimePane(0.dp, now) },
        forceTwoPaneAtMediumWidth = LocalDensity.current.fontScale <= SIDE_BY_SIDE_MAX_FONT_SCALE,
        allowWidePanes = beside,
    )
}

/** One independently scrolling column of cards, inset by [inset] when it sits on its own sheet. */
@Composable
private fun BedtimePane(
    inset: Dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState(LocalTaskInitialScroll.current))
                .padding(inset),
        verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
    ) {
        content()
        Spacer(Modifier.safeBottomInsetPadding())
    }
}

/**
 * What a person acts on now: an interruption, missing access, the running block or the ways to
 * start one, and the apps bedtime interrupts. Buttons span a phone and keep their own width when
 * [besideRail].
 */
@Composable
private fun ColumnScope.BedtimeNowCards(
    besideRail: Boolean,
    activeSession: EnforcementSession?,
    chosenApps: Set<String>,
    onPickApps: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onStartSession: (EnforcementPurpose, Int) -> Unit,
    onEmergencyStop: () -> Unit,
    interceptedPackage: String?,
    onDismissInterceptionBanner: () -> Unit,
    availability: ProtectionAvailability,
    onAllowSlowerMode: () -> Unit,
    pickerSource: AppPickerSource,
    stopQuestion: (@Composable () -> Unit)?,
    removedAppsHeldUntil: Instant?,
) {
    val buttonWidth = if (besideRail) Modifier else Modifier.fillMaxWidth()
    if (interceptedPackage != null) {
        Card(
            colors =
                CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
            shape = MaterialTheme.shapes.extraLarge,
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(CurfewSpacing.SheetPadding),
                verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
            ) {
                SettingsCalloutHeading(
                    text = "App interrupted",
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                    text = "Curfew sent you to the Home screen when ${chosenAppName(
                        interceptedPackage,
                        pickerSource.apps,
                    )} opened during bedtime or focus.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    if (stopQuestion == null) {
                        TextButton(onClick = onEmergencyStop) {
                            Text("End early")
                        }
                    }
                    Button(onClick = onDismissInterceptionBanner) {
                        Text("Back to Curfew")
                    }
                }
            }
        }
    }

    val ready = availability.canBlock
    val isSessionActive = activeSession != null && activeSession.state == EnforcementSessionState.ACTIVE
    ProtectionAvailabilityNotice(
        availability = availability,
        onOpenAccessibility = onOpenAccessibilitySettings,
        onAllowSlowerMode = onAllowSlowerMode,
        // A stored session that cannot enforce must not read as active anywhere on screen.
        heading = if (isSessionActive && !ready) "Curfew can’t block apps right now" else null,
    )
    if (isSessionActive && !ready) {
        OutlinedButton(onClick = onEmergencyStop, modifier = buttonWidth) {
            ButtonLeadingIcon(R.drawable.ic_stop_circle_rounded)
            Text("End it now")
        }
    }

    if (isSessionActive && ready) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.primaryContainer,
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(CurfewSpacing.SheetPadding),
                verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
            ) {
                val purposeName =
                    when (activeSession.purpose) {
                        EnforcementPurpose.BEDTIME -> {
                            "Bedtime"
                        }

                        EnforcementPurpose.PROTECTED_WORK -> {
                            "“${activeSession.label.ifBlank { "Focus" }}”"
                        }
                    }
                SettingsCardHeading(
                    text = "$purposeName is on",
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    icon =
                        if (activeSession.purpose == EnforcementPurpose.BEDTIME) {
                            R.drawable.ic_bedtime_rounded
                        } else {
                            R.drawable.ic_focus_rounded
                        },
                )
                Text(
                    text = activeSessionDetail(activeSession),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                if (stopQuestion != null) {
                    stopQuestion()
                } else {
                    Button(
                        onClick = onEmergencyStop,
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                        modifier = buttonWidth,
                    ) {
                        ButtonLeadingIcon(R.drawable.ic_stop_circle_rounded)
                        Text("End early")
                    }
                }
            }
        }
    } else if (!isSessionActive) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(CurfewSpacing.SheetPadding),
                verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
            ) {
                SettingsCardHeading(text = "Start now", icon = R.drawable.ic_bolt_rounded)
                Text(
                    text =
                        "Bedtime blocks the apps you pick. Focus allows only your work apps.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // Stacked full width so the icon and the duration fit on one line on a
                // 360dp phone; side by side, "Bedtime (8h)" wrapped.
                Column(
                    // Beside the rail both buttons take the width of the longer one.
                    modifier = if (besideRail) Modifier.width(IntrinsicSize.Max) else Modifier,
                    verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
                ) {
                    Button(
                        onClick = { onStartSession(EnforcementPurpose.BEDTIME, 480) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = ready,
                    ) {
                        ButtonLeadingIcon(R.drawable.ic_bedtime_rounded)
                        Text("Start bedtime · 8 hours")
                    }
                    OutlinedButton(
                        onClick = { onStartSession(EnforcementPurpose.PROTECTED_WORK, 60) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = ready,
                    ) {
                        ButtonLeadingIcon(R.drawable.ic_focus_rounded)
                        Text("Start focus · 1 hour")
                    }
                }
            }
        }
    }

    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(CurfewSpacing.SheetPadding),
            verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
        ) {
            SettingsCardHeading(text = "Bedtime", icon = R.drawable.ic_bedtime_rounded)
            AppChoiceRow(
                title = "Apps to interrupt",
                summary = AppPickerModel.summary("Interrupting", chosenApps, pickerSource.apps),
                onEdit = onPickApps,
            )
            WaitNotice(R.string.bedtime_removed_apps_wait, removedAppsHeldUntil)
        }
    }
}

/**
 * Names an interrupted package for the Bedtime screen. The service only interrupts packages
 * from the reviewed list, so an unknown package means stale state and gets a generic name
 * rather than its raw package identifier.
 */
private fun chosenAppName(
    packageName: String,
    apps: List<PickableApp>,
): String =
    apps.firstOrNull { it.packageName == packageName }?.name
        ?: CuratedEntertainmentApps.ALL.firstOrNull { it.packageName == packageName }?.displayName
        ?: "a chosen app"

/**
 * Describes what an active session is doing: a bedtime length, or a work block's allow-list
 * rule.
 */
private fun activeSessionDetail(session: EnforcementSession): String =
    when (session.purpose) {
        EnforcementPurpose.BEDTIME -> {
            "Runs for ${sessionLengthLabel(session.durationMinutes)}. Curfew interrupts your chosen apps until it ends."
        }

        EnforcementPurpose.PROTECTED_WORK -> {
            "Only allowed apps open until it ends. Calls, messages, maps and Settings still work."
        }
    }

/**
 * Describes a session length in whole hours when it divides evenly, as the start buttons
 * offer, and in minutes otherwise.
 */
private fun sessionLengthLabel(durationMinutes: Int): String =
    when {
        durationMinutes == 60 -> "1 hour"
        durationMinutes % 60 == 0 -> "${durationMinutes / 60} hours"
        durationMinutes == 1 -> "1 minute"
        else -> "$durationMinutes minutes"
    }
