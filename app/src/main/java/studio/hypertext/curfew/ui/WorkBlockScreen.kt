package studio.hypertext.curfew.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Callbacks for the block screen; the activity owns navigation and the exit writes.
 * [onEndBlock] opens the question, [onRequestExit] starts the ten-minute wait with the typed
 * reason, [onNeverMind] closes the question, and [onKeepBlock] cancels a pending exit.
 */
internal data class WorkBlockScreenActions(
    val onBackToWork: () -> Unit,
    val onOpenApp: (String) -> Unit,
    val onEndBlock: () -> Unit,
    val onRequestExit: (String) -> Unit = {},
    val onNeverMind: () -> Unit = {},
    val onKeepBlock: () -> Unit = {},
)

/**
 * The screen Curfew shows over an app it blocked during a work block. A Sunrise sky carries the
 * block's name and the time left, so the screen reads as a pause rather than an error, and a
 * panel in thumb reach offers the way back to work. Phones in portrait stack the two, with the
 * panel anchored to the bottom; landscape and tablets put them side by side.
 */
@Composable
internal fun WorkBlockScreen(
    state: WorkBlockScreenState,
    actions: WorkBlockScreenActions,
    motionEnabled: Boolean = rememberMotionEnabled(),
) {
    val sky = rememberSunriseMotion(motionEnabled, 0)
    val hero = rememberSunriseMotion(motionEnabled, 60)
    val panel = rememberSunriseMotion(motionEnabled, 140)
    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (maxWidth > maxHeight) {
                Row(Modifier.fillMaxSize()) {
                    BlockSky(state, sky, hero, Modifier.weight(1f).fillMaxHeight(), sideBySide = true)
                    BlockPanel(
                        state,
                        actions,
                        panel,
                        Modifier
                            .weight(1f)
                            .widthIn(max = CurfewPaneRatios.MaxBlockColumnWidth)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                            .verticalScroll(rememberScrollState()),
                        sideBySide = true,
                    )
                }
            } else {
                StackedBlockLayout(state, actions, sky, hero, panel)
            }
        }
    }
}

/**
 * Portrait phones: the panel is measured first and pinned to the bottom, and the sky takes the
 * rest, so the ground of the scene runs straight into the panel with no empty band. Large text
 * that leaves too little sky scrolls instead of squashing the hero.
 */
@Composable
private fun StackedBlockLayout(
    state: WorkBlockScreenState,
    actions: WorkBlockScreenActions,
    sky: SunriseMotion,
    hero: SunriseMotion,
    panel: SunriseMotion,
) {
    // Read the height before scrolling, because a scrolling parent measures with no height limit.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screenHeight = constraints.maxHeight
        Layout(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            content = {
                BlockSky(state, sky, hero, Modifier.fillMaxWidth(), sideBySide = false)
                BlockPanel(
                    state,
                    actions,
                    panel,
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer),
                    sideBySide = false,
                )
            },
        ) { children, constraints ->
            val bottom = children[1].measure(constraints.copy(minHeight = 0))
            val minSky = CurfewPaneRatios.BlockMinSkyHeight.roundToPx()
            val skyHeight = (screenHeight - bottom.height).coerceAtLeast(minSky)
            val top = children[0].measure(constraints.copy(minHeight = skyHeight, maxHeight = skyHeight))
            layout(constraints.maxWidth, top.height + bottom.height) {
                top.placeRelative(0, 0)
                bottom.placeRelative(0, top.height)
            }
        }
    }
}

/** The Sunrise scene with the block's name, its Docket task and the time-left arc over it. */
@Composable
private fun BlockSky(
    state: WorkBlockScreenState,
    sky: SunriseMotion,
    hero: SunriseMotion,
    modifier: Modifier,
    sideBySide: Boolean,
) {
    Box(modifier) {
        SunriseLandscape(sky, Modifier.matchParentSize(), ambient = true)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact, Alignment.CenterVertically),
            modifier =
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(
                            if (sideBySide) {
                                WindowInsetsSides.Vertical + WindowInsetsSides.Start
                            } else {
                                WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                            },
                        ),
                    ).padding(horizontal = CurfewSpacing.SheetPadding)
                    .padding(top = CurfewSpacing.SheetPadding, bottom = CurfewPaneRatios.BlockHorizonClearance)
                    .sunriseEntrance(hero, 16.dp),
        ) {
            Text(
                "Work block",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                state.label,
                style = MaterialTheme.typography.displaySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            state.taskTitle?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            state.timeLeft?.let { TimeLeftArc(it) }
        }
    }
}

/**
 * The sun's path across the sky: a half-circle track, the part already used drawn behind the
 * sun, and the sun sitting where the block is now. The text under it says the same in words.
 */
@Composable
private fun TimeLeftArc(timeLeft: BlockTimeLeft) {
    val track = MaterialTheme.colorScheme.outlineVariant
    val used = MaterialTheme.colorScheme.primary
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(top = CurfewSpacing.Compact),
    ) {
        Canvas(Modifier.width(CurfewPaneRatios.BlockArcWidth).height(CurfewPaneRatios.BlockArcWidth / 2 + 12.dp)) {
            val stroke = 6.dp.toPx()
            val sun = stroke * 1.6f
            // Inset by the sun's radius so the sun stays whole at either end of its path.
            val radius = size.width / 2 - sun
            val center = Offset(size.width / 2, size.height - sun)
            val arcTopLeft = Offset(center.x - radius, center.y - radius)
            val arcSize = Size(radius * 2, radius * 2)
            drawArc(track, 180f, 180f, false, arcTopLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            val elapsed = 1f - timeLeft.fraction
            drawArc(
                used,
                180f,
                180f * elapsed,
                false,
                arcTopLeft,
                arcSize,
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
            val angle = PI * (1 + elapsed)
            drawCircle(
                SunriseSunColor,
                sun,
                Offset(center.x + radius * cos(angle).toFloat(), center.y + radius * sin(angle).toFloat()),
            )
        }
        Text(
            timeLeft.text,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
    }
}

/** The blocked-app line, the apps that still open, and the way back to work. */
@Composable
private fun BlockPanel(
    state: WorkBlockScreenState,
    actions: WorkBlockScreenActions,
    motion: SunriseMotion,
    modifier: Modifier,
    sideBySide: Boolean,
) {
    Box(modifier, contentAlignment = if (sideBySide) Alignment.Center else Alignment.BottomCenter) {
        Column(
            verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
            modifier =
                Modifier
                    .widthIn(max = CurfewPaneRatios.MaxBlockColumnWidth)
                    .fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(
                            if (sideBySide) {
                                WindowInsetsSides.Vertical + WindowInsetsSides.End
                            } else {
                                WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal
                            },
                        ),
                    ).padding(CurfewSpacing.SheetPadding)
                    .sunriseEntrance(motion, 8.dp),
        ) {
            val effects = curfewEffectsSpec<Float>()
            AnimatedContent(
                targetState = state.panelMode to state.exitWait,
                contentKey = { it.first },
                transitionSpec = { fadeIn(effects) togetherWith fadeOut(effects) },
                modifier = Modifier.fillMaxWidth().animateContentSize(curfewSpatialSpec()),
                label = "block_panel_mode",
            ) { (mode, wait) ->
                when (mode) {
                    BlockPanelMode.ASKING -> {
                        BlockExitQuestion(actions.onRequestExit, actions.onNeverMind)
                    }

                    BlockPanelMode.MAIN, BlockPanelMode.WAITING -> {
                        BlockPanelMain(state, actions, wait)
                    }
                }
            }
        }
    }
}

/**
 * The panel's usual content: the blocked-app line, the apps that still open, then either the
 * way back to work with "End this block", or the exit countdown when [wait] is set.
 */
@Composable
private fun BlockPanelMain(
    state: WorkBlockScreenState,
    actions: WorkBlockScreenActions,
    wait: BlockExitWait?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact)) {
        state.blockedLine?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
        if (state.allowedApps.isNotEmpty()) {
            Text(
                "Apps you can use",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            AllowedAppGrid(state.allowedApps, actions.onOpenApp)
        }
        // The panel's AnimatedContent keys MAIN and WAITING apart, so this swap is animated.
        if (wait != null) {
            BlockExitCountdown(wait, actions.onBackToWork, actions.onKeepBlock)
        } else {
            BlockBackToWork(actions)
        }
    }
}

/** "Back to work" with the small "End this block" under it. */
@Composable
private fun BlockBackToWork(actions: WorkBlockScreenActions) {
    Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact)) {
        Button(
            onClick = actions.onBackToWork,
            modifier = Modifier.fillMaxWidth().heightIn(min = CurfewPaneRatios.BlockPrimaryButtonHeight),
        ) { Text("Back to work") }
        TextButton(onClick = actions.onEndBlock, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("End this block", style = MaterialTheme.typography.labelMedium)
        }
    }
}

/**
 * Allowed apps as launcher icons, two rows at most. When more apps fit the block than the rows
 * hold, the last cell turns into "N more" and shows the rest in place.
 */
@Composable
private fun AllowedAppGrid(
    apps: List<AllowedAppEntry>,
    onOpenApp: (String) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = (maxWidth / CurfewPaneRatios.BlockAppCellWidth).toInt().coerceIn(3, 6)
        val limit = columns * 2
        val overflow = !expanded && apps.size > limit
        val shown = if (overflow) apps.take(limit - 1) else apps
        Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight)) {
            (shown.map<AllowedAppEntry, AllowedAppEntry?> { it } + if (overflow) listOf(null) else emptyList())
                .chunked(columns)
                .forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { app ->
                            Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                                if (app == null) {
                                    MoreAppsCell(apps.size - shown.size) { expanded = true }
                                } else {
                                    AppCell(app) { onOpenApp(app.packageName) }
                                }
                            }
                        }
                        repeat(columns - row.size) { Box(Modifier.weight(1f)) }
                    }
                }
        }
    }
}

@Composable
private fun AppCell(
    app: AllowedAppEntry,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tiny),
        modifier =
            Modifier
                .clip(RoundedCornerShape(CurfewSpacing.Compact))
                .clickable(onClick = onClick)
                .padding(CurfewSpacing.Tiny),
    ) {
        val iconModifier = Modifier.size(CurfewPaneRatios.BlockAppIconSize)
        app.icon?.let { Image(it, contentDescription = null, modifier = iconModifier) }
            ?: Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface, modifier = iconModifier) {
                Box(contentAlignment = Alignment.Center) {
                    Text(app.name.take(1).uppercase(), style = MaterialTheme.typography.titleMedium)
                }
            }
        Text(
            app.name,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MoreAppsCell(
    hidden: Int,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tiny),
        modifier =
            Modifier
                .clip(RoundedCornerShape(CurfewSpacing.Compact))
                .clickable(onClickLabel = "Show $hidden more apps", onClick = onClick)
                .padding(CurfewSpacing.Tiny),
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.size(CurfewPaneRatios.BlockAppIconSize),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text("+$hidden", style = MaterialTheme.typography.titleMedium)
            }
        }
        Text(
            "more",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
}
