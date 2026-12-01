package com.fsck.k9.ui.tasks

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
import java.time.format.DateTimeFormatter
import net.thunderbird.feature.mail.message.autocalendar.EmailTask
import net.thunderbird.feature.mail.message.autocalendar.TaskNotifier

/**
 * Notifications of the task list, in their own channel. They show only the description and the due date, never the
 * text of the message.
 */
class TasksNotifications(
    private val context: Context,
) : TaskNotifier {

    override fun notifyDue(task: EmailTask) {
        val due = task.dueDate?.format(DATE_FORMAT).orEmpty()
        val text = context.getString(R.string.tasks_notification_text, task.description, due)
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_ai_sparkle)
            .setContentTitle(context.getString(R.string.tasks_notification_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(action(task, ACTION_OPEN))
            .addAction(0, context.getString(R.string.tasks_action_done), action(task, ACTION_DONE))
        show(task, builder)
    }

    override fun cancel(taskId: String) {
        NotificationManagerCompat.from(context).cancel(notificationId(taskId))
    }

    private fun show(task: EmailTask, builder: NotificationCompat.Builder) {
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!granted) return
        ensureChannel()
        try {
            NotificationManagerCompat.from(context).notify(notificationId(task.id), builder.build())
        } catch (ignored: SecurityException) {
            // Notifications were disabled meanwhile; nothing to show.
        }
    }

    private fun action(task: EmailTask, action: String): PendingIntent {
        val intent = Intent(context, TasksActionReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_TASK, task.id)
            putExtra(EXTRA_MESSAGE, task.messageId)
        }
        return PendingIntent.getBroadcast(
            context,
            (action + notificationId(task.id)).hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.tasks_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply { description = context.getString(R.string.tasks_channel_description) }
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "tasks"
        const val ACTION_DONE = "com.fsck.k9.ui.tasks.ACTION_DONE"
        const val ACTION_OPEN = "com.fsck.k9.ui.tasks.ACTION_OPEN"
        const val EXTRA_TASK = "taskId"
        const val EXTRA_MESSAGE = "messageId"

        private val DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy")

        fun notificationId(taskId: String): Int = "tasks|$taskId".hashCode()
    }
}
