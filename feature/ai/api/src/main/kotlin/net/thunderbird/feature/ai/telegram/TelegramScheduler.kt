package net.thunderbird.feature.ai.telegram

/**
 * Keeps the periodic check of the Telegram chat in line with the saved settings.
 */
interface TelegramScheduler {
    /**
     * Schedules the periodic reply check and the forwarding of important messages when [enabled] is `true`,
     * and cancels it otherwise.
     */
    fun apply(enabled: Boolean)
}
