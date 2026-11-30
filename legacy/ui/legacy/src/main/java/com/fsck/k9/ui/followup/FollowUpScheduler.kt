package com.fsck.k9.ui.followup

import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.fsck.k9.mail.Message
import java.util.concurrent.TimeUnit
import net.thunderbird.feature.account.AccountId
import net.thunderbird.feature.mail.message.followup.FollowUpKey
import net.thunderbird.feature.mail.message.followup.FollowUpReminder
import net.thunderbird.feature.mail.message.followup.FollowUpReminderStore

/**
 * Remembers a sent message and schedules the check for an answer.
 */
class FollowUpScheduler(
    private val followUpReminderStore: FollowUpReminderStore,
    private val workManager: WorkManager,
) {
    /**
     * Call from a background thread. Does nothing if the message has no `Message-ID`.
     *
     * @return `true` if the reminder was scheduled.
     */
    fun schedule(accountId: AccountId, message: Message, subject: String?, dueMillis: Long): Boolean {
        val accountIdString = accountId.toString()
        val messageIdHeader = message.messageId?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        val key = FollowUpKey.of(accountIdString, messageIdHeader) ?: return false

        followUpReminderStore.add(
            FollowUpReminder(
                key = key,
                accountId = accountIdString,
                messageIdHeader = messageIdHeader,
                subject = subject.orEmpty(),
                dueMillis = dueMillis,
            ),
        )
        enqueue(key, dueMillis)
        return true
    }

    private fun enqueue(key: String, dueMillis: Long) {
        val delayMillis = (dueMillis - System.currentTimeMillis()).coerceAtLeast(0)
        val request = OneTimeWorkRequestBuilder<FollowUpWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(FollowUpWorker.KEY_REMINDER to key))
            .build()
        workManager.enqueueUniqueWork("follow_up:$key", ExistingWorkPolicy.REPLACE, request)
    }
}
