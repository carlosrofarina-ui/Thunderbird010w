package net.thunderbird.feature.ai.search

import java.time.LocalDate

/**
 * Structured filters understood from a natural-language search request.
 *
 * The AI only fills this object; it never receives message content. Empty lists and `null` values mean the user did
 * not ask for that filter.
 */
data class AiSearchFilters(
    val senders: List<String> = emptyList(),
    val recipients: List<String> = emptyList(),
    val text: List<String> = emptyList(),
    val from: LocalDate? = null,
    val to: LocalDate? = null,
    val hasAttachment: Boolean? = null,
    val attachmentType: String? = null,
    val unread: Boolean? = null,
    val starred: Boolean? = null,
    val folder: AiSearchFolder? = null,
    val account: String? = null,
) {
    val isEmpty: Boolean
        get() = senders.none { it.isNotBlank() } &&
            recipients.none { it.isNotBlank() } &&
            text.none { it.isNotBlank() } &&
            from == null &&
            to == null &&
            hasAttachment == null &&
            attachmentType.isNullOrBlank() &&
            unread == null &&
            starred == null &&
            folder == null &&
            account.isNullOrBlank()
}

/** Special folders a search can be limited to. */
enum class AiSearchFolder {
    Inbox,
    Outbox,
    Sent,
    Drafts,
    Trash,
    Archive,
    Spam,
    ;

    companion object {
        fun fromToken(token: String): AiSearchFolder? {
            val normalized = token.trim().lowercase()
            return entries.firstOrNull { it.name.lowercase() == normalized }
        }
    }
}
