package studio.hypertext.curfew.ui.checkpoints

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import studio.hypertext.curfew.R
import studio.hypertext.curfew.checkpoint.CheckpointCue
import studio.hypertext.curfew.checkpoint.CheckpointDraft
import studio.hypertext.curfew.ui.CurfewControls
import studio.hypertext.curfew.ui.CurfewRadii
import studio.hypertext.curfew.ui.CurfewSpacing
import studio.hypertext.curfew.ui.circularBadge
import studio.hypertext.curfew.ui.curfewEffectsSpec
import studio.hypertext.curfew.ui.curfewSpatialSpec

/**
 * Alert cue step: three contextual rows pairing each cue's icon, title, and description in one
 * selectable surface, with the optional [CheckpointPromptPreviewStage] below when [includePreview]
 * is true on compact/medium windows.
 */
@Composable
internal fun AlertStyleStep(
    draft: CheckpointDraft,
    includePreview: Boolean,
    onSelectCue: (CheckpointCue) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(CurfewSpacing.CardGap)) {
        AlertCueSelectorColumn(cue = draft.cue, onSelectCue = onSelectCue)
        if (includePreview) {
            CheckpointPromptPreviewStage(draft = draft)
        }
    }
}

/** Tactile stacked cue selector keeping each option's name and explanation together in context. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AlertCueSelectorColumn(
    cue: CheckpointCue,
    onSelectCue: (CheckpointCue) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val spatialDp = curfewSpatialSpec<androidx.compose.ui.unit.Dp>()
    val effectsColor = curfewEffectsSpec<androidx.compose.ui.graphics.Color>()
    val cues =
        listOf(
            Triple(CheckpointCue.CHIME, R.string.checkpoint_cue_chime, R.string.checkpoint_cue_chime_desc),
            Triple(CheckpointCue.VIBRATE, R.string.checkpoint_cue_vibrate, R.string.checkpoint_cue_vibrate_desc),
            Triple(CheckpointCue.SILENT, R.string.checkpoint_cue_silent, R.string.checkpoint_cue_silent_desc),
        )

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight)) {
        cues.forEach { (itemCue, labelRes, descRes) ->
            val isSelected = cue == itemCue
            val radius by animateDpAsState(
                if (isSelected) CurfewRadii.NestedCard else CurfewRadii.Tile,
                spatialDp,
                label = "cue_shape",
            )
            val borderWidth by animateDpAsState(
                if (isSelected) CurfewControls.ActiveBorderWidth else CheckpointMetrics.FlatSurfaceElevation,
                spatialDp,
                label = "cue_border_width",
            )
            val bg by animateColorAsState(
                targetValue = if (isSelected) scheme.primaryContainer else scheme.surfaceContainer,
                animationSpec = effectsColor,
                label = "cue_bg",
            )
            val badgeBg by animateColorAsState(
                targetValue = if (isSelected) scheme.primary else scheme.surfaceContainerHighest,
                animationSpec = effectsColor,
                label = "cue_badge_bg",
            )
            val iconTint by animateColorAsState(
                targetValue = if (isSelected) scheme.onPrimary else scheme.onSurfaceVariant,
                animationSpec = effectsColor,
                label = "cue_icon_tint",
            )
            val labelColor by animateColorAsState(
                targetValue = if (isSelected) scheme.onPrimaryContainer else scheme.onSurface,
                animationSpec = effectsColor,
                label = "cue_label_color",
            )
            Surface(
                modifier = Modifier.fillMaxWidth().heightIn(min = CurfewControls.HeroActionHeight),
                shape = RoundedCornerShape(radius),
                color = bg,
                border =
                    if (borderWidth > CheckpointMetrics.FlatSurfaceElevation) {
                        BorderStroke(borderWidth, scheme.primary)
                    } else {
                        null
                    },
            ) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.RadioButton) { onSelectCue(itemCue) }
                            .semantics { selected = isSelected }
                            .padding(horizontal = CurfewSpacing.ScreenMargin, vertical = CurfewSpacing.Compact),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
                ) {
                    Box(
                        Modifier.circularBadge(CheckpointMetrics.WeekdayDotInteractiveSize, badgeBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painterResource(cueIconRes(itemCue)),
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(CurfewControls.InlineIconSize),
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(CurfewSpacing.BaselineGap)) {
                        Text(
                            stringResource(labelRes),
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            color = labelColor,
                        )
                        Text(
                            stringResource(descRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isSelected) labelColor.copy(alpha = 0.85f) else scheme.onSurfaceVariant,
                        )
                    }
                    RadioButton(selected = isSelected, onClick = null)
                }
            }
        }
    }
}
