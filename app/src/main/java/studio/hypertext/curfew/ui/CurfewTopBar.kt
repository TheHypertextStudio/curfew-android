package studio.hypertext.curfew.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButtonShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import studio.hypertext.curfew.R

/**
 * Shows the current destination title, semantic tonal navigation/action controls, and the compact
 * Settings entry. Labels come from the same resources as navigation and accessibility. The back
 * control hides when [atSetupRoot] because the first setup step has nothing to return to.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CurfewTopBar(
    currentDestination: CurfewDestination,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    showSettingsAction: Boolean = true,
    onOpenCheckpoints: (() -> Unit)? = null,
    atSetupRoot: Boolean = false,
) {
    if (currentDestination in FullBleedDestinations) return

    val settingsLabel = stringResource(R.string.pane_settings)
    val hasRail = LocalCurfewHasNavigationRail.current
    val scheme = MaterialTheme.colorScheme
    val spatialIntSize = curfewSpatialSpec<IntSize>()
    val effectsFloat = curfewEffectsSpec<Float>()
    val isPrimary = PrimaryNavItems.any { it.destination == currentDestination }
    // The first setup step has nothing beneath it; system Back there leaves the app.
    val showBack =
        !atSetupRoot && if (showSettingsAction) currentDestination != CurfewDestination.Daily else !isPrimary

    BoxWithConstraints(modifier) {
        val besideSettingsList =
            currentDestination.belongsTo(CurfewDestination.Settings) && settingsSectionOpensBesideList(maxWidth)
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            windowInsets =
                WindowInsets.safeDrawing.only(
                    if (hasRail) {
                        WindowInsetsSides.Top + WindowInsetsSides.End
                    } else {
                        WindowInsetsSides.Top +
                            WindowInsetsSides.Horizontal
                    },
                ),
            title = {
                TopBarTitleSlot(
                    isDaily = currentDestination == CurfewDestination.Daily,
                    title = stringResource(topBarTitle(currentDestination, besideSettingsList)),
                )
            },
            navigationIcon = {
                AnimatedVisibility(
                    // The Settings list is on screen already, so there is nothing to go back to.
                    visible = showBack && !besideSettingsList,
                    enter =
                        expandHorizontally(spatialIntSize) +
                            scaleIn(effectsFloat, initialScale = CurfewPredictiveBack.TOOLBAR_ACTION_ENTER_SCALE) +
                            fadeIn(effectsFloat),
                    exit =
                        shrinkHorizontally(spatialIntSize) +
                            scaleOut(effectsFloat, targetScale = CurfewPredictiveBack.TOOLBAR_ACTION_ENTER_SCALE) +
                            fadeOut(effectsFloat),
                ) {
                    TopBarTonalIconButton(
                        iconRes = R.drawable.ic_arrow_back_rounded,
                        contentDescription = stringResource(R.string.nav_back),
                        onClick = onBack,
                        shapes =
                            IconButtonDefaults
                                .shapes(
                                    shape = CircleShape,
                                    pressedShape = RoundedCornerShape(CurfewRadii.TopBarPressed),
                                ),
                        colors =
                            IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = scheme.surfaceContainerHigh,
                                contentColor = scheme.onSurface,
                            ),
                        modifier = if (hasRail) Modifier else Modifier.padding(start = CurfewSpacing.Compact),
                    )
                }
            },
            actions = {
                AnimatedVisibility(
                    visible = currentDestination == CurfewDestination.Daily && showSettingsAction,
                    enter = expandHorizontally(spatialIntSize) + fadeIn(effectsFloat),
                    exit = shrinkHorizontally(spatialIntSize) + fadeOut(effectsFloat),
                ) {
                    DailyCompactActions(settingsLabel, onOpenCheckpoints, onOpenSettings)
                }
            },
        )
    }
}

/**
 * The title for [destination]. A section that opens beside the Settings list keeps the list's
 * title, because its own name heads the sheet.
 */
private fun topBarTitle(
    destination: CurfewDestination,
    besideSettingsList: Boolean,
): Int =
    when {
        destination == CurfewDestination.Daily -> R.string.brand_name
        besideSettingsList -> R.string.pane_settings
        else -> destination.paneTitle
    }

/**
 * Cross-fading title slot between the Daily brand lockup and secondary pane titles. The lockup
 * leaves out the mark beside a navigation rail, which already shows it on its menu button.
 */
@Composable
private fun TopBarTitleSlot(
    isDaily: Boolean,
    title: String,
) {
    val hasRail = LocalCurfewHasNavigationRail.current
    val spatialIntSize = curfewSpatialSpec<IntSize>()
    val effectsFloat = curfewEffectsSpec<Float>()
    AnimatedContent(
        targetState = isDaily,
        transitionSpec = { fadeIn(effectsFloat) togetherWith fadeOut(effectsFloat) },
        label = "top_bar_title",
    ) { daily ->
        if (daily) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AnimatedVisibility(
                    visible = !hasRail,
                    enter = expandHorizontally(spatialIntSize) + fadeIn(effectsFloat),
                    exit = shrinkHorizontally(spatialIntSize) + fadeOut(effectsFloat),
                ) {
                    Box(Modifier.padding(end = CurfewSpacing.Compact)) { CurfewHorizonMark() }
                }
                Text(
                    title,
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            Text(
                title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.sectionHeading(),
            )
        }
    }
}

/** Compact-window action buttons: emphasized squircle Checkpoints entry and circular Settings utility. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DailyCompactActions(
    settingsLabel: String,
    onOpenCheckpoints: (() -> Unit)?,
    onOpenSettings: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.ActionCluster),
        modifier = Modifier.padding(end = CurfewSpacing.Compact),
    ) {
        if (onOpenCheckpoints != null) {
            TopBarTonalIconButton(
                iconRes = R.drawable.ic_schedule_24,
                contentDescription = stringResource(R.string.checkpoints_title),
                onClick = onOpenCheckpoints,
                shapes =
                    IconButtonDefaults
                        .shapes(shape = RoundedCornerShape(CurfewRadii.TopBarPrimary), pressedShape = CircleShape),
                colors =
                    IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = scheme.secondaryContainer,
                        contentColor = scheme.onSecondaryContainer,
                    ),
            )
        }
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
            tooltip = {
                PlainTooltip(
                    Modifier.semantics {
                        liveRegion = LiveRegionMode.Assertive
                        paneTitle = settingsLabel
                    },
                ) { Text(settingsLabel) }
            },
            state = rememberTooltipState(),
        ) {
            TopBarTonalIconButton(
                iconRes = R.drawable.ic_settings_rounded,
                contentDescription = settingsLabel,
                onClick = onOpenSettings,
                shapes =
                    IconButtonDefaults
                        .shapes(shape = CircleShape, pressedShape = RoundedCornerShape(CurfewRadii.TopBarPressed)),
                colors =
                    IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = scheme.surfaceContainerHigh,
                        contentColor = scheme.onSurface,
                    ),
            )
        }
    }
}

/** Shared expressive tonal icon button helper used in [CurfewTopBar]. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TopBarTonalIconButton(
    iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    shapes: IconButtonShapes,
    colors: IconButtonColors,
    modifier: Modifier = Modifier,
) {
    FilledTonalIconButton(
        onClick = onClick,
        shapes = shapes,
        colors = colors,
        modifier = modifier,
    ) {
        Icon(painterResource(iconRes), contentDescription)
    }
}
