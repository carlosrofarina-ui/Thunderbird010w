package net.thunderbird.feature.ai.internal.telegram

import android.content.Context
import net.thunderbird.feature.ai.internal.R
import net.thunderbird.feature.ai.telegram.TelegramAlert
import net.thunderbird.feature.ai.telegram.TelegramAlertType

/**
 * Builds the texts sent by the bot from string resources, so they follow the language of the app.
 */
internal interface TelegramTextProvider {
    fun testText(): String

    fun alertText(alert: TelegramAlert): String
}

internal class ResourceTelegramTextProvider(
    private val context: Context,
) : TelegramTextProvider {

    override fun testText(): String = context.getString(R.string.ai_internal_telegram_test_message)

    override fun alertText(alert: TelegramAlert): String {
        val label = context.getString(
            when (alert.type) {
                TelegramAlertType.ImportantEmail -> R.string.ai_internal_telegram_label_important
                TelegramAlertType.Appointment -> R.string.ai_internal_telegram_label_appointment
                TelegramAlertType.FollowUp -> R.string.ai_internal_telegram_label_follow_up
                TelegramAlertType.Phishing -> R.string.ai_internal_telegram_label_phishing
            },
        )
        val body = alert.body.trim()
        return if (body.isEmpty()) {
            context.getString(R.string.ai_internal_telegram_alert_format_short, label, alert.title)
        } else {
            context.getString(R.string.ai_internal_telegram_alert_format, label, alert.title, body)
        }
    }
}
