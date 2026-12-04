package net.thunderbird.feature.ai.internal.copilot

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import net.thunderbird.feature.ai.copilot.CopilotMailbox
import net.thunderbird.feature.ai.copilot.CopilotMessage
import net.thunderbird.feature.ai.internal.copilot.CopilotContract.Effect
import net.thunderbird.feature.ai.internal.copilot.CopilotContract.Event
import net.thunderbird.feature.ai.internal.copilot.CopilotContract.State

internal class CopilotViewModel(
    private val mailbox: CopilotMailbox,
) : CopilotContract.ViewModel(initialState = State()) {

    private var loadJob: Job? = null

    // A failing lookup shows an empty list instead of taking the screen down.
    private val failureHandler = CoroutineExceptionHandler { _, _ ->
        updateState { it.copy(isLoading = false, messages = emptyList(), senders = emptyList()) }
    }

    override fun event(event: Event) {
        when (event) {
            is Event.OnShortcutClick -> open(event.shortcut)

            is Event.OnMessageClick -> emitEffect(Effect.OpenMessage(event.key))

            is Event.OnReplyClick -> emitEffect(Effect.Reply(event.key))

            is Event.OnUnsubscribeClick -> {
                updateState { it.copy(unsubscribeFailed = false) }
                emitEffect(Effect.Unsubscribe(event.key))
            }

            Event.OnUnsubscribeFailed -> updateState { it.copy(unsubscribeFailed = true) }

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
            when (shortcut) {
                CopilotShortcut.ImportantMail -> showMessages(mailbox.findImportantUnread(LIMIT))

                CopilotShortcut.PendingReplies -> showMessages(mailbox.findPendingReplies(LIMIT))

                CopilotShortcut.ReadReceipts -> showMessages(mailbox.findReadReceipts(LIMIT))

                CopilotShortcut.Unsubscribe -> {
                    val senders = mailbox.findNewsletterSenders(LIMIT)
                    updateState { it.copy(isLoading = false, senders = senders) }
                }

                // The task list loads itself; the hub only has to open it.
                CopilotShortcut.Tasks -> updateState { it.copy(isLoading = false) }

                // The weekly report loads itself, too.
                CopilotShortcut.Weekly -> updateState { it.copy(isLoading = false) }
            }
        }
    }

    private fun showMessages(messages: List<CopilotMessage>) {
        updateState { it.copy(isLoading = false, messages = messages) }
    }

    private companion object {
        const val LIMIT = 30
    }
}
