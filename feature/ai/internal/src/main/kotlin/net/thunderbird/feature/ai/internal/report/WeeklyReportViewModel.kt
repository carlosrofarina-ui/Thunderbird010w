package net.thunderbird.feature.ai.internal.report

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiFeatureAvailability
import net.thunderbird.feature.ai.AiPurpose
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.internal.briefing.BriefingClock
import net.thunderbird.feature.ai.internal.report.WeeklyReportContract.Event
import net.thunderbird.feature.ai.internal.report.WeeklyReportContract.State
import net.thunderbird.feature.ai.internal.summary.AiConsentRepository
import net.thunderbird.feature.ai.report.WeeklyReportSettings
import net.thunderbird.feature.ai.report.WeeklyReportSettingsRepository

/**
 * Loads the numbers locally. The AI paragraph is generated only when the user asks, with totals and sender addresses
 * of accounts that have the consent. Any failure leaves the numbers on screen instead of breaking it.
 */
internal class WeeklyReportViewModel(
    private val loader: WeeklyReportLoading,
    private val textGenerator: AiTextGenerator,
    private val availability: AiFeatureAvailability,
    private val consentRepository: AiConsentRepository,
    private val clock: BriefingClock,
    private val settingsRepository: WeeklyReportSettingsRepository,
) : WeeklyReportContract.ViewModel(initialState = State()) {

    private var insightJob: Job? = null

    private val failureHandler = CoroutineExceptionHandler { _, _ ->
        updateState { it.copy(isLoading = false, loadFailed = it.report == null, isInsightLoading = false) }
    }

    init {
        updateState { it.copy(canGenerateInsight = availability.isAssistantAvailable()) }
        settingsRepository.settings.onEach { settings -> updateState { it.copy(settings = settings) } }
            .launchIn(viewModelScope)
        load()
    }

    override fun event(event: Event) {
        when (event) {
            is Event.OnSelectAccount -> updateState { it.copy(selectedAccountId = event.accountId) }

            Event.OnGenerateInsight -> generateInsight()

            is Event.OnToggleNotification -> saveSettings { it.copy(enabled = event.enabled) }

            is Event.OnSelectDay -> saveSettings { it.copy(dayOfWeek = event.dayOfWeek) }

            is Event.OnShiftHour -> saveSettings {
                it.copy(hour = Math.floorMod(it.hour + event.delta, HOURS_PER_DAY))
            }
        }
    }

    private fun saveSettings(change: (WeeklyReportSettings) -> WeeklyReportSettings) {
        viewModelScope.launch(failureHandler) {
            settingsRepository.save(change(state.value.settings))
        }
    }

    private fun load() {
        viewModelScope.launch(failureHandler) {
            val loaded = loader.load(clock.nowMillis(), clock.zoneId())
            updateState {
                it.copy(
                    isLoading = false,
                    loadFailed = false,
                    report = loaded.report,
                    accountNames = loaded.accountNames,
                )
            }
        }
    }

    private fun generateInsight() {
        val report = state.value.report ?: return
        if (!availability.isAssistantAvailable()) return

        insightJob?.cancel()
        insightJob = viewModelScope.launch(failureHandler) {
            val consented = report.perAccount.keys.filter { consentRepository.hasConsent(it) }.toSet()
            val content = WeeklyReportPrompt.content(report, consented, clock.zoneId())
            if (content == null) {
                updateState { it.copy(needsConsent = true, isInsightLoading = false) }
                return@launch
            }
            updateState {
                it.copy(insight = "", isInsightLoading = true, insightError = null, needsConsent = false)
            }
            textGenerator.generate(
                AiTextRequest(
                    instruction = WeeklyReportPrompt.INSTRUCTION,
                    content = content,
                    purpose = AiPurpose.Report,
                ),
            ).collect { result -> handle(result) }
        }
    }

    private fun handle(result: AiTextResult) {
        when (result) {
            is AiTextResult.Delta -> updateState { it.copy(insight = it.insight + result.text) }

            AiTextResult.Completed -> updateState { it.copy(isInsightLoading = false) }

            is AiTextResult.Failed -> updateState {
                it.copy(insight = "", isInsightLoading = false, insightError = result.error)
            }
        }
    }

    private companion object {
        const val HOURS_PER_DAY = 24
    }
}
