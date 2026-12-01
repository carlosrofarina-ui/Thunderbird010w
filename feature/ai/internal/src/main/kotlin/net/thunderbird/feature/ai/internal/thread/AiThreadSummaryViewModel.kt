package net.thunderbird.feature.ai.internal.thread

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiFeature
import net.thunderbird.feature.ai.AiFeatureAvailability
import net.thunderbird.feature.ai.AiPurpose
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.internal.settings.AiSettingsRepository
import net.thunderbird.feature.ai.internal.summary.AiConsentRepository
import net.thunderbird.feature.ai.internal.thread.AiThreadSummaryContract.Event
import net.thunderbird.feature.ai.internal.thread.AiThreadSummaryContract.Phase
import net.thunderbird.feature.ai.internal.thread.AiThreadSummaryContract.State

@Suppress("LongParameterList")
internal class AiThreadSummaryViewModel(
    private val availability: AiFeatureAvailability,
    private val settingsRepository: AiSettingsRepository,
    private val consentRepository: AiConsentRepository,
    private val textGenerator: AiTextGenerator,
    private val cache: AiThreadSummaryCache,
    private val backgroundDispatcher: CoroutineDispatcher,
) : AiThreadSummaryContract.ViewModel(initialState = State()) {

    private var pendingRequest: Event.OnSummarizeClick? = null
    private var summaryJob: Job? = null

    /**
     * Runs inside the message view: a failure shows an error in the card instead of closing the screen. Only the
     * exception type is kept, never its message, which could contain e-mail content.
     */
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
            val isAvailable = availability.isAvailable(AiFeature.ThreadSummary) &&
                settings.isEnabled &&
                settings.isComplete &&
                settings.isThreadSummaryEnabled
            updateState { it.copy(isAvailable = isAvailable) }
        }
    }

    override fun event(event: Event) {
        when (event) {
            is Event.OnSummarizeClick -> onSummarizeClick(event)

            Event.OnConsentAccept -> onConsentAccept()

            Event.OnConsentDecline -> {
                pendingRequest = null
                updateState { it.copy(isConsentDialogVisible = false) }
            }

            Event.OnCloseClick -> {
                summaryJob?.cancel()
                updateState { it.copy(phase = Phase.Idle, summary = null, isFromCache = false, errorDetail = null) }
            }
        }
    }

    private fun onSummarizeClick(event: Event.OnSummarizeClick) {
        viewModelScope.launch(failureHandler) {
            if (consentRepository.hasConsent(event.accountId)) {
                summarize(event)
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
            summarize(request)
        }
    }

    private fun summarize(request: Event.OnSummarizeClick) {
        summaryJob?.cancel()
        updateState { it.copy(phase = Phase.Running, summary = null, isFromCache = false, errorDetail = null) }
        summaryJob = viewModelScope.launch(failureHandler) {
            val messages = withContext(backgroundDispatcher) { request.messagesProvider() }
            val fingerprint = fingerprintOf(messages)
            val cached = cache.get(request.threadKey, fingerprint)
            if (cached != null) {
                updateState { it.copy(phase = Phase.Done, summary = cached, isFromCache = true) }
                return@launch
            }

            val content = withContext(backgroundDispatcher) { ThreadSummaryPrompt.buildContent(messages) }
            if (content.isBlank()) {
                updateState { it.copy(phase = Phase.Failed(AiError.InvalidResponse)) }
                return@launch
            }

            generate(request.threadKey, fingerprint, content)
        }
    }

    private suspend fun generate(threadKey: String, fingerprint: String, content: String) {
        val raw = StringBuilder()
        textGenerator.generate(
            AiTextRequest(
                instruction = ThreadSummaryPrompt.INSTRUCTION,
                content = content,
                purpose = AiPurpose.ThreadSummary,
            ),
        )
            .collect { result ->
                when (result) {
                    is AiTextResult.Delta -> {
                        raw.append(result.text)
                        updateState { it.copy(summary = ThreadSummaryParser.parse(raw.toString())) }
                    }

                    AiTextResult.Completed -> {
                        val summary = ThreadSummaryParser.parse(raw.toString())
                        if (summary.summary.isEmpty()) {
                            updateState { it.copy(phase = Phase.Failed(AiError.InvalidResponse)) }
                        } else {
                            cache.put(threadKey, fingerprint, summary)
                            updateState { it.copy(phase = Phase.Done, summary = summary) }
                        }
                    }

                    is AiTextResult.Failed -> updateState { it.copy(phase = Phase.Failed(result.error)) }
                }
            }
    }
}
