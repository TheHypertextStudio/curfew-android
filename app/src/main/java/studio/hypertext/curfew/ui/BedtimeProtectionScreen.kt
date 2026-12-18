package studio.hypertext.curfew.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import studio.hypertext.curfew.R
import studio.hypertext.curfew.enforcement.CuratedEntertainmentApps
import studio.hypertext.curfew.enforcement.EnforcementPurpose
import studio.hypertext.curfew.enforcement.EnforcementSession
import studio.hypertext.curfew.enforcement.EnforcementSessionState
import studio.hypertext.curfew.enforcement.ProtectionAvailability

/**
 * Displays opt-in protection, chosen apps, and the active session. It uses the supplied
 * controls for start and emergency stop rather than issuing platform commands itself.
 */
@Composable
internal fun BedtimeProtectionScreen(
    isAccessibilityReady: Boolean,
    activeSession: EnforcementSession?,
    chosenApps: Set<String>,
    onToggleChosenApp: (String, Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onStartSession: (EnforcementPurpose, Int) -> Unit,
    onEmergencyStop: () -> Unit,
    interceptedPackage: String? = null,
    onDismissInterceptionBanner: () -> Unit = {},
    workBlocks: @Composable ColumnScope.() -> Unit = {},
    availability: ProtectionAvailability =
        if (isAccessibilityReady) ProtectionAvailability.READY else ProtectionAvailability.NEEDS_ACCESS,
    onAllowSlowerMode: () -> Unit = {},
) {
    TaskContent {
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
                        )} opened during bedtime or focus.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = onEmergencyStop) {
                            Text("Emergency stop")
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
            OutlinedButton(onClick = onEmergencyStop, modifier = Modifier.fillMaxWidth()) {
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
                                "Bedtime protection"
                            }

                            EnforcementPurpose.PROTECTED_WORK -> {
                                "Work block “${activeSession.label.ifBlank { "Focus" }}”"
                            }
                        }
                    SettingsCardHeading(
                        text = "$purposeName is active",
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
                    Button(
                        onClick = onEmergencyStop,
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        ButtonLeadingIcon(R.drawable.ic_stop_circle_rounded)
                        Text("Emergency stop")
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
                    Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight)) {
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
                SettingsCardHeading(text = "Bedtime: apps to interrupt", icon = R.drawable.ic_bedtime_rounded)
                Text(
                    text =
                        "At bedtime only the apps you turn on below are interrupted. " +
                            "Phone calls, messages, maps, authenticators, " +
                            "banking, and system settings always remain accessible.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                CuratedEntertainmentApps.ALL.forEach { app ->
                    val isChecked = app.packageName in chosenApps
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = CurfewSpacing.Tiny),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIcon(app.packageName, app.displayName)
                        SettingsRowTitle(
                            text = app.displayName,
                            maxLines = 1,
                            modifier = Modifier.weight(1f).padding(start = CurfewSpacing.Compact),
                        )
                        Switch(
                            checked = isChecked,
                            onCheckedChange = { checked ->
                                onToggleChosenApp(app.packageName, checked)
                            },
                        )
                    }
                }
            }
        }

        workBlocks()
    }
}

/**
 * Names an interrupted package for the Bedtime screen. The service only interrupts packages
 * from the reviewed list, so an unknown package means stale state and gets a generic name
 * rather than its raw package identifier.
 */
private fun chosenAppName(packageName: String): String =
    CuratedEntertainmentApps.ALL.firstOrNull { it.packageName == packageName }?.displayName ?: "a chosen app"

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
