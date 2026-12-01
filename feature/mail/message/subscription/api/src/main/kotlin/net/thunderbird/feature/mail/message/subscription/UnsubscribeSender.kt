package net.thunderbird.feature.mail.message.subscription

sealed interface UnsubscribeOutcome {
    data object Done : UnsubscribeOutcome

    /**
     * The sender only offers a page; the UI has to open it in a browser after the user confirms.
     */
    data class OpenLink(val url: String) : UnsubscribeOutcome

    data object Failed : UnsubscribeOutcome
}

interface UnsubscribeSender {
    suspend fun send(accountId: String, method: UnsubscribeMethod): UnsubscribeOutcome
}
