package net.thunderbird.feature.ai.internal.contact

import androidx.lifecycle.viewModelScope
import java.time.Instant
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import net.thunderbird.feature.ai.AiFeatureAvailability
import net.thunderbird.feature.ai.AiPurpose
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.contact.ContactMailSource
import net.thunderbird.feature.ai.contact.ContactMessageRow
import net.thunderbird.feature.ai.contact.ContactStatsCalculator
import net.thunderbird.feature.ai.internal.briefing.BriefingClock
import net.thunderbird.feature.ai.internal.contact.ContactPanelContract.Event
import net.thunderbird.feature.ai.internal.contact.ContactPanelContract.State
import net.thunderbird.feature.ai.internal.summary.AiConsentRepository
import net.thunderbird.feature.focus.FocusPolicy
import net.thunderbird.feature.focus.FocusStore
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryStore
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStore

/**
 * Loads the numbers locally. The AI summary is generated only when the user asks, with subjects and short previews of
 * accounts that have the consent. Any failure leaves what is already on screen instead of breaking it.
 */
@Suppress("LongParameterList")
internal class ContactPanelViewModel(
    private val address: String,
    private val mailSource: ContactMailSource,
    private val taskStore: EmailTaskStore,
    private val entryStore: AutoCalendarEntryStore,
    private val summaryCache: ContactSummaryCache,
    private val focusStore: FocusStore,
    private val isFocusEnabled: () -> Boolean,
    private val textGenerator: AiTextGenerator,
    private val availability: AiFeatureAvailability,
    private val consentRepository: AiConsentRepository,
    private val clock: BriefingClock,
) : ContactPanelContract.ViewModel(initialState = State()) {

    private var rows: List<ContactMessageRow> = emptyList()
    private var summaryJob: Job? = null

    private val failureHandler = CoroutineExceptionHandler { _, _ ->
        updateState { it.copy(isLoading = false, loadFailed = it.stats == null, isSummaryLoading = false) }
    }

    init {
        load()
    }

    override fun event(event: Event) {
        when (event) {
            Event.OnSummarize -> if (state.value.summary == null) generate()

            Event.OnRefresh -> generate()

            Event.OnToggleVip -> toggleVip()

            Event.OnGrantConsent -> viewModelScope.launch(failureHandler) {
                rows.map { it.accountId }.toSet().forEach { consentRepository.grantConsent(it) }
                generate()
            }
        }
    }

    private fun isVipIn(vips: Set<String>): Boolean {
        val wanted = FocusPolicy.normalizeAddress(address)
        return vips.any { FocusPolicy.normalizeAddress(it) == wanted }
    }

    private fun toggleVip() {
        if (state.value.isVip == null) return
        viewModelScope.launch(failureHandler) {
            val wanted = FocusPolicy.normalizeAddress(address)
            focusStore.update { focus ->
                val others = focus.vips.filterNot { FocusPolicy.normalizeAddress(it) == wanted }.toSet()
                focus.copy(vips = if (isVipIn(focus.vips)) others else others + wanted)
            }
            val isVip = isVipIn(focusStore.get().vips)
            updateState { it.copy(isVip = isVip) }
        }
    }

    private fun load() {
        viewModelScope.launch(failureHandler) {
            val now = clock.nowMillis()
            val data = mailSource.load(address, ContactStatsCalculator.windowStart(now))
            rows = data.rows
            val today = Instant.ofEpochMilli(now).atZone(clock.zoneId()).toLocalDate()
            val tasks = ContactLinks.tasksFor(address, taskStore.getAll())
            val upcoming = ContactLinks.upcomingFor(address, entryStore.getAll(), today)
            val summary = summaryCache.get(address)
            val isVip = if (isFocusEnabled()) isVipIn(focusStore.get().vips) else null
            updateState {
                it.copy(
                    isLoading = false,
                    loadFailed = false,
                    stats = ContactStatsCalculator.build(now, data.rows, data.overdueFollowUps),
                    tasks = tasks,
                    upcoming = upcoming,
                    canSummarize = availability.isAssistantAvailable() && data.rows.isNotEmpty(),
                    summary = summary,
                    isVip = isVip,
                )
            }
        }
    }

    private fun generate() {
        if (!state.value.canSummarize) return

        summaryJob?.cancel()
        summaryJob = viewModelScope.launch(failureHandler) {
            val consented = rows.map { it.accountId }.toSet().filter { consentRepository.hasConsent(it) }.toSet()
            val content = ContactHistoryPrompt.content(rows, consented, clock.zoneId())
            if (content == null) {
                updateState { it.copy(needsConsent = true, isSummaryLoading = false) }
                return@launch
            }
            updateState { it.copy(draft = "", isSummaryLoading = true, summaryError = null, needsConsent = false) }
            textGenerator.generate(
                AiTextRequest(
                    instruction = ContactHistoryPrompt.INSTRUCTION,
                    content = content,
                    purpose = AiPurpose.Contact,
                ),
            ).collect { result -> handle(result) }
        }
    }

    private suspend fun handle(result: AiTextResult) {
        when (result) {
            is AiTextResult.Delta -> updateState { it.copy(draft = it.draft + result.text) }

            AiTextResult.Completed -> {
                val text = state.value.draft.trim()
                if (text.isEmpty()) {
                    updateState { it.copy(isSummaryLoading = false, draft = "") }
                } else {
                    val summary = ContactSummary(text, clock.nowMillis())
                    summaryCache.put(address, summary)
                    updateState { it.copy(summary = summary, draft = "", isSummaryLoading = false) }
                }
            }

            is AiTextResult.Failed -> updateState {
                it.copy(draft = "", isSummaryLoading = false, summaryError = result.error)
            }
        }
    }
}
