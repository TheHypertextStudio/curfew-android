package studio.hypertext.curfew.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import studio.hypertext.curfew.R
import studio.hypertext.curfew.readiness.AlarmReadiness
import studio.hypertext.curfew.readiness.AlarmSoundCheckState
import studio.hypertext.curfew.readiness.ReadinessAction
import studio.hypertext.curfew.ui.theme.AppearanceSettings
import studio.hypertext.curfew.ui.theme.ThemePalette

/**
 * Displays status and links to Check-in, Alarm setup, protection, Checkpoints, Appearance, and
 * Account settings, adapting between single-column and canonical List-Detail panes.
 */
@Composable
internal fun CurfewSettingsScreen(
    conditionLabel: String?,
    conditionVerified: Boolean,
    readinessComplete: Boolean,
    signedIn: Boolean,
    accountLabel: String? = null,
    accountSyncPaused: Boolean = false,
    enforcementSummary: String? = null,
    onCheckIn: () -> Unit,
    onReadiness: () -> Unit,
    onAccount: () -> Unit,
    onBedtimeProtection: () -> Unit = {},
    onCheckpoints: () -> Unit = {},
    onAppearance: () -> Unit = {},
    appearance: AppearanceSettings = AppearanceSettings(),
    supportsWallpaperColors: Boolean = true,
    onThemePaletteChange: (ThemePalette) -> Unit = {},
    initialCategory: SettingsCategory? = null,
    detailContent: (@Composable (SettingsCategory) -> Unit)? = null,
) {
    CurfewSettingsListDetailScreen(
        state =
            SettingsScreenState(
                conditionLabel = conditionLabel,
                conditionVerified = conditionVerified,
                readinessComplete = readinessComplete,
                signedIn = signedIn,
                accountLabel = accountLabel,
                accountSyncPaused = accountSyncPaused,
                enforcementSummary = enforcementSummary,
                appearance = appearance,
                supportsWallpaperColors = supportsWallpaperColors,
            ),
        actions =
            SettingsScreenActions(
                onAppearance = onAppearance,
                onCheckIn = onCheckIn,
                onReadiness = onReadiness,
                onBedtimeProtection = onBedtimeProtection,
                onCheckpoints = onCheckpoints,
                onAccount = onAccount,
                onThemePaletteChange = onThemePaletteChange,
            ),
        initialCategory = initialCategory,
        detailContent = detailContent,
    )
}

/**
 * Explains outstanding alarm prerequisites and presents their repair actions. The route
 * supplies permission, settings, and sound-test callbacks.
 */
@Composable
internal fun AlarmReadinessScreen(
    readiness: AlarmReadiness,
    onGrantExactAlarm: () -> Unit,
    onGrantNotifications: () -> Unit,
    onRepairAlarmChannel: () -> Unit,
    onPlayTestSound: () -> Unit,
    onAcknowledgeLimitations: () -> Unit,
    onRaiseAlarmVolume: () -> Unit,
    onDone: () -> Unit,
    onGrantFullScreen: () -> Unit = {},
    inSetup: Boolean = false,
    initiallyShowLimits: Boolean = false,
    soundState: AlarmSoundCheckState = AlarmSoundCheckState.CLOSED,
    onConfirmSound: () -> Unit = {},
    onCancelSound: () -> Unit = {},
) {
    LaunchedEffect(readiness.canArm, inSetup) {
        if (inSetup && readiness.canArm) onDone()
    }
    var showLimits by rememberSaveable { mutableStateOf(initiallyShowLimits) }
    val next =
        listOf(
            ReadinessAction.GRANT_EXACT_ALARM_ACCESS,
            ReadinessAction.GRANT_NOTIFICATIONS,
            ReadinessAction.GRANT_FULL_SCREEN_ACCESS,
            ReadinessAction.REPAIR_ALARM_CHANNEL,
            ReadinessAction.RAISE_ALARM_VOLUME,
            ReadinessAction.PLAY_TEST_SOUND,
            ReadinessAction.ACKNOWLEDGE_LIMITATIONS,
        ).firstOrNull { it in readiness.requiredActions }
    val title =
        when (next) {
            ReadinessAction.GRANT_EXACT_ALARM_ACCESS -> "Ring on time"
            ReadinessAction.GRANT_NOTIFICATIONS -> "Show alarm notifications"
            ReadinessAction.GRANT_FULL_SCREEN_ACCESS -> "On your lock screen"
            ReadinessAction.REPAIR_ALARM_CHANNEL -> "Check alarm notifications"
            ReadinessAction.RAISE_ALARM_VOLUME -> "Turn up the alarm"
            ReadinessAction.PLAY_TEST_SOUND -> "Try your alarm"
            ReadinessAction.ACKNOWLEDGE_LIMITATIONS -> "Before you rely on your alarm"
            null -> "Your alarm checks are complete"
        }
    val purpose =
        when (next) {
            ReadinessAction.GRANT_EXACT_ALARM_ACCESS -> {
                "Allow Curfew to ring at your chosen time."
            }

            ReadinessAction.GRANT_NOTIFICATIONS -> {
                "See and open your ringing alarm from a notification, even when another app is open."
            }

            ReadinessAction.GRANT_FULL_SCREEN_ACCESS -> {
                "Allow Curfew to appear over your lock screen."
            }

            ReadinessAction.REPAIR_ALARM_CHANNEL -> {
                "Use high-priority notifications with notification sound off. Curfew plays the alarm sound separately."
            }

            ReadinessAction.RAISE_ALARM_VOLUME -> {
                "Your alarm volume is muted."
            }

            ReadinessAction.PLAY_TEST_SOUND -> {
                "Play a short preview at your current alarm volume. Then tell us whether you heard it."
            }

            ReadinessAction.ACKNOWLEDGE_LIMITATIONS -> {
                "Unlock your phone after restarting so alarms can resume."
            }

            null -> {
                "Android permissions are enabled and you’ve confirmed the alarm sound. " +
                    "Review your wake time before turning the alarm on."
            }
        }
    val (label, callback) =
        when (next) {
            ReadinessAction.GRANT_EXACT_ALARM_ACCESS -> "Allow exact alarms" to onGrantExactAlarm
            ReadinessAction.GRANT_NOTIFICATIONS -> "Allow notifications" to onGrantNotifications
            ReadinessAction.GRANT_FULL_SCREEN_ACCESS -> "Allow alarm screen" to onGrantFullScreen
            ReadinessAction.REPAIR_ALARM_CHANNEL -> "Open alarm notifications" to onRepairAlarmChannel
            ReadinessAction.RAISE_ALARM_VOLUME -> "Turn up alarm volume" to onRaiseAlarmVolume
            ReadinessAction.PLAY_TEST_SOUND -> "Test alarm sound" to onPlayTestSound
            ReadinessAction.ACKNOWLEDGE_LIMITATIONS -> "I understand" to onAcknowledgeLimitations
            null -> (if (inSetup) "Continue" else "Done") to onDone
        }
    val testingSound = next == ReadinessAction.PLAY_TEST_SOUND || soundState != AlarmSoundCheckState.CLOSED
    SetupTaskContent(
        railArt = R.drawable.ic_alarm_rounded.takeUnless { testingSound },
        introduction = {
            if (testingSound) {
                Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.sectionHeading())
                Text(
                    purpose,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                SetupIntroduction(R.drawable.ic_alarm_rounded, title, purpose)
            }
        },
    ) {
        if (next == ReadinessAction.ACKNOWLEDGE_LIMITATIONS) {
            SettingsCardHeading("Keep your phone powered on")
            Text(
                "An alarm cannot ring while your phone is off. After restarting, unlock it once so Curfew can resume your alarms.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SettingsCardHeading("Check settings that can silence alarms")
            Text(
                "Allow alarms through Do Not Disturb and your phone’s battery restrictions. " +
                    "Force-stopping or uninstalling Curfew prevents it from ringing.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (testingSound) {
            AlarmSoundTestContent(soundState, onPlayTestSound, onConfirmSound, onCancelSound)
        } else {
            Button(
                onClick = callback,
                modifier = Modifier.taskAction(),
            ) { Text(label, textAlign = TextAlign.Center) }
        }
        if (readiness.canArm && soundState == AlarmSoundCheckState.CLOSED) {
            TextButton(
                onClick = onPlayTestSound,
                modifier = Modifier.taskAction(CurfewControls.MinTouchTarget),
            ) { Text("Test alarm sound") }
        }
        if (next == null && !inSetup) {
            TextButton(onClick = {
                showLimits = !showLimits
            }, modifier = Modifier.taskAction(CurfewControls.MinTouchTarget)) {
                Text(if (showLimits) "Hide alarm reliability details" else "What can prevent my alarm?")
            }
            if (showLimits) {
                Text(
                    "Unlock your phone after restarting so alarms can resume. " +
                        "Powering off, force-stopping, or uninstalling Curfew can prevent the alarm. " +
                        "Do Not Disturb and manufacturer battery settings can also affect sound and delivery.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Shows the current rehearsal step and its actions. Hearing confirmation is explicit and
 * distinct from successful playback.
 */
@Composable
internal fun AlarmSoundTestContent(
    state: AlarmSoundCheckState,
    onPlay: () -> Unit,
    onConfirm: () -> Unit,
    onStop: () -> Unit,
) {
    val playing = state == AlarmSoundCheckState.PLAYING
    val heard = state == AlarmSoundCheckState.AWAITING_CONFIRMATION || state == AlarmSoundCheckState.SAVE_FAILED
    val spatialIntSize = curfewSpatialSpec<IntSize>()
    val effectsFloat = curfewEffectsSpec<Float>()
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.extraLarge) {
        Column(
            Modifier.fillMaxWidth().animateContentSize(curfewSpatialSpec()).padding(CurfewSpacing.Comfortable),
            verticalArrangement = Arrangement.spacedBy(CurfewSpacing.PaneGap),
        ) {
            Icon(painterResource(R.drawable.ic_alarm_rounded), null, Modifier.size(CurfewControls.MinTouchTarget))
            SettingsHeroHeading(
                when (state) {
                    AlarmSoundCheckState.PLAYING -> "Listen for your alarm"
                    AlarmSoundCheckState.AWAITING_CONFIRMATION -> "Did you hear it?"
                    AlarmSoundCheckState.FAILED -> "No sound played"
                    AlarmSoundCheckState.SAVE_FAILED -> "Your confirmation wasn’t saved"
                    AlarmSoundCheckState.SAVING -> "Saving your sound check…"
                    else -> "Hear what will wake you up"
                },
            )
            AnimatedVisibility(
                visible = playing || state == AlarmSoundCheckState.SAVING,
                enter = expandVertically(spatialIntSize) + fadeIn(effectsFloat),
                exit = shrinkVertically(spatialIntSize) + fadeOut(effectsFloat),
            ) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            AnimatedVisibility(
                visible = state == AlarmSoundCheckState.FAILED,
                enter = expandVertically(spatialIntSize) + fadeIn(effectsFloat),
                exit = shrinkVertically(spatialIntSize) + fadeOut(effectsFloat),
            ) {
                Text("Check your phone’s alarm volume, then play it again.")
            }
            AnimatedVisibility(
                visible = state == AlarmSoundCheckState.SAVE_FAILED,
                enter = expandVertically(spatialIntSize) + fadeIn(effectsFloat),
                exit = shrinkVertically(spatialIntSize) + fadeOut(effectsFloat),
            ) {
                Text("Try confirming again. You don’t need to replay the sound.")
            }
            AnimatedVisibility(
                visible = heard,
                enter = expandVertically(spatialIntSize) + fadeIn(effectsFloat),
                exit = shrinkVertically(spatialIntSize) + fadeOut(effectsFloat),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight)) {
                    Button(
                        onClick = onConfirm,
                        modifier = Modifier.taskAction(),
                    ) { Text("I heard it") }
                    TextButton(onClick = onStop) { Text("Close preview") }
                }
            }
            AnimatedContent(
                targetState = state,
                transitionSpec = { fadeIn(effectsFloat) togetherWith fadeOut(effectsFloat) },
                label = "alarm_sound_actions",
            ) { actionState ->
                when {
                    actionState == AlarmSoundCheckState.SAVING -> {}

                    actionState == AlarmSoundCheckState.PLAYING -> {
                        OutlinedButton(
                            onClick = onStop,
                            modifier = Modifier.taskAction(CurfewControls.PrimaryActionHeight),
                        ) {
                            ButtonLeadingIcon(R.drawable.ic_stop_rounded)
                            Text("Stop preview")
                        }
                    }

                    actionState == AlarmSoundCheckState.AWAITING_CONFIRMATION ||
                        actionState == AlarmSoundCheckState.SAVE_FAILED -> {
                        OutlinedButton(
                            onClick = onPlay,
                            modifier = Modifier.taskAction(CurfewControls.PrimaryActionHeight),
                        ) {
                            ButtonLeadingIcon(R.drawable.ic_replay_rounded)
                            Text("Play again")
                        }
                    }

                    else -> {
                        Button(onClick = onPlay, modifier = Modifier.taskAction()) {
                            ButtonLeadingIcon(R.drawable.ic_play_arrow_rounded)
                            Text("Play alarm preview")
                        }
                    }
                }
            }
        }
    }
}
