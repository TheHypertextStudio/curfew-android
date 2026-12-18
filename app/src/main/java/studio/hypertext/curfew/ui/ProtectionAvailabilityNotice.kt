package studio.hypertext.curfew.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import studio.hypertext.curfew.R
import studio.hypertext.curfew.enforcement.ProtectionAvailability

/**
 * The one sentence and button for each protection state the owner has to know about. The same
 * copy appears on the access card, in the work-block settings, and on a block that cannot
 * enforce, so the owner never reads two explanations of one problem. [action] is null when
 * there is nothing to do.
 */
internal data class ProtectionNoticeCopy(
    val title: String,
    val body: String,
    val action: String?,
)

private const val SLOWER_MODE_ACTION = "Turn on slower mode"

/** Returns the copy for [availability], or null when protection is ready at full speed. */
internal fun protectionNoticeCopy(availability: ProtectionAvailability): ProtectionNoticeCopy? =
    when (availability) {
        ProtectionAvailability.READY -> {
            null
        }

        ProtectionAvailability.READY_SLOWER -> {
            ProtectionNoticeCopy(
                title = "Curfew is in slower mode",
                body =
                    "Advanced Protection turns off Accessibility for apps like Curfew, so Curfew checks which " +
                        "app is open instead. Blocked apps close within about a second instead of instantly.",
                action = null,
            )
        }

        ProtectionAvailability.NEEDS_ACCESS -> {
            ProtectionNoticeCopy(
                title = "Turn on Curfew in Accessibility",
                body =
                    "Curfew needs its Accessibility service to send blocked apps Home. It only sees which app " +
                        "opens during bedtime or focus. It never reads your screen or typing, and nothing leaves the phone.",
                action = "Open Accessibility settings",
            )
        }

        ProtectionAvailability.BLOCKED_BY_ADVANCED_PROTECTION -> {
            ProtectionNoticeCopy(
                title = "Curfew needs slower mode on this phone",
                body =
                    "Advanced Protection turns off Accessibility for apps like Curfew. In slower mode Curfew " +
                        "checks which app is open, so blocks land within about a second instead of instantly. " +
                        "It needs Usage access and permission to show its block screen over other apps.",
                action = SLOWER_MODE_ACTION,
            )
        }

        ProtectionAvailability.REFUSED_BY_ANDROID -> {
            ProtectionNoticeCopy(
                title = "Android didn’t turn Curfew on",
                body =
                    "Android refused Curfew’s Accessibility service, usually because of Advanced Protection or a " +
                        "work policy. In slower mode Curfew checks which app is open, so blocks land within " +
                        "about a second instead of instantly.",
                action = SLOWER_MODE_ACTION,
            )
        }
    }

/**
 * Shows the protection state with the button that fixes it. [onOpenAccessibility] serves
 * [ProtectionAvailability.NEEDS_ACCESS]; a refusal offers [onAllowSlowerMode], which grants
 * Usage access and display over apps. A refusal reads as an error; slower mode reads as
 * information, and the card animates between the two.
 */
@Composable
internal fun ProtectionAvailabilityNotice(
    availability: ProtectionAvailability,
    onOpenAccessibility: () -> Unit,
    onAllowSlowerMode: () -> Unit,
    heading: String? = null,
) {
    val copy = protectionNoticeCopy(availability) ?: return
    val refused = !availability.canBlock && availability != ProtectionAvailability.NEEDS_ACCESS
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (refused) colors.errorContainer else colors.surfaceContainerLow,
        curfewEffectsSpec(),
        label = "protection_notice_container",
    )
    val content by animateColorAsState(
        if (refused) colors.onErrorContainer else colors.onSurface,
        curfewEffectsSpec(),
        label = "protection_notice_content",
    )
    Surface(shape = MaterialTheme.shapes.extraLarge, color = container, contentColor = content) {
        Column(
            verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(CurfewSpacing.SheetPadding),
        ) {
            SettingsCardHeading(
                text = heading ?: copy.title,
                color = LocalContentColor.current,
                icon =
                    when {
                        refused -> R.drawable.ic_warning_24
                        availability == ProtectionAvailability.READY_SLOWER -> R.drawable.ic_hourglass_top_rounded
                        else -> R.drawable.ic_shield_lock_rounded
                    },
            )
            Text(copy.body, style = MaterialTheme.typography.bodyMedium)
            NoticeAction(
                label = copy.action,
                onClick =
                    if (availability ==
                        ProtectionAvailability.NEEDS_ACCESS
                    ) {
                        onOpenAccessibility
                    } else {
                        onAllowSlowerMode
                    },
            )
        }
    }
}

/** The notice's one button, shown only when [label] names something to do. */
@Composable
private fun NoticeAction(
    label: String?,
    onClick: () -> Unit,
) {
    AnimatedVisibility(visible = label != null) {
        Button(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(label.orEmpty()) }
    }
}
