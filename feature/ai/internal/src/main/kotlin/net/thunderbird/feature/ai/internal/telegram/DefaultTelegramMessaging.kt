package net.thunderbird.feature.ai.internal.telegram

import kotlinx.coroutines.flow.first
import net.thunderbird.feature.ai.AiFeature
import net.thunderbird.feature.ai.AiFeatureAvailability
import net.thunderbird.feature.ai.internal.settings.AiSettingsRepository
import net.thunderbird.feature.ai.telegram.TelegramAlert
import net.thunderbird.feature.ai.telegram.TelegramAlertType
import net.thunderbird.feature.ai.telegram.TelegramMessaging
import net.thunderbird.feature.ai.telegram.TelegramPendingReply
import net.thunderbird.feature.ai.telegram.TelegramSendResult

/**
 * Forwards alerts with the saved settings and turns replies in the chat into pending e-mail replies.
 *
 * The bot token and the chat ID are read from the encrypted settings and never logged.
 */
internal class DefaultTelegramMessaging(
    private val availability: AiFeatureAvailability,
    private val settingsRepository: AiSettingsRepository,
    private val client: TelegramClient,
    private val stateStore: TelegramStateStore,
    private val textProvider: TelegramTextProvider,
) : TelegramMessaging {

    override fun isAvailable(): Boolean = availability.isAvailable(AiFeature.Messaging)

    @Suppress("ReturnCount")
    override suspend fun sendTest(botToken: String, chatId: String): TelegramSendResult {
        if (!isAvailable()) return TelegramSendResult.NotAvailable

        val token = botToken.trim()
        val chat = chatId.trim()
        if (token.isEmpty() || chat.isEmpty()) return TelegramSendResult.NotConfigured

        return client.sendMessage(token, chat, textProvider.testText()).toSendResult()
    }

    @Suppress("ReturnCount")
    override suspend fun forward(alert: TelegramAlert): TelegramSendResult {
        if (!isAvailable()) return TelegramSendResult.NotAvailable

        val settings = settingsRepository.settings.first()
        if (!settings.isTelegramActive) return TelegramSendResult.NotConfigured

        val dedupeKey = dedupeKeyOf(alert)
        if (dedupeKey != null && stateStore.isForwarded(dedupeKey)) return TelegramSendResult.Skipped

        val result = client.sendMessage(
            botToken = settings.telegramBotToken,
            chatId = settings.telegramChatId,
            text = textProvider.alertText(alert),
        )
        if (result is TelegramClientResult.Success) {
            dedupeKey?.let { stateStore.markForwarded(it) }
            alert.messageKey?.let { messageKey ->
                stateStore.saveTarget(
                    telegramMessageId = result.value,
                    target = TelegramForwardTarget(messageKey, alert.type),
                )
            }
        }
        return result.toSendResult()
    }

    @Suppress("ReturnCount")
    override suspend fun pollReplies(): List<TelegramPendingReply> {
        if (!isAvailable()) return emptyList()

        val settings = settingsRepository.settings.first()
        if (!settings.isTelegramActive) return emptyList()

        val result = client.getUpdates(
            botToken = settings.telegramBotToken,
            offset = stateStore.lastUpdateId() + 1,
        )
        val updates = (result as? TelegramClientResult.Success)?.value ?: return emptyList()
        if (updates.isEmpty()) return emptyList()

        stateStore.setLastUpdateId(updates.maxOf { it.updateId })

        return updates.mapNotNull { update ->
            val replyTo = update.replyToMessageId ?: return@mapNotNull null
            val target = stateStore.target(replyTo) ?: return@mapNotNull null
            val text = update.text?.trim().orEmpty()
            if (text.isEmpty()) return@mapNotNull null

            TelegramPendingReply(messageKey = target.messageKey, text = text, alertType = target.alertType)
        }
    }

    private fun TelegramClientResult<Long>.toSendResult(): TelegramSendResult = when (this) {
        is TelegramClientResult.Success -> TelegramSendResult.Sent
        is TelegramClientResult.Failure -> TelegramSendResult.Failed(reason)
    }

    private fun dedupeKeyOf(alert: TelegramAlert): String? {
        val messageKey = alert.messageKey ?: return null
        return when (alert.type) {
            TelegramAlertType.ImportantEmail, TelegramAlertType.Phishing -> "${alert.type.name}|$messageKey"
            TelegramAlertType.Appointment, TelegramAlertType.FollowUp -> null
        }
    }
}
