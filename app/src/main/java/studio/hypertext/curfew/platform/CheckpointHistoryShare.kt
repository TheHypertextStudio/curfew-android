package studio.hypertext.curfew.platform

import android.content.Intent
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import studio.hypertext.curfew.R

/**
 * Returns a callback that opens Android's plain-text share sheet with an exported CSV of
 * checkpoint answers, isolating `Intent` and `Context` usage inside the platform layer.
 */
@Composable
internal fun rememberCheckpointHistorySharer(): (String) -> Unit {
    val context = LocalActivity.current ?: LocalContext.current
    return remember(context) {
        { csv ->
            context.startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.checkpoint_export_subject))
                        .putExtra(Intent.EXTRA_TEXT, csv),
                    context.getString(R.string.checkpoint_export_chooser),
                ),
            )
        }
    }
}
