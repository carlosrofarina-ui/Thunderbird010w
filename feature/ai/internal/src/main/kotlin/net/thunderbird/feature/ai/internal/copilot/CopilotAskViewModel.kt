package net.thunderbird.feature.ai.internal.copilot

import androidx.lifecycle.viewModelScope
import java.time.ZoneId
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import net.thunderbird.core.ui.contract.mvi.BaseViewModel
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiFeature
import net.thunderbird.feature.ai.AiFeatureAvailability
import net.thunderbird.feature.ai.AiPurpose
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.copilot.CopilotMailbox
import net.thunderbird.feature.ai.copilot.CopilotMessage
import net.thunderbird.feature.ai.internal.settings.AiSettingsRepository
import net.thunderbird.feature.ai.internal.summary.AiConsentRepository

internal interface CopilotAskContract {
    abstract class ViewModel(initialState: State) : BaseViewModel<State, Event, Effect>(initialState = initialState)

    data class State(
        val isAvailable: Boolean = false,
        val question: String = "",
        val isAnswering: Boolean = false,
        val answer: String = "",
        val references: List<CopilotMessage> = emptyList(),
        val error: AiError? = null,
        val isConsentDialogVisible: Boolean = false,
    )

    sealed interface Event {
        data class OnQuestionChange(val question: String) : Event
        data object OnAskClick : Event
        data object OnConsentAccept : Event
        data object OnConsentDecline : Event
    }

    sealed interface Effect
}

/**
 * Answers questions about the mailbox with the AI provider, using the senders, subjects, dates and previews of the
 * most recent messages of the accounts the user consented for.
 */
internal class CopilotAskViewModel(
    private val availability: AiFeatureAvailability,
    private val settingsRepository: AiSettingsRepository,
    private val consentRepository: AiConsentRepository,
    private val textGenerator: AiTextGenerator,
    private val mailbox: CopilotMailbox,
) : CopilotAskContract.ViewModel(initialState = CopilotAskContract.State()) {

    private var askJob: Job? = null
    private var pendingMessages: List<CopilotMessage> = emptyList()

    private val failureHandler = CoroutineExceptionHandler { _, _ ->
        updateState { it.copy(isAnswering = false, error = AiError.Unknown, isConsentDialogVisible = false) }
    }

    init {
        viewModelScope.launch(failureHandler) {
            val settings = settingsRepository.settings.first()
            val isAvailable = availability.isAssistantAvailable() && settings.isEnabled && settings.isComplete
            updateState { it.copy(isAvailable = isAvailable) }
        }
    }

    override fun event(event: CopilotAskContract.Event) {
        when (event) {
            is CopilotAskContract.Event.OnQuestionChange -> updateState { it.copy(question = event.question) }

            CopilotAskContract.Event.OnAskClick -> ask()

            CopilotAskContract.Event.OnConsentAccept -> onConsentAccept()

            CopilotAskContract.Event.OnConsentDecline -> {
                pendingMessages = emptyList()
                updateState { it.copy(isConsentDialogVisible = false, isAnswering = false) }
            }
        }
    }

    private fun ask() {
        val current = state.value
        if (!current.isAvailable || current.question.isBlank() || current.isAnswering) return

        askJob?.cancel()
        updateState { it.copy(isAnswering = true, answer = "", references = emptyList(), error = null) }
        askJob = viewModelScope.launch(failureHandler) {
            val messages = mailbox.findRecentMessages(MAX_MESSAGES)
            val needsConsent = messages.map { it.accountId }.distinct()
                .any { !consentRepository.hasConsent(it) }
            if (needsConsent) {
                pendingMessages = messages
                updateState { it.copy(isConsentDialogVisible = true) }
            } else {
                answer(messages)
            }
        }
    }

    private fun onConsentAccept() {
        val messages = pendingMessages
        pendingMessages = emptyList()
        updateState { it.copy(isConsentDialogVisible = false) }
        askJob = viewModelScope.launch(failureHandler) {
            messages.map { it.accountId }.distinct().forEach { consentRepository.grantConsent(it) }
            answer(messages)
        }
    }

    private suspend fun answer(messages: List<CopilotMessage>) {
        val question = state.value.question
        val request = AiTextRequest(
            instruction = CopilotAskPrompt.INSTRUCTION,
            content = CopilotAskPrompt.buildContent(question, messages, ZoneId.systemDefault()),
            purpose = AiPurpose.Copilot,
        )
        textGenerator.generate(request).collect { result ->
            when (result) {
                is AiTextResult.Delta -> updateState { it.copy(answer = it.answer + result.text) }

                AiTextResult.Completed -> updateState {
                    it.copy(isAnswering = false, references = CopilotAskPrompt.referencedMessages(it.answer, messages))
                }

                is AiTextResult.Failed -> updateState { it.copy(isAnswering = false, error = result.error) }
            }
        }
    }

    private companion object {
        const val MAX_MESSAGES = 60
    }
}
