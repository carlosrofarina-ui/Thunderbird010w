package com.fsck.k9.ui.sendlater

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.fsck.k9.controller.MessagingController
import net.thunderbird.feature.account.AccountIdFactory
import net.thunderbird.feature.mail.message.sendlater.ScheduledSendStore

/**
 * Releases a message held in the Outbox and sends the account's pending messages.
 *
 * IMPORTANT: K9WorkerFactory only builds workers from the `com.fsck.k9` package. Keep this class there, and keep
 * its name: queued work refers to it by name.
 */
class SendLaterWorker(
    context: Context,
    parameters: WorkerParameters,
    private val scheduledSendStore: ScheduledSendStore,
    private val messagingController: MessagingController,
) : CoroutineWorker(context, parameters) {

    @Suppress("ReturnCount")
    override suspend fun doWork(): Result {
        val key = inputData.getString(KEY_SCHEDULED_SEND) ?: return Result.success()
        val accountId = inputData.getString(KEY_ACCOUNT_ID) ?: return Result.success()

        scheduledSendStore.release(key)
        messagingController.sendPendingMessages(AccountIdFactory.of(accountId), null)

        return Result.success()
    }

    companion object {
        const val KEY_SCHEDULED_SEND = "scheduled_send"
        const val KEY_ACCOUNT_ID = "account_id"
    }
}
