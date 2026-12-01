package net.thunderbird.feature.ai.internal.usage

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.util.Locale
import net.thunderbird.feature.ai.internal.R

/**
 * Posts a single local notification when the AI spending reaches 80% of the monthly cap. Nothing leaves the device.
 */
internal class AndroidAiUsageNotifier(
    private val context: Context,
) : AiUsageNotifier {

    @SuppressLint("MissingPermission")
    override fun notifyWarning(totalUsd: Double, limitUsd: Double) {
        ensureChannel()

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ai_internal_ic_sparkle)
            .setContentTitle(context.getString(R.string.ai_internal_usage_notification_title))
            .setContentText(
                context.getString(
                    R.string.ai_internal_usage_notification_text,
                    formatUsd(totalUsd),
                    formatUsd(limitUsd),
                ),
            )
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (manager != null && manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        context.getString(R.string.ai_internal_usage_notification_channel),
                        NotificationManager.IMPORTANCE_DEFAULT,
                    ),
                )
            }
        }
    }

    private fun formatUsd(value: Double): String = String.format(Locale.US, "US$ %.2f", value)

    private companion object {
        const val CHANNEL_ID = "ai_usage"
        const val NOTIFICATION_ID = 80
    }
}
