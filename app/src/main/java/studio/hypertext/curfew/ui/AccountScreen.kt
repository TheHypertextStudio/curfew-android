package studio.hypertext.curfew.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import studio.hypertext.curfew.R
import studio.hypertext.curfew.account.AccountRecoveryState
import studio.hypertext.curfew.account.AccountUiState
import studio.hypertext.curfew.persistence.AccountSessionState

/**
 * Grouped user callbacks for [CurfewAccountScreen], keeping composable signatures compact per
 * unidirectional data flow guidelines.
 */
internal data class AccountActions(
    val onOpenAccount: () -> Unit = {},
    val onEnrollAccount: () -> Unit = {},
    val onRestoreRecoveryKey: (String) -> Unit = {},
    val onAcknowledgeRecoveryKey: () -> Unit = {},
    val onToggleWakeSync: (Boolean) -> Unit = {},
    val onSyncNow: () -> Unit = {},
    val onOpenSystemSyncSettings: () -> Unit = {},
    val onSignOut: () -> Unit = {},
)

/**
 * Renders the Account and Android system sync destination, adapting smoothly across signed-out,
 * recovery-key setup/restore, and connected system-sync states.
 */
@Composable
internal fun CurfewAccountScreen(
    state: AccountUiState,
    actions: AccountActions,
    initialRecoveryKey: String = "",
) {
    var recoveryKey by rememberSaveable { mutableStateOf(initialRecoveryKey) }
    var confirmSignOut by rememberSaveable { mutableStateOf(false) }
    val effectsFloat = curfewEffectsSpec<Float>()

    TaskContent {
        AnimatedContent(
            targetState = Triple(state.accountSignedIn, state.accountEnrolled, state.recoveryState?.let { it::class }),
            transitionSpec = { fadeIn(effectsFloat) togetherWith fadeOut(effectsFloat) },
            modifier = Modifier.fillMaxWidth().animateContentSize(curfewSpatialSpec()),
            label = "account_root_state",
        ) { (signedIn, enrolled, _) ->
            when {
                !signedIn -> {
                    SignedOutAccountCard(
                        onSignIn = actions.onEnrollAccount,
                        onOpenWebsite = actions.onOpenAccount,
                    )
                }

                state.recoveryState == AccountRecoveryState.EnterRecoveryKey -> {
                    EnterRecoveryKeyCard(
                        recoveryKey = recoveryKey,
                        onRecoveryKeyChange = { recoveryKey = it.trim() },
                        onRestore = { actions.onRestoreRecoveryKey(recoveryKey) },
                        onSignOutRequest = { confirmSignOut = true },
                    )
                }

                state.recoveryState is AccountRecoveryState.SaveRecoveryKey -> {
                    SaveRecoveryKeyCard(
                        encodedKey = state.recoveryState.encodedRecoveryKey,
                        onAcknowledge = actions.onAcknowledgeRecoveryKey,
                    )
                }

                else -> {
                    ConnectedAccountContent(
                        state = state,
                        enrolled = enrolled,
                        actions = actions,
                        onSignOutRequest = { confirmSignOut = true },
                    )
                }
            }
        }
    }

    if (confirmSignOut) {
        SignOutConfirmationDialog(
            onConfirm = {
                confirmSignOut = false
                actions.onSignOut()
            },
            onDismiss = { confirmSignOut = false },
        )
    }
}

/** Signed-in identity card, Android system sync controls card, and account management actions. */
@Composable
private fun ConnectedAccountContent(
    state: AccountUiState,
    enrolled: Boolean,
    actions: AccountActions,
    onSignOutRequest: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val needsFinish = AccountSessionState(state.accountSignedIn, enrolled).needsEnrollment
    Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Comfortable)) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = scheme.surfaceContainerLow,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(CurfewSpacing.SheetPadding),
                verticalArrangement = Arrangement.spacedBy(CurfewSpacing.ScreenMargin),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.ScreenMargin),
                ) {
                    AccountCircleBadge(R.drawable.ic_person_rounded)
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(CurfewSpacing.BaselineGap),
                    ) {
                        Text(
                            text = state.accountLabel ?: stringResource(R.string.account_default_label),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.onSurface,
                        )
                        Text(
                            text =
                                stringResource(
                                    if (enrolled) R.string.account_status_enrolled else R.string.account_status_pending,
                                ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
                if (needsFinish) {
                    Button(
                        onClick = actions.onEnrollAccount,
                        modifier = Modifier.fullWidthHeroAction(),
                    ) {
                        Text(stringResource(R.string.account_continue_setup_cta))
                    }
                }
            }
        }

        AndroidSyncCard(state = state, actions = actions)

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = scheme.surfaceContainerLow,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                SettingRow(
                    title = stringResource(R.string.account_manage_web_cta),
                    detail = stringResource(R.string.account_settings_portal_summary),
                    icon = R.drawable.ic_lock_rounded,
                    onClick = actions.onOpenAccount,
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = CurfewSpacing.SheetPadding),
                    color = scheme.outlineVariant,
                )
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onSignOutRequest)
                            .padding(horizontal = CurfewSpacing.SheetPadding, vertical = CurfewSpacing.ScreenMargin),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.ScreenMargin),
                ) {
                    Text(
                        text = stringResource(R.string.account_sign_out_cta),
                        style = MaterialTheme.typography.titleMedium,
                        color = scheme.error,
                    )
                }
            }
        }
    }
}
