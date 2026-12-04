package net.thunderbird.feature.focus

/**
 * Decides whether a new message is urgent enough to break through the focus mode. Implementations must be
 * conservative: when they cannot decide (no AI, no key, no consent, spending cap, error) the answer is `false`.
 */
fun interface FocusUrgencyClassifier {
    suspend fun isUrgent(
        accountUuid: String,
        senderName: String,
        senderEmail: String,
        subject: String,
        snippet: String,
    ): Boolean
}
