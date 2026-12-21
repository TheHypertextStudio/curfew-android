package studio.hypertext.curfew.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.Posture
import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.HingePolicy
import androidx.compose.material3.adaptive.layout.PaneAdaptedValue
import androidx.compose.material3.adaptive.layout.SupportingPaneScaffold
import androidx.compose.material3.adaptive.layout.ThreePaneScaffoldValue
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studio.hypertext.curfew.R

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
internal fun CurfewWelcomeScreen(
    onContinue: () -> Unit,
    motionEnabled: Boolean = rememberMotionEnabled(),
    posture: Posture? = null,
    onSignIn: (() -> Unit)? = null,
) {
    val adaptiveInfo = currentWindowAdaptiveInfoV2()
    val actualPosture = posture ?: adaptiveInfo.windowPosture
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val brandMotion = rememberSunriseMotion(motionEnabled, 0)
    val copyMotion = rememberSunriseMotion(motionEnabled, 45)
    val sunMotion = rememberSunriseMotion(motionEnabled, 80)
    val actionMotion = rememberSunriseMotion(motionEnabled, 120)
    var windowOrigin by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { windowOrigin = it.positionInWindow() }) {
        val horizontalHinge =
            actualPosture.hingeList.firstOrNull { !it.isVertical && (it.isSeparating || it.isOccluding) }
        val paired =
            (maxWidth > maxHeight && maxWidth / density.fontScale.coerceAtLeast(1f) >= 600.dp) ||
                actualPosture.hingeList.any { it.isVertical && (it.isSeparating || it.isOccluding) }
        if (paired || horizontalHinge != null) {
            SunriseLandscape(sunMotion, Modifier.matchParentSize(), ambient = true)
            if (horizontalHinge != null) {
                val heightPx = with(density) { maxHeight.toPx() }
                val above = (horizontalHinge.bounds.top - windowOrigin.y).coerceIn(0f, heightPx)
                val below = (horizontalHinge.bounds.bottom - windowOrigin.y).coerceIn(above, heightPx)
                // Material's horizontal pane scaffold avoids book hinges; tabletop needs its actual vertical regions.
                Column(Modifier.fillMaxSize()) {
                    WelcomeIntroduction(
                        brandMotion,
                        copyMotion,
                        Modifier.fillMaxWidth().height(with(density) { above.toDp() }),
                        centered = true,
                    )
                    Spacer(Modifier.height(with(density) { (below - above).toDp() }))
                    WelcomeActions(
                        onContinue,
                        onSignIn,
                        copyMotion,
                        actionMotion,
                        Modifier.fillMaxWidth().weight(1f),
                        centered = true,
                    )
                }
            } else {
                val directive =
                    calculatePaneScaffoldDirective(
                        WindowAdaptiveInfo(adaptiveInfo.windowSizeClass, actualPosture),
                        HingePolicy.AlwaysAvoid,
                    ).copy(
                        maxHorizontalPartitions = 2,
                        horizontalPartitionSpacerSize = 24.dp,
                        defaultPanePreferredWidth =
                            (maxWidth - 24.dp) / 2,
                    )
                SupportingPaneScaffold(
                    directive = directive,
                    value =
                        ThreePaneScaffoldValue(
                            PaneAdaptedValue.Expanded,
                            PaneAdaptedValue.Expanded,
                            PaneAdaptedValue.Hidden,
                        ),
                    mainPane = {
                        AnimatedPane {
                            WelcomeIntroduction(brandMotion, copyMotion, Modifier.fillMaxSize(), centered = true)
                        }
                    },
                    supportingPane = {
                        AnimatedPane {
                            WelcomeActions(
                                onContinue,
                                onSignIn,
                                copyMotion,
                                actionMotion,
                                Modifier.fillMaxSize(),
                                centered = true,
                            )
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else {
            val compositionHeight = minOf(maxHeight, 880.dp)
            val landscapeHeight = if (density.fontScale >= 1.5f) 64.dp else (maxHeight * .28f).coerceIn(112.dp, 256.dp)
            Column(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        drawRect(
                            colors.secondaryContainer,
                            Offset(0f, size.height / 2),
                            Size(
                                size.width,
                                size.height / 2,
                            ),
                        )
                    }.verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight),
                verticalArrangement = Arrangement.Center,
            ) {
                Layout(
                    modifier = Modifier.fillMaxWidth().background(colors.surface),
                    content = {
                        WelcomeIntroduction(brandMotion, copyMotion, Modifier.fillMaxWidth())
                        Column {
                            SunriseLandscape(sunMotion, Modifier.fillMaxWidth().height(landscapeHeight))
                            WelcomeActions(
                                onContinue,
                                onSignIn,
                                copyMotion,
                                actionMotion,
                                Modifier.fillMaxWidth().background(colors.secondaryContainer),
                            )
                        }
                    },
                ) { children, constraints ->
                    // Measure the commitment first so enlarged text determines how much room remains.
                    val commitment = children[1].measure(constraints.copy(minHeight = 0))
                    val introduction =
                        children[0].measure(
                            constraints.copy(
                                minHeight = (compositionHeight.roundToPx() - commitment.height).coerceAtLeast(0),
                            ),
                        )
                    layout(constraints.maxWidth, introduction.height + commitment.height) {
                        introduction.placeRelative(0, 0)
                        commitment.placeRelative(0, introduction.height)
                    }
                }
            }
        }
    }
}

@Composable
private fun WelcomeIntroduction(
    brandMotion: SunriseMotion,
    copyMotion: SunriseMotion,
    modifier: Modifier,
    centered: Boolean = false,
) {
    BoxWithConstraints(
        modifier
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(
                    if (centered) {
                        WindowInsetsSides.Horizontal + WindowInsetsSides.Vertical
                    } else {
                        WindowInsetsSides.Top +
                            WindowInsetsSides.Horizontal
                    },
                ),
            ).testTag("welcome-introduction")
            .semantics { isTraversalGroup = true },
        contentAlignment = Alignment.Center,
    ) {
        val fontScale = LocalDensity.current.fontScale
        val gutter = if (maxWidth < 360.dp) 24.dp else 32.dp
        val readableWidth = (maxWidth - gutter * 2) / fontScale
        val titleStyle =
            when {
                readableWidth < 200.dp -> MaterialTheme.typography.headlineMedium
                readableWidth < 260.dp -> MaterialTheme.typography.headlineLarge
                readableWidth < 280.dp -> MaterialTheme.typography.displaySmall
                else -> MaterialTheme.typography.displaySmall.copy(fontSize = 40.sp, lineHeight = 44.sp)
            }
        val brandGrowth =
            if (centered) {
                minOf(
                    ((readableWidth - 216.dp) / 200.dp).coerceIn(0f, 1f),
                    ((maxHeight - 320.dp) / 240.dp).coerceIn(0f, 1f),
                )
            } else {
                0f
            }
        val height = if (centered) maxHeight else 0.dp
        val scroll = if (centered) Modifier.verticalScroll(rememberScrollState()) else Modifier
        Column(
            Modifier
                .widthIn(
                    max = 584.dp,
                ).fillMaxWidth()
                .then(scroll)
                .heightIn(min = height)
                .padding(horizontal = gutter, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(32.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                Modifier.sunriseEntrance(brandMotion, 6.dp),
                horizontalArrangement = Arrangement.spacedBy((10 + 4 * brandGrowth).dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (readableWidth >=
                    160.dp
                ) {
                    CurfewHorizonMark(Modifier.size((28 + 24 * brandGrowth).dp, (24 + 20 * brandGrowth).dp))
                }
                Text(
                    "Curfew",
                    style =
                        MaterialTheme.typography.headlineSmall.copy(
                            fontSize = (24 + 20 * brandGrowth).sp,
                            lineHeight =
                                (
                                    32 +
                                        20 * brandGrowth
                                ).sp,
                        ),
                )
            }
            Column(
                Modifier.sunriseEntrance(copyMotion, 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "Your nights.\nYour mornings.",
                    style = titleStyle,
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .semantics {
                                heading()
                            },
                )
            }
        }
    }
}

@Composable
private fun WelcomeActions(
    onContinue: () -> Unit,
    onSignIn: (() -> Unit)?,
    copyMotion: SunriseMotion,
    motion: SunriseMotion,
    modifier: Modifier,
    centered: Boolean = false,
) {
    BoxWithConstraints(
        modifier
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(
                    if (centered) {
                        WindowInsetsSides.Horizontal + WindowInsetsSides.Vertical
                    } else {
                        WindowInsetsSides.Bottom +
                            WindowInsetsSides.Horizontal
                    },
                ),
            ).testTag("welcome-actions")
            .semantics { isTraversalGroup = true },
        contentAlignment = Alignment.Center,
    ) {
        val gutter = if (maxWidth < 360.dp) 24.dp else 32.dp
        val height = if (centered) maxHeight else 0.dp
        val scroll = if (centered) Modifier.verticalScroll(rememberScrollState()) else Modifier
        Column(
            Modifier
                .widthIn(
                    max = if (centered) 424.dp else 584.dp,
                ).fillMaxWidth()
                .then(scroll)
                .heightIn(min = height)
                .navigationBarsPadding()
                .padding(horizontal = gutter, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        ) {
            Text(
                "Wind down on time. Wake up when you planned.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp).sunriseEntrance(copyMotion, 16.dp),
            )
            Button(
                onClick = onContinue,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).sunriseEntrance(motion, 8.dp),
            ) { Text("Get started") }
            if (onSignIn != null) {
                TextButton(
                    onClick = onSignIn,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).sunriseEntrance(motion, 8.dp),
                ) { Text(stringResource(R.string.account_sign_in_cta)) }
            }
        }
    }
}
