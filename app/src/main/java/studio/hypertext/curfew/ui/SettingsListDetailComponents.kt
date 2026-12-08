package studio.hypertext.curfew.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import studio.hypertext.curfew.R
import studio.hypertext.curfew.ui.theme.ThemePalette

/** Minimum height for selectable preference rows inside the Settings List-Detail rail. */
private val ListDetailRowMinHeight = 56.dp

/** Resolved descriptor for one preference item shared across single-column and List-Detail views. */
internal data class SettingsPreferenceItem(
    val title: String,
    val detail: String,
    @DrawableRes val icon: Int,
    val category: SettingsCategory?,
    val onNavigate: () -> Unit,
)

/**
 * Builds the primary preference list and trailing Account item from [state] and [actions].
 */
@Composable
internal fun rememberSettingsPreferenceItems(
    state: SettingsScreenState,
    actions: SettingsScreenActions,
): Pair<List<SettingsPreferenceItem>, SettingsPreferenceItem> {
    val appearanceSummary = appearanceSummaryLabel(state.appearance)
    val appearanceTitle = stringResource(R.string.settings_appearance_title)
    val checkpointsTitle = stringResource(R.string.checkpoints_title)
    val checkpointsSummary = stringResource(R.string.checkpoint_settings_summary)
    val checkInDetail =
        state.conditionLabel?.let { label ->
            if (state.conditionVerified) {
                label
            } else {
                stringResource(R.string.settings_check_in_not_tested, label)
            }
        } ?: stringResource(R.string.daily_check_in_not_connected)
    val readinessDetail =
        stringResource(
            if (state.readinessComplete) R.string.protection_status_ready else R.string.protection_status_needs_attention,
        )
    val primaryItems =
        listOf(
            SettingsPreferenceItem(
                title = stringResource(R.string.check_in_label),
                detail = checkInDetail,
                icon = R.drawable.ic_link_rounded,
                category = SettingsCategory.CHECK_IN,
                onNavigate = actions.onCheckIn,
            ),
            SettingsPreferenceItem(
                title = stringResource(R.string.pane_alarm_setup),
                detail = readinessDetail,
                icon = R.drawable.ic_alarm_rounded,
                category = SettingsCategory.ALARM_SETUP,
                onNavigate = actions.onReadiness,
            ),
            SettingsPreferenceItem(
                title = stringResource(R.string.settings_bedtime_protection_title),
                detail = state.enforcementSummary ?: stringResource(R.string.settings_bedtime_protection_fallback),
                icon = R.drawable.ic_lock_rounded,
                category = SettingsCategory.BEDTIME_PROTECTION,
                onNavigate = actions.onBedtimeProtection,
            ),
            SettingsPreferenceItem(
                title = checkpointsTitle,
                detail = checkpointsSummary,
                icon = R.drawable.ic_schedule_24,
                category = null,
                onNavigate = actions.onCheckpoints,
            ),
            SettingsPreferenceItem(
                title = appearanceTitle,
                detail = appearanceSummary,
                icon = R.drawable.ic_palette_rounded,
                category = SettingsCategory.APPEARANCE,
                onNavigate = actions.onAppearance,
            ),
        )
    val accountDetail =
        when {
            !state.signedIn -> stringResource(R.string.settings_account_not_signed_in)
            state.accountSyncPaused -> {
                val baseLabel = state.accountLabel ?: stringResource(R.string.settings_account_signed_in)
                stringResource(R.string.settings_account_sync_paused, baseLabel)
            }
            !state.accountLabel.isNullOrBlank() -> state.accountLabel
            else -> stringResource(R.string.settings_account_signed_in)
        }
    val accountItem =
        SettingsPreferenceItem(
            title = stringResource(R.string.pane_account),
            detail = accountDetail,
            icon = R.drawable.ic_person_rounded,
            category = SettingsCategory.ACCOUNT,
            onNavigate = actions.onAccount,
        )
    return primaryItems to accountItem
}

/**
 * Selectable Material 3 preference row displayed in the left master list of List-Detail Settings.
 */
@Composable
internal fun SettingsListDetailRow(
    item: SettingsPreferenceItem,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val effectsColor = curfewEffectsSpec<Color>()
    val bg by animateColorAsState(
        targetValue = if (selected) scheme.primaryContainer else scheme.surfaceContainerLow,
        animationSpec = effectsColor,
        label = "settings_row_bg_${item.title}",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
        animationSpec = effectsColor,
        label = "settings_row_fg_${item.title}",
    )
    val detailColor by animateColorAsState(
        targetValue =
            if (selected) {
                scheme.onPrimaryContainer.copy(alpha = CurfewAlpha.SUPPORTING_TEXT_STRONG)
            } else {
                scheme.onSurfaceVariant
            },
        animationSpec = effectsColor,
        label = "settings_row_detail_${item.title}",
    )

    Surface(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = ListDetailRowMinHeight)
                .clip(RoundedCornerShape(CurfewRadii.Tile))
                .semantics { this.selected = selected }
                .clickable(role = if (item.category != null) Role.Tab else Role.Button, onClick = onClick),
        shape = RoundedCornerShape(CurfewRadii.Tile),
        color = bg,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = CurfewSpacing.ScreenMargin, vertical = CurfewSpacing.Compact),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.ScreenMargin),
        ) {
            Icon(
                painter = painterResource(item.icon),
                contentDescription = null,
                tint = if (selected) scheme.onPrimaryContainer else scheme.primary,
                modifier = Modifier.size(CurfewControls.NavIconSize),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(CurfewSpacing.BaselineGap)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = contentColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = detailColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (item.category == null) {
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_right_rounded),
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Cross-fading right-hand detail pane rendering the selected category inside a rounded sheet.
 */
@Composable
internal fun SettingsDetailPane(
    category: SettingsCategory,
    state: SettingsScreenState,
    onThemePaletteChange: (ThemePalette) -> Unit,
    externalDetail: (@Composable (SettingsCategory) -> Unit)?,
) {
    val effectsFloat = curfewEffectsSpec<Float>()
    val scheme = MaterialTheme.colorScheme
    AnimatedContent(
        targetState = category,
        transitionSpec = { fadeIn(effectsFloat) togetherWith fadeOut(effectsFloat) },
        modifier = Modifier.fillMaxSize(),
        label = "settings_detail_content",
    ) { active ->
        val headerTitle =
            when (active) {
                SettingsCategory.APPEARANCE -> stringResource(R.string.settings_appearance_title)
                SettingsCategory.CHECK_IN -> stringResource(R.string.check_in_label)
                SettingsCategory.ALARM_SETUP -> stringResource(R.string.pane_alarm_setup)
                SettingsCategory.BEDTIME_PROTECTION -> stringResource(R.string.settings_bedtime_protection_title)
                SettingsCategory.ACCOUNT -> stringResource(R.string.pane_account)
            }
        Column(Modifier.fillMaxSize()) {
            Text(
                text = headerTitle,
                style = MaterialTheme.typography.headlineSmall,
                color = scheme.onSurface,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            start = CurfewSpacing.Comfortable,
                            end = CurfewSpacing.Comfortable,
                            top = CurfewSpacing.SheetPadding,
                            bottom = CurfewSpacing.Tight,
                        ),
            )
            CompositionLocalProvider(LocalInSettingsDetailPane provides true) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (active == SettingsCategory.APPEARANCE) {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = CurfewSpacing.Comfortable, vertical = CurfewSpacing.Compact),
                        ) {
                            AppearanceSettingsContent(
                                appearance = state.appearance,
                                supportsWallpaperColors = state.supportsWallpaperColors,
                                onThemePaletteChange = onThemePaletteChange,
                            )
                        }
                    } else {
                        externalDetail?.invoke(active)
                    }
                }
            }
        }
    }
}
