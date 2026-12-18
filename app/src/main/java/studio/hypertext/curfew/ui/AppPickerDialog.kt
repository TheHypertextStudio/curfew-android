package studio.hypertext.curfew.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import studio.hypertext.curfew.enforcement.PickableApp

/**
 * Lets the owner choose apps for an allow list from the launchable apps Android lets Curfew see.
 * The selection is local until the owner saves, so cancelling never half-edits a profile.
 */
@Composable
internal fun AppPickerDialog(
    title: String,
    apps: List<PickableApp>,
    initial: Set<String>,
    onDismiss: () -> Unit,
    onSave: (Set<String>) -> Unit,
) {
    var selected by rememberSaveable { mutableStateOf(initial.toList()) }
    var query by rememberSaveable { mutableStateOf("") }
    val visible = apps.filter { query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Search apps") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(Modifier.heightIn(max = CurfewPaneRatios.AppPickerListMaxHeight)) {
                    items(visible, key = { it.packageName }) { app ->
                        val checked = app.packageName in selected
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selected =
                                            if (checked) selected - app.packageName else selected + app.packageName
                                    }.padding(vertical = CurfewSpacing.Tiny),
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null)
                            AppIcon(app.packageName, app.name, modifier = Modifier.padding(start = CurfewSpacing.Tight))
                            SettingsRowTitle(
                                text = app.name,
                                maxLines = 1,
                                modifier = Modifier.padding(start = CurfewSpacing.Tight),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(selected.toSet()) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
