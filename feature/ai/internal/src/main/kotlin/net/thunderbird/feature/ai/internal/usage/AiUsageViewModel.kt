package net.thunderbird.feature.ai.internal.usage

import androidx.lifecycle.viewModelScope
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import net.thunderbird.feature.ai.internal.settings.AiSettingsRepository
import net.thunderbird.feature.ai.internal.usage.AiUsageContract.Effect
import net.thunderbird.feature.ai.internal.usage.AiUsageContract.Event
import net.thunderbird.feature.ai.internal.usage.AiUsageContract.State

internal class AiUsageViewModel(
    private val usageRepository: AiUsageRepository,
    private val settingsRepository: AiSettingsRepository,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zoneId: () -> ZoneId = ZoneId::systemDefault,
) : AiUsageContract.ViewModel(initialState = State()) {

    init {
        load()
    }

    override fun event(event: Event) {
        when (event) {
            Event.OnBackClick -> emitEffect(Effect.NavigateBack)
            Event.OnClearClick -> clear()
            is Event.OnLimitChange -> updateState { it.copy(limitInput = event.input, isLimitInvalid = false) }
            Event.OnSaveLimitClick -> saveLimit()
        }
    }

    private fun load() {
        viewModelScope.launch {
            runCatching {
                val settings = settingsRepository.settings.first()
                val totals = usageRepository.totals(clock(), zoneId())
                updateState {
                    it.copy(
                        isLoading = false,
                        totalUsd = totals.totalUsd,
                        byPurpose = totals.byPurpose,
                        byDay = totals.byDay,
                        limitUsd = settings.monthlyLimitUsd,
                        limitInput = formatInput(settings.monthlyLimitUsd),
                    )
                }
            }.onFailure {
                updateState { it.copy(isLoading = false) }
            }
        }
    }

    private fun clear() {
        viewModelScope.launch {
            runCatching { usageRepository.clear() }
            updateState { it.copy(totalUsd = 0.0, byPurpose = emptyList(), byDay = emptyList()) }
            emitEffect(Effect.Cleared)
        }
    }

    private fun saveLimit() {
        val current = state.value
        val limit = parseLimit(current.limitInput)
        if (limit == null || limit < 0.0) {
            updateState { it.copy(isLimitInvalid = true) }
            return
        }

        viewModelScope.launch {
            val settings = settingsRepository.settings.first()
            settingsRepository.save(settings.copy(monthlyLimitUsd = limit))
            updateState { it.copy(limitUsd = limit, limitInput = formatInput(limit), isLimitInvalid = false) }
        }
    }

    private fun parseLimit(input: String): Double? {
        val normalized = input.trim().replace(',', '.')
        if (normalized.isEmpty()) return 0.0
        return normalized.toDoubleOrNull()
    }

    private fun formatInput(value: Double): String {
        if (value <= 0.0) return ""
        return String.format(Locale.US, "%.2f", value)
    }
}
