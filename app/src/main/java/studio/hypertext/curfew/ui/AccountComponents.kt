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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import studio.hypertext.curfew.R

/** Diameter for circular identity badges on Account profile and recovery cards. */
private val AccountBadgeSize = 44.dp

/** Diameter for the hero emblem inside the signed-out Account card. */
private val AccountHeroBadgeSize = 56.dp

/** Diameter for small tonal icon circles on benefit rows. */
private val AccountBenefitBadgeSize = 36.dp

/** Shared circular icon badge used on Account identity, hero, and recovery cards. */
@Composable
internal fun AccountCircleBadge(
    iconRes: Int,
    size: Dp = AccountBadgeSize,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier =
            Modifier
                .size(size)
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

/** Compact pill shown on Account surfaces only in staging builds. */
@Composable
internal fun AccountEnvironmentBadge() {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.small,
        color = scheme.tertiaryContainer,
    ) {
        Text(
            text = stringResource(R.string.account_staging_environment_badge),
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onTertiaryContainer,
            modifier = Modifier.padding(horizontal = CurfewSpacing.Compact, vertical = CurfewSpacing.Tiny),
        )
    }
}

/** Opinionated signed-out Account empty state focused on multi-device alarm sync and privacy. */
@Composable
internal fun SignedOutAccountCard(
    isSigningIn: Boolean,
    isStagingEnvironment: Boolean,
    onSignIn: () -> Unit,
    onOpenWebsite: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val spatialIntSize = curfewSpatialSpec<IntSize>()
    val effectsFloat = curfewEffectsSpec<Float>()
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Comfortable),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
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
                    AccountCircleBadge(R.drawable.ic_sync_rounded, size = AccountHeroBadgeSize)
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tiny),
                    ) {
                        if (isStagingEnvironment) AccountEnvironmentBadge()
                        Text(
                            text = stringResource(R.string.account_local_headline),
                            style = MaterialTheme.typography.headlineSmall,
                            color = scheme.onSurface,
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.account_local_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
                HorizontalDivider(color = scheme.outlineVariant)
                AccountBenefitRow(
                    iconRes = R.drawable.ic_alarm_rounded,
                    title = stringResource(R.string.account_benefit_sync_title),
                    body = stringResource(R.string.account_benefit_sync_body),
                )
                AccountBenefitRow(
                    iconRes = R.drawable.ic_lock_rounded,
                    title = stringResource(R.string.account_benefit_private_title),
                    body = stringResource(R.string.account_benefit_private_body),
                )
                AnimatedVisibility(
                    visible = isSigningIn,
                    enter = expandVertically(spatialIntSize) + fadeIn(effectsFloat),
                    exit = shrinkVertically(spatialIntSize) + fadeOut(effectsFloat),
                ) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tiny),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Button(
                        onClick = onSignIn,
                        enabled = !isSigningIn,
                        modifier = Modifier.fullWidthHeroAction(),
                    ) {
                        Text(stringResource(if (isSigningIn) R.string.account_signing_in else R.string.account_sign_in_cta))
                    }
                    TextButton(onClick = onOpenWebsite, enabled = !isSigningIn) {
                        Text(stringResource(R.string.account_open_website_cta))
                    }
                }
            }
        }
        Text(
            text = stringResource(R.string.account_local_footnote),
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = CurfewSpacing.SheetPadding),
        )
    }
}

/** Concise benefit row pairing a circular icon with a short title and explanation. */
@Composable
private fun AccountBenefitRow(
    iconRes: Int,
    title: String,
    body: String,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.ScreenMargin),
    ) {
        Box(
            modifier =
                Modifier
                    .size(AccountBenefitBadgeSize)
                    .clip(CircleShape)
                    .background(scheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.size(CurfewControls.NavIconSize),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(CurfewSpacing.BaselineGap),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                color = scheme.onSurface,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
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

/** Warning callout displayed inside the unified Account profile card when refresh fails and re-auth is needed. */
@Composable
internal fun ReauthRequiredBanner(
    isSigningIn: Boolean,
    onReauth: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = scheme.errorContainer,
    ) {
        Column(
            modifier = Modifier.padding(CurfewSpacing.ScreenMargin),
            verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
        ) {
            Text(
                text = stringResource(R.string.account_reauth_title),
                style = MaterialTheme.typography.titleSmall,
                color = scheme.onErrorContainer,
            )
            Text(
                text = stringResource(R.string.account_reauth_body),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onErrorContainer,
            )
            Button(
                onClick = onReauth,
                enabled = !isSigningIn,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = scheme.error,
                        contentColor = scheme.onError,
                    ),
            ) {
                Text(stringResource(if (isSigningIn) R.string.account_signing_in else R.string.account_reauth_cta))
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
