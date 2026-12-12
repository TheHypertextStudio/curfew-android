package studio.hypertext.curfew.ui.checkpoints

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import studio.hypertext.curfew.R
import studio.hypertext.curfew.ui.CurfewControls
import studio.hypertext.curfew.ui.CurfewPredictiveBack
import studio.hypertext.curfew.ui.CurfewRadii
import studio.hypertext.curfew.ui.CurfewSpacing
import studio.hypertext.curfew.ui.LocalCurfewHasNavigationRail
import studio.hypertext.curfew.ui.curfewEffectsSpec
import studio.hypertext.curfew.ui.predictiveBackSurface
import studio.hypertext.curfew.ui.sectionHeading

/** Height of the inline search pill when search is open inside [HistoryTopBar]. */
private val SearchBarMinHeight = 44.dp

/**
 * Material 3 top app bar for History with an expandable pill search field and uniform circular
 * Search and More options actions (Export answers and Clear history live in the overflow menu).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HistoryTopBar(
    searchOpen: Boolean,
    query: String,
    hasHistory: Boolean,
    searchBackProgress: Float,
    searchBackEdge: Int,
    onBack: () -> Unit,
    onOpenSearch: () -> Unit,
    onQueryChange: (String) -> Unit,
    onExport: () -> Unit,
    onRequestClear: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val hasRail = LocalCurfewHasNavigationRail.current
    val effectsFloat = curfewEffectsSpec<Float>()
    val neutralShapes =
        IconButtonDefaults.shapes(shape = CircleShape, pressedShape = RoundedCornerShape(CurfewRadii.TopBarPressed))
    val neutralColors =
        IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = scheme.surfaceContainerHigh,
            contentColor = scheme.onSurface,
        )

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
        navigationIcon = {
            FilledTonalIconButton(
                onClick = onBack,
                shapes = neutralShapes,
                colors = neutralColors,
                modifier = if (hasRail) Modifier else Modifier.padding(start = CurfewSpacing.Compact),
            ) {
                Icon(painterResource(R.drawable.ic_arrow_back_rounded), stringResource(R.string.nav_back))
            }
        },
        title = {
            AnimatedContent(
                targetState = searchOpen,
                transitionSpec = { fadeIn(effectsFloat) togetherWith fadeOut(effectsFloat) },
                label = "history_search_title",
            ) { isSearching ->
                HistorySearchTitle(isSearching, query, searchBackProgress, searchBackEdge, onQueryChange)
            }
        },
        actions = {
            AnimatedContent(
                targetState = searchOpen,
                transitionSpec = { fadeIn(effectsFloat) togetherWith fadeOut(effectsFloat) },
                label = "history_search_actions",
            ) { isSearching ->
                HistoryTopBarActions(
                    isSearching = isSearching,
                    query = query,
                    hasHistory = hasHistory,
                    shapes = neutralShapes,
                    colors = neutralColors,
                    onOpenSearch = onOpenSearch,
                    onClearQuery = { onQueryChange("") },
                    onExport = onExport,
                    onRequestClear = onRequestClear,
                )
            }
        },
    )
}

/** Title slot switching cleanly between heading text and an auto-focused predictive-back search pill. */
@Composable
private fun HistorySearchTitle(
    isSearching: Boolean,
    query: String,
    searchBackProgress: Float,
    searchBackEdge: Int,
    onQueryChange: (String) -> Unit,
) {
    if (isSearching) {
        val focusRequester = remember { FocusRequester() }
        LaunchedEffect(Unit) { focusRequester.requestFocus() }
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(end = CurfewSpacing.Tight)
                    .heightIn(min = SearchBarMinHeight)
                    .predictiveBackSurface(searchBackProgress, searchBackEdge, CurfewPredictiveBack.SearchDragShift),
        ) {
            TextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                placeholder = {
                    Text(
                        stringResource(R.string.checkpoint_history_search_placeholder),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                colors =
                    TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
            )
        }
    } else {
        Text(
            text = stringResource(R.string.checkpoint_history_title),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.sectionHeading(),
        )
    }
}

/** Uniform circular Search and More options overflow menu for History actions. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HistoryTopBarActions(
    isSearching: Boolean,
    query: String,
    hasHistory: Boolean,
    shapes: androidx.compose.material3.IconButtonShapes,
    colors: androidx.compose.material3.IconButtonColors,
    onOpenSearch: () -> Unit,
    onClearQuery: () -> Unit,
    onExport: () -> Unit,
    onRequestClear: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val effectsFloat = curfewEffectsSpec<Float>()
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.ActionCluster),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(end = CurfewSpacing.Compact),
    ) {
        if (isSearching) {
            AnimatedVisibility(
                visible = query.isNotEmpty(),
                enter =
                    scaleIn(effectsFloat, initialScale = CurfewPredictiveBack.TOOLBAR_ACTION_ENTER_SCALE) +
                        fadeIn(effectsFloat),
                exit =
                    scaleOut(effectsFloat, targetScale = CurfewPredictiveBack.TOOLBAR_ACTION_ENTER_SCALE) +
                        fadeOut(effectsFloat),
            ) {
                FilledTonalIconButton(onClick = onClearQuery, shapes = shapes, colors = colors) {
                    Icon(
                        painterResource(R.drawable.ic_close_24),
                        contentDescription = stringResource(R.string.checkpoint_history_clear_search),
                    )
                }
            }
        } else {
            FilledTonalIconButton(onClick = onOpenSearch, shapes = shapes, colors = colors) {
                Icon(
                    painterResource(R.drawable.ic_search_24),
                    contentDescription = stringResource(R.string.checkpoint_history_search_placeholder),
                )
            }
            if (hasHistory) {
                Box {
                    FilledTonalIconButton(onClick = { menuOpen = true }, shapes = shapes, colors = colors) {
                        Icon(
                            painterResource(R.drawable.ic_more_vert_24),
                            contentDescription = stringResource(R.string.checkpoint_history_more_actions_cd),
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.checkpoint_action_export_cd)) },
                            leadingIcon = {
                                Icon(
                                    painterResource(R.drawable.ic_share_24),
                                    contentDescription = null,
                                    modifier = Modifier.size(CurfewControls.SmallIconSize),
                                )
                            },
                            onClick = {
                                menuOpen = false
                                onExport()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.checkpoint_action_clear_cd), color = scheme.error) },
                            leadingIcon = {
                                Icon(
                                    painterResource(R.drawable.ic_delete_24),
                                    contentDescription = null,
                                    tint = scheme.error,
                                    modifier = Modifier.size(CurfewControls.SmallIconSize),
                                )
                            },
                            onClick = {
                                menuOpen = false
                                onRequestClear()
                            },
                        )
                    }
                }
            }
        }
    }
}
