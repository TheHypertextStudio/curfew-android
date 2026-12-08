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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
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
                        isSigningIn = state.isSigningIn,
                        isStagingEnvironment = state.isStagingEnvironment,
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

/** Unified top account profile card with inline account actions followed by sync controls. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConnectedAccountContent(
    state: AccountUiState,
    enrolled: Boolean,
    actions: AccountActions,
    onSignOutRequest: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val spatialIntSize = curfewSpatialSpec<IntSize>()
    val effectsFloat = curfewEffectsSpec<Float>()
    val needsFinish = AccountSessionState(state.accountSignedIn, enrolled).needsEnrollment
    Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Comfortable)) {
        Surface(
            modifier = Modifier.fillMaxWidth().animateContentSize(curfewSpatialSpec()),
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
                if (state.isStagingEnvironment) {
                    AccountEnvironmentBadge()
                }
                AnimatedVisibility(
                    visible = state.reauthRequired,
                    enter = expandVertically(spatialIntSize) + fadeIn(effectsFloat),
                    exit = shrinkVertically(spatialIntSize) + fadeOut(effectsFloat),
                ) {
                    ReauthRequiredBanner(
                        isSigningIn = state.isSigningIn,
                        onReauth = actions.onEnrollAccount,
                    )
                }
                if (needsFinish) {
                    Button(
                        onClick = actions.onEnrollAccount,
                        enabled = !state.isSigningIn,
                        modifier = Modifier.fullWidthHeroAction(),
                    ) {
                        Text(
                            stringResource(
                                if (state.isSigningIn) R.string.account_signing_in else R.string.account_continue_setup_cta,
                            ),
                        )
                    }
                }
                HorizontalDivider(color = scheme.outlineVariant)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
                    verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tiny),
                ) {
                    OutlinedButton(onClick = actions.onOpenAccount) {
                        Text(stringResource(R.string.account_manage_web_cta))
                    }
                    TextButton(
                        onClick = onSignOutRequest,
                        colors = ButtonDefaults.textButtonColors(contentColor = scheme.error),
                    ) {
                        Text(stringResource(R.string.account_sign_out_cta))
                    }
                }
            }
        }

        AndroidSyncCard(state = state, actions = actions)
    }
}
