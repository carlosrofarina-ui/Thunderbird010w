package com.fsck.k9.ui.notification

import android.app.Notification
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.service.notification.StatusBarNotification
import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.ui.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import net.thunderbird.feature.ai.AiMessageTextSummarizer
import net.thunderbird.feature.ai.AiSummaryResult
import net.thunderbird.feature.ai.copilot.CopilotMailbox
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Handles the "✨ Summarize" notification action: shows "Summarizing…" in the expanded notification, asks the AI
 * provider for a short summary of the message and puts it in the notification.
 *
 * Runs with [goAsync], which gives a background broadcast up to a minute; the AI call is cut off well before that.
 */
class AiSummaryNotificationReceiver : BroadcastReceiver(), KoinComponent {
    private val summarizer: AiMessageTextSummarizer by inject()
    private val mailbox: CopilotMailbox by inject()

    override fun onReceive(context: Context, intent: Intent) {
        val key = intent.getStringExtra(EXTRA_MESSAGE)
        val reference = key?.let { MessageReference.parse(it) }
        if (intent.action != ACTION_SUMMARIZE || key == null || reference == null) return
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)

        val pendingResult = goAsync()
        scope.launch {
            try {
                summarize(context.applicationContext, key, reference, notificationId)
            } catch (@Suppress("TooGenericExceptionCaught") ignored: Exception) {
                // Any failure is shown in the notification instead of crashing the receiver.
                updateNotification(context, notificationId, context.getString(R.string.notification_ai_failed))
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun summarize(context: Context, key: String, reference: MessageReference, notificationId: Int) {
        val current = findNotification(context, notificationId) ?: return
        updateNotification(context, notificationId, context.getString(R.string.notification_ai_summarizing))

        val extras = current.notification.extras
        val subject = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val text = mailbox.loadMessageText(key)
            ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
        if (text.isNullOrBlank()) {
            updateNotification(context, notificationId, context.getString(R.string.notification_ai_no_text))
            return
        }

        val result = withTimeoutOrNull(TIMEOUT_MILLIS) {
            summarizer.summarize(reference.accountId.toString(), subject, text)
        }
        val message = when (result) {
            is AiSummaryResult.Success -> context.getString(R.string.notification_ai_summary, result.summary)
            AiSummaryResult.NoConsent -> context.getString(R.string.notification_ai_no_consent)
            AiSummaryResult.NotConfigured -> context.getString(R.string.notification_ai_not_configured)
            is AiSummaryResult.Failed, null -> context.getString(R.string.notification_ai_failed)
        }
        updateNotification(context, notificationId, message)
    }

    private fun findNotification(context: Context, notificationId: Int): StatusBarNotification? {
        val notificationManager = context.getSystemService(NotificationManager::class.java) ?: return null
        return notificationManager.activeNotifications.firstOrNull { it.id == notificationId }
    }

    /** Rebuilds the existing notification with the new expanded text, keeping its actions and without alerting. */
    private fun updateNotification(context: Context, notificationId: Int, text: String) {
        val notificationManager = context.getSystemService(NotificationManager::class.java) ?: return
        val current = findNotification(context, notificationId) ?: return
        val notification = Notification.Builder.recoverBuilder(context, current.notification)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setOnlyAlertOnce(true)
            .build()
        try {
            notificationManager.notify(current.tag, current.id, notification)
        } catch (ignored: SecurityException) {
            // Notifications were disabled meanwhile; nothing to show.
        }
    }

    companion object {
        const val ACTION_SUMMARIZE = "com.fsck.k9.ui.notification.ACTION_AI_SUMMARIZE"
        const val EXTRA_MESSAGE = "message"
        const val EXTRA_NOTIFICATION_ID = "notificationId"
        private const val TIMEOUT_MILLIS = 45_000L

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
