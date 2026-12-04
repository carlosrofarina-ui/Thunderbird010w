package net.thunderbird.feature.ai.internal.focus

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.DayOfWeek
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import net.thunderbird.feature.ai.copilot.CopilotMailbox
import net.thunderbird.feature.ai.copilot.FrequentCorrespondent
import net.thunderbird.feature.focus.DoNotDisturb
import net.thunderbird.feature.focus.FocusActions
import net.thunderbird.feature.focus.FocusController
import net.thunderbird.feature.focus.FocusDuration
import net.thunderbird.feature.focus.FocusPolicy
import net.thunderbird.feature.focus.FocusSchedule
import net.thunderbird.feature.focus.FocusStore

internal data class FocusUiState(
    val isActive: Boolean = false,
    /** Null while it lasts until turned off. Only meaningful when [isActive]. */
    val endsAtMillis: Long? = null,
    val schedule: FocusSchedule = FocusSchedule.Default,
    val vips: List<String> = emptyList(),
    val suggestions: List<FrequentCorrespondent> = emptyList(),
    val isDoNotDisturbOn: Boolean = false,
    val heldCount: Int = 0,
    val vipError: Boolean = false,
)

internal class FocusViewModel(
    private val store: FocusStore,
    private val controller: FocusController,
    private val actions: FocusActions,
    private val mailbox: CopilotMailbox,
    private val context: Context,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val mutableState = MutableStateFlow(FocusUiState())
    val state: StateFlow<FocusUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch { store.state.collect { refresh() } }
        loadSuggestions()
    }

    fun refresh() {
        viewModelScope.launch {
            val now = clock()
            val focus = store.get()
            val end = controller.effectiveEndMillis(now)
            val active = end != FocusController.NOT_ACTIVE
            mutableState.update {
                it.copy(
                    isActive = active,
                    endsAtMillis = if (active) end else null,
                    schedule = focus.schedule,
                    vips = focus.vips.sorted(),
                    heldCount = focus.held.size,
                    isDoNotDisturbOn = DoNotDisturb.isOn(context),
                )
            }
        }
    }

    fun start(duration: FocusDuration) {
        viewModelScope.launch { actions.start(duration) }
    }

    fun stop() {
        viewModelScope.launch { actions.stop() }
    }

    fun setScheduleEnabled(enabled: Boolean) = updateSchedule { it.copy(enabled = enabled) }

    fun toggleDay(day: DayOfWeek) = updateSchedule {
        it.copy(days = if (day in it.days) it.days - day else it.days + day)
    }

    fun shiftStart(minutes: Int) = updateSchedule { it.copy(start = it.start.plusMinutes(minutes.toLong())) }

    fun shiftEnd(minutes: Int) = updateSchedule { it.copy(end = it.end.plusMinutes(minutes.toLong())) }

    fun addVip(raw: String) {
        val address = FocusPolicy.normalizeAddress(raw)
        if (!isValidAddress(address)) {
            mutableState.update { it.copy(vipError = true) }
            return
        }
        mutableState.update { it.copy(vipError = false) }
        viewModelScope.launch {
            store.update { it.copy(vips = it.vips + address) }
            loadSuggestionsNow()
        }
    }

    fun removeVip(address: String) {
        viewModelScope.launch { store.update { it.copy(vips = it.vips - address) } }
    }

    fun loadSuggestions() {
        viewModelScope.launch { loadSuggestionsNow() }
    }

    private suspend fun loadSuggestionsNow() {
        val correspondents = runCatching { mailbox.findFrequentCorrespondents(CORRESPONDENTS_LIMIT) }
            .getOrDefault(emptyList())
        val vips = store.get().vips
        mutableState.update { it.copy(suggestions = VipSuggester.suggest(correspondents, vips)) }
    }

    private fun updateSchedule(transform: (FocusSchedule) -> FocusSchedule) {
        viewModelScope.launch {
            store.update { it.copy(schedule = transform(it.schedule).normalized()) }
        }
    }

    private fun FocusSchedule.normalized(): FocusSchedule =
        if (start == end) copy(end = end.plusMinutes(MIN_BLOCK_MINUTES)) else this

    private fun isValidAddress(address: String): Boolean =
        address.length <= MAX_ADDRESS_LENGTH && ADDRESS_REGEX.matches(address)

    private companion object {
        const val CORRESPONDENTS_LIMIT = 40
        const val MIN_BLOCK_MINUTES = 30L
        const val MAX_ADDRESS_LENGTH = 254
        val ADDRESS_REGEX = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
    }
}
