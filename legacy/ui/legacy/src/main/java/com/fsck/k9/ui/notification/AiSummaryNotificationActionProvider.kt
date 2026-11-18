package com.fsck.k9.ui.notification

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.notification.NotificationExtraActionProvider
import com.fsck.k9.ui.R
import net.thunderbird.core.featureflag.FeatureFlagProvider
import net.thunderbird.core.featureflag.keys.GeneratedFeatureFlagKey
import net.thunderbird.feature.ai.AiMessageTextSummarizer

/**
 * Adds "✨ Summarize" to the notification of a new message. Tapping it summarizes the message with the AI provider
 * and shows the summary in the expanded notification (see [AiSummaryNotificationReceiver]).
 */
class AiSummaryNotificationActionProvider(
    private val context: Context,
    private val featureFlagProvider: FeatureFlagProvider,
    private val summarizer: AiMessageTextSummarizer,
) : NotificationExtraActionProvider {

    override fun createActions(
        notificationId: Int,
        messageReference: MessageReference,
    ): List<NotificationCompat.Action> {
        val isEnabled = featureFlagProvider.provide(GeneratedFeatureFlagKey.NOTIFICATION_AI_SUMMARY).isEnabled() &&
            summarizer.isAvailable()
        if (!isEnabled) return emptyList()

        val intent = Intent(context, AiSummaryNotificationReceiver::class.java).apply {
            action = AiSummaryNotificationReceiver.ACTION_SUMMARIZE
            putExtra(AiSummaryNotificationReceiver.EXTRA_MESSAGE, messageReference.toIdentityString())
            putExtra(AiSummaryNotificationReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val action = NotificationCompat.Action.Builder(
            R.drawable.ic_ai_sparkle,
            context.getString(R.string.notification_ai_summarize_action),
            pendingIntent,
        ).build()

        return listOf(action)
    }
}
