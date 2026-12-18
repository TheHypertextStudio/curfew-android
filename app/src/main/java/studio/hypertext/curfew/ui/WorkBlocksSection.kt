package studio.hypertext.curfew.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.res.painterResource
import studio.hypertext.curfew.R
import studio.hypertext.curfew.enforcement.ProtectionAvailability
import studio.hypertext.curfew.enforcement.WeeklyWorkWindow
import studio.hypertext.curfew.enforcement.WorkBlockPlatformState
import studio.hypertext.curfew.enforcement.WorkBlocksUiState
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/** Every edit the work-block settings can make; the route binds these to the view model. */
internal data class WorkBlocksActions(
    val onSaveWindow: (WeeklyWorkWindow) -> Unit,
    val onRemoveWindow: (String) -> Unit,
    val onSetDefaultApps: (Set<String>) -> Unit,
    val onSetAlwaysAllowed: (Set<String>) -> Unit,
    val onSaveProfile: (String, Set<String>) -> Unit,
    val onRemoveProfile: (String) -> Unit,
    val onChooseCalendar: (Long?) -> Unit,
    val onRequestCalendarAccess: () -> Unit,
    val onConnectDocket: () -> Unit,
    val onDisconnectDocket: () -> Unit,
)

/** Which picker or editor dialog is open. Saved so rotation keeps the owner's place. */
private sealed interface WorkBlockDialog {
    data object Window : WorkBlockDialog

    data object DefaultApps : WorkBlockDialog

    data object AlwaysAllowed : WorkBlockDialog

    data class Profile(
        val name: String,
    ) : WorkBlockDialog
}

/**
 * The work-block settings: when blocks start (schedule, calendar, Docket) and which apps each
 * block allows. It sits under the protection screen's session card.
 */
@Composable
internal fun ColumnScope.WorkBlocksSection(
    state: WorkBlocksUiState,
    actions: WorkBlocksActions,
    availability: ProtectionAvailability = ProtectionAvailability.READY,
) {
    var dialog by rememberSaveable(stateSaver = workBlockDialogSaver) { mutableStateOf<WorkBlockDialog?>(null) }
    WorkBlockCard(
        R.drawable.ic_event_upcoming_rounded,
        "When work blocks start",
        "Curfew starts a block on its own from any of these. Overlapping blocks merge.",
    ) {
        UnavailableLine(availability)
        ScheduleRows(state, actions, onAdd = { dialog = WorkBlockDialog.Window })
        CalendarRows(state, actions)
        DocketRows(state, actions)
    }
    WorkBlockCard(
        R.drawable.ic_apps_rounded,
        "Allowed during work blocks",
        "Everything else goes Home. Calls, messages, maps, your alarm clock, authenticators, Settings and your keyboard always work.",
    ) {
        val apps = state.platform.apps
        AppChoiceRow("Work apps", AppPickerModel.summary("Allowing", state.settings.defaultPackages, apps)) {
            dialog = WorkBlockDialog.DefaultApps
        }
        state.settings.profiles.forEach { profile ->
            AppChoiceRow(
                title = profile.name,
                summary = AppPickerModel.summary("Allowing", profile.packages, apps),
                onRemove = { actions.onRemoveProfile(profile.name) },
                onEdit = { dialog = WorkBlockDialog.Profile(profile.name) },
            )
        }
        NewProfileRow { name -> dialog = WorkBlockDialog.Profile(name) }
        AppChoiceRow(
            "Always allowed",
            AppPickerModel.summary("Allowing", state.settings.alwaysAllowedPackages, apps),
        ) { dialog = WorkBlockDialog.AlwaysAllowed }
    }
    WorkBlockDialogs(dialog, state, actions) { dialog = null }
}

@Composable
private fun WorkBlockDialogs(
    dialog: WorkBlockDialog?,
    state: WorkBlocksUiState,
    actions: WorkBlocksActions,
    close: () -> Unit,
) {
    val source = state.platform.pickerSource(state.settings.alwaysAllowedPackages)
    when (dialog) {
        null -> {
            Unit
        }

        WorkBlockDialog.Window -> {
            WorkBlockWindowDialog(state.settings.profiles.map { it.name }, close) {
                actions.onSaveWindow(it)
                close()
            }
        }

        WorkBlockDialog.DefaultApps -> {
            AppPicker(AppPickerTitles.WORK, source, state.settings.defaultPackages, close, chosenHeading = "Allowed") {
                actions.onSetDefaultApps(it)
                close()
            }
        }

        WorkBlockDialog.AlwaysAllowed -> {
            AppPicker(
                AppPickerTitles.ALWAYS,
                state.platform.pickerSource(),
                state.settings.alwaysAllowedPackages,
                close,
                chosenHeading = "Allowed",
                showCategories = false,
            ) {
                actions.onSetAlwaysAllowed(it)
                close()
            }
        }

        is WorkBlockDialog.Profile -> {
            val existing =
                state.settings.profiles
                    .firstOrNull { it.name == dialog.name }
                    ?.packages
                    .orEmpty()
            AppPicker(AppPickerTitles.forBlock(dialog.name), source, existing, close, chosenHeading = "Allowed") {
                actions.onSaveProfile(dialog.name, it)
                close()
            }
        }
    }
}

/** Says, inside the sources card, that none of these will start a block while protection is refused. */
@Composable
private fun UnavailableLine(availability: ProtectionAvailability) {
    AnimatedVisibility(visible = !availability.canBlock && availability != ProtectionAvailability.NEEDS_ACCESS) {
        Text(
            "Android won’t let Curfew block apps yet. None of these will start a block until you turn on " +
                "slower mode above.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun ScheduleRows(
    state: WorkBlocksUiState,
    actions: WorkBlocksActions,
    onAdd: () -> Unit,
) {
    SubHeading("Weekly schedule")
    state.settings.schedule.sortedBy { it.startMinute }.forEach { window ->
        ListRow(
            title = "${dayLabel(window.days)} · ${minuteLabel(window.startMinute)}–${minuteLabel(window.endMinute)}",
            detail = window.profileName ?: "Work apps",
            onRemove = { actions.onRemoveWindow(window.id) },
        )
    }
    TextButton(onClick = onAdd) { Text("Add a work window") }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CalendarRows(
    state: WorkBlocksUiState,
    actions: WorkBlocksActions,
) {
    SubHeading("Calendar")
    if (!state.platform.calendarPermission) {
        BodyText("Every timed event on one calendar becomes a block. An event named after a profile uses its apps.")
        OutlinedButton(onClick = actions.onRequestCalendarAccess) {
            ButtonLeadingIcon(R.drawable.ic_calendar_month_24)
            Text("Allow calendar access")
        }
        return
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tiny)) {
        FilterChip(
            selected = state.settings.calendarId == null,
            onClick = { actions.onChooseCalendar(null) },
            label = { Text("Off") },
        )
        state.platform.calendars.forEach { calendar ->
            FilterChip(
                selected = state.settings.calendarId == calendar.id,
                onClick = { actions.onChooseCalendar(calendar.id) },
                label = { Text(calendar.name.ifBlank { calendar.account }) },
            )
        }
    }
}

@Composable
private fun DocketRows(
    state: WorkBlocksUiState,
    actions: WorkBlocksActions,
) {
    SubHeading("Docket")
    val connected = state.platform.docketConnected
    BodyText(
        if (connected) {
            "Connected. While a Docket timer runs, a block holds until you finish or pause the task."
        } else {
            "Connect Docket so a running task starts a block and finishing it ends the block."
        },
    )
    state.platform.docketMessage?.let {
        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
    }
    if (connected) {
        OutlinedButton(onClick = actions.onDisconnectDocket) { Text("Disconnect Docket") }
    } else {
        Button(onClick = actions.onConnectDocket) {
            ButtonLeadingIcon(R.drawable.ic_link_rounded)
            Text("Connect Docket")
        }
    }
}

@Composable
private fun NewProfileRow(onCreate: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("New profile, e.g. Writing") },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = {
            onCreate(name.trim())
            name = ""
        }, enabled = name.isNotBlank()) { Text("Add") }
    }
}

@Composable
private fun WorkBlockCard(
    @DrawableRes icon: Int,
    title: String,
    body: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(
            verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(CurfewSpacing.SheetPadding),
        ) {
            SettingsCardHeading(text = title, icon = icon)
            BodyText(body)
            content()
        }
    }
}

@Composable
private fun ListRow(
    title: String,
    detail: String,
    onRemove: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            SettingsRowTitle(text = title, maxLines = 1)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        onClick?.let { TextButton(onClick = it) { Text("Edit") } }
        onRemove?.let {
            IconButton(onClick = it) {
                Icon(painterResource(R.drawable.ic_delete_24), contentDescription = "Remove $title")
            }
        }
    }
}

@Composable
private fun SubHeading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = CurfewSpacing.Tight),
    )
}

@Composable
private fun BodyText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Names a day set compactly: "Weekdays", "Every day", or short day names. */
private fun dayLabel(days: Set<Int>): String =
    when (days) {
        (1..5).toSet() -> {
            "Weekdays"
        }

        (1..7).toSet() -> {
            "Every day"
        }

        else -> {
            days.sorted().joinToString(" ") {
                DayOfWeek.of(it).getDisplayName(TextStyle.SHORT, Locale.getDefault())
            }
        }
    }

/** Saves the open dialog as a short string so it survives configuration changes. */
private val workBlockDialogSaver =
    androidx.compose.runtime.saveable.Saver<WorkBlockDialog?, String>(
        save = {
            when (it) {
                null -> ""
                WorkBlockDialog.Window -> "window"
                WorkBlockDialog.DefaultApps -> "default"
                WorkBlockDialog.AlwaysAllowed -> "always"
                is WorkBlockDialog.Profile -> "profile:${it.name}"
            }
        },
        restore = {
            when {
                it == "window" -> WorkBlockDialog.Window
                it == "default" -> WorkBlockDialog.DefaultApps
                it == "always" -> WorkBlockDialog.AlwaysAllowed
                it.startsWith("profile:") -> WorkBlockDialog.Profile(it.removePrefix("profile:"))
                else -> null
            }
        },
    )

/** The picker's view of the platform facts. */

/**
 * The picker's apps. [alsoOpen] adds the owner's always-allowed apps to the hidden set, since
 * every block leaves them open too; the always-allowed picker itself passes none so they stay
 * listed there.
 */
internal fun WorkBlockPlatformState.pickerSource(alsoOpen: Set<String> = emptySet()) =
    AppPickerSource(apps, usageMinutes, alwaysWorks + alsoOpen)
