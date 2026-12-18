package studio.hypertext.curfew.ui

import android.content.Context
import android.content.pm.PackageManager
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Launcher icons by package, decoded once at [ICON_PX] and kept in memory. Every screen that shows
 * an app (block screen, Bedtime list, app picker) reads through here, so scrolling a list does not
 * decode the same icon twice.
 */
internal object AppIconCache {
    private const val ICON_PX = 144
    private val icons = LruCache<String, ImageBitmap>(96)
    private val missing = mutableSetOf<String>()

    /** The cached icon, or null when it has not been loaded or the app is not installed. */
    fun peek(packageName: String): ImageBitmap? = icons.get(packageName)

    /** Decodes [packageName]'s icon. Call it off the main thread. */
    fun load(
        context: Context,
        packageName: String,
    ): ImageBitmap? {
        icons.get(packageName)?.let { return it }
        synchronized(missing) { if (packageName in missing) return null }
        val bitmap =
            try {
                context.packageManager
                    .getApplicationIcon(packageName)
                    .toBitmap(ICON_PX, ICON_PX)
                    .asImageBitmap()
            } catch (_: PackageManager.NameNotFoundException) {
                null
            }
        if (bitmap == null) {
            synchronized(missing) { missing += packageName }
        } else {
            icons.put(packageName, bitmap)
        }
        return bitmap
    }
}

/**
 * Shows [packageName]'s launcher icon at [size], loaded off the main thread. Until it loads, or when
 * the app is not installed, a tinted circle with the first letter of [name] stands in. The icon is
 * decorative because the app's name is always written next to it.
 */
@Composable
internal fun AppIcon(
    packageName: String,
    name: String,
    size: Dp = 32.dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val icon by produceState(AppIconCache.peek(packageName), packageName) {
        value = withContext(Dispatchers.IO) { runCatching { AppIconCache.load(context, packageName) }.getOrNull() }
    }
    val shown = icon
    if (shown != null) {
        Image(shown, contentDescription = null, modifier = modifier.size(size).clearAndSetSemantics {})
    } else {
        AppMonogram(name, size, modifier)
    }
}

@Composable
private fun AppMonogram(
    name: String,
    size: Dp,
    modifier: Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .size(size)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer)
                .clearAndSetSemantics {},
    ) {
        Text(
            name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?",
            style = if (size < 40.dp) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
    }
}
