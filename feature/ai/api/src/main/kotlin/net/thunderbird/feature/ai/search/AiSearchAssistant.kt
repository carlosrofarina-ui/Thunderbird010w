package net.thunderbird.feature.ai.search

import androidx.compose.runtime.Composable

/**
 * Entry point for searching with a natural-language question.
 *
 * Only the question typed by the user is sent to the AI provider. When [AiSearchRequest.filters] is `null`, the
 * caller runs the ordinary text search instead.
 */
interface AiSearchAssistant {
    /**
     * @param initialQuestion Text already in the search field, if any.
     * @param onSearch Called with the understood filters, or with `null` filters for the ordinary search.
     * @param onDismiss Called when the sheet is closed without searching.
     */
    @Composable
    fun Content(
        initialQuestion: String,
        onSearch: (AiSearchRequest) -> Unit,
        onDismiss: () -> Unit,
    )
}

data class AiSearchRequest(
    val question: String,
    val filters: AiSearchFilters?,
)
