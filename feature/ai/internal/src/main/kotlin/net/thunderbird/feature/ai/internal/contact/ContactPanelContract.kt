package net.thunderbird.feature.ai.internal.contact

import net.thunderbird.core.ui.contract.mvi.BaseViewModel
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.contact.ContactStats
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntry
import net.thunderbird.feature.mail.message.autocalendar.EmailTask

internal interface ContactPanelContract {

    abstract class ViewModel(initialState: State) : BaseViewModel<State, Event, Effect>(initialState = initialState)

    data class State(
        val isLoading: Boolean = true,
        val loadFailed: Boolean = false,
        val stats: ContactStats? = null,
        val tasks: List<EmailTask> = emptyList(),
        val upcoming: List<AutoCalendarEntry> = emptyList(),
        val canSummarize: Boolean = false,
        val summary: ContactSummary? = null,
        /** The summary being written, shown while it streams in. */
        val draft: String = "",
        val isSummaryLoading: Boolean = false,
        val summaryError: AiError? = null,
        val needsConsent: Boolean = false,
    )

    sealed interface Event {
        /** Generates the summary unless one is already saved. */
        data object OnSummarize : Event

        /** Generates the summary again, replacing the saved one only if it succeeds. */
        data object OnRefresh : Event

        /** The user agreed to send subjects and previews of this contact for the accounts involved. */
        data object OnGrantConsent : Event
    }

    /** The panel has no one-off effects. */
    sealed interface Effect
}
