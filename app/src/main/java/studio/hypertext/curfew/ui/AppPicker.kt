package studio.hypertext.curfew.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import studio.hypertext.curfew.R
import studio.hypertext.curfew.enforcement.AppSelection
import studio.hypertext.curfew.enforcement.PickableApp

/**
 * Picker titles. Each fits one line of a phone's top bar, as docs/DESIGN.md requires, and
 * `TopBarTitleFitInstrumentedTest` checks them.
 */
internal object AppPickerTitles {
    const val BEDTIME = "Bedtime apps"
    const val WORK = "Work apps"
    const val ALWAYS = "Always allowed"

    /** A block profile's picker, such as "Deep work apps". */
    fun forBlock(name: String): String = "$name apps"
}

/** The apps a picker lists, the week's usage for "Most used", and the apps every block leaves open. */
internal data class AppPickerSource(
    val apps: List<PickableApp>,
    val usageMinutes: Map<String, Long> = emptyMap(),
    val alwaysWorks: Set<String> = emptySet(),
)

/**
 * A card row that names an app choice in one line and opens the picker. Long lists stay one row
 * on the screen, however many apps the owner picks.
 */
@Composable
internal fun AppChoiceRow(
    title: String,
    summary: String,
    modifier: Modifier = Modifier,
    onRemove: (() -> Unit)? = null,
    onEdit: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().clickable(onClickLabel = "Edit $title", onClick = onEdit),
    ) {
        Column(Modifier.weight(1f).padding(vertical = CurfewSpacing.Tiny)) {
            SettingsRowTitle(text = title, maxLines = 1)
            Text(
                summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
            )
        }
        TextButton(onClick = onEdit) { Text("Edit") }
        onRemove?.let {
            IconButton(onClick = it) {
                Icon(painterResource(R.drawable.ic_delete_24), contentDescription = "Remove $title")
            }
        }
    }
}

/**
 * The one full-screen app picker. Search narrows the list, chosen apps stay pinned on top, the
 * week's most used apps come next, and the rest follow alphabetically. A category chip chooses a
 * whole category, including apps installed later. Apps every block leaves open are not listed,
 * and one line says why. Nothing is saved until Save, so closing never half-edits a list.
 */
@Composable
internal fun AppPicker(
    title: String,
    source: AppPickerSource,
    initial: Set<String>,
    onDismiss: () -> Unit,
    chosenHeading: String,
    showCategories: Boolean = true,
    onSave: (Set<String>) -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        AppPickerContent(title, source, initial, onDismiss, onSave, chosenHeading, showCategories)
    }
}

/** The picker's page, without the dialog window, so screenshot fixtures can render it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppPickerContent(
    title: String,
    source: AppPickerSource,
    initial: Set<String>,
    onDismiss: () -> Unit,
    onSave: (Set<String>) -> Unit,
    chosenHeading: String,
    showCategories: Boolean = true,
    initialQuery: String = "",
) {
    var selected by rememberSaveable { mutableStateOf(initial.toList()) }
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    val selection = selected.toSet()
    val sections =
        AppPickerModel.sections(source.apps, selection, source.usageMinutes, query, source.alwaysWorks)
    val alwaysOpen =
        if (query.isBlank()) {
            source.apps.filter { it.packageName in source.alwaysWorks }.sortedBy { it.name.lowercase() }
        } else {
            emptyList()
        }
    val categories =
        if (showCategories) {
            AppPickerModel.categoryOptions(source.apps, source.usageMinutes, source.alwaysWorks)
        } else {
            emptyList()
        }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(painterResource(R.drawable.ic_close_24), contentDescription = "Close without saving")
                        }
                    },
                    actions = {
                        TextButton(onClick = { onSave(selection) }) { Text("Save") }
                    },
                )
            },
        ) { padding ->
            LazyColumn(
                state = rememberLazyListState(),
                contentPadding = PaddingValues(bottom = CurfewSpacing.SheetPadding),
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .imePadding(),
            ) {
                item(key = "search") {
                    PickerSearchBar(
                        query = query,
                        onQueryChange = { query = it },
                        modifier =
                            Modifier.padding(horizontal = CurfewSpacing.SheetPadding, vertical = CurfewSpacing.Tight),
                    )
                }
                appGroup("$chosenHeading · ${sections.chosen.size}", sections.chosen, selection) {
                    selected = toggleApp(selection, it).toList()
                }
                if (categories.isNotEmpty() && query.isBlank()) {
                    groupHeading("Categories")
                    items(categories, key = { "category:${it.category.name}" }) { option ->
                        CategoryRow(option, chosen = option.category.token in selection) {
                            selected = AppPickerModel.toggle(selection, option.category.token).toList()
                        }
                    }
                }
                appGroup("Most used this week", sections.mostUsed, selection) {
                    selected = toggleApp(selection, it).toList()
                }
                appGroup(
                    if (sections.chosen.isEmpty() && sections.mostUsed.isEmpty()) "All apps" else "Everything else",
                    sections.rest,
                    selection,
                ) { selected = toggleApp(selection, it).toList() }
                alwaysOpenGroup(alwaysOpen)
                if (sections.chosen.isEmpty() && sections.mostUsed.isEmpty() && sections.rest.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            if (query.isBlank()) "No apps to show." else "No apps match “${query.trim()}”.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(CurfewSpacing.SheetPadding),
                        )
                    }
                }
            }
        }
    }
}

// An app chosen through its category stays chosen while the category is, so unticking it would
// do nothing; tapping it instead removes the category and keeps the category's other apps
// unticked, which is what the owner sees happen.
private fun toggleApp(
    selection: Set<String>,
    app: PickableApp,
): Set<String> {
    val category = app.category
    return if (app.packageName !in selection && category != null && category.token in selection) {
        selection - category.token
    } else {
        AppPickerModel.toggle(selection, app.packageName)
    }
}

/** A filled pill search field, the same tonal surface as the app's top-bar buttons. */
@Composable
private fun PickerSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    TextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text("Search apps") },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search_24), contentDescription = null) },
        trailingIcon =
            if (query.isNotEmpty()) {
                {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(painterResource(R.drawable.ic_close_24), contentDescription = "Clear search")
                    }
                }
            } else {
                null
            },
        singleLine = true,
        shape = CircleShape,
        textStyle = MaterialTheme.typography.bodyLarge,
        colors =
            TextFieldDefaults.colors(
                focusedContainerColor = scheme.surfaceContainerHigh,
                unfocusedContainerColor = scheme.surfaceContainerHigh,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
            ),
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = CurfewPaneRatios.PickerSearchHeight),
    )
}

/**
 * One whole category: the icons of the apps it covers on this phone, its name, and those apps'
 * names, so "Streaming" means YouTube and Netflix rather than an Android category constant.
 */
@Composable
private fun CategoryRow(
    option: CategoryOption,
    chosen: Boolean,
    onToggle: () -> Unit,
) {
    PickerRow(checked = chosen, onToggle = onToggle) {
        StackedAppIcons(option.members.take(AppPickerModel.MEMBER_NAMES))
        Column(Modifier.weight(1f)) {
            SettingsRowTitle(text = if (chosen) option.category.wholeLabel else option.category.label, maxLines = 1)
            Text(
                AppPickerModel.memberLine(option.members),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// The dashed "+" after a category's apps stands for the apps installed later, which the
// category also covers. Its meaning lives in its description and long-press tooltip.
@Composable
private fun StackedAppIcons(apps: List<PickableApp>) {
    val ring = MaterialTheme.colorScheme.surface
    Box(Modifier.width(CurfewPaneRatios.PickerStackWidth)) {
        apps.forEachIndexed { index, app ->
            AppIcon(
                app.packageName,
                app.name,
                size = CurfewPaneRatios.PickerStackIconSize,
                modifier =
                    Modifier
                        .offset(x = CurfewPaneRatios.PickerStackStep * index)
                        .border(CurfewPaneRatios.PickerStackRing, ring, CircleShape),
            )
        }
        FutureAppsSlot(Modifier.offset(x = CurfewPaneRatios.PickerStackStep * apps.size))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FutureAppsSlot(modifier: Modifier = Modifier) {
    val meaning = "Also covers apps you install later in this category"
    val outline = MaterialTheme.colorScheme.outline
    val fill = MaterialTheme.colorScheme.surface
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(meaning) } },
        state = rememberTooltipState(),
        modifier = modifier,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(CurfewPaneRatios.PickerStackIconSize)
                    .semantics { contentDescription = meaning }
                    .drawBehind {
                        val stroke = CurfewPaneRatios.PickerStackRing.toPx()
                        drawCircle(fill)
                        drawCircle(
                            outline,
                            radius = size.minDimension / 2 - stroke / 2,
                            style =
                                Stroke(
                                    width = stroke,
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(stroke * 2, stroke * 1.5f)),
                                ),
                        )
                    },
        ) {
            Icon(
                painterResource(R.drawable.ic_add_24),
                contentDescription = null,
                tint = outline,
                modifier = Modifier.size(CurfewPaneRatios.PickerFutureIconSize),
            )
        }
    }
}

/**
 * The apps every block leaves open, shown rather than described: each with its icon and a lock
 * where a checkbox would be, so the owner sees they cannot be blocked.
 */
private fun LazyListScope.alwaysOpenGroup(apps: List<PickableApp>) {
    if (apps.isEmpty()) return
    groupHeading("Always open")
    items(apps, key = { "always:${it.packageName}" }) { app ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = CurfewPaneRatios.PickerRowHeight)
                    .padding(horizontal = CurfewSpacing.SheetPadding)
                    .semantics(mergeDescendants = true) { stateDescription = "Always open" },
        ) {
            AppIcon(app.packageName, app.name, size = CurfewPaneRatios.PickerAppIconSize)
            SettingsRowTitle(text = app.name, maxLines = 1, modifier = Modifier.weight(1f))
            Box(Modifier.widthIn(min = 48.dp), contentAlignment = Alignment.Center) {
                Icon(
                    painterResource(R.drawable.ic_lock_rounded),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PickerRow(
    checked: Boolean,
    onToggle: () -> Unit,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = CurfewPaneRatios.PickerRowHeight)
                .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle() })
                .padding(horizontal = CurfewSpacing.SheetPadding),
    ) {
        content()
        Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.widthIn(min = 48.dp))
    }
}

/** A short tonal label, such as "Streaming" on an app its category covers. */
@Composable
private fun CategoryTag(text: String) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier =
                Modifier
                    .padding(horizontal = CurfewSpacing.Tight, vertical = CurfewPaneRatios.PickerTagVerticalPadding),
        )
    }
}

private fun LazyListScope.groupHeading(heading: String) {
    item(key = "heading:$heading") {
        Text(
            heading,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier =
                Modifier
                    .padding(horizontal = CurfewSpacing.SheetPadding)
                    .padding(top = CurfewSpacing.Compact, bottom = CurfewSpacing.Tiny)
                    .sectionHeading(),
        )
    }
}

private fun LazyListScope.appGroup(
    heading: String,
    apps: List<PickableApp>,
    selection: Set<String>,
    onToggle: (PickableApp) -> Unit,
) {
    if (apps.isEmpty()) return
    groupHeading(heading)
    items(apps, key = { "${heading.substringBefore(" ·")}:${it.packageName}" }) { app ->
        val checked = AppSelection.matches(selection, app.packageName, app.category)
        PickerRow(checked = checked, onToggle = { onToggle(app) }) {
            AppIcon(app.packageName, app.name, size = CurfewPaneRatios.PickerAppIconSize)
            Row(
                Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
            ) {
                SettingsRowTitle(text = app.name, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                val category = app.category
                if (category != null && app.packageName !in selection && checked) CategoryTag(category.label)
            }
        }
    }
}
