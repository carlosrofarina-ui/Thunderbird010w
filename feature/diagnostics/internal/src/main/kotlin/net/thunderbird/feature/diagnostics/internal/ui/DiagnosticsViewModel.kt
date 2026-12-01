package net.thunderbird.feature.diagnostics.internal.ui

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.thunderbird.feature.diagnostics.internal.DiagnosticsRepository
import net.thunderbird.feature.diagnostics.internal.ui.DiagnosticsContract.Effect
import net.thunderbird.feature.diagnostics.internal.ui.DiagnosticsContract.Event
import net.thunderbird.feature.diagnostics.internal.ui.DiagnosticsContract.State

internal class DiagnosticsViewModel(
    private val repository: DiagnosticsRepository,
    private val backgroundDispatcher: CoroutineDispatcher,
) : DiagnosticsContract.ViewModel(initialState = State()) {

    init {
        load()
    }

    override fun event(event: Event) {
        when (event) {
            Event.OnClearClick -> clear()
            Event.OnShareClick -> share()
            Event.OnBackClick -> emitEffect(Effect.NavigateBack)
        }
    }

    private fun load() {
        viewModelScope.launch {
            val entries = runCatching { withContext(backgroundDispatcher) { repository.recent() } }
                .getOrDefault(emptyList())
            updateState { it.copy(entries = entries, isLoading = false) }
        }
    }

    private fun clear() {
        viewModelScope.launch {
            runCatching { withContext(backgroundDispatcher) { repository.clear() } }
            updateState { it.copy(entries = emptyList(), isLoading = false) }
        }
    }

    private fun share() {
        viewModelScope.launch {
            val file = runCatching { withContext(backgroundDispatcher) { repository.export() } }.getOrNull()
            if (file != null) {
                emitEffect(Effect.ShareReport(file))
            }
        }
    }
}
