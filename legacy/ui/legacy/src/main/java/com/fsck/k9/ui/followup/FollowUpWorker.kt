package com.fsck.k9.ui.followup

import android.content.Context
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.k9mail.legacy.mailstore.MessageStoreManager
import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.notification.NotificationActionCreator
import com.fsck.k9.notification.NotificationResourceProvider
import com.fsck.k9.ui.telegram.TelegramAlertForwarder
import net.thunderbird.core.android.account.LegacyAccountManager
import net.thunderbird.feature.account.AccountIdFactory
import net.thunderbird.feature.ai.telegram.TelegramAlert
import net.thunderbird.feature.ai.telegram.TelegramAlertType
import net.thunderbird.feature.mail.message.followup.FollowUpDecision
import net.thunderbird.feature.mail.message.followup.FollowUpPolicy
import net.thunderbird.feature.mail.message.followup.FollowUpReminder
import net.thunderbird.feature.mail.message.followup.FollowUpReminderStore
import net.thunderbird.feature.mail.message.followup.R

/**
 * Checks, when a follow-up reminder is due, whether anybody answered the sent message. If not, it posts a
 * notification that opens the sent message. If somebody did, the reminder is dropped silently.
 *
 * IMPORTANT: K9WorkerFactory only builds workers from the `com.fsck.k9` package. Keep this class there, and keep
 * its name: queued work refers to it by name. Never log the subject, the Message-ID or addresses.
 */
class FollowUpWorker(
    context: Context,
    parameters: WorkerParameters,
    private val followUpReminderStore: FollowUpReminderStore,
    private val messageStoreManager: MessageStoreManager,
    private val accountManager: LegacyAccountManager,
    private val notificationActionCreator: NotificationActionCreator,
    private val notificationResourceProvider: NotificationResourceProvider,
    private val notificationManager: NotificationManagerCompat,
    private val telegramForwarder: TelegramAlertForwarder,
) : CoroutineWorker(context, parameters) {

    @Suppress("ReturnCount", "TooGenericExceptionCaught")
    override suspend fun doWork(): Result {
        val key = inputData.getString(KEY_REMINDER) ?: return Result.success()
        val reminder = followUpReminderStore.get(key) ?: return Result.success()
        val accountId = AccountIdFactory.of(reminder.accountId)

        val messageStore = try {
            messageStoreManager.getMessageStore(accountId)
        } catch (_: Exception) {
            // The account is gone.
            followUpReminderStore.remove(key)
            return Result.success()
        }

        val hasReply = messageStore.hasReplyTo(reminder.messageIdHeader)
        return when (FollowUpPolicy.decide(reminder, System.currentTimeMillis(), hasReply)) {
            // Started a bit early: try again later.
            is FollowUpDecision.Wait -> Result.retry()
            FollowUpDecision.Discard -> {
                followUpReminderStore.remove(key)
                Result.success()
            }
            FollowUpDecision.Notify -> {
                val location = messageStore.findMessageLocation(reminder.messageIdHeader)
                val reference = location?.let { MessageReference(accountId, it.folderId, it.serverId) }
                showNotification(reminder, reference)
                forwardToTelegram(reminder, reference)
                followUpReminderStore.remove(key)
                Result.success()
            }
        }
    }

    private fun showNotification(reminder: FollowUpReminder, reference: MessageReference?) {
        val account = accountManager.findById(AccountIdFactory.of(reminder.accountId)) ?: return
        createChannel()

        val subject = reminder.subject.ifBlank {
            applicationContext.getString(R.string.message_followup_notification_no_subject)
        }
        val contentIntent = if (reference != null) {
            notificationActionCreator.createViewMessagePendingIntent(reference)
        } else {
            notificationActionCreator.createViewFolderListPendingIntent(account.id)
        }
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(notificationResourceProvider.iconNewMail)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setColor(account.profile.color)
            .setContentTitle(applicationContext.getString(R.string.message_followup_notification_title, subject))
            .setSubText(account.profile.name)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()

        try {
            notificationManager.notify(NOTIFICATION_TAG, reminder.key.hashCode(), notification)
        } catch (_: SecurityException) {
            // Notifications are not allowed. Nothing else to do.
        }
    }

    /** Runs in the background; a Telegram failure never affects the reminder. */
    private fun forwardToTelegram(reminder: FollowUpReminder, reference: MessageReference?) {
        val subject = reminder.subject.ifBlank {
            applicationContext.getString(R.string.message_followup_notification_no_subject)
        }
        telegramForwarder.forward(
            TelegramAlert(
                type = TelegramAlertType.FollowUp,
                title = subject,
                body = applicationContext.getString(com.fsck.k9.ui.R.string.telegram_follow_up_alert_body),
                messageKey = reference?.toIdentityString(),
            ),
        )
    }

    private fun createChannel() {
        val channel = NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
            .setName(applicationContext.getString(R.string.message_followup_channel_name))
            .setDescription(applicationContext.getString(R.string.message_followup_channel_description))
            .build()
        notificationManager.createNotificationChannel(channel)
    }

    companion object {
        const val KEY_REMINDER = "reminder"
        private const val CHANNEL_ID = "follow_up_reminders"
        private const val NOTIFICATION_TAG = "follow_up"
    }
}
