package com.fsck.k9.ui.tasks

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import net.thunderbird.feature.ai.copilot.CopilotMailbox
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStatus
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStore
import net.thunderbird.feature.mail.message.autocalendar.TaskNotifier
import net.thunderbird.legacy.logging.Log
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

private const val TAG = "TasksAction"

/**
 * Handles the "Done" button and the tap of the task notifications. Runs with [goAsync] because updating the store can
 * take a moment.
 */
class TasksActionReceiver : BroadcastReceiver(), KoinComponent {
    private val taskStore: EmailTaskStore by inject()
    private val notifier: TaskNotifier by inject()
    private val mailbox: CopilotMailbox by inject()

    @Suppress("ReturnCount")
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val taskId = intent.getStringExtra(TasksNotifications.EXTRA_TASK) ?: return
        val messageId = intent.getStringExtra(TasksNotifications.EXTRA_MESSAGE)

        if (action == TasksNotifications.ACTION_OPEN) {
            if (messageId != null) mailbox.openMessage(context, messageId)
            return
        }

        val pendingResult = goAsync()
        scope.launch {
            try {
                if (action == TasksNotifications.ACTION_DONE) {
                    taskStore.updateStatus(taskId, EmailTaskStatus.Done)
                    notifier.cancel(taskId)
                }
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                Log.w(TAG, "action failed: %s", e.javaClass.simpleName)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
