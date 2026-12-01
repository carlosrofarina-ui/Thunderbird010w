package net.thunderbird.feature.mail.message.rule

import java.text.Normalizer
import java.util.Locale

/**
 * A rule written by the user and confirmed after the AI turned it into [conditions] and [action].
 *
 * @param description The text the user wrote, kept so it can be edited again later.
 */
data class MailRule(
    val id: String,
    val title: String,
    val description: String,
    val conditions: RuleConditions,
    val action: RuleAction,
    val isEnabled: Boolean = true,
    val createdAtMillis: Long,
)

/**
 * What a message must satisfy for the rule to apply. At least one of the fields must be set; when
 * [semanticCategory] is the only one, the rule needs the AI to classify every message.
 */
data class RuleConditions(
    val senders: List<String> = emptyList(),
    val subjectWords: List<String> = emptyList(),
    val hasAttachment: Boolean? = null,
    val semanticCategory: String? = null,
) {
    val hasDeterministicConditions: Boolean
        get() = senders.isNotEmpty() || subjectWords.isNotEmpty() || hasAttachment != null

    val isUsable: Boolean
        get() = hasDeterministicConditions || !semanticCategory.isNullOrBlank()

    /** Deterministic check only; the semantic category is evaluated by the engine with the AI. */
    fun matches(message: RuleMessage): Boolean {
        return matchesSender(message.senderEmail) &&
            matchesSubject(message.subject) &&
            matchesAttachment(message.hasAttachments)
    }

    private fun matchesSender(email: String): Boolean {
        val address = email.trim().lowercase(Locale.ROOT)
        val domain = address.substringAfter('@', missingDelimiterValue = "")
        return senders.isEmpty() || (
            address.isNotEmpty() && senders.any { rule ->
                val value = rule.trim().lowercase(Locale.ROOT)
                value.isNotEmpty() && (
                    address == value ||
                        ('@' !in value && (domain == value || domain.endsWith(".$value")))
                    )
            }
            )
    }

    private fun matchesSubject(subject: String): Boolean {
        if (subjectWords.isEmpty()) return true
        val text = normalize(subject)
        return subjectWords.any { word -> word.isNotBlank() && text.contains(normalize(word)) }
    }

    private fun matchesAttachment(hasAttachments: Boolean): Boolean =
        hasAttachment == null || hasAttachment == hasAttachments

    private fun normalize(value: String): String =
        Normalizer.normalize(value, Normalizer.Form.NFD)
            .replace(ACCENT_MARKS, "")
            .lowercase(Locale.ROOT)

    private companion object {
        private val ACCENT_MARKS = Regex("\\p{M}+")
    }
}

sealed interface RuleAction {
    /** Moves the message to the folder with this name; the name is compared without case. */
    data class MoveToFolder(val folder: String) : RuleAction

    data object MarkAsRead : RuleAction

    data object Star : RuleAction

    data object Archive : RuleAction
}

/** The header data and short preview the message list already has. No body is downloaded for a rule. */
data class RuleMessage(
    val accountUuid: String,
    val messageId: String,
    val folderId: Long,
    val senderName: String,
    val senderEmail: String,
    val subject: String,
    val snippet: String,
    val dateMillis: Long,
    val hasAttachments: Boolean = false,
)
