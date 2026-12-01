package com.fsck.k9.ui.telegram

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.activity.compose.MessageActions
import com.fsck.k9.ui.R
import net.thunderbird.feature.ai.copilot.CopilotMailbox
import net.thunderbird.feature.ai.telegram.TelegramAlert
import net.thunderbird.feature.ai.telegram.TelegramAlertType
import net.thunderbird.feature.ai.telegram.TelegramMessaging
import net.thunderbird.feature.ai.telegram.TelegramPendingReply

/**
 * Every 15 minutes: forwards the important unread messages not forwarded yet, then reads the replies written in the
 * Telegram chat. Each reply becomes a notification; tapping it is the confirmation, and it opens the reply composer
 * of that message. Nothing is ever sent by e-mail without the user.
 *
 * IMPORTANT: K9WorkerFactory only builds workers from the `com.fsck.k9` package. Keep this class there, and keep
 * its name: queued work refers to it by name. Never log the token, the chat ID or any message text.
 */
class TelegramAlertsWorker(
    context: Context,
    parameters: WorkerParameters,
    private val messaging: TelegramMessaging,
    private val mailbox: CopilotMailbox,
) : CoroutineWorker(context, parameters) {

    @Suppress("TooGenericExceptionCaught", "SwallowedException")
    override suspend fun doWork(): Result {
        if (!messaging.isAvailable()) return Result.success()

        try {
            mailbox.findImportantUnread(IMPORTANT_LIMIT).forEach { message ->
                messaging.forward(
                    TelegramAlert(
                        type = TelegramAlertType.ImportantEmail,
                        title = message.subject,
                        body = message.sender,
                        messageKey = message.key,
                    ),
                )
            }
        } catch (e: Exception) {
            // The mailbox could not be read now; try again in the next run.
        }

        val replies = try {
            messaging.pollReplies()
        } catch (e: Exception) {
            emptyList()
        }
        replies.forEach(::showReplyNotification)

        return Result.success()
    }

    private fun showReplyNotification(reply: TelegramPendingReply) {
        val reference = MessageReference.parse(reply.messageKey) ?: return
        if (!canNotify()) return

        val notificationManager = NotificationManagerCompat.from(applicationContext)
        notificationManager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(applicationContext.getString(R.string.telegram_channel_name))
                .setDescription(applicationContext.getString(R.string.telegram_channel_description))
                .build(),
        )

        val notificationId = reply.messageKey.hashCode() xor reply.text.hashCode()
        val replyIntent = MessageActions.getActionReplyIntent(applicationContext, reference)
        val contentIntent = PendingIntent.getActivity(
            applicationContext,
            notificationId,
            replyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val text = applicationContext.getString(R.string.telegram_reply_notification_text, reply.text)
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_ai_sparkle)
            .setContentTitle(applicationContext.getString(R.string.telegram_reply_notification_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .addAction(
                0,
                applicationContext.getString(R.string.telegram_reply_notification_action),
                contentIntent,
            )
            .build()

        try {
            notificationManager.notify(NOTIFICATION_TAG, notificationId, notification)
        } catch (_: SecurityException) {
            // Notifications are not allowed. Nothing else to do.
        }
    }

    private fun canNotify(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            applicationContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    companion object {
        const val WORK_NAME = "telegram_alerts"
        private const val CHANNEL_ID = "telegram_replies"
        private const val NOTIFICATION_TAG = "telegram_reply"
        private const val IMPORTANT_LIMIT = 5
    }
}
