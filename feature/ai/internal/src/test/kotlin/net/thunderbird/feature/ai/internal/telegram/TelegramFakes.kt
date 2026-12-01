package net.thunderbird.feature.ai.internal.telegram

import net.thunderbird.feature.ai.telegram.TelegramAlert
import net.thunderbird.feature.ai.telegram.TelegramFailure
import net.thunderbird.feature.ai.telegram.TelegramMessaging
import net.thunderbird.feature.ai.telegram.TelegramPendingReply
import net.thunderbird.feature.ai.telegram.TelegramScheduler
import net.thunderbird.feature.ai.telegram.TelegramSendResult

internal class FakeTelegramClient(
    private val sendResult: TelegramClientResult<Long> = TelegramClientResult.Success(1L),
    private val updatesResult: TelegramClientResult<List<TelegramIncomingMessage>> =
        TelegramClientResult.Success(emptyList()),
) : TelegramClient {
    val sent = mutableListOf<SentMessage>()
    val requestedOffsets = mutableListOf<Long>()

    override suspend fun sendMessage(
        botToken: String,
        chatId: String,
        text: String,
    ): TelegramClientResult<Long> {
        sent.add(SentMessage(botToken, chatId, text))
        return sendResult
    }

    override suspend fun getUpdates(
        botToken: String,
        offset: Long,
    ): TelegramClientResult<List<TelegramIncomingMessage>> {
        requestedOffsets.add(offset)
        return updatesResult
    }

    data class SentMessage(val botToken: String, val chatId: String, val text: String)
}

internal class FakeTelegramStateStore : TelegramStateStore {
    private var updateId = 0L
    private val targets = mutableMapOf<Long, TelegramForwardTarget>()
    private val forwarded = mutableSetOf<String>()

    override suspend fun lastUpdateId(): Long = updateId

    override suspend fun setLastUpdateId(updateId: Long) {
        this.updateId = updateId
    }

    override suspend fun saveTarget(telegramMessageId: Long, target: TelegramForwardTarget) {
        targets[telegramMessageId] = target
    }

    override suspend fun target(telegramMessageId: Long): TelegramForwardTarget? = targets[telegramMessageId]

    override suspend fun isForwarded(key: String): Boolean = key in forwarded

    override suspend fun markForwarded(key: String): Boolean = forwarded.add(key)
}

internal class FakeTelegramTextProvider : TelegramTextProvider {
    override fun testText(): String = "test"

    override fun alertText(alert: TelegramAlert): String = "${alert.type}:${alert.title}:${alert.body}"
}

internal fun telegramFailureResult(): TelegramClientResult<Long> =
    TelegramClientResult.Failure(TelegramFailure.Network)

internal class FakeTelegramMessaging(
    private val available: Boolean = true,
    private val testResult: TelegramSendResult = TelegramSendResult.Sent,
) : TelegramMessaging {
    val tests = mutableListOf<Pair<String, String>>()

    override fun isAvailable(): Boolean = available

    override suspend fun sendTest(botToken: String, chatId: String): TelegramSendResult {
        tests.add(botToken to chatId)
        return testResult
    }

    override suspend fun forward(alert: TelegramAlert): TelegramSendResult = TelegramSendResult.Sent

    override suspend fun pollReplies(): List<TelegramPendingReply> = emptyList()
}

internal class FakeTelegramScheduler : TelegramScheduler {
    val applied = mutableListOf<Boolean>()

    override fun apply(enabled: Boolean) {
        applied.add(enabled)
    }
}
