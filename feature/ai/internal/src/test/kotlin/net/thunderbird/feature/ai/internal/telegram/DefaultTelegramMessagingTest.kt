package net.thunderbird.feature.ai.internal.telegram

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isTrue
import kotlinx.coroutines.test.runTest
import net.thunderbird.feature.ai.internal.FakeAiFeatureAvailability
import net.thunderbird.feature.ai.internal.FakeAiSettingsRepository
import net.thunderbird.feature.ai.internal.settings.AiSettings
import net.thunderbird.feature.ai.telegram.TelegramAlert
import net.thunderbird.feature.ai.telegram.TelegramAlertType
import net.thunderbird.feature.ai.telegram.TelegramFailure
import net.thunderbird.feature.ai.telegram.TelegramPendingReply
import net.thunderbird.feature.ai.telegram.TelegramSendResult
import org.junit.Test

class DefaultTelegramMessagingTest {

    private val stateStore = FakeTelegramStateStore()
    private val client = FakeTelegramClient()
    private val settingsRepository = FakeAiSettingsRepository(configuredSettings())

    @Test
    fun `should refuse when the feature is unavailable`() = runTest {
        // Arrange
        val testSubject = createTestSubject(available = false)

        // Act
        val result = testSubject.forward(alert())

        // Assert
        assertThat(result).isEqualTo(TelegramSendResult.NotAvailable)
        assertThat(client.sent).isEmpty()
    }

    @Test
    fun `should refuse when the telegram settings are incomplete`() = runTest {
        // Arrange
        val repository = FakeAiSettingsRepository(AiSettings(telegramEnabled = true))
        val testSubject = createTestSubject(repository = repository)

        // Act
        val result = testSubject.forward(alert())

        // Assert
        assertThat(result).isEqualTo(TelegramSendResult.NotConfigured)
        assertThat(client.sent).isEmpty()
    }

    @Test
    fun `should send a test message with the typed values`() = runTest {
        // Arrange
        val testSubject = createTestSubject()

        // Act
        val result = testSubject.sendTest(" typed-token ", " typed-chat ")

        // Assert
        assertThat(result).isEqualTo(TelegramSendResult.Sent)
        assertThat(client.sent).containsExactly(
            FakeTelegramClient.SentMessage("typed-token", "typed-chat", "test"),
        )
    }

    @Test
    fun `should refuse a test without token or chat id`() = runTest {
        // Arrange
        val testSubject = createTestSubject()

        // Act
        val result = testSubject.sendTest("", "typed-chat")

        // Assert
        assertThat(result).isEqualTo(TelegramSendResult.NotConfigured)
        assertThat(client.sent).isEmpty()
    }

    @Test
    fun `should forward and remember the mapping to the original message`() = runTest {
        // Arrange
        val testSubject = createTestSubject()

        // Act
        val result = testSubject.forward(alert(messageKey = "message-key"))

        // Assert
        assertThat(result).isEqualTo(TelegramSendResult.Sent)
        assertThat(client.sent).containsExactly(
            FakeTelegramClient.SentMessage("test-token", "test-chat", "ImportantEmail:Subject:Body"),
        )
        assertThat(stateStore.target(1L)).isEqualTo(
            TelegramForwardTarget("message-key", TelegramAlertType.ImportantEmail),
        )
        assertThat(stateStore.isForwarded("ImportantEmail|message-key")).isTrue()
    }

    @Test
    fun `should skip an important message that was already forwarded`() = runTest {
        // Arrange
        val testSubject = createTestSubject()

        // Act
        testSubject.forward(alert(messageKey = "message-key"))
        val result = testSubject.forward(alert(messageKey = "message-key"))

        // Assert
        assertThat(result).isEqualTo(TelegramSendResult.Skipped)
        assertThat(client.sent).containsExactly(
            FakeTelegramClient.SentMessage("test-token", "test-chat", "ImportantEmail:Subject:Body"),
        )
    }

    @Test
    fun `should not mark the alert as forwarded when sending fails`() = runTest {
        // Arrange
        val failingClient = FakeTelegramClient(sendResult = telegramFailureResult())
        val testSubject = createTestSubject(client = failingClient)

        // Act
        val result = testSubject.forward(alert(messageKey = "message-key"))

        // Assert
        assertThat(result).isEqualTo(TelegramSendResult.Failed(TelegramFailure.Network))
        assertThat(stateStore.isForwarded("ImportantEmail|message-key")).isEqualTo(false)
    }

    @Test
    fun `should map a reply to the original message and advance the offset`() = runTest {
        // Arrange
        stateStore.saveTarget(42L, TelegramForwardTarget("message-key", TelegramAlertType.ImportantEmail))
        val replyingClient = FakeTelegramClient(
            updatesResult = TelegramClientResult.Success(
                listOf(TelegramIncomingMessage(updateId = 7, messageId = 9, replyToMessageId = 42, text = " ok ")),
            ),
        )
        val testSubject = createTestSubject(client = replyingClient)

        // Act
        val result = testSubject.pollReplies()

        // Assert
        assertThat(result).containsExactly(
            TelegramPendingReply("message-key", "ok", TelegramAlertType.ImportantEmail),
        )
        assertThat(replyingClient.requestedOffsets).containsExactly(1L)
        assertThat(stateStore.lastUpdateId()).isEqualTo(7)
    }

    @Test
    fun `should ignore a reply that does not match a forwarded message`() = runTest {
        // Arrange
        val replyingClient = FakeTelegramClient(
            updatesResult = TelegramClientResult.Success(
                listOf(TelegramIncomingMessage(updateId = 3, messageId = 9, replyToMessageId = 99, text = "hi")),
            ),
        )
        val testSubject = createTestSubject(client = replyingClient)

        // Act
        val result = testSubject.pollReplies()

        // Assert
        assertThat(result).isEmpty()
        assertThat(stateStore.lastUpdateId()).isEqualTo(3)
    }

    @Test
    fun `should ignore replies when telegram is not configured`() = runTest {
        // Arrange
        val repository = FakeAiSettingsRepository(AiSettings())
        val testSubject = createTestSubject(repository = repository)

        // Act
        val result = testSubject.pollReplies()

        // Assert
        assertThat(result).isEmpty()
    }

    private fun createTestSubject(
        available: Boolean = true,
        repository: FakeAiSettingsRepository = settingsRepository,
        client: FakeTelegramClient = this.client,
    ) = DefaultTelegramMessaging(
        availability = FakeAiFeatureAvailability(isAvailable = available),
        settingsRepository = repository,
        client = client,
        stateStore = stateStore,
        textProvider = FakeTelegramTextProvider(),
    )

    private fun alert(messageKey: String? = null) = TelegramAlert(
        type = TelegramAlertType.ImportantEmail,
        title = "Subject",
        body = "Body",
        messageKey = messageKey,
    )

    private companion object {
        fun configuredSettings() = AiSettings(
            telegramEnabled = true,
            telegramBotToken = "test-token",
            telegramChatId = "test-chat",
        )
    }
}
