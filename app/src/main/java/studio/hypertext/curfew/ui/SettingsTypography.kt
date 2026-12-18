package studio.hypertext.curfew.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Calistoga hero heading used at the top of standalone Settings detail panes, empty states, and
 * recovery cards so every Settings screen shares one primary title hierarchy.
 */
@Composable
internal fun SettingsHeroHeading(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.sectionHeading(),
    )
}

/**
 * Compact uppercase-weight section eyebrow label marking grouped subsections inside Settings cards
 * such as color palette options and Android sync controls.
 */
@Composable
internal fun SettingsSectionLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.sectionHeading(),
    )
}

/**
 * Card-level heading inside Settings surfaces and recovery summaries. Uses Hanken Grotesk medium-large
 * emphasis with heading semantics for predictable TalkBack navigation.
 */
@Composable
internal fun SettingsCardHeading(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    @DrawableRes icon: Int? = null,
) {
    Row(
        modifier = modifier.sectionHeading(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Tight),
    ) {
        icon?.let {
            Icon(
                painterResource(it),
                contentDescription = null,
                tint = if (color == MaterialTheme.colorScheme.onSurface) MaterialTheme.colorScheme.primary else color,
                modifier = Modifier.size(22.dp),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = color,
        )
    }
}

/**
 * Callout banner title inside inline status alerts such as expired sessions, paused Auto-sync, and
 * interrupted app notices.
 */
@Composable
internal fun SettingsCalloutHeading(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = color,
        modifier = modifier.sectionHeading(),
    )
}

/**
 * Primary preference row title shared across single-column Settings lists, List-Detail master rows,
 * toggle rows, and system settings links.
 */
@Composable
internal fun SettingsRowTitle(
    text: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    color: Color = MaterialTheme.colorScheme.onSurface,
    maxLines: Int = 2,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/**
 * Secondary supporting detail line paired under [SettingsRowTitle] on preference and toggle rows.
 */
@Composable
internal fun SettingsRowDetail(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    maxLines: Int = 2,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}
