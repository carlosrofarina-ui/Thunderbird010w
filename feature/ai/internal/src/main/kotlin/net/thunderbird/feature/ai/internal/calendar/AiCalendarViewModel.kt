package net.thunderbird.feature.ai.internal.calendar

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.thunderbird.core.ui.contract.mvi.BaseViewModel
import net.thunderbird.feature.ai.AiError
import net.thunderbird.feature.ai.AiFeature
import net.thunderbird.feature.ai.AiFeatureAvailability
import net.thunderbird.feature.ai.AiPurpose
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.AiTextRequest
import net.thunderbird.feature.ai.AiTextResult
import net.thunderbird.feature.ai.internal.calendar.AiCalendarContract.Effect
import net.thunderbird.feature.ai.internal.calendar.AiCalendarContract.Event
import net.thunderbird.feature.ai.internal.calendar.AiCalendarContract.Notice
import net.thunderbird.feature.ai.internal.calendar.AiCalendarContract.State
import net.thunderbird.feature.ai.internal.compose.LocalDateTimeProvider
import net.thunderbird.feature.ai.internal.settings.AiSettingsRepository
import net.thunderbird.feature.ai.internal.summary.AiConsentRepository

internal interface AiCalendarContract {

    abstract class ViewModel(initialState: State) : BaseViewModel<State, Event, Effect>(initialState = initialState)

    data class State(
        val isAvailable: Boolean = false,
        val isWorking: Boolean = false,
        val isConsentDialogVisible: Boolean = false,
        val notice: Notice? = null,
    )

    sealed interface Notice {
        data object NotFound : Notice
        data object NoCalendarApp : Notice
        data class Failed(val error: AiError) : Notice
    }

    sealed interface Event {
        data class OnAddToCalendarClick(
            val accountId: String,
            val subject: String?,
            val textProvider: () -> String,
        ) : Event

        data object OnConsentAccept : Event
        data object OnConsentDecline : Event
        data object OnCalendarAppMissing : Event
    }

    sealed interface Effect {
        data class OpenCalendar(val event: ExtractedEvent, val description: String?) : Effect
    }
}

/**
 * Asks the AI provider for the next date mentioned in a message and hands it to the calendar app, which shows it
 * pre-filled so the user can check and save it. Nothing is written to the calendar without the user saving it there.
 */
internal class AiCalendarViewModel(
    private val availability: AiFeatureAvailability,
    private val settingsRepository: AiSettingsRepository,
    private val consentRepository: AiConsentRepository,
    private val textGenerator: AiTextGenerator,
    private val localDateTimeProvider: LocalDateTimeProvider,
    private val backgroundDispatcher: CoroutineDispatcher,
) : AiCalendarContract.ViewModel(initialState = State()) {

    private var pendingRequest: Event.OnAddToCalendarClick? = null

    private val failureHandler = CoroutineExceptionHandler { _, _ ->
        pendingRequest = null
        updateState {
            it.copy(isWorking = false, isConsentDialogVisible = false, notice = Notice.Failed(AiError.Unknown))
        }
    }

    init {
        viewModelScope.launch(failureHandler) {
            val settings = settingsRepository.settings.first()
            val isAvailable = availability.isAvailable(AiFeature.CalendarEvent) && settings.isEnabled &&
                settings.isComplete
            updateState { it.copy(isAvailable = isAvailable) }
        }
    }

    override fun event(event: Event) {
        when (event) {
            is Event.OnAddToCalendarClick -> onAddToCalendarClick(event)

            Event.OnConsentAccept -> onConsentAccept()

            Event.OnConsentDecline -> {
                pendingRequest = null
                updateState { it.copy(isConsentDialogVisible = false) }
            }

            Event.OnCalendarAppMissing -> updateState { it.copy(notice = Notice.NoCalendarApp) }
        }
    }

    private fun onAddToCalendarClick(request: Event.OnAddToCalendarClick) {
        if (state.value.isWorking) return
        viewModelScope.launch(failureHandler) {
            if (consentRepository.hasConsent(request.accountId)) {
                findEvent(request)
            } else {
                pendingRequest = request
                updateState { it.copy(isConsentDialogVisible = true) }
            }
        }
    }

    private fun onConsentAccept() {
        val request = pendingRequest ?: return
        pendingRequest = null
        updateState { it.copy(isConsentDialogVisible = false) }
        viewModelScope.launch(failureHandler) {
            consentRepository.grantConsent(request.accountId)
            findEvent(request)
        }
    }

    private suspend fun findEvent(request: Event.OnAddToCalendarClick) {
        updateState { it.copy(isWorking = true, notice = null) }

        val text = withContext(backgroundDispatcher) { request.textProvider().trim() }
        if (text.isEmpty()) {
            updateState { it.copy(isWorking = false, notice = Notice.NotFound) }
            return
        }

        val answer = StringBuilder()
        var failure: AiError? = null
        textGenerator.generate(
            AiTextRequest(
                instruction = CalendarEventPrompt.instruction(localDateTimeProvider.now()),
                content = CalendarEventPrompt.content(request.subject, text),
                purpose = AiPurpose.CalendarEvent,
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
            updateState { it.copy(isWorking = false, notice = Notice.Failed(error)) }
            return
        }

        val event = CalendarEventParser.parse(answer.toString())
        updateState { it.copy(isWorking = false, notice = if (event == null) Notice.NotFound else null) }
        if (event != null) {
            emitEffect(Effect.OpenCalendar(event, description = request.subject))
        }
    }
}
