package com.fsck.k9.ui.snooze

import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.k9mail.legacy.mailstore.MessageListRepository
import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.notification.NotificationActionCreator
import com.fsck.k9.notification.NotificationChannelManager
import com.fsck.k9.notification.NotificationChannelManager.ChannelType
import com.fsck.k9.notification.NotificationResourceProvider
import net.thunderbird.core.android.account.LegacyAccountManager
import net.thunderbird.feature.mail.message.snooze.R
import net.thunderbird.feature.mail.message.snooze.SnoozedMessageStore

/**
 * Brings a snoozed message back: forgets the snooze, refreshes the lists and posts a notification.
 *
 * IMPORTANT: K9WorkerFactory only builds workers from the `com.fsck.k9` package. Keep this class there, and keep
 * its name: queued work refers to it by name.
 */
class SnoozeWorker(
    context: Context,
    parameters: WorkerParameters,
    private val snoozedMessageStore: SnoozedMessageStore,
    private val messageListRepository: MessageListRepository,
    private val accountManager: LegacyAccountManager,
    private val notificationChannelManager: NotificationChannelManager,
    private val notificationActionCreator: NotificationActionCreator,
    private val notificationResourceProvider: NotificationResourceProvider,
    private val notificationManager: NotificationManagerCompat,
) : CoroutineWorker(context, parameters) {

    @Suppress("ReturnCount")
    override suspend fun doWork(): Result {
        val key = inputData.getString(KEY_MESSAGE) ?: return Result.success()
        snoozedMessageStore.unsnooze(key)

        val reference = MessageReference.parse(key) ?: return Result.success()
        messageListRepository.notifyMessageListChanged(reference.accountId)
        showNotification(key, reference)

        return Result.success()
    }

    private fun showNotification(key: String, reference: MessageReference) {
        val account = accountManager.findById(reference.accountId) ?: return
        val channelId = notificationChannelManager.getChannelIdFor(
            account.id,
            ChannelType.MESSAGES,
            account.messagesNotificationChannelVersion,
        )
        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(notificationResourceProvider.iconNewMail)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setColor(account.profile.color)
            .setContentTitle(applicationContext.getString(R.string.message_snooze_notification_title))
            .setContentText(applicationContext.getString(R.string.message_snooze_notification_text))
            .setSubText(account.profile.name)
            .setAutoCancel(true)
            .setContentIntent(notificationActionCreator.createViewMessagePendingIntent(reference))
            .build()

        try {
            notificationManager.notify(NOTIFICATION_TAG, key.hashCode(), notification)
        } catch (_: SecurityException) {
            // Notifications are not allowed. The message is back in the list anyway.
        }
    }

    companion object {
        const val KEY_MESSAGE = "message"
        private const val NOTIFICATION_TAG = "snooze"
    }
}
