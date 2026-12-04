package net.thunderbird.feature.ai.internal.report

import net.thunderbird.core.ui.contract.mvi.BaseViewModel
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.report.WeeklyAccountMetrics
import net.thunderbird.feature.ai.report.WeeklyReport
import net.thunderbird.feature.ai.report.WeeklyReportSettings

internal interface WeeklyReportContract {

    abstract class ViewModel(initialState: State) : BaseViewModel<State, Event, Effect>(initialState = initialState)

    data class State(
        val isLoading: Boolean = true,
        val loadFailed: Boolean = false,
        val report: WeeklyReport? = null,
        val accountNames: Map<String, String> = emptyMap(),
        /** `null` shows the total of all accounts. */
        val selectedAccountId: String? = null,
        val canGenerateInsight: Boolean = false,
        val insight: String = "",
        val isInsightLoading: Boolean = false,
        val insightError: AiError? = null,
        val needsConsent: Boolean = false,
        val settings: WeeklyReportSettings = WeeklyReportSettings(),
    ) {
        val visibleMetrics: WeeklyAccountMetrics?
            get() = report?.let { current ->
                selectedAccountId?.let { current.perAccount[it] } ?: current.total
            }
    }

    sealed interface Event {
        data class OnSelectAccount(val accountId: String?) : Event

        data object OnGenerateInsight : Event

        data class OnToggleNotification(val enabled: Boolean) : Event

        data class OnSelectDay(val dayOfWeek: Int) : Event

        /** Moves the notification hour by [delta] hours, wrapping around midnight. */
        data class OnShiftHour(val delta: Int) : Event
    }

    /** The screen has no one-off effects. */
    sealed interface Effect
}
