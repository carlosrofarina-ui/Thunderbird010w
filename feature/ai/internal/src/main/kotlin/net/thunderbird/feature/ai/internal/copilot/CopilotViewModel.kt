package net.thunderbird.feature.ai.internal.copilot

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import net.thunderbird.feature.ai.copilot.CopilotMailbox
import net.thunderbird.feature.ai.internal.copilot.CopilotContract.Effect
import net.thunderbird.feature.ai.internal.copilot.CopilotContract.Event
import net.thunderbird.feature.ai.internal.copilot.CopilotContract.State

internal class CopilotViewModel(
    private val mailbox: CopilotMailbox,
) : CopilotContract.ViewModel(initialState = State()) {

    private var loadJob: Job? = null

    // A failing lookup shows an empty list instead of taking the screen down.
    private val failureHandler = CoroutineExceptionHandler { _, _ ->
        updateState { it.copy(isLoading = false, messages = emptyList()) }
    }

    override fun event(event: Event) {
        when (event) {
            is Event.OnShortcutClick -> open(event.shortcut)
            is Event.OnMessageClick -> emitEffect(Effect.OpenMessage(event.key))
            is Event.OnReplyClick -> emitEffect(Effect.Reply(event.key))
            Event.OnBack -> {
                if (state.value.openShortcut != null) {
                    loadJob?.cancel()
                    updateState { State() }
                } else {
                    emitEffect(Effect.Close)
                }
            }
        }
    }

    private fun open(shortcut: CopilotShortcut) {
        if (!shortcut.isAvailable) return

        loadJob?.cancel()
        updateState { State(openShortcut = shortcut, isLoading = true) }
        loadJob = viewModelScope.launch(failureHandler) {
            val messages = when (shortcut) {
                CopilotShortcut.ImportantMail -> mailbox.findImportantUnread(LIMIT)
                CopilotShortcut.PendingReplies -> mailbox.findPendingReplies(LIMIT)
                else -> emptyList()
            }
            updateState { it.copy(isLoading = false, messages = messages) }
        }
    }

    private companion object {
        const val LIMIT = 30
    }
}
