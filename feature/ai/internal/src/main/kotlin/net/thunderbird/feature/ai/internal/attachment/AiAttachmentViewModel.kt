package net.thunderbird.feature.ai.internal.attachment

import androidx.lifecycle.viewModelScope
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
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
import net.thunderbird.feature.ai.attachment.BoletoInfo
import net.thunderbird.feature.ai.attachment.BoletoParser
import net.thunderbird.feature.ai.internal.attachment.AiAttachmentContract.Event
import net.thunderbird.feature.ai.internal.attachment.AiAttachmentContract.Phase
import net.thunderbird.feature.ai.internal.attachment.AiAttachmentContract.State
import net.thunderbird.feature.ai.internal.attachment.AiAttachmentContract.Warning
import net.thunderbird.feature.ai.internal.settings.AiSettings
import net.thunderbird.feature.ai.internal.settings.AiSettingsRepository
import net.thunderbird.feature.ai.internal.summary.AiConsentRepository
import net.thunderbird.feature.ai.internal.usage.AiUsageRepository

/**
 * Extracts the text of an attachment on the device, detects a bill or invoice in it and, when the send is allowed,
 * asks the AI provider for a summary. Only the extracted text leaves the device, never the file. The boleto is read
 * locally, so it is shown even when the assistant is off or the monthly limit was reached.
 */
@Suppress("TooManyFunctions")
internal class AiAttachmentViewModel(
    private val availability: AiFeatureAvailability,
    private val settingsRepository: AiSettingsRepository,
    private val consentRepository: AiConsentRepository,
    private val usageRepository: AiUsageRepository,
    private val textGenerator: AiTextGenerator,
    private val textExtractor: AttachmentTextExtractor,
    private val boletoParser: (String, LocalDate) -> BoletoInfo? = BoletoParser::parse,
    private val backgroundDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zoneId: () -> ZoneId = ZoneId::systemDefault,
) : AiAttachmentContract.ViewModel(initialState = State()) {

    private var lastRequest: Event.OnSummarizeClick? = null
    private var pendingRequest: Event.OnSummarizeClick? = null
    private var pendingText: String? = null
    private var workJob: Job? = null

    /**
     * This runs inside the message view. An unexpected failure must stay inside the card and never take the screen
     * down. Only the exception type is kept, never its message, which could contain attachment content.
     */
    private val failureHandler = CoroutineExceptionHandler { _, throwable ->
        workJob = null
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
        loadAvailability()
    }

    override fun event(event: Event) {
        when (event) {
            is Event.OnSummarizeClick -> start(event)
            Event.OnConsentAccept -> acceptConsent()
            Event.OnConsentDecline -> updateState { it.copy(isConsentDialogVisible = false) }
            Event.OnRetry -> lastRequest?.let(::start)
            Event.OnClose -> close()
        }
    }

    private fun loadAvailability() {
        viewModelScope.launch(failureHandler) { updateAvailability() }
    }

    /** Re-reads the configuration and the monthly total. Returns whether the AI summary may run now. */
    private suspend fun updateAvailability(): Boolean {
        val settings = settingsRepository.settings.first()
        val isConfigured = availability.isAvailable(AiFeature.Attachment) &&
            settings.isEnabled &&
            settings.isComplete
        val isAtLimit = isConfigured && isAtLimit(settings)
        val isAvailable = isConfigured && !isAtLimit

        updateState {
            it.copy(
                isAvailable = isAvailable,
                warning = when {
                    !isConfigured -> Warning.NotConfigured
                    isAtLimit -> Warning.MonthlyLimitReached
                    else -> null
                },
            )
        }
        return isAvailable
    }

    private fun start(request: Event.OnSummarizeClick) {
        val phase = state.value.phase
        if (phase == Phase.Extracting || phase == Phase.Running) return

        lastRequest = request
        workJob?.cancel()
        workJob = viewModelScope.launch(failureHandler) {
            updateState {
                it.copy(
                    phase = Phase.Extracting,
                    summary = "",
                    boleto = null,
                    isTextTruncated = false,
                    errorDetail = null,
                    isConsentDialogVisible = false,
                )
            }

            val bytes = withContext(backgroundDispatcher) { request.contentProvider() }
            if (bytes == null) {
                updateState { it.copy(phase = Phase.Failed(AiError.Unknown), warning = Warning.Failed) }
                return@launch
            }

            when (val extraction = textExtractor.extract(request.fileName, request.mimeType, bytes)) {
                is ExtractionResult.Success -> handleExtractedText(extraction.content, request)
                ExtractionResult.Empty -> fail(warning = Warning.NoText, error = AiError.InvalidResponse)
                ExtractionResult.Unsupported -> fail(warning = Warning.NoText, error = AiError.InvalidResponse)
                ExtractionResult.TooLarge -> fail(warning = Warning.Failed, error = AiError.Unknown)
                ExtractionResult.Failed -> fail(warning = Warning.Failed, error = AiError.Unknown)
            }
        }
    }

    private suspend fun handleExtractedText(content: ExtractedAttachmentText, request: Event.OnSummarizeClick) {
        val boleto = runCatching { boletoParser(content.text, today()) }.getOrNull()
        pendingText = content.text
        pendingRequest = request
        updateState { it.copy(phase = Phase.Idle, boleto = boleto, isTextTruncated = content.isTruncated) }

        if (!updateAvailability()) return

        if (consentRepository.hasConsent(request.accountId)) {
            generateSummary(content.text)
        } else {
            updateState { it.copy(isConsentDialogVisible = true) }
        }
    }

    private fun acceptConsent() {
        val request = pendingRequest ?: return
        val text = pendingText ?: return

        workJob?.cancel()
        workJob = viewModelScope.launch(failureHandler) {
            consentRepository.grantConsent(request.accountId)
            updateState { it.copy(isConsentDialogVisible = false) }
            generateSummary(text)
        }
    }

    private suspend fun generateSummary(text: String) {
        updateState { it.copy(phase = Phase.Running, summary = "", warning = null, isConsentDialogVisible = false) }
        textGenerator.generate(
            AiTextRequest(
                instruction = AiAttachmentPrompt.INSTRUCTION,
                content = text,
                purpose = AiPurpose.Attachment,
            ),
        ).collect { result ->
            when (result) {
                is AiTextResult.Delta -> updateState { it.copy(summary = it.summary + result.text) }
                AiTextResult.Completed -> updateState { it.copy(phase = Phase.Done) }
                is AiTextResult.Failed -> fail(warning = result.error.toWarning(), error = result.error)
            }
        }
    }

    private fun fail(warning: Warning, error: AiError) {
        updateState { it.copy(phase = Phase.Failed(error), warning = warning) }
    }

    private suspend fun isAtLimit(settings: AiSettings): Boolean {
        if (!settings.hasMonthlyLimit) return false
        return runCatching {
            usageRepository.totals(clock(), zoneId()).totalUsd >= settings.monthlyLimitUsd
        }.getOrDefault(false)
    }

    private fun close() {
        workJob?.cancel()
        workJob = null
        pendingRequest = null
        pendingText = null
        updateState { State(isAvailable = it.isAvailable, warning = it.warning) }
    }

    private fun today(): LocalDate = Instant.ofEpochMilli(clock()).atZone(zoneId()).toLocalDate()

    private fun AiError.toWarning(): Warning = when (this) {
        AiError.MonthlyLimitReached -> Warning.MonthlyLimitReached
        else -> Warning.Failed
    }
}
