package com.fsck.k9.ui.autocalendar

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.fsck.k9.ui.R
import com.fsck.k9.ui.telegram.TelegramAlertForwarder
import java.time.format.DateTimeFormatter
import net.thunderbird.feature.ai.telegram.TelegramAlert
import net.thunderbird.feature.ai.telegram.TelegramAlertType
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCategory
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntry
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEventText
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarNotifier

/**
 * Notifications of the automatic calendar, in their own channel. They show only the issuer, the amount and the due
 * date of a bill, or the title and the start of a meeting, never the text of the message.
 */
@Suppress("TooManyFunctions")
class AutoCalendarNotifications(
    private val context: Context,
    private val telegramForwarder: TelegramAlertForwarder? = null,
) : AutoCalendarNotifier {

    override fun notifySuggestion(entry: AutoCalendarEntry) {
        val title = if (isMeeting(entry)) {
            R.string.auto_calendar_meeting_notification_suggestion_title
        } else {
            R.string.auto_calendar_notification_suggestion_title
        }
        val builder = base(entry, context.getString(title))
            .addAction(0, context.getString(R.string.auto_calendar_action_add), action(entry, ACTION_ADD))
            .addAction(0, context.getString(R.string.auto_calendar_action_ignore), action(entry, ACTION_IGNORE))
        show(entry, builder)
        forwardMeeting(entry, context.getString(title))
    }

    override fun notifyAdded(entry: AutoCalendarEntry) {
        val title = if (isMeeting(entry)) {
            R.string.auto_calendar_meeting_notification_added_title
        } else {
            R.string.auto_calendar_notification_added_title
        }
        val builder = base(entry, context.getString(title))
            .addAction(0, context.getString(R.string.auto_calendar_action_undo), action(entry, ACTION_UNDO))
        show(entry, builder)
        forwardMeeting(entry, context.getString(title))
    }

    override fun notifyUpdated(entry: AutoCalendarEntry) {
        val builder = base(entry, context.getString(R.string.auto_calendar_meeting_notification_updated_title))
            .addAction(0, context.getString(R.string.auto_calendar_action_undo), action(entry, ACTION_UNDO))
        show(entry, builder)
    }

    override fun notifyCancelled(entry: AutoCalendarEntry) {
        show(entry, base(entry, context.getString(R.string.auto_calendar_meeting_notification_cancelled_title)))
    }

    override fun cancel(accountUuid: String, messageId: String) {
        NotificationManagerCompat.from(context).cancel(notificationId(accountUuid, messageId))
    }

    private fun base(entry: AutoCalendarEntry, title: String): NotificationCompat.Builder {
        val text = contentText(entry)
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_ai_sparkle)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
    }

    /** Only meetings are forwarded; bills stay in the app. Runs in the background and never blocks the notice. */
    private fun forwardMeeting(entry: AutoCalendarEntry, title: String) {
        if (!isMeeting(entry)) return
        telegramForwarder?.forward(
            TelegramAlert(type = TelegramAlertType.Appointment, title = title, body = contentText(entry)),
        )
    }

    private fun isMeeting(entry: AutoCalendarEntry) = entry.category == AutoCalendarCategory.Meetings

    private fun contentText(entry: AutoCalendarEntry): String {
        val candidate = entry.candidate
        val meeting = candidate.meeting
        return if (meeting != null) {
            val start = candidate.dueDate.atTime(meeting.startTime)
                .format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))
            context.getString(R.string.auto_calendar_meeting_notification_text, candidate.issuer, start)
        } else {
            val amount = candidate.amountCents?.let(AutoCalendarEventText::amount)
            val due = candidate.dueDate.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
            listOfNotNull(candidate.issuer.takeIf { it.isNotBlank() }, amount, due).joinToString(" · ")
        }
    }

    private fun show(entry: AutoCalendarEntry, builder: NotificationCompat.Builder) {
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!granted) return
        ensureChannel()
        val id = notificationId(entry.candidate.accountUuid, entry.candidate.messageId)
        try {
            NotificationManagerCompat.from(context).notify(id, builder.build())
        } catch (ignored: SecurityException) {
            // Notifications were disabled meanwhile; nothing to show.
        }
    }

    private fun action(entry: AutoCalendarEntry, action: String): PendingIntent {
        val accountUuid = entry.candidate.accountUuid
        val messageId = entry.candidate.messageId
        val intent = Intent(context, AutoCalendarActionReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_ACCOUNT, accountUuid)
            putExtra(EXTRA_MESSAGE, messageId)
        }
        return PendingIntent.getBroadcast(
            context,
            (action + notificationId(accountUuid, messageId)).hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.auto_calendar_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply { description = context.getString(R.string.auto_calendar_channel_description) }
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "auto_calendar"
        const val ACTION_ADD = "com.fsck.k9.ui.autocalendar.ACTION_ADD"
        const val ACTION_IGNORE = "com.fsck.k9.ui.autocalendar.ACTION_IGNORE"
        const val ACTION_UNDO = "com.fsck.k9.ui.autocalendar.ACTION_UNDO"
        const val EXTRA_ACCOUNT = "accountUuid"
        const val EXTRA_MESSAGE = "messageId"

        fun notificationId(accountUuid: String, messageId: String): Int =
            "auto_calendar|$accountUuid|$messageId".hashCode()
    }
}
