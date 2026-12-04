package net.thunderbird.feature.ai.internal.briefing

import androidx.lifecycle.viewModelScope
import java.time.Instant
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import net.thunderbird.feature.ai.AiFeature
import net.thunderbird.feature.ai.AiFeatureAvailability
import net.thunderbird.feature.ai.AiPurpose
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.copilot.CopilotMailbox
import net.thunderbird.feature.ai.copilot.CopilotMessage
import net.thunderbird.feature.ai.internal.briefing.BriefingContract.Event
import net.thunderbird.feature.ai.internal.briefing.BriefingContract.State
import net.thunderbird.feature.ai.internal.summary.AiConsentRepository
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntry
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryStore
import net.thunderbird.feature.mail.message.autocalendar.EmailTask
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStore
import net.thunderbird.feature.mail.message.followup.FollowUpReminder
import net.thunderbird.feature.mail.message.followup.FollowUpReminderStore

/**
 * Collects the data of the briefing and asks the AI for the short summary when the assistant is available. Any
 * failure leaves the briefing without the summary instead of breaking the screen.
 *
 * The screen shows everything, but the AI only receives the items of accounts the user agreed to send to the provider.
 */
internal class BriefingViewModel(
    private val entryStore: AutoCalendarEntryStore,
    private val mailbox: CopilotMailbox,
    private val followUpStore: FollowUpReminderStore,
    private val taskStore: EmailTaskStore,
    private val textGenerator: AiTextGenerator,
    private val availability: AiFeatureAvailability,
    private val consentRepository: AiConsentRepository,
    private val clock: BriefingClock,
) : BriefingContract.ViewModel(initialState = State()) {

    private var summaryJob: Job? = null

    private val failureHandler = CoroutineExceptionHandler { _, _ ->
        updateState { it.copy(isLoading = false, isSummaryLoading = false) }
    }

    init {
        load()
    }

    override fun event(event: Event) {
        when (event) {
            Event.OnRetrySummary -> retrySummary()
        }
    }

    private fun load() {
        viewModelScope.launch(failureHandler) {
            val now = clock.nowMillis()
            val today = Instant.ofEpochMilli(now).atZone(clock.zoneId()).toLocalDate()
            val data = BriefingData(
                entries = entryStore.getAll(),
                importantUnread = mailbox.findImportantUnread(BriefingContentBuilder.MAX_IMPORTANT_UNREAD),
                reminders = followUpStore.getAll(),
                tasks = taskStore.getAll(),
            )
            val content = BriefingContentBuilder.build(
                today = today,
                nowMillis = now,
                entries = data.entries,
                importantUnread = data.importantUnread,
                reminders = data.reminders,
                tasks = data.tasks,
            )
            updateState { it.copy(content = content, isLoading = false) }
            summarizeIfPossible(content)
        }
    }

    private fun retrySummary() {
        if (state.value.content.isEmpty) return
        summarizeIfPossible(state.value.content)
    }

    private fun summarizeIfPossible(content: BriefingContent) {
        if (content.isEmpty || !availability.isAvailable(AiFeature.Briefing)) return

        summaryJob?.cancel()
        updateState { it.copy(summary = "", isSummaryLoading = true, summaryFailed = false) }
        summaryJob = viewModelScope.launch(failureHandler) {
            val prompt = BriefingSummaryPrompt.content(consentedPart(content))
            if (prompt == null) {
                updateState { it.copy(isSummaryLoading = false) }
                return@launch
            }
            textGenerator.generate(
                AiTextRequest(
                    instruction = BriefingSummaryPrompt.INSTRUCTION,
                    content = prompt,
                    purpose = AiPurpose.Briefing,
                ),
            ).collect { result ->
                when (result) {
                    is AiTextResult.Delta -> updateState { it.copy(summary = it.summary + result.text) }

                    AiTextResult.Completed -> updateState { it.copy(isSummaryLoading = false) }

                    is AiTextResult.Failed -> updateState {
                        it.copy(summary = "", isSummaryLoading = false, summaryFailed = true)
                    }
                }
            }
        }
    }

    /** Keeps only the items whose account has the AI consent. */
    private suspend fun consentedPart(content: BriefingContent): BriefingContent {
        val accountIds = buildSet {
            content.meetings.forEach { add(it.candidate.accountUuid) }
            content.tasks.forEach { add(it.accountUuid) }
            content.overdueFollowUps.forEach { add(it.accountId) }
            content.importantUnread.forEach { add(it.accountId) }
        }
        val consented = accountIds.filter { consentRepository.hasConsent(it) }.toSet()
        return BriefingContent(
            meetings = content.meetings.filter { it.candidate.accountUuid in consented },
            importantUnread = content.importantUnread.filter { it.accountId in consented },
            overdueFollowUps = content.overdueFollowUps.filter { it.accountId in consented },
            tasks = content.tasks.filter { it.accountUuid in consented },
        )
    }

    private data class BriefingData(
        val entries: List<AutoCalendarEntry>,
        val importantUnread: List<CopilotMessage>,
        val reminders: List<FollowUpReminder>,
        val tasks: List<EmailTask>,
    )
}
