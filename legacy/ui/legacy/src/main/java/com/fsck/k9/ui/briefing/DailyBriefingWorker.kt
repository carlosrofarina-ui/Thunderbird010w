package com.fsck.k9.ui.briefing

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
import kotlinx.coroutines.flow.first
import net.thunderbird.feature.ai.AiFeature
import net.thunderbird.feature.ai.AiFeatureAvailability
import net.thunderbird.feature.ai.briefing.DailyBriefingSettingsRepository
import com.fsck.k9.ui.R

/**
 * Publishes the daily briefing notification at the time chosen by the user. The screen opened from the notification
 * collects the data and asks the AI for the summary, so the background work stays short.
 *
 * IMPORTANT: K9WorkerFactory only builds workers from the `com.fsck.k9` package. Keep this class there, and keep
 * its name: queued work refers to it by name.
 */
class DailyBriefingWorker(
    context: Context,
    parameters: WorkerParameters,
    private val availability: AiFeatureAvailability,
    private val settingsRepository: DailyBriefingSettingsRepository,
    private val notificationResourceProvider: NotificationResourceProvider,
    private val notificationManager: NotificationManagerCompat,
) : CoroutineWorker(context, parameters) {

    @Suppress("ReturnCount")
    override suspend fun doWork(): Result {
        val settings = settingsRepository.settings.first()
        if (!availability.isAvailable(AiFeature.Briefing) || !settings.enabled || !settings.isValid) {
            return Result.success()
        }
        if (!notificationManager.areNotificationsEnabled()) return Result.success()

        createChannel()
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(notificationResourceProvider.iconNewMail)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentTitle(applicationContext.getString(R.string.daily_briefing_notification_title))
            .setContentText(applicationContext.getString(R.string.daily_briefing_notification_text))
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(applicationContext.getString(R.string.daily_briefing_notification_text)),
            )
            .setAutoCancel(true)
            .setContentIntent(openBriefingIntent())
            .build()

        try {
            notificationManager.notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Notifications are not allowed. Nothing else to do.
        }
        return Result.success()
    }

    private fun openBriefingIntent(): PendingIntent {
        val intent = FeatureLauncherActivity.getIntent(
            context = applicationContext,
            target = FeatureLauncherTarget.DailyBriefing,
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
            .setName(applicationContext.getString(R.string.daily_briefing_channel_name))
            .setDescription(applicationContext.getString(R.string.daily_briefing_channel_description))
            .build()
        notificationManager.createNotificationChannel(channel)
    }

    companion object {
        const val WORK_NAME = "daily_briefing"
        private const val CHANNEL_ID = "daily_briefing"
        private const val NOTIFICATION_ID = 75_001
        private const val REQUEST_CODE = 75_002
    }
}
