package net.thunderbird.feature.ai.internal.translate

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.thunderbird.core.ui.contract.mvi.BaseViewModel
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiFeature
import net.thunderbird.feature.ai.AiFeatureAvailability
import net.thunderbird.feature.ai.AiPurpose
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.internal.settings.AiSettingsRepository
import net.thunderbird.feature.ai.internal.summary.AiConsentRepository
import net.thunderbird.feature.ai.internal.translate.AiTranslateContract.Event
import net.thunderbird.feature.ai.internal.translate.AiTranslateContract.Phase
import net.thunderbird.feature.ai.internal.translate.AiTranslateContract.State

internal interface AiTranslateContract {

    abstract class ViewModel(initialState: State) : BaseViewModel<State, Event, Effect>(initialState = initialState)

    data class State(
        val isAvailable: Boolean = false,
        val isConsentDialogVisible: Boolean = false,
        val phase: Phase = Phase.Idle,
        val translation: String = "",
        val errorDetail: String? = null,
    )

    sealed interface Phase {
        data object Idle : Phase
        data object Running : Phase
        data object Done : Phase
        data object Empty : Phase
        data class Failed(val error: AiError) : Phase
    }

    sealed interface Event {
        data class OnTranslateClick(
            val accountId: String,
            val subject: String?,
            val textProvider: () -> String,
        ) : Event

        data object OnConsentAccept : Event
        data object OnConsentDecline : Event

        /** Closes the card and goes back to the original message. */
        data object OnCloseClick : Event
    }

    sealed interface Effect
}

/**
 * Translates the text of the open message into the language of the device. The message text is only sent to the
 * provider after the user asks and has consented for the account. Encrypted and signed messages never get here: the
 * message view does not offer the AI actions for them.
 */
internal class AiTranslateViewModel(
    private val availability: AiFeatureAvailability,
    private val settingsRepository: AiSettingsRepository,
    private val consentRepository: AiConsentRepository,
    private val textGenerator: AiTextGenerator,
    private val deviceLanguageProvider: DeviceLanguageProvider,
    private val backgroundDispatcher: CoroutineDispatcher,
) : AiTranslateContract.ViewModel(initialState = State()) {

    private var pendingRequest: Event.OnTranslateClick? = null
    private var translateJob: Job? = null

    /** Keeps only the exception type, never its message, which could contain message content. */
    private val failureHandler = CoroutineExceptionHandler { _, throwable ->
        pendingRequest = null
        updateState {
            it.copy(
                isConsentDialogVisible = false,
                phase = Phase.Failed(AiError.Unknown),
                errorDetail = throwable::class.simpleName,
            )
        }
    }

    init {
        viewModelScope.launch(failureHandler) {
            val settings = settingsRepository.settings.first()
            val isAvailable = availability.isAvailable(AiFeature.Translate) && settings.isEnabled &&
                settings.isComplete
            updateState { it.copy(isAvailable = isAvailable) }
        }
    }

    override fun event(event: Event) {
        when (event) {
            is Event.OnTranslateClick -> onTranslateClick(event)

            Event.OnConsentAccept -> onConsentAccept()

            Event.OnConsentDecline -> {
                pendingRequest = null
                updateState { it.copy(isConsentDialogVisible = false) }
            }

            Event.OnCloseClick -> {
                translateJob?.cancel()
                updateState { it.copy(phase = Phase.Idle, translation = "", errorDetail = null) }
            }
        }
    }

    private fun onTranslateClick(event: Event.OnTranslateClick) {
        if (state.value.phase == Phase.Running) return
        viewModelScope.launch(failureHandler) {
            if (consentRepository.hasConsent(event.accountId)) {
                translate(event)
            } else {
                pendingRequest = event
                updateState { it.copy(isConsentDialogVisible = true) }
            }
        }
    }

    private fun onConsentAccept() {
        val request = pendingRequest ?: return
        pendingRequest = null
        updateState { it.copy(isConsentDialogVisible = false) }
        viewModelScope.launch(failureHandler) {
            consentRepository.grantConsent(request.accountId)
            translate(request)
        }
    }

    private fun translate(request: Event.OnTranslateClick) {
        translateJob?.cancel()
        updateState { it.copy(phase = Phase.Running, translation = "", errorDetail = null) }
        translateJob = viewModelScope.launch(failureHandler) {
            val text = withContext(backgroundDispatcher) { request.textProvider().trim() }
            if (text.isEmpty()) {
                updateState { it.copy(phase = Phase.Empty) }
                return@launch
            }

            textGenerator.generate(
                AiTextRequest(
                    instruction = AiTranslatePrompt.instruction(deviceLanguageProvider.language()),
                    content = AiTranslatePrompt.content(request.subject, text),
                    purpose = AiPurpose.Translate,
                ),
            ).collect { result ->
                when (result) {
                    is AiTextResult.Delta -> updateState { it.copy(translation = it.translation + result.text) }
                    AiTextResult.Completed -> updateState { it.copy(phase = Phase.Done) }
                    is AiTextResult.Failed -> updateState { it.copy(phase = Phase.Failed(result.error)) }
                }
            }
        }
    }
}
