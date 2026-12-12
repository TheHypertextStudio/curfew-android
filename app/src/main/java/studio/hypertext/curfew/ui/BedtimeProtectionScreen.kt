package studio.hypertext.curfew.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import studio.hypertext.curfew.enforcement.CuratedEntertainmentApps
import studio.hypertext.curfew.enforcement.EnforcementPurpose
import studio.hypertext.curfew.enforcement.EnforcementSession
import studio.hypertext.curfew.enforcement.EnforcementSessionState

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
                        )} opened because a protection session is running.",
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

        if (!isAccessibilityReady) {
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
                    SettingsCardHeading(text = "Accessibility service required")
                    Text(
                        text =
                            "Curfew can interrupt launches of apps you choose during bedtime or focus hours. " +
                                "To do this without administrative control, " +
                                "Android requires Accessibility service access." +
                                "\n\nCurfew only checks the identity of apps opening " +
                                "while an active session is running; " +
                                "it never reads your screen text, captures typing, collects browsing history, " +
                                "or sends your activity anywhere.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = onOpenAccessibilitySettings,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Open Accessibility Settings")
                    }
                }
            }
        }

        val isSessionActive = activeSession != null && activeSession.state == EnforcementSessionState.ACTIVE

        if (isSessionActive) {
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
                            EnforcementPurpose.BEDTIME -> "Bedtime protection"
                            EnforcementPurpose.PROTECTED_WORK -> "Protected work"
                        }
                    SettingsCardHeading(
                        text = "$purposeName is active",
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        text = "Runs for ${sessionLengthLabel(
                            activeSession.durationMinutes,
                        )}. Curfew interrupts your chosen apps until it ends.",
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
                        Text("Emergency stop")
                    }
                }
            }
        } else {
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
                    SettingsCardHeading(text = "Start protection session")
                    Text(
                        text =
                            "Start a bedtime boundary or focused work session. " +
                                "You can stop anytime with the emergency stop.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
                    ) {
                        Button(
                            onClick = { onStartSession(EnforcementPurpose.BEDTIME, 480) },
                            modifier = Modifier.weight(1f),
                            enabled = isAccessibilityReady,
                        ) {
                            Text("Bedtime (8h)")
                        }
                        OutlinedButton(
                            onClick = { onStartSession(EnforcementPurpose.PROTECTED_WORK, 60) },
                            modifier = Modifier.weight(1f),
                            enabled = isAccessibilityReady,
                        ) {
                            Text("Focus (1h)")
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
                SettingsCardHeading(text = "Chosen entertainment apps")
                Text(
                    text =
                        "Only the apps you turn on below are interrupted. " +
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
                        SettingsRowTitle(
                            text = app.displayName,
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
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
