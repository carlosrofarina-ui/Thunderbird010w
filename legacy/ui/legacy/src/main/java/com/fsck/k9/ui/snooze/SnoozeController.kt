package com.fsck.k9.ui.snooze

import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import app.k9mail.legacy.mailstore.MessageListRepository
import app.k9mail.legacy.message.controller.MessageReference
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import net.thunderbird.feature.mail.message.snooze.SnoozedMessageStore

/**
 * Snoozes messages: stores the time, hides them from the message lists and schedules their return.
 *
 * Work runs in its own scope, so it completes even when the screen that asked for it closes right away.
 */
class SnoozeController(
    private val snoozedMessageStore: SnoozedMessageStore,
    private val messageListRepository: MessageListRepository,
    private val workManager: WorkManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun snooze(messageReferences: List<MessageReference>, untilMillis: Long) {
        if (messageReferences.isEmpty()) return
        scope.launch {
            messageReferences.forEach { reference ->
                val key = reference.toIdentityString()
                snoozedMessageStore.snooze(key, untilMillis)
                scheduleReturn(key, untilMillis)
            }
            messageReferences.map { it.accountId }.distinct().forEach {
                messageListRepository.notifyMessageListChanged(it)
            }
        }
    }

    private fun scheduleReturn(key: String, untilMillis: Long) {
        val delayMillis = (untilMillis - System.currentTimeMillis()).coerceAtLeast(0)
        val request = OneTimeWorkRequestBuilder<SnoozeWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(SnoozeWorker.KEY_MESSAGE to key))
            .build()
        workManager.enqueueUniqueWork(uniqueWorkName(key), ExistingWorkPolicy.REPLACE, request)
    }

    private fun uniqueWorkName(key: String) = "snooze:$key"
}
