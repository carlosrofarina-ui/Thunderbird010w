package com.fsck.k9.ui.sendlater

import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.fsck.k9.mail.Message
import java.util.concurrent.TimeUnit
import net.thunderbird.feature.account.AccountId
import net.thunderbird.feature.mail.message.sendlater.ScheduledSendKey
import net.thunderbird.feature.mail.message.sendlater.ScheduledSendStore

/**
 * Keeps an outgoing message in the Outbox until a given time and schedules sending it then.
 *
 * Must be called before the message is handed to the Outbox, so the immediate send attempt already skips it.
 */
class SendLaterScheduler(
    private val scheduledSendStore: ScheduledSendStore,
    private val workManager: WorkManager,
) {
    /**
     * @return `false` if the message can't be held; it is then sent right away as usual.
     */
    fun holdUntil(accountId: AccountId, message: Message, untilMillis: Long): Boolean {
        val key = ScheduledSendKey.of(accountId.toString(), message.messageId) ?: return false
        scheduledSendStore.hold(key, untilMillis)

        val delayMillis = (untilMillis - System.currentTimeMillis()).coerceAtLeast(0)
        val request = OneTimeWorkRequestBuilder<SendLaterWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .setInputData(
                workDataOf(
                    SendLaterWorker.KEY_SCHEDULED_SEND to key,
                    SendLaterWorker.KEY_ACCOUNT_ID to accountId.toString(),
                ),
            )
            .build()
        workManager.enqueueUniqueWork("send_later:$key", ExistingWorkPolicy.REPLACE, request)
        return true
    }
}
