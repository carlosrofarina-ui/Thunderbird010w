package net.thunderbird.feature.ai.internal.ui

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiPurpose
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.briefing.DailyBriefingSettings
import net.thunderbird.feature.ai.briefing.DailyBriefingSettingsRepository
import net.thunderbird.feature.ai.internal.client.AiChatClient
import net.thunderbird.feature.ai.internal.client.AiConnection
import net.thunderbird.feature.ai.internal.settings.AiSettings
import net.thunderbird.feature.ai.internal.settings.AiSettingsRepository
import net.thunderbird.feature.ai.internal.ui.AiSettingsContract.ConnectionTest
import net.thunderbird.feature.ai.internal.ui.AiSettingsContract.Effect
import net.thunderbird.feature.ai.internal.ui.AiSettingsContract.Event
import net.thunderbird.feature.ai.internal.ui.AiSettingsContract.State
import net.thunderbird.feature.ai.internal.ui.AiSettingsContract.TelegramTest
import net.thunderbird.feature.ai.internal.usage.AiUsageRepository
import net.thunderbird.feature.ai.telegram.TelegramMessaging
import net.thunderbird.feature.ai.telegram.TelegramScheduler
import net.thunderbird.feature.ai.telegram.TelegramSendResult
import net.thunderbird.feature.mail.message.autocalendar.TaskSettingsRepository

internal class AiSettingsViewModel(
    private val settingsRepository: AiSettingsRepository,
    private val chatClient: AiChatClient,
    private val telegramMessaging: TelegramMessaging,
    private val telegramScheduler: TelegramScheduler,
    private val tasksSettingsRepository: TaskSettingsRepository? = null,
    private val briefingSettingsRepository: DailyBriefingSettingsRepository? = null,
    private val usageRepository: AiUsageRepository? = null,
) : AiSettingsContract.ViewModel(initialState = State()) {

    private var connectionTestJob: Job? = null
    private var telegramTestJob: Job? = null

    init {
        viewModelScope.launch {
            val settings = settingsRepository.settings.first()
            val tasksEnabled = tasksSettingsRepository?.settings?.first()?.enabled
            val briefing = briefingSettingsRepository?.settings?.first()
            val usageTotal = usageRepository?.totals(System.currentTimeMillis(), java.time.ZoneId.systemDefault())
                ?.totalUsd
            updateState {
                it.copy(
                    usageWarning = settings.hasMonthlyLimit &&
                        (usageTotal ?: 0.0) >= settings.monthlyLimitUsd * USAGE_WARNING_FRACTION,
                    isEnabled = settings.isEnabled,
                    isThreadSummaryEnabled = settings.isThreadSummaryEnabled,
                    quickRepliesEnabled = settings.quickRepliesEnabled,
                    isTasksEnabled = tasksEnabled ?: it.isTasksEnabled,
                    briefingEnabled = briefing?.enabled ?: it.briefingEnabled,
                    briefingHour = briefing?.hour ?: it.briefingHour,
                    briefingMinute = briefing?.minute ?: it.briefingMinute,
                    baseUrl = settings.baseUrl,
                    model = settings.model,
                    apiKey = settings.apiKey,
                    telegramEnabled = settings.telegramEnabled,
                    telegramBotToken = settings.telegramBotToken,
                    telegramChatId = settings.telegramChatId,
                )
            }
        }
    }

    override fun event(event: Event) {
        when (event) {
            Event.OnTelegramTestClick -> testTelegram()
            Event.OnSaveClick -> save()
            Event.OnTestConnectionClick -> testConnection()
            Event.OnBackClick -> emitEffect(Effect.NavigateBack)
            else -> handleEditEvent(event)
        }
    }

    private fun handleEditEvent(event: Event) {
        when (event) {
            is Event.OnEnabledChange -> edit { it.copy(isEnabled = event.isEnabled) }
            is Event.OnThreadSummaryEnabledChange -> edit { it.copy(isThreadSummaryEnabled = event.isEnabled) }
            is Event.OnQuickRepliesChange -> edit { it.copy(quickRepliesEnabled = event.isEnabled) }
            is Event.OnTasksEnabledChange -> edit { it.copy(isTasksEnabled = event.isEnabled) }
            is Event.OnBriefingEnabledChange -> edit { it.copy(briefingEnabled = event.isEnabled) }
            is Event.OnBriefingHourChange -> edit { it.copy(briefingHour = event.hour) }
            is Event.OnBriefingMinuteChange -> edit { it.copy(briefingMinute = event.minute) }
            is Event.OnBaseUrlChange -> edit { it.copy(baseUrl = event.baseUrl, isBaseUrlInvalid = false) }
            is Event.OnModelChange -> edit { it.copy(model = event.model) }
            is Event.OnApiKeyChange -> edit { it.copy(apiKey = event.apiKey) }
            is Event.OnTelegramEnabledChange -> edit { it.copy(telegramEnabled = event.isEnabled) }
            is Event.OnTelegramBotTokenChange -> edit { it.copy(telegramBotToken = event.botToken) }
            is Event.OnTelegramChatIdChange -> edit { it.copy(telegramChatId = event.chatId) }
            else -> Unit
        }
    }

    private fun handleBriefingEvent(event: Event) {
        when (event) {
            is Event.OnBriefingEnabledChange -> edit { it.copy(briefingEnabled = event.isEnabled) }
            is Event.OnBriefingHourChange -> edit { it.copy(briefingHour = event.hour) }
            is Event.OnBriefingMinuteChange -> edit { it.copy(briefingMinute = event.minute) }
            else -> Unit
        }
    }

    private fun edit(transform: (State) -> State) {
        connectionTestJob?.cancel()
        telegramTestJob?.cancel()
        updateState {
            transform(it).copy(
                isSaved = false,
                connectionTest = ConnectionTest.Idle,
                telegramTest = TelegramTest.Idle,
            )
        }
    }

    private fun save() {
        val current = state.value
        if (!AiSettings.isBaseUrlValid(current.baseUrl)) {
            updateState { it.copy(isBaseUrlInvalid = true) }
            return
        }

        viewModelScope.launch {
            val existing = settingsRepository.settings.first()
            val settings = current.toSettings().copy(monthlyLimitUsd = existing.monthlyLimitUsd)
            settingsRepository.save(settings)
            telegramScheduler.apply(telegramMessaging.isAvailable() && settings.isTelegramActive)
            tasksSettingsRepository?.update { it.copy(enabled = current.isTasksEnabled) }
            briefingSettingsRepository?.save(
                DailyBriefingSettings(
                    enabled = current.briefingEnabled,
                    hour = current.briefingHour,
                    minute = current.briefingMinute,
                ),
            )
            updateState { it.copy(isSaved = true) }
        }
    }

    private fun testConnection() {
        val settings = state.value.toSettings()
        if (!AiSettings.isBaseUrlValid(settings.baseUrl)) {
            updateState { it.copy(isBaseUrlInvalid = true) }
            return
        }
        if (!settings.isComplete) {
            updateState { it.copy(connectionTest = ConnectionTest.Failure(AiError.NotConfigured)) }
            return
        }

        connectionTestJob?.cancel()
        updateState { it.copy(connectionTest = ConnectionTest.Running) }
        connectionTestJob = viewModelScope.launch {
            val result = chatClient.streamChat(
                connection = AiConnection(
                    baseUrl = settings.baseUrl.trim(),
                    model = settings.model.trim(),
                    apiKey = settings.apiKey,
                ),
                request = AiTextRequest(
                    instruction = TEST_INSTRUCTION,
                    content = TEST_CONTENT,
                    purpose = AiPurpose.ConnectionTest,
                ),
            ).first { it !is AiTextResult.Delta }

            updateState {
                it.copy(
                    connectionTest = when (result) {
                        is AiTextResult.Failed -> ConnectionTest.Failure(result.error)
                        else -> ConnectionTest.Success
                    },
                )
            }
        }
    }

    private fun testTelegram() {
        val current = state.value
        telegramTestJob?.cancel()
        updateState { it.copy(telegramTest = TelegramTest.Running) }
        telegramTestJob = viewModelScope.launch {
            val result = telegramMessaging.sendTest(current.telegramBotToken, current.telegramChatId)
            updateState {
                it.copy(
                    telegramTest = when (result) {
                        TelegramSendResult.Sent, TelegramSendResult.Skipped -> TelegramTest.Success
                        TelegramSendResult.NotConfigured, TelegramSendResult.NotAvailable -> TelegramTest.NotConfigured
                        is TelegramSendResult.Failed -> TelegramTest.Failure(result.reason)
                    },
                )
            }
        }
    }

    private fun State.toSettings() = AiSettings(
        isEnabled = isEnabled,
        isThreadSummaryEnabled = isThreadSummaryEnabled,
        quickRepliesEnabled = quickRepliesEnabled,
        baseUrl = baseUrl,
        model = model,
        apiKey = apiKey,
        telegramEnabled = telegramEnabled,
        telegramBotToken = telegramBotToken.trim(),
        telegramChatId = telegramChatId.trim(),
    )

    private companion object {
        const val TEST_INSTRUCTION = "Reply with the single word OK."
        const val TEST_CONTENT = "Connection test"
        const val USAGE_WARNING_FRACTION = 0.8
    }
}
