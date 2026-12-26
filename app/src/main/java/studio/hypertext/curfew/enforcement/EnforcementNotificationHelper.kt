package studio.hypertext.curfew.enforcement

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import studio.hypertext.curfew.MainActivity
import studio.hypertext.curfew.R
import java.util.Date

/**
 * Builds the ongoing protection notification, including its route back to Curfew and the
 * "End early" action. Android delivery lives here rather than in the policy engine.
 */
object EnforcementNotificationHelper {
    const val ENFORCEMENT_CHANNEL_ID = "curfew_enforcement"
    const val ENFORCEMENT_NOTIFICATION_ID = 4001

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel =
            NotificationChannel(
                ENFORCEMENT_CHANNEL_ID,
                context.getString(R.string.enforcement_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.getString(R.string.enforcement_channel_description)
                setShowBadge(false)
            }
        manager.createNotificationChannel(channel)
    }

    fun showNotification(
        context: Context,
        session: EnforcementSession,
    ) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        ensureChannel(context)

        val title =
            when (session.purpose) {
                EnforcementPurpose.BEDTIME -> {
                    context.getString(R.string.enforcement_notification_bedtime_title)
                }

                EnforcementPurpose.PROTECTED_WORK -> {
                    context
                        .getString(R.string.enforcement_notification_work_block_title, session.label.ifBlank { "Work" })
                }
            }
        val body =
            when (session.purpose) {
                EnforcementPurpose.BEDTIME -> context.getString(R.string.enforcement_notification_body)
                EnforcementPurpose.PROTECTED_WORK -> workBlockBody(context, session)
            }

        val contentIntent =
            PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).apply {
                    action = CurfewAccessibilityService.ACTION_SHOW_ENFORCEMENT
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        val stopAction = stopAction(context, session.purpose)

        val notification =
            NotificationCompat
                .Builder(context, ENFORCEMENT_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_lock_rounded)
                .setContentTitle(title)
                .setContentText(body)
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(contentIntent)
                .addAction(0, stopAction.first, stopAction.second)
                .build()

        manager.notify(ENFORCEMENT_NOTIFICATION_ID, notification)
    }

    /**
     * The notification's "End early" button. It opens the question that stopping takes, in Curfew
     * for bedtime ([BedtimeStopPolicy]) and on the block screen for a work block
     * ([WorkBlockExitPolicy]), so the notification is not a way around the reason.
     */
    private fun stopAction(
        context: Context,
        purpose: EnforcementPurpose,
    ): Pair<String, PendingIntent> =
        when (purpose) {
            EnforcementPurpose.BEDTIME -> {
                context.getString(R.string.enforcement_notification_action_end_early) to
                    PendingIntent.getActivity(
                        context,
                        1,
                        Intent(context, MainActivity::class.java).apply {
                            action = CurfewAccessibilityService.ACTION_SHOW_ENFORCEMENT
                            putExtra(CurfewAccessibilityService.EXTRA_ASK_TO_STOP, true)
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        },
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
            }

            EnforcementPurpose.PROTECTED_WORK -> {
                context.getString(R.string.enforcement_notification_action_end_early) to
                    PendingIntent.getActivity(
                        context,
                        2,
                        WorkBlockActivity.exitIntent(context),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
            }
        }

    /** Names when the block ends: a time, the Docket task holding it, or both. */
    private fun workBlockBody(
        context: Context,
        session: EnforcementSession,
    ): String {
        val end = session.claims.latestFixedEnd()?.let { DateFormat.getTimeFormat(context).format(Date(it)) }
        val task = session.claims.openEndedLabel()
        return when {
            end != null && task != null -> {
                context
                    .getString(R.string.enforcement_notification_work_until_time_and_task, end, task)
            }

            task != null -> {
                context.getString(R.string.enforcement_notification_work_until_task, task)
            }

            end != null -> {
                context.getString(R.string.enforcement_notification_work_until_time, end)
            }

            else -> {
                context.getString(R.string.enforcement_notification_body)
            }
        }
    }

    fun dismissNotification(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.cancel(ENFORCEMENT_NOTIFICATION_ID)
    }
}
