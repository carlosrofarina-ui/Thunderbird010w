package net.thunderbird.feature.ai.internal.autocalendar

import androidx.lifecycle.viewModelScope
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.launch
import net.thunderbird.feature.ai.internal.autocalendar.AutoCalendarHistoryContract.Effect
import net.thunderbird.feature.ai.internal.autocalendar.AutoCalendarHistoryContract.Event
import net.thunderbird.feature.ai.internal.autocalendar.AutoCalendarHistoryContract.Message
import net.thunderbird.feature.ai.internal.autocalendar.AutoCalendarHistoryContract.State
import net.thunderbird.feature.mail.message.autocalendar.AddToCalendarResult
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntry
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryActions
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryStore
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarNotifier
import net.thunderbird.feature.mail.message.autocalendar.UndoResult

internal class AutoCalendarHistoryViewModel(
    private val entryStore: AutoCalendarEntryStore,
    private val actions: AutoCalendarEntryActions,
    private val notifier: AutoCalendarNotifier,
) : AutoCalendarHistoryContract.ViewModel(initialState = State()) {

    // A failing lookup shows an empty list instead of taking the screen down.
    private val failureHandler = CoroutineExceptionHandler { _, _ ->
        updateState { it.copy(isLoading = false, message = Message.Failed) }
    }

    init {
        reload()
    }

    override fun event(event: Event) {
        when (event) {
            is Event.OnAddClick -> run(event.entry) {
                actions.add(
                    it.candidate.accountUuid,
                    it.candidate.messageId,
                    Instant.now(),
                    ZoneId.systemDefault(),
                ).toMessage()
            }

            is Event.OnIgnoreClick -> run(event.entry) {
                actions.ignore(it.candidate.accountUuid, it.candidate.messageId, Instant.now())
                null
            }

            is Event.OnUndoClick -> run(event.entry) {
                when (actions.undo(it.candidate.accountUuid, it.candidate.messageId, Instant.now())) {
                    UndoResult.PermissionDenied -> Message.PermissionDenied
                    UndoResult.Failed -> Message.Failed
                    else -> null
                }
            }


            Event.OnMessageShown -> updateState { it.copy(message = null) }
            Event.OnBackClick -> emitEffect(Effect.NavigateBack)
        }
    }

    private fun AddToCalendarResult.toMessage(): Message? = when (this) {
        AddToCalendarResult.Added -> Message.Added
        AddToCalendarResult.NoCalendar -> Message.NoCalendar
        AddToCalendarResult.PermissionDenied -> Message.PermissionDenied
        AddToCalendarResult.Failed -> Message.Failed
        AddToCalendarResult.NoEntry -> null
    }

    private fun run(entry: AutoCalendarEntry, block: suspend (AutoCalendarEntry) -> Message?) {
        viewModelScope.launch(failureHandler) {
            val message = block(entry)
            // The notification of this entry, if still showing, is out of date now.
            notifier.cancel(entry.candidate.accountUuid, entry.candidate.messageId)
            load(message)
        }
    }

    private fun reload() {
        viewModelScope.launch(failureHandler) { load(null) }
    }

    private suspend fun load(message: Message?) {
        val entries = entryStore.getAll().sortedByDescending { it.updatedAtMillis }
        updateState { it.copy(isLoading = false, entries = entries, message = message) }
    }
}
