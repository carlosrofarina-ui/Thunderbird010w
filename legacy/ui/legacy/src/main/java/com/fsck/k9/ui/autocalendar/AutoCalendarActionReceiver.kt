package com.fsck.k9.ui.autocalendar

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import net.thunderbird.feature.mail.message.autocalendar.AddToCalendarResult
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryActions
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarNotifier
import net.thunderbird.feature.mail.message.autocalendar.UndoResult
import net.thunderbird.legacy.logging.Log
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

private const val TAG = "AutoCalendarAction"

/**
 * Handles the "Add", "Ignore" and "Undo" buttons of the automatic calendar notifications. Runs with [goAsync] because
 * writing to the calendar can take a moment.
 */
class AutoCalendarActionReceiver : BroadcastReceiver(), KoinComponent {
    private val actions: AutoCalendarEntryActions by inject()
    private val notifier: AutoCalendarNotifier by inject()

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        val accountUuid = intent.getStringExtra(AutoCalendarNotifications.EXTRA_ACCOUNT)
        val messageId = intent.getStringExtra(AutoCalendarNotifications.EXTRA_MESSAGE)
        if (action == null || accountUuid == null || messageId == null) return

        val pendingResult = goAsync()
        scope.launch {
            try {
                handle(action, accountUuid, messageId)
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                Log.w(TAG, "action failed: %s", e.javaClass.simpleName)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun handle(action: String, accountUuid: String, messageId: String) {
        val now = Instant.now()
        val done = when (action) {
            AutoCalendarNotifications.ACTION_ADD ->
                actions.add(accountUuid, messageId, now, ZoneId.systemDefault()) == AddToCalendarResult.Added
            AutoCalendarNotifications.ACTION_IGNORE -> actions.ignore(accountUuid, messageId, now)
            AutoCalendarNotifications.ACTION_UNDO -> actions.undo(accountUuid, messageId, now) == UndoResult.Undone
            else -> false
        }
        // When it did not work the notification stays, so the user can try again.
        if (done) notifier.cancel(accountUuid, messageId)
    }

    private companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
