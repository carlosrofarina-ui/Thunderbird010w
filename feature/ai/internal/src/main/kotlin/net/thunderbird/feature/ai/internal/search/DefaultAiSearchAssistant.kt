package net.thunderbird.feature.ai.internal.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import net.thunderbird.components.ui.bolt.organism.ModalBottomSheet
import net.thunderbird.core.ui.contract.mvi.observe
import net.thunderbird.feature.ai.internal.search.AiSearchContract.Effect
import net.thunderbird.feature.ai.internal.search.AiSearchContract.Event
import net.thunderbird.feature.ai.search.AiSearchAssistant
import net.thunderbird.feature.ai.search.AiSearchRequest
import org.koin.compose.viewmodel.koinViewModel

internal class DefaultAiSearchAssistant : AiSearchAssistant {
    @Composable
    override fun Content(
        initialQuestion: String,
        onSearch: (AiSearchRequest) -> Unit,
        onDismiss: () -> Unit,
    ) {
        val viewModel: AiSearchContract.ViewModel = koinViewModel<AiSearchViewModel>()
        val (state, dispatch) = viewModel.observe { effect ->
            when (effect) {
                is Effect.Search -> onSearch(AiSearchRequest(question = effect.question, filters = effect.filters))
                Effect.Dismiss -> onDismiss()
            }
        }

        LaunchedEffect(Unit) {
            if (initialQuestion.isNotBlank() && viewModel.state.value.question.isBlank()) {
                dispatch(Event.OnQuestionChange(initialQuestion))
            }
        }

        ModalBottomSheet(onDismissRequest = { dispatch(Event.OnDismiss) }) {
            AiSearchContent(state = state.value, onEvent = { dispatch(it) })
        }
    }
}
