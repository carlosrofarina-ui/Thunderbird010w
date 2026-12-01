package com.fsck.k9.ui.telegram

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import net.thunderbird.feature.ai.telegram.TelegramAlert
import net.thunderbird.feature.ai.telegram.TelegramMessaging

/**
 * Forwards an alert to Telegram in the background, so a slow or failing Bot API never blocks the follow-up, calendar
 * or phishing paths that call it. Failures are dropped silently: the alert was already shown in the app.
 *
 * Never logs the alert text, the bot token or the chat ID.
 */
class TelegramAlertForwarder(
    private val messaging: TelegramMessaging,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    @Suppress("TooGenericExceptionCaught", "SwallowedException")
    fun forward(alert: TelegramAlert) {
        if (!messaging.isAvailable()) return
        scope.launch {
            try {
                withTimeoutOrNull(TIMEOUT_MILLIS) { messaging.forward(alert) }
            } catch (e: Exception) {
                // Nothing to do: the alert is already visible in the app.
            }
        }
    }

    private companion object {
        const val TIMEOUT_MILLIS = 60_000L
    }
}
