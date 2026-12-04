package com.fsck.k9.ui.focus

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.fsck.k9.activity.MessageHomeActivity
import com.fsck.k9.notification.NotificationResourceProvider
import com.fsck.k9.ui.R
import net.thunderbird.feature.focus.FocusController
import net.thunderbird.feature.focus.FocusExitSummary

/**
 * Posts the single "During focus: N e-mails (X important)" notification when focus ends. Tapping it opens the
 * inbox. Nothing is posted when nothing was held.
 */
class FocusExitNotifier(
    private val context: Context,
    private val notificationManager: NotificationManagerCompat,
    private val resourceProvider: NotificationResourceProvider,
    private val controller: FocusController,
) {
    /** Collects what was held once focus is over and posts the notification. Safe to call any time. */
    suspend fun notifyIfEnded(nowMillis: Long) {
        controller.collectExitIfEnded(nowMillis)?.let(::show)
    }

    fun show(summary: FocusExitSummary) {
        if (!notificationManager.areNotificationsEnabled()) return
        createChannel()
        val text = text(summary)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(resourceProvider.iconNewMail)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentTitle(context.getString(R.string.focus_exit_notification_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openInbox())
            .build()
        try {
            notificationManager.notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Notifications are not allowed. Nothing else to do.
        }
    }

    private fun text(summary: FocusExitSummary): String {
        val resources = context.resources
        return if (summary.urgent > 0) {
            val important = resources.getQuantityString(
                R.plurals.focus_exit_important,
                summary.urgent,
                summary.urgent,
            )
            resources.getQuantityString(R.plurals.focus_exit_text, summary.total, summary.total, important)
        } else {
            resources.getQuantityString(R.plurals.focus_exit_text_plain, summary.total, summary.total)
        }
    }

    private fun openInbox(): PendingIntent {
        val intent = Intent(context, MessageHomeActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        return PendingIntent.getActivity(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun createChannel() {
        val channel = NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
            .setName(context.getString(R.string.focus_channel_name))
            .setDescription(context.getString(R.string.focus_channel_description))
            .build()
        notificationManager.createNotificationChannel(channel)
    }

    private companion object {
        const val CHANNEL_ID = "focus_mode"
        const val NOTIFICATION_ID = 90_001
        const val REQUEST_CODE = 90_002
    }
}
