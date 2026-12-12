package studio.hypertext.curfew.ui.checkpoints

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import studio.hypertext.curfew.R
import studio.hypertext.curfew.checkpoint.CheckpointDefinition
import studio.hypertext.curfew.ui.CurfewAlpha
import studio.hypertext.curfew.ui.CurfewControls
import studio.hypertext.curfew.ui.CurfewRadii
import studio.hypertext.curfew.ui.CurfewSpacing
import studio.hypertext.curfew.ui.curfewEffectsSpec
import studio.hypertext.curfew.ui.curfewSpatialSpec
import studio.hypertext.curfew.ui.describeCue
import studio.hypertext.curfew.ui.describeHeroSchedule

/** Card width threshold above which [CheckpointSummaryCard] promotes dots and metadata to one row. */
private val WideCardThreshold = 400.dp

/** Expanded compact weekday dot diameter inside wide [CheckpointSummaryCard] containers. */
private val WideCardDotSize = 26.dp

/** Compact circular warning badge diameter inside [ReadinessStatusBanner]. */
private val ReadinessBadgeSize = 28.dp

/** Minimum banner width at standard font scale where the readiness action sits inline. */
private val InlineBannerActionMinWidth = 380.dp

/**
 * Cohesive inline banner rendered once when notification or exact-alarm readiness is incomplete.
 * Flows its action button onto a second line on narrow or 200%-scaled screens.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun ReadinessStatusBanner(
    onOpenAlertSetup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val fontScale = LocalDensity.current.fontScale
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CurfewRadii.Banner),
        color = scheme.surfaceContainerHigh,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val inlineAction = maxWidth >= InlineBannerActionMinWidth && fontScale < 1.5f
            if (inlineAction) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = CurfewSpacing.CardGap, vertical = CurfewSpacing.ListRowGap),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
                ) {
                    ReadinessIconBadge()
                    Text(
                        text = stringResource(R.string.checkpoint_readiness_banner_text),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    FilledTonalButton(onClick = onOpenAlertSetup) {
                        Text(stringResource(R.string.checkpoint_readiness_review))
                    }
                }
            } else {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = CurfewSpacing.ScreenMargin, vertical = CurfewSpacing.Compact),
                    verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
                    ) {
                        ReadinessIconBadge()
                        Text(
                            text = stringResource(R.string.checkpoint_readiness_title),
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = scheme.onSurface,
                        )
                    }
                    Text(
                        text = stringResource(R.string.checkpoint_readiness_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                    FlowRow(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        FilledTonalButton(onClick = onOpenAlertSetup) {
                            Text(stringResource(R.string.checkpoint_readiness_review))
                        }
                    }
                }
            }
        }
    }
}

/** Small tinted circular warning badge inside [ReadinessStatusBanner]. */
@Composable
private fun ReadinessIconBadge() {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier.size(ReadinessBadgeSize).clip(CircleShape).background(scheme.tertiaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(R.drawable.ic_warning_24),
            contentDescription = null,
            tint = scheme.onTertiaryContainer,
            modifier = Modifier.size(CurfewControls.CompactIconSize),
        )
    }
}

/**
 * Width-adaptive checkpoint card reflowing between compact medium strips and wide panes: wide
 * cards place the larger weekday dot strip alongside a compact cue + question-count pill so
 * vertical height is used efficiently across phones and tablets.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalSharedTransitionApi::class)
@Composable
internal fun CheckpointSummaryCard(
    definition: CheckpointDefinition,
    selected: Boolean,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val toggleLabel = stringResource(R.string.checkpoint_enabled_cd, definition.name)
    val heroTime = describeHeroSchedule(definition.schedule)
    val questionCount =
        pluralStringResource(R.plurals.checkpoint_question_count, definition.questions.size, definition.questions.size)
    val separator = stringResource(R.string.checkpoint_detail_separator)
    val metadataText = "${describeCue(definition.cue)}$separator$questionCount"
    val spatialDp = curfewSpatialSpec<androidx.compose.ui.unit.Dp>()
    val effectsColor = curfewEffectsSpec<Color>()

    val cardContainer by animateColorAsState(
        targetValue =
            when {
                selected -> scheme.secondaryContainer
                definition.enabled -> scheme.surfaceContainerLow
                else -> scheme.surfaceContainer
            },
        animationSpec = effectsColor,
        label = "summary_card_bg",
    )
    val borderWidth by animateDpAsState(
        targetValue = if (selected) CurfewControls.ActiveBorderWidth else CheckpointMetrics.FlatSurfaceElevation,
        animationSpec = spatialDp,
        label = "summary_border_width",
    )
    val borderColor by animateColorAsState(
        if (selected) scheme.primary else Color.Transparent,
        effectsColor,
        label = "summary_border_color",
    )
    val titleColor by animateColorAsState(
        if (definition.enabled) scheme.onSurface else scheme.onSurfaceVariant,
        effectsColor,
        label = "summary_title_color",
    )
    val timeColor by animateColorAsState(
        if (definition.enabled) scheme.primary else scheme.onSurfaceVariant,
        effectsColor,
        label = "summary_time_color",
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CurfewRadii.RowCard),
        color = cardContainer,
        border =
            if (borderWidth >
                CheckpointMetrics.FlatSurfaceElevation
            ) {
                BorderStroke(borderWidth, borderColor)
            } else {
                null
            },
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val isWideCard = maxWidth >= WideCardThreshold
            val cardPadX by animateDpAsState(
                if (isWideCard) CurfewSpacing.ScreenMargin else CurfewSpacing.CardGap,
                spatialDp,
                label = "card_px",
            )
            val cardPadY by animateDpAsState(
                if (isWideCard) CurfewSpacing.CardGap else CurfewSpacing.Compact,
                spatialDp,
                label = "card_py",
            )
            val dotSize by animateDpAsState(
                if (isWideCard) WideCardDotSize else CheckpointMetrics.WeekdayDotCompactSize,
                spatialDp,
                label = "card_dot_size",
            )
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button, onClick = onClick)
                        .padding(horizontal = cardPadX, vertical = cardPadY),
                verticalArrangement = Arrangement.spacedBy(CurfewSpacing.ListRowGap),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(CurfewSpacing.BaselineGap)) {
                        Text(
                            definition.name,
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = titleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val timeStyle =
                            if (isWideCard) {
                                MaterialTheme.typography.titleMediumEmphasized
                            } else {
                                MaterialTheme.typography.titleSmallEmphasized
                            }
                        Text(
                            heroTime,
                            style = timeStyle.copy(fontFeatureSettings = "tnum"),
                            color = timeColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Switch(
                        checked = definition.enabled,
                        onCheckedChange = onToggle,
                        modifier = Modifier.semantics { contentDescription = toggleLabel },
                    )
                }
                if (isWideCard) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WeekdayDotStrip(
                            selectedDays = definition.weekdays,
                            enabled = definition.enabled,
                            compactDotSize = dotSize,
                        )
                        Surface(
                            shape = CircleShape,
                            color = scheme.surfaceContainerHigh.copy(alpha = CurfewAlpha.INACTIVE_CONTAINER),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tiny),
                                modifier =
                                    Modifier
                                        .padding(horizontal = CurfewSpacing.Compact, vertical = CurfewSpacing.Tiny),
                            ) {
                                Icon(
                                    painterResource(cueIconRes(definition.cue)),
                                    contentDescription = null,
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(CurfewControls.CompactIconSize),
                                )
                                Text(
                                    metadataText,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                } else {
                    WeekdayDotStrip(
                        selectedDays = definition.weekdays,
                        enabled = definition.enabled,
                        compactDotSize = dotSize,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.ActionCluster),
                    ) {
                        Icon(
                            painterResource(cueIconRes(definition.cue)),
                            contentDescription = null,
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(CurfewControls.CompactIconSize),
                        )
                        Text(
                            metadataText,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
