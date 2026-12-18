package studio.hypertext.curfew.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import studio.hypertext.curfew.R
import studio.hypertext.curfew.enforcement.AppCategory
import studio.hypertext.curfew.enforcement.AppSelection
import studio.hypertext.curfew.enforcement.PickableApp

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
    showCategories: Boolean = true,
    onSave: (Set<String>) -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        AppPickerContent(title, source, initial, onDismiss, onSave, showCategories)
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
    showCategories: Boolean = true,
    initialQuery: String = "",
) {
    var selected by rememberSaveable { mutableStateOf(initial.toList()) }
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    val selection = selected.toSet()
    val sections =
        AppPickerModel.sections(source.apps, selection, source.usageMinutes, query, source.alwaysWorks)
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(title) },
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
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("Search apps") },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_search_24), contentDescription = null) },
                        singleLine = true,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = CurfewSpacing.SheetPadding),
                    )
                }
                if (showCategories) {
                    item(key = "categories") {
                        CategoryChips(selection) { category ->
                            selected = AppPickerModel.toggle(selection, category.token).toList()
                        }
                    }
                }
                if (source.alwaysWorks.isNotEmpty()) {
                    item(key = "always") {
                        Text(
                            "Calls, messages, maps, your keyboard and Settings always work, so they aren’t listed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier =
                                Modifier
                                    .padding(horizontal = CurfewSpacing.SheetPadding, vertical = CurfewSpacing.Tight),
                        )
                    }
                }
                appGroup("Chosen", sections.chosen, selection) { selected = toggleApp(selection, it).toList() }
                appGroup("Most used this week", sections.mostUsed, selection) {
                    selected = toggleApp(selection, it).toList()
                }
                appGroup(
                    if (sections.chosen.isEmpty() && sections.mostUsed.isEmpty()) "Apps" else "All apps",
                    sections.rest,
                    selection,
                ) { selected = toggleApp(selection, it).toList() }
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

@Composable
private fun CategoryChips(
    selection: Set<String>,
    onToggle: (AppCategory) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
        modifier =
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = CurfewSpacing.SheetPadding, vertical = CurfewSpacing.Tight),
    ) {
        AppCategory.entries.forEach { category ->
            val chosen = category.token in selection
            FilterChip(
                selected = chosen,
                onClick = { onToggle(category) },
                label = { Text(if (chosen) category.wholeLabel else category.chipLabel) },
                leadingIcon =
                    if (chosen) {
                        {
                            Icon(
                                painterResource(R.drawable.ic_check_rounded),
                                contentDescription = null,
                                modifier = Modifier.padding(0.dp),
                            )
                        }
                    } else {
                        null
                    },
                colors = FilterChipDefaults.filterChipColors(),
            )
        }
    }
}

private fun LazyListScope.appGroup(
    heading: String,
    apps: List<PickableApp>,
    selection: Set<String>,
    onToggle: (PickableApp) -> Unit,
) {
    if (apps.isEmpty()) return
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
    items(apps, key = { "$heading:${it.packageName}" }) { app ->
        val checked = AppSelection.matches(selection, app.packageName, app.category)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle(app) })
                    .padding(horizontal = CurfewSpacing.SheetPadding),
        ) {
            AppIcon(app.packageName, app.name, size = 36.dp)
            Column(Modifier.weight(1f)) {
                SettingsRowTitle(text = app.name, maxLines = 1)
                val viaCategory = app.packageName !in selection && checked
                if (viaCategory) {
                    Text(
                        app.category?.wholeLabel.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.widthIn(min = 48.dp))
        }
    }
}
