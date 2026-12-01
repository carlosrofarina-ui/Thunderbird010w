package net.thunderbird.feature.ai.internal.search

import androidx.lifecycle.viewModelScope
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiFeature
import net.thunderbird.feature.ai.AiFeatureAvailability
import net.thunderbird.feature.ai.AiPurpose
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.internal.search.AiSearchContract.Effect
import net.thunderbird.feature.ai.internal.search.AiSearchContract.Event
import net.thunderbird.feature.ai.internal.search.AiSearchContract.Phase
import net.thunderbird.feature.ai.internal.search.AiSearchContract.State
import net.thunderbird.feature.ai.internal.search.AiSearchContract.Warning
import net.thunderbird.feature.ai.internal.settings.AiSettingsRepository
import net.thunderbird.feature.ai.internal.usage.AiUsageRepository
import net.thunderbird.feature.ai.search.AiSearchFilters

/**
 * Turns the question into filters with the assistant and falls back to the ordinary text search when the assistant
 * cannot be used. Only the question leaves the device.
 */
internal class AiSearchViewModel(
    private val availability: AiFeatureAvailability,
    private val settingsRepository: AiSettingsRepository,
    private val usageRepository: AiUsageRepository,
    private val textGenerator: AiTextGenerator,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zoneId: () -> ZoneId = ZoneId::systemDefault,
) : AiSearchContract.ViewModel(initialState = State()) {

    private var askJob: Job? = null

    /**
     * This sheet runs inside the message list. An unexpected failure must become a warning instead of taking the
     * screen down.
     */
    private val failureHandler = CoroutineExceptionHandler { _, _ ->
        updateState { it.copy(phase = Phase.Fallback, warning = Warning.RequestFailed) }
    }

    init {
        loadAvailability()
    }

    override fun event(event: Event) {
        when (event) {
            is Event.OnQuestionChange -> updateState { it.copy(question = event.question) }

            Event.OnAskClick -> ask()

            is Event.OnRemoveChip -> updateState { it.copy(filters = it.filters.without(event.chip)) }

            Event.OnClearFilters -> updateState { it.copy(filters = AiSearchFilters()) }

            is Event.OnEditChip -> updateState {
                it.copy(filters = it.filters.with(event.chip, event.value))
            }

            Event.OnSearchClick -> search()

            Event.OnDismiss -> dismiss()
        }
    }

    private fun loadAvailability() {
        viewModelScope.launch {
            val settings = settingsRepository.settings.first()
            val isConfigured = availability.isAvailable(AiFeature.Search) &&
                settings.isEnabled &&
                settings.isComplete
            val isAtLimit = when {
                !settings.hasMonthlyLimit -> false

                else -> runCatching {
                    usageRepository.totals(clock(), zoneId()).totalUsd >= settings.monthlyLimitUsd
                }.getOrDefault(false)
            }

            val isAvailable = isConfigured && !isAtLimit
            updateState {
                it.copy(
                    isLoading = false,
                    isAiAvailable = isAvailable,
                    phase = if (isAvailable) Phase.Input else Phase.Fallback,
                    warning = when {
                        isAtLimit -> Warning.MonthlyLimitReached
                        !isConfigured -> Warning.NotConfigured
                        else -> null
                    },
                )
            }
        }
    }

    private fun ask() {
        val question = state.value.question.trim()
        if (question.isEmpty() || state.value.phase == Phase.Asking) return

        if (!state.value.isAiAvailable) {
            updateState { it.copy(phase = Phase.Fallback, warning = warningForUnavailable(it.warning)) }
            return
        }

        val today = today()
        updateState { it.copy(phase = Phase.Asking, filters = it.filters.copy(), warning = null) }

        askJob = viewModelScope.launch(failureHandler) {
            val answer = StringBuilder()
            var failure: AiError? = null
            textGenerator.generate(
                AiTextRequest(
                    instruction = AiSearchPrompt.build(question, today),
                    content = null,
                    purpose = AiPurpose.Search,
                ),
            ).collect { result ->
                when (result) {
                    is AiTextResult.Delta -> answer.append(result.text)
                    AiTextResult.Completed -> Unit
                    is AiTextResult.Failed -> failure = result.error
                }
            }

            val error = failure
            if (error != null) {
                updateState { it.copy(phase = Phase.Fallback, warning = error.toWarning()) }
                return@launch
            }

            val filters = AiSearchFilterParser.parse(answer.toString(), today)
            if (filters == null) {
                updateState { it.copy(phase = Phase.Fallback, warning = Warning.NotUnderstood) }
            } else {
                updateState { it.copy(phase = Phase.Review, filters = filters, warning = null) }
            }
        }
    }

    private fun search() {
        val current = state.value
        if (!current.canSearch) return
        val filters = current.filters.takeIf { current.phase == Phase.Review && !it.isEmpty }
        emitEffect(Effect.Search(question = current.question.trim(), filters = filters))
    }

    private fun dismiss() {
        askJob?.cancel()
        emitEffect(Effect.Dismiss)
    }

    private fun today(): LocalDate = Instant.ofEpochMilli(clock()).atZone(zoneId()).toLocalDate()

    private fun warningForUnavailable(current: Warning?): Warning = current ?: Warning.NotConfigured

    private fun AiError.toWarning(): Warning = when (this) {
        AiError.NotConfigured -> Warning.NotConfigured
        AiError.MonthlyLimitReached -> Warning.MonthlyLimitReached
        else -> Warning.RequestFailed
    }
}
