package studio.hypertext.curfew.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import studio.hypertext.curfew.R
import studio.hypertext.curfew.account.AccountUiState
import studio.hypertext.curfew.platform.formatLocalizedTime
import java.time.Instant
import java.time.ZoneId

/** Diameter for circular identity badges on Account and Sync cards. */
private val AccountBadgeSize = 44.dp

/** Shared circular icon badge used on Account identity and recovery cards. */
@Composable
internal fun AccountCircleBadge(iconRes: Int) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier =
            Modifier
                .size(AccountBadgeSize)
                .clip(CircleShape)
                .background(scheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = scheme.onPrimaryContainer,
        )
    }
}

/** Card explaining Curfew's local-first account boundary and offering sign-in or web access. */
@Composable
internal fun SignedOutAccountCard(
    onSignIn: () -> Unit,
    onOpenWebsite: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = scheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(CurfewSpacing.SheetPadding),
            verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Comfortable),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.ScreenMargin),
            ) {
                AccountCircleBadge(R.drawable.ic_person_rounded)
                Text(
                    text = stringResource(R.string.account_local_headline),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface,
                )
            }
            Text(
                text = stringResource(R.string.account_local_body),
                style = MaterialTheme.typography.bodyLarge,
                color = scheme.onSurfaceVariant,
            )
            Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight)) {
                Button(onClick = onSignIn, modifier = Modifier.fullWidthHeroAction()) {
                    Text(stringResource(R.string.account_sign_in_cta))
                }
                OutlinedButton(onClick = onOpenWebsite, modifier = Modifier.fullWidthPrimaryAction()) {
                    Text(stringResource(R.string.account_open_website_cta))
                }
            }
        }
    }
}

/** Recovery-key entry card shown when a new device needs its owner's saved key to decrypt settings. */
@Composable
internal fun EnterRecoveryKeyCard(
    recoveryKey: String,
    onRecoveryKeyChange: (String) -> Unit,
    onRestore: () -> Unit,
    onSignOutRequest: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = scheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(CurfewSpacing.SheetPadding),
            verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Comfortable),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.ScreenMargin),
            ) {
                AccountCircleBadge(R.drawable.ic_key_rounded)
                Text(
                    text = stringResource(R.string.account_recovery_enter_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = scheme.onSurface,
                )
            }
            OutlinedTextField(
                value = recoveryKey,
                onValueChange = onRecoveryKeyChange,
                label = { Text(stringResource(R.string.account_recovery_key_label)) },
                supportingText = { Text(stringResource(R.string.account_recovery_key_supporting)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Button(
                onClick = onRestore,
                enabled = recoveryKey.isNotBlank(),
                modifier = Modifier.fullWidthHeroAction(),
            ) {
                Text(stringResource(R.string.account_recovery_restore_cta))
            }
            TextButton(onClick = onSignOutRequest, modifier = Modifier.fullWidthTouchTarget()) {
                Text(stringResource(R.string.account_sign_out_cta), color = scheme.error)
            }
        }
    }
}

/** One-time recovery-key backup card shown immediately after enrolling a first device. */
@Composable
internal fun SaveRecoveryKeyCard(
    encodedKey: String,
    onAcknowledge: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = scheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(CurfewSpacing.SheetPadding),
            verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Comfortable),
        ) {
            Text(
                text = stringResource(R.string.account_recovery_save_title),
                style = MaterialTheme.typography.titleLarge,
                color = scheme.onSurface,
            )
            Text(
                text = stringResource(R.string.account_recovery_save_body),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
            Surface(shape = MaterialTheme.shapes.large, color = scheme.surfaceContainer) {
                SelectionContainer {
                    Text(
                        text = encodedKey,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.fillMaxWidth().padding(CurfewSpacing.SheetPadding),
                    )
                }
            }
            Button(onClick = onAcknowledge, modifier = Modifier.fullWidthHeroAction()) {
                Text(stringResource(R.string.account_recovery_saved_cta))
            }
        }
    }
}

/** Live Android `ContentResolver` sync toggle card, master auto-sync banner, and manual sync controls. */
@Composable
internal fun AndroidSyncCard(
    state: AccountUiState,
    actions: AccountActions,
) {
    val scheme = MaterialTheme.colorScheme
    val spatialIntSize = curfewSpatialSpec<IntSize>()
    val effectsFloat = curfewEffectsSpec<Float>()
    val locale = rememberAppLocale()
    val use24Hour = rememberUse24HourFormat()

    val syncSubtitle =
        when {
            state.syncActive -> stringResource(R.string.account_sync_wake_active)
            state.syncPending -> stringResource(R.string.account_sync_wake_pending)
            !state.masterAutoSyncEnabled || !state.wakeSyncEnabled -> {
                stringResource(R.string.account_sync_wake_paused)
            }
            state.lastSyncedAtEpochMs != null -> {
                val localTime = Instant.ofEpochMilli(state.lastSyncedAtEpochMs).atZone(ZoneId.systemDefault()).toLocalTime()
                stringResource(R.string.account_sync_wake_last_synced, formatLocalizedTime(localTime, use24Hour, locale))
            }
            else -> stringResource(R.string.account_sync_wake_never)
        }

    Surface(
        modifier = Modifier.fillMaxWidth().animateContentSize(curfewSpatialSpec()),
        shape = MaterialTheme.shapes.extraLarge,
        color = scheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = CurfewSpacing.Compact),
            verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
        ) {
            Text(
                text = stringResource(R.string.account_sync_section_title),
                style = MaterialTheme.typography.labelLarge,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = CurfewSpacing.SheetPadding, vertical = CurfewSpacing.Tiny),
            )
            MasterAutoSyncPausedBanner(
                visible = !state.masterAutoSyncEnabled,
                onOpenSystemSyncSettings = actions.onOpenSystemSyncSettings,
            )
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = CurfewSpacing.SheetPadding, vertical = CurfewSpacing.Compact),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.ScreenMargin),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_sync_rounded),
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(CurfewControls.NavIconSize),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(CurfewSpacing.BaselineGap),
                ) {
                    Text(
                        text = stringResource(R.string.sync_authority_wake_label),
                        style = MaterialTheme.typography.titleMedium,
                        color = scheme.onSurface,
                    )
                    Text(
                        text = syncSubtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = state.wakeSyncEnabled,
                    onCheckedChange = actions.onToggleWakeSync,
                    enabled = state.masterAutoSyncEnabled,
                )
            }
            AnimatedVisibility(
                visible = state.syncActive || state.syncPending,
                enter = expandVertically(spatialIntSize) + fadeIn(effectsFloat),
                exit = shrinkVertically(spatialIntSize) + fadeOut(effectsFloat),
            ) {
                LinearProgressIndicator(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = CurfewSpacing.SheetPadding),
                )
            }
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = CurfewSpacing.SheetPadding, vertical = CurfewSpacing.Tiny),
                horizontalArrangement = Arrangement.End,
            ) {
                FilledTonalButton(onClick = actions.onSyncNow, enabled = !state.syncActive) {
                    Text(stringResource(R.string.account_sync_now_cta))
                }
            }
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = CurfewSpacing.SheetPadding),
                color = scheme.outlineVariant,
            )
            SettingRow(
                title = stringResource(R.string.account_sync_system_row_title),
                detail = stringResource(R.string.account_sync_system_row_summary),
                icon = R.drawable.ic_settings_rounded,
                onClick = actions.onOpenSystemSyncSettings,
            )
        }
    }
}

/** Warning callout displayed inside [AndroidSyncCard] when Android's global Auto-sync is off. */
@Composable
private fun MasterAutoSyncPausedBanner(
    visible: Boolean,
    onOpenSystemSyncSettings: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val spatialIntSize = curfewSpatialSpec<IntSize>()
    val effectsFloat = curfewEffectsSpec<Float>()
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(spatialIntSize) + fadeIn(effectsFloat),
        exit = shrinkVertically(spatialIntSize) + fadeOut(effectsFloat),
    ) {
        Surface(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CurfewSpacing.ScreenMargin),
            shape = MaterialTheme.shapes.large,
            color = scheme.secondaryContainer,
        ) {
            Column(
                modifier = Modifier.padding(CurfewSpacing.ScreenMargin),
                verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_warning_24),
                        contentDescription = null,
                        tint = scheme.onSecondaryContainer,
                    )
                    Text(
                        text = stringResource(R.string.account_sync_master_off_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = scheme.onSecondaryContainer,
                    )
                }
                Text(
                    text = stringResource(R.string.account_sync_master_off_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSecondaryContainer,
                )
                TextButton(onClick = onOpenSystemSyncSettings) {
                    Text(stringResource(R.string.account_sync_open_system_settings))
                }
            }
        }
    }
}

/** Confirmation dialog shown before removing Curfew's Android system account and wiping local secrets. */
@Composable
internal fun SignOutConfirmationDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.account_sign_out_dialog_title)) },
        text = { Text(stringResource(R.string.account_sign_out_dialog_body)) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
            ) {
                Text(stringResource(R.string.account_sign_out_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.account_cancel))
            }
        },
    )
}
