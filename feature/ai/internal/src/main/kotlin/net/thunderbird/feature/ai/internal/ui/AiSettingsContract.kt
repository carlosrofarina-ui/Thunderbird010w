package net.thunderbird.feature.ai.internal.ui

import net.thunderbird.core.ui.contract.mvi.BaseViewModel
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.briefing.DailyBriefingSettings
import net.thunderbird.feature.ai.internal.settings.AiSettings
import net.thunderbird.feature.ai.telegram.TelegramFailure

internal interface AiSettingsContract {

    abstract class ViewModel(initialState: State) : BaseViewModel<State, Event, Effect>(initialState = initialState)

    data class State(
        val isEnabled: Boolean = false,
        val isThreadSummaryEnabled: Boolean = true,
        val quickRepliesEnabled: Boolean = true,
        val isTasksEnabled: Boolean = true,
        val briefingEnabled: Boolean = true,
        val briefingHour: Int = DailyBriefingSettings.DEFAULT_HOUR,
        val briefingMinute: Int = DailyBriefingSettings.DEFAULT_MINUTE,
        val baseUrl: String = AiSettings.DEFAULT_BASE_URL,
        val model: String = AiSettings.DEFAULT_MODEL,
        val apiKey: String = "",
        val isBaseUrlInvalid: Boolean = false,
        val isSaved: Boolean = false,
        val connectionTest: ConnectionTest = ConnectionTest.Idle,
        val telegramEnabled: Boolean = true,
        val telegramBotToken: String = "",
        val telegramChatId: String = "",
        val telegramTest: TelegramTest = TelegramTest.Idle,
        val usageWarning: Boolean = false,
    )

    sealed interface TelegramTest {
        data object Idle : TelegramTest
        data object Running : TelegramTest
        data object Success : TelegramTest
        data object NotConfigured : TelegramTest
        data class Failure(val reason: TelegramFailure) : TelegramTest
    }

    sealed interface ConnectionTest {
        data object Idle : ConnectionTest
        data object Running : ConnectionTest
        data object Success : ConnectionTest
        data class Failure(val error: AiError) : ConnectionTest
    }

    sealed interface Event {
        data class OnEnabledChange(val isEnabled: Boolean) : Event
        data class OnThreadSummaryEnabledChange(val isEnabled: Boolean) : Event
        data class OnQuickRepliesChange(val isEnabled: Boolean) : Event
        data class OnTasksEnabledChange(val isEnabled: Boolean) : Event
        data class OnBriefingEnabledChange(val isEnabled: Boolean) : Event
        data class OnBriefingHourChange(val hour: Int) : Event
        data class OnBriefingMinuteChange(val minute: Int) : Event
        data class OnBaseUrlChange(val baseUrl: String) : Event
        data class OnModelChange(val model: String) : Event
        data class OnApiKeyChange(val apiKey: String) : Event
        data class OnTelegramEnabledChange(val isEnabled: Boolean) : Event
        data class OnTelegramBotTokenChange(val botToken: String) : Event
        data class OnTelegramChatIdChange(val chatId: String) : Event
        data object OnTelegramTestClick : Event
        data object OnSaveClick : Event
        data object OnTestConnectionClick : Event
        data object OnBackClick : Event
    }

    sealed interface Effect {
        data object NavigateBack : Effect
    }
}
