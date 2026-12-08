package studio.hypertext.curfew.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import studio.hypertext.curfew.R
import studio.hypertext.curfew.account.AccountUiState
import studio.hypertext.curfew.platform.formatLocalizedTime
import java.time.Instant
import java.time.ZoneId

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
            !state.masterAutoSyncEnabled || !state.wakeSyncEnabled -> stringResource(R.string.account_sync_wake_paused)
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
