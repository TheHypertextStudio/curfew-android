package studio.hypertext.curfew.ui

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
import androidx.compose.ui.Modifier
import studio.hypertext.curfew.enforcement.ProtectionAvailability

/**
 * The one sentence and button for each reason protection cannot run. The same copy appears on
 * the access card, in the work-block settings, and on a block that cannot enforce, so the owner
 * never reads two explanations of one problem.
 */
internal data class ProtectionNoticeCopy(
    val title: String,
    val body: String,
    val action: String,
)

/** Returns the copy for [availability], or null when protection is ready. */
internal fun protectionNoticeCopy(availability: ProtectionAvailability): ProtectionNoticeCopy? =
    when (availability) {
        ProtectionAvailability.READY -> {
            null
        }

        ProtectionAvailability.NEEDS_ACCESS -> {
            ProtectionNoticeCopy(
                title = "Turn on Curfew in Accessibility",
                body =
                    "Curfew needs its Accessibility service to send blocked apps Home. It only sees which app " +
                        "opens during a session. It never reads your screen or typing, and nothing leaves the phone.",
                action = "Open Accessibility settings",
            )
        }

        ProtectionAvailability.BLOCKED_BY_ADVANCED_PROTECTION -> {
            ProtectionNoticeCopy(
                title = "Curfew can’t block apps on this phone",
                body = "Advanced Protection is on, so Android won’t let Curfew block apps on this phone.",
                action = "Open Advanced Protection",
            )
        }

        ProtectionAvailability.REFUSED_BY_ANDROID -> {
            ProtectionNoticeCopy(
                title = "Android didn’t turn Curfew on",
                body =
                    "Android refused Curfew’s Accessibility service, so Curfew can’t block apps on this phone. " +
                        "Advanced Protection or a work policy usually causes this.",
                action = "Open Advanced Protection",
            )
        }
    }

/**
 * Shows why protection cannot run, with the button that fixes it. [onOpenAccessibility] serves
 * [ProtectionAvailability.NEEDS_ACCESS]; every refusal opens Advanced Protection.
 */
@Composable
internal fun ProtectionAvailabilityNotice(
    availability: ProtectionAvailability,
    onOpenAccessibility: () -> Unit,
    onOpenAdvancedProtection: () -> Unit,
    heading: String? = null,
) {
    val copy = protectionNoticeCopy(availability) ?: return
    val refused = availability != ProtectionAvailability.NEEDS_ACCESS
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = if (refused) colors.errorContainer else colors.surfaceContainerLow,
        contentColor = if (refused) colors.onErrorContainer else colors.onSurface,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(CurfewSpacing.SheetPadding),
        ) {
            SettingsCardHeading(text = heading ?: copy.title, color = LocalContentColor.current)
            Text(copy.body, style = MaterialTheme.typography.bodyMedium)
            Button(
                onClick = if (refused) onOpenAdvancedProtection else onOpenAccessibility,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(copy.action) }
        }
    }
}
