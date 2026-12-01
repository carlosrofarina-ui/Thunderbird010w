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
import net.thunderbird.feature.ai.internal.voice.VoiceCommand
import net.thunderbird.feature.ai.internal.voice.VoiceCommandExecutor
import net.thunderbird.feature.ai.internal.voice.VoiceCommandParser
import net.thunderbird.feature.ai.internal.voice.VoiceCommandResult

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
        val pendingCommand: VoiceCommand? = null,
        val isExecutingCommand: Boolean = false,
    )

    sealed interface Event {
        data class OnQuestionChange(val question: String) : Event
        data object OnAskClick : Event
        data object OnConsentAccept : Event
        data object OnConsentDecline : Event
        data class OnTranscript(val text: String) : Event
        data object OnCommandConfirm : Event
        data object OnCommandCancel : Event
    }

    sealed interface Effect {
        data class Speak(val text: String) : Effect
        data class OpenComposer(val text: String) : Effect
    }
}

/**
 * Answers questions about the mailbox with the AI provider, using the senders, subjects, dates and previews of the
 * most recent messages of the accounts the user consented for.
 *
 * The spoken commands that do not need the AI (reading important mail, the agenda of the day and creating a task) run
 * on local data only. The dictated reply uses the AI provider with [AiPurpose.Voice] and falls back to the dictated
 * text when it is not configured or fails. Nothing is ever sent from here.
 */
internal class CopilotAskViewModel(
    private val availability: AiFeatureAvailability,
    private val settingsRepository: AiSettingsRepository,
    private val consentRepository: AiConsentRepository,
    private val textGenerator: AiTextGenerator,
    private val mailbox: CopilotMailbox,
    private val voiceCommandExecutor: VoiceCommandExecutor,
) : CopilotAskContract.ViewModel(initialState = CopilotAskContract.State()) {

    private var askJob: Job? = null
    private var commandJob: Job? = null
    private var pendingMessages: List<CopilotMessage> = emptyList()

    private val failureHandler = CoroutineExceptionHandler { _, _ ->
        updateState {
            it.copy(
                isAnswering = false,
                isExecutingCommand = false,
                error = AiError.Unknown,
                isConsentDialogVisible = false,
            )
        }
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

            is CopilotAskContract.Event.OnTranscript -> onTranscript(event.text)

            CopilotAskContract.Event.OnCommandConfirm -> confirmCommand()

            CopilotAskContract.Event.OnCommandCancel -> updateState { it.copy(pendingCommand = null) }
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

    private fun onTranscript(text: String) {
        when (val command = VoiceCommandParser.parse(text)) {
            is VoiceCommand.Question -> updateState { it.copy(question = command.text, pendingCommand = null) }
            else -> updateState { it.copy(pendingCommand = command) }
        }
    }

    private fun confirmCommand() {
        val command = state.value.pendingCommand ?: return
        updateState { it.copy(pendingCommand = null, isExecutingCommand = true) }

        commandJob?.cancel()
        commandJob = viewModelScope.launch(failureHandler) {
            val result = voiceCommandExecutor.execute(command, isAiAvailable = state.value.isAvailable)
            when (result) {
                is VoiceCommandResult.Speak -> {
                    updateState { it.copy(answer = result.text) }
                    emitEffect(CopilotAskContract.Effect.Speak(result.text))
                }

                is VoiceCommandResult.OpenComposer -> {
                    updateState { it.copy(answer = result.message) }
                    emitEffect(CopilotAskContract.Effect.OpenComposer(result.text))
                }

                null -> Unit
            }
            updateState { it.copy(isExecutingCommand = false) }
        }
    }

    private companion object {
        const val MAX_MESSAGES = 60
    }
}
