package net.thunderbird.feature.ai.internal.ui

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.internal.client.AiChatClient
import net.thunderbird.feature.ai.internal.client.AiConnection
import net.thunderbird.feature.ai.internal.settings.AiSettings
import net.thunderbird.feature.ai.internal.settings.AiSettingsRepository
import net.thunderbird.feature.ai.internal.ui.AiSettingsContract.ConnectionTest
import net.thunderbird.feature.ai.internal.ui.AiSettingsContract.Effect
import net.thunderbird.feature.ai.internal.ui.AiSettingsContract.Event
import net.thunderbird.feature.ai.internal.ui.AiSettingsContract.State

internal class AiSettingsViewModel(
    private val settingsRepository: AiSettingsRepository,
    private val chatClient: AiChatClient,
) : AiSettingsContract.ViewModel(initialState = State()) {

    private var connectionTestJob: Job? = null

    init {
        viewModelScope.launch {
            val settings = settingsRepository.settings.first()
            updateState {
                it.copy(
                    isEnabled = settings.isEnabled,
                    isThreadSummaryEnabled = settings.isThreadSummaryEnabled,
                    baseUrl = settings.baseUrl,
                    model = settings.model,
                    apiKey = settings.apiKey,
                )
            }
        }
    }

    override fun event(event: Event) {
        when (event) {
            is Event.OnEnabledChange -> edit { it.copy(isEnabled = event.isEnabled) }
            is Event.OnThreadSummaryEnabledChange -> edit {
                it.copy(isThreadSummaryEnabled = event.isEnabled)
            }

            is Event.OnBaseUrlChange -> edit { it.copy(baseUrl = event.baseUrl, isBaseUrlInvalid = false) }
            is Event.OnModelChange -> edit { it.copy(model = event.model) }
            is Event.OnApiKeyChange -> edit { it.copy(apiKey = event.apiKey) }
            Event.OnSaveClick -> save()
            Event.OnTestConnectionClick -> testConnection()
            Event.OnBackClick -> emitEffect(Effect.NavigateBack)
        }
    }

    private fun edit(transform: (State) -> State) {
        connectionTestJob?.cancel()
        updateState { transform(it).copy(isSaved = false, connectionTest = ConnectionTest.Idle) }
    }

    private fun save() {
        val current = state.value
        if (!AiSettings.isBaseUrlValid(current.baseUrl)) {
            updateState { it.copy(isBaseUrlInvalid = true) }
            return
        }

        viewModelScope.launch {
            settingsRepository.save(current.toSettings())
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
                request = AiTextRequest(instruction = TEST_INSTRUCTION, content = TEST_CONTENT),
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

    private fun State.toSettings() = AiSettings(
        isEnabled = isEnabled,
        isThreadSummaryEnabled = isThreadSummaryEnabled,
        baseUrl = baseUrl,
        model = model,
        apiKey = apiKey,
    )

    private companion object {
        const val TEST_INSTRUCTION = "Reply with the single word OK."
        const val TEST_CONTENT = "Connection test"
    }
}
