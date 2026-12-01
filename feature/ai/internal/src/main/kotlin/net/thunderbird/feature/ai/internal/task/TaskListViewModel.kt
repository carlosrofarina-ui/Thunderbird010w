package net.thunderbird.feature.ai.internal.task

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import net.thunderbird.feature.ai.internal.task.TaskListContract.Effect
import net.thunderbird.feature.ai.internal.task.TaskListContract.Event
import net.thunderbird.feature.ai.internal.task.TaskListContract.State
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStatus
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStore
import net.thunderbird.feature.mail.message.autocalendar.EmailTasks

internal class TaskListViewModel(
    private val store: EmailTaskStore,
) : TaskListContract.ViewModel(initialState = State()) {

    init {
        viewModelScope.launch { load() }
    }

    override fun event(event: Event) {
        when (event) {
            is Event.OnDoneClick -> changeStatus(event.id, EmailTaskStatus.Done)

            is Event.OnReopenClick -> changeStatus(event.id, EmailTaskStatus.Open)

            is Event.OnDeleteClick -> delete(event.id)

            is Event.OnOpenEmailClick -> if (event.messageId.isNotBlank()) {
                emitEffect(Effect.OpenEmail(event.messageId))
            }
        }
    }

    private fun changeStatus(id: String, status: EmailTaskStatus) {
        viewModelScope.launch {
            store.updateStatus(id, status)
            load()
        }
    }

    private fun delete(id: String) {
        viewModelScope.launch {
            store.remove(id)
            load()
        }
    }

    private suspend fun load() {
        val tasks = EmailTasks.sorted(store.getAll())
        updateState { it.copy(tasks = tasks, isLoading = false) }
    }
}
