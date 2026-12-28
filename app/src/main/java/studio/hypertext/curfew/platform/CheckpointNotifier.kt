package studio.hypertext.curfew.platform

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import studio.hypertext.curfew.R
import studio.hypertext.curfew.checkpoint.CheckpointCue
import studio.hypertext.curfew.checkpoint.CheckpointDefinition
import studio.hypertext.curfew.checkpoint.CheckpointExpiry
import studio.hypertext.curfew.ui.CheckpointActivity

/**
 * Builds and posts checkpoint notifications and owns their channels. Call [ensureChannels] before posting, because Android drops notifications to missing channels. Channel ids are stable and a channel's sound cannot change after creation.
 */
object CheckpointNotifier {
    // A channel's sound is fixed once created, so each cue needs its own channel.
    private fun channelId(cue: CheckpointCue) = "curfew_checkpoint_${cue.name.lowercase()}"

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        CheckpointCue.values().forEach { cue ->
            val channel =
                NotificationChannel(
                    channelId(cue),
                    context.getString(
                        when (cue) {
                            CheckpointCue.CHIME -> R.string.checkpoint_channel_chime
                            CheckpointCue.VIBRATE -> R.string.checkpoint_channel_vibrate
                            CheckpointCue.SILENT -> R.string.checkpoint_channel_silent
                        },
                    ),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = context.getString(R.string.checkpoint_channel_description)
                    lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                    when (cue) {
                        CheckpointCue.CHIME -> {
                            setSound(
                                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build(),
                            )
                            enableVibration(true)
                        }

                        CheckpointCue.VIBRATE -> {
                            setSound(null, null)
                            enableVibration(true)
                        }

                        CheckpointCue.SILENT -> {
                            setSound(null, null)
                            enableVibration(false)
                        }
                    }
                }
            manager.createNotificationChannel(channel)
        }
    }

    fun show(
        context: Context,
        definition: CheckpointDefinition,
        responseId: String,
    ) {
        ensureChannels(context)
        val manager = context.getSystemService(NotificationManager::class.java)
        val open =
            PendingIntent.getActivity(
                context,
                responseId.hashCode(),
                CheckpointActivity.intent(context, definition.id, responseId),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val builder =
            NotificationCompat
                .Builder(context, channelId(definition.cue))
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(definition.name)
                .setContentText(definition.questions.first().prompt)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                // The prompt text can be personal, so the lock screen shows only the generic title.
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(
                    NotificationCompat
                        .Builder(context, channelId(definition.cue))
                        .setSmallIcon(R.drawable.ic_launcher_foreground)
                        .setContentTitle(context.getString(R.string.checkpoint_public_title))
                        .build(),
                ).setContentIntent(open)
                // Kept active until answered, skipped, or expired so pressing Home never strands the prompt.
                .setAutoCancel(false)
                .setTimeoutAfter(CheckpointExpiry.TIMEOUT.inWholeMilliseconds)
        // On Android 14 and later the system withholds full-screen access from apps that are not
        // alarms or calls, so this is optional and the heads-up opens the same screen.
        if (Build.VERSION.SDK_INT < 34 || manager.canUseFullScreenIntent()) {
            builder.setFullScreenIntent(open, true)
        }
        manager.notify(notificationId(definition.id), builder.build())
    }

    fun cancel(
        context: Context,
        checkpointId: String,
    ) {
        context.getSystemService(NotificationManager::class.java).cancel(notificationId(checkpointId))
    }

    private fun notificationId(checkpointId: String): Int = 10_000 + (checkpointId.hashCode() and 0x00FFFFFF)
}
