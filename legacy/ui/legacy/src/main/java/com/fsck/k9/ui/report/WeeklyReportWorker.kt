package com.fsck.k9.ui.report

import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.k9mail.feature.launcher.FeatureLauncherActivity
import app.k9mail.feature.launcher.FeatureLauncherTarget
import com.fsck.k9.notification.NotificationResourceProvider
import com.fsck.k9.ui.R
import kotlinx.coroutines.flow.first
import net.thunderbird.feature.ai.report.WeeklyReportAvailability
import net.thunderbird.feature.ai.report.WeeklyReportSettingsRepository

/**
 * Publishes the "Your week" notification at the chosen day and time. The screen it opens does the calculation, so the
 * background work stays short.
 *
 * IMPORTANT: K9WorkerFactory only builds workers from the `com.fsck.k9` package. Keep this class there, and keep
 * its name: queued work refers to it by name.
 */
class WeeklyReportWorker(
    context: Context,
    parameters: WorkerParameters,
    private val availability: WeeklyReportAvailability,
    private val settingsRepository: WeeklyReportSettingsRepository,
    private val notificationResourceProvider: NotificationResourceProvider,
    private val notificationManager: NotificationManagerCompat,
) : CoroutineWorker(context, parameters) {

    @Suppress("ReturnCount")
    override suspend fun doWork(): Result {
        val settings = settingsRepository.settings.first()
        if (!availability.isEnabled() || !settings.enabled || !settings.isValid) return Result.success()
        if (!notificationManager.areNotificationsEnabled()) return Result.success()

        createChannel()
        val text = applicationContext.getString(R.string.weekly_report_notification_text)
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(notificationResourceProvider.iconNewMail)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentTitle(applicationContext.getString(R.string.weekly_report_notification_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openReportIntent())
            .build()

        try {
            notificationManager.notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Notifications are not allowed. Nothing else to do.
        }
        return Result.success()
    }

    private fun openReportIntent(): PendingIntent {
        val intent = FeatureLauncherActivity.getIntent(
            context = applicationContext,
            target = FeatureLauncherTarget.WeeklyReport,
        )
        return PendingIntent.getActivity(
            applicationContext,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun createChannel() {
        val channel = NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
            .setName(applicationContext.getString(R.string.weekly_report_channel_name))
            .setDescription(applicationContext.getString(R.string.weekly_report_channel_description))
            .build()
        notificationManager.createNotificationChannel(channel)
    }

    companion object {
        const val WORK_NAME = "weekly_report"
        private const val CHANNEL_ID = "weekly_report"
        private const val NOTIFICATION_ID = 91_001
        private const val REQUEST_CODE = 91_002
    }
}
