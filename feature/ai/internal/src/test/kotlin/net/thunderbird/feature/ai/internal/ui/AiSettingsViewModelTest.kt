package net.thunderbird.feature.ai.internal.ui

import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import net.thunderbird.components.ui.testing.coroutines.MainDispatcherHelper
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.briefing.DailyBriefingSettings
import net.thunderbird.feature.ai.briefing.DailyBriefingSettingsRepository
import net.thunderbird.feature.ai.internal.FakeAiChatClient
import net.thunderbird.feature.ai.internal.FakeAiSettingsRepository
import net.thunderbird.feature.ai.internal.client.AiConnection
import net.thunderbird.feature.ai.internal.settings.AiSettings
import net.thunderbird.feature.ai.internal.telegram.FakeTelegramMessaging
import net.thunderbird.feature.ai.internal.telegram.FakeTelegramScheduler
import net.thunderbird.feature.ai.internal.ui.AiSettingsContract.ConnectionTest
import net.thunderbird.feature.ai.internal.ui.AiSettingsContract.Effect
import net.thunderbird.feature.ai.internal.ui.AiSettingsContract.Event
import net.thunderbird.feature.ai.internal.ui.AiSettingsContract.TelegramTest
import net.thunderbird.feature.ai.internal.usage.AiUsageTotals
import net.thunderbird.feature.ai.internal.usage.FakeAiUsageRepository
import net.thunderbird.feature.ai.telegram.TelegramFailure
import net.thunderbird.feature.ai.telegram.TelegramSendResult
import net.thunderbird.feature.mail.message.autocalendar.TaskSettings
import net.thunderbird.feature.mail.message.autocalendar.TaskSettingsRepository

@OptIn(ExperimentalCoroutinesApi::class)
class AiSettingsViewModelTest {

    private val mainDispatcher = MainDispatcherHelper(UnconfinedTestDispatcher())
    private val savedSettings = AiSettings(
        isEnabled = true,
        baseUrl = "https://example.com/v1",
        model = "some/model",
        apiKey = "key",
    )

    @BeforeTest
    fun setUp() {
        mainDispatcher.setUp()
    }

    @AfterTest
    fun tearDown() {
        mainDispatcher.tearDown()
    }

    @Test
    fun `should show the saved settings`() = runTest {
        // Arrange
        val testSubject = createTestSubject()

        // Act
        val state = testSubject.state.value

        // Assert
        assertThat(state.isEnabled).isTrue()
        assertThat(state.isThreadSummaryEnabled).isTrue()
        assertThat(state.quickRepliesEnabled).isTrue()
        assertThat(state.baseUrl).isEqualTo("https://example.com/v1")
        assertThat(state.model).isEqualTo("some/model")
        assertThat(state.apiKey).isEqualTo("key")
    }

    @Test
    fun `should save the edited settings when save is clicked`() = runTest {
        // Arrange
        val repository = FakeAiSettingsRepository(savedSettings)
        val testSubject = createTestSubject(repository = repository)

        // Act
        testSubject.event(Event.OnModelChange("other/model"))
        testSubject.event(Event.OnEnabledChange(false))
        testSubject.event(Event.OnSaveClick)

        // Assert
        assertThat(repository.saved).containsExactly(savedSettings.copy(isEnabled = false, model = "other/model"))
        assertThat(testSubject.state.value.isSaved).isTrue()
    }

    @Test
    fun `should save the conversation summary switch`() = runTest {
        // Arrange
        val repository = FakeAiSettingsRepository(savedSettings)
        val testSubject = createTestSubject(repository = repository)

        // Act
        testSubject.event(Event.OnThreadSummaryEnabledChange(false))
        testSubject.event(Event.OnSaveClick)

        // Assert
        assertThat(repository.saved).containsExactly(savedSettings.copy(isThreadSummaryEnabled = false))
    }

    @Test
    fun `should save the quick replies switch`() = runTest {
        // Arrange
        val repository = FakeAiSettingsRepository(savedSettings)
        val testSubject = createTestSubject(repository = repository)

        // Act
        testSubject.event(Event.OnQuickRepliesChange(false))
        testSubject.event(Event.OnSaveClick)

        // Assert
        assertThat(repository.saved).containsExactly(savedSettings.copy(quickRepliesEnabled = false))
    }

    @Test
    fun `should show the saved quick replies switch`() = runTest {
        // Arrange
        val repository = FakeAiSettingsRepository(savedSettings.copy(quickRepliesEnabled = false))

        // Act
        val state = createTestSubject(repository = repository).state.value

        // Assert
        assertThat(state.quickRepliesEnabled).isFalse()
    }

    @Test
    fun `should save the tasks switch`() = runTest {
        // Arrange
        val tasksRepository = FakeTaskSettingsRepository()
        val testSubject = createTestSubject(tasksRepository = tasksRepository)

        // Act
        testSubject.event(Event.OnTasksEnabledChange(false))
        testSubject.event(Event.OnSaveClick)

        // Assert
        assertThat(tasksRepository.current.enabled).isFalse()
    }

    @Test
    fun `should show and save the daily briefing settings`() = runTest {
        // Arrange
        val briefingRepository = FakeDailyBriefingSettingsRepository(
            DailyBriefingSettings(enabled = false, hour = 18, minute = 5),
        )
        val testSubject = createTestSubject(briefingRepository = briefingRepository)

        // Act
        val state = testSubject.state.value
        testSubject.event(Event.OnBriefingEnabledChange(true))
        testSubject.event(Event.OnBriefingHourChange(7))
        testSubject.event(Event.OnBriefingMinuteChange(45))
        testSubject.event(Event.OnSaveClick)

        // Assert
        assertThat(state.briefingEnabled).isFalse()
        assertThat(state.briefingHour).isEqualTo(18)
        assertThat(state.briefingMinute).isEqualTo(5)
        assertThat(briefingRepository.saved).isEqualTo(
            listOf(DailyBriefingSettings(enabled = true, hour = 7, minute = 45)),
        )
    }

    @Test
    fun `should not save and should flag the address when it is not secure`() = runTest {
        // Arrange
        val repository = FakeAiSettingsRepository(savedSettings)
        val testSubject = createTestSubject(repository = repository)

        // Act
        testSubject.event(Event.OnBaseUrlChange("http://example.com/v1"))
        testSubject.event(Event.OnSaveClick)

        // Assert
        assertThat(repository.saved).isEmpty()
        assertThat(testSubject.state.value.isBaseUrlInvalid).isTrue()
        assertThat(testSubject.state.value.isSaved).isFalse()
    }

    @Test
    fun `should report success when the connection test completes`() = runTest {
        // Arrange
        val chatClient = FakeAiChatClient()
        val testSubject = createTestSubject(chatClient = chatClient)

        // Act
        testSubject.event(Event.OnApiKeyChange("typed-key"))
        testSubject.event(Event.OnTestConnectionClick)

        // Assert
        assertThat(testSubject.state.value.connectionTest).isEqualTo(ConnectionTest.Success)
        assertThat(chatClient.connections).containsExactly(
            AiConnection(baseUrl = "https://example.com/v1", model = "some/model", apiKey = "typed-key"),
        )
    }

    @Test
    fun `should report the error when the connection test fails`() = runTest {
        // Arrange
        val chatClient = FakeAiChatClient(results = listOf(AiTextResult.Failed(AiError.Unauthorized)))
        val testSubject = createTestSubject(chatClient = chatClient)

        // Act
        testSubject.event(Event.OnTestConnectionClick)

        // Assert
        assertThat(testSubject.state.value.connectionTest)
            .isEqualTo(ConnectionTest.Failure(AiError.Unauthorized))
    }

    @Test
    fun `should not contact the provider when the key is missing`() = runTest {
        // Arrange
        val chatClient = FakeAiChatClient()
        val testSubject = createTestSubject(chatClient = chatClient)

        // Act
        testSubject.event(Event.OnApiKeyChange(""))
        testSubject.event(Event.OnTestConnectionClick)

        // Assert
        assertThat(chatClient.requests).isEmpty()
        assertThat(testSubject.state.value.connectionTest)
            .isEqualTo(ConnectionTest.Failure(AiError.NotConfigured))
    }

    @Test
    fun `should clear the test result when a field is edited`() = runTest {
        // Arrange
        val testSubject = createTestSubject()
        testSubject.event(Event.OnTestConnectionClick)

        // Act
        testSubject.event(Event.OnModelChange("other/model"))

        // Assert
        assertThat(testSubject.state.value.connectionTest).isEqualTo(ConnectionTest.Idle)
    }

    @Test
    fun `should navigate back when back is clicked`() = runTest {
        // Arrange
        val testSubject = createTestSubject()

        testSubject.effect.test {
            // Act
            testSubject.event(Event.OnBackClick)

            // Assert
            assertThat(awaitItem()).isEqualTo(Effect.NavigateBack)
        }
    }

    @Test
    fun `should show the saved telegram settings`() = runTest {
        // Arrange
        val repository = FakeAiSettingsRepository(
            savedSettings.copy(telegramEnabled = false, telegramBotToken = "test-token", telegramChatId = "test-chat"),
        )

        // Act
        val state = createTestSubject(repository = repository).state.value

        // Assert
        assertThat(state.telegramEnabled).isFalse()
        assertThat(state.telegramBotToken).isEqualTo("test-token")
        assertThat(state.telegramChatId).isEqualTo("test-chat")
    }

    @Test
    fun `should save the telegram settings and schedule the worker`() = runTest {
        // Arrange
        val repository = FakeAiSettingsRepository(savedSettings)
        val scheduler = FakeTelegramScheduler()
        val testSubject = createTestSubject(repository = repository, scheduler = scheduler)

        // Act
        testSubject.event(Event.OnTelegramBotTokenChange(" test-token "))
        testSubject.event(Event.OnTelegramChatIdChange("test-chat"))
        testSubject.event(Event.OnSaveClick)

        // Assert
        assertThat(repository.saved.last().telegramBotToken).isEqualTo("test-token")
        assertThat(repository.saved.last().telegramChatId).isEqualTo("test-chat")
        assertThat(scheduler.applied).containsExactly(true)
    }

    @Test
    fun `should cancel the worker when the telegram token is cleared`() = runTest {
        // Arrange
        val repository = FakeAiSettingsRepository(
            savedSettings.copy(telegramBotToken = "test-token", telegramChatId = "test-chat"),
        )
        val scheduler = FakeTelegramScheduler()
        val testSubject = createTestSubject(repository = repository, scheduler = scheduler)

        // Act
        testSubject.event(Event.OnTelegramBotTokenChange(""))
        testSubject.event(Event.OnSaveClick)

        // Assert
        assertThat(scheduler.applied).containsExactly(false)
    }

    @Test
    fun `should not schedule the worker when messaging is not available`() = runTest {
        // Arrange
        val repository = FakeAiSettingsRepository(
            savedSettings.copy(telegramBotToken = "test-token", telegramChatId = "test-chat"),
        )
        val scheduler = FakeTelegramScheduler()
        val testSubject = createTestSubject(
            repository = repository,
            messaging = FakeTelegramMessaging(available = false),
            scheduler = scheduler,
        )

        // Act
        testSubject.event(Event.OnSaveClick)

        // Assert
        assertThat(scheduler.applied).containsExactly(false)
    }

    @Test
    fun `should send the telegram test with the typed values`() = runTest {
        // Arrange
        val messaging = FakeTelegramMessaging()
        val testSubject = createTestSubject(messaging = messaging)
        testSubject.event(Event.OnTelegramBotTokenChange("test-token"))
        testSubject.event(Event.OnTelegramChatIdChange("test-chat"))

        // Act
        testSubject.event(Event.OnTelegramTestClick)

        // Assert
        assertThat(messaging.tests).containsExactly("test-token" to "test-chat")
        assertThat(testSubject.state.value.telegramTest).isEqualTo(TelegramTest.Success)
    }

    @Test
    fun `should report the telegram test failure`() = runTest {
        // Arrange
        val messaging = FakeTelegramMessaging(
            testResult = TelegramSendResult.Failed(TelegramFailure.Unauthorized),
        )
        val testSubject = createTestSubject(messaging = messaging)

        // Act
        testSubject.event(Event.OnTelegramTestClick)

        // Assert
        assertThat(testSubject.state.value.telegramTest)
            .isEqualTo(TelegramTest.Failure(TelegramFailure.Unauthorized))
    }

    @Test
    fun `should report not configured when the telegram fields are empty`() = runTest {
        // Arrange
        val messaging = FakeTelegramMessaging(testResult = TelegramSendResult.NotConfigured)
        val testSubject = createTestSubject(messaging = messaging)

        // Act
        testSubject.event(Event.OnTelegramTestClick)

        // Assert
        assertThat(testSubject.state.value.telegramTest).isEqualTo(TelegramTest.NotConfigured)
    }

    @Test
    fun `should clear the telegram test result when a field is edited`() = runTest {
        // Arrange
        val testSubject = createTestSubject()
        testSubject.event(Event.OnTelegramTestClick)

        // Act
        testSubject.event(Event.OnTelegramChatIdChange("other-chat"))

        // Assert
        assertThat(testSubject.state.value.telegramTest).isEqualTo(TelegramTest.Idle)
    }

    @Test
    fun `should keep the monthly limit when saving the settings`() = runTest {
        val repository = FakeAiSettingsRepository(savedSettings.copy(monthlyLimitUsd = 3.0))
        val testSubject = createTestSubject(repository = repository)

        testSubject.event(Event.OnModelChange("other/model"))
        testSubject.event(Event.OnSaveClick)

        assertThat(repository.saved.single().monthlyLimitUsd).isEqualTo(3.0)
    }

    @Test
    fun `should warn in the settings when the usage is above 80 percent`() = runTest {
        val usageRepository = FakeAiUsageRepository().apply {
            totalsOverride = AiUsageTotals(totalUsd = 0.9)
        }

        val testSubject = createTestSubject(
            repository = FakeAiSettingsRepository(savedSettings.copy(monthlyLimitUsd = 1.0)),
            usageRepository = usageRepository,
        )

        assertThat(testSubject.state.value.usageWarning).isTrue()
    }

    private fun createTestSubject(
        repository: FakeAiSettingsRepository = FakeAiSettingsRepository(savedSettings),
        chatClient: FakeAiChatClient = FakeAiChatClient(),
        messaging: FakeTelegramMessaging = FakeTelegramMessaging(),
        scheduler: FakeTelegramScheduler = FakeTelegramScheduler(),
        tasksRepository: FakeTaskSettingsRepository = FakeTaskSettingsRepository(),
        briefingRepository: FakeDailyBriefingSettingsRepository = FakeDailyBriefingSettingsRepository(),
        usageRepository: FakeAiUsageRepository = FakeAiUsageRepository(),
    ) = AiSettingsViewModel(
        settingsRepository = repository,
        chatClient = chatClient,
        telegramMessaging = messaging,
        telegramScheduler = scheduler,
        tasksSettingsRepository = tasksRepository,
        briefingSettingsRepository = briefingRepository,
        usageRepository = usageRepository,
    )
}

private class FakeDailyBriefingSettingsRepository(
    initial: DailyBriefingSettings = DailyBriefingSettings(),
) : DailyBriefingSettingsRepository {
    private val state = MutableStateFlow(initial)
    val saved = mutableListOf<DailyBriefingSettings>()

    override val settings: Flow<DailyBriefingSettings> = state

    override suspend fun save(settings: DailyBriefingSettings) {
        saved.add(settings)
        state.value = settings
    }
}

private class FakeTaskSettingsRepository : TaskSettingsRepository {
    private val state = MutableStateFlow(TaskSettings())

    val current: TaskSettings
        get() = state.value

    override val settings: Flow<TaskSettings> = state

    override suspend fun update(transform: (TaskSettings) -> TaskSettings) {
        state.value = transform(state.value)
    }
}
