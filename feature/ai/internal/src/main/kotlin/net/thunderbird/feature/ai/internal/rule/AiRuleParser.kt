package net.thunderbird.feature.ai.internal.rule

import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import net.thunderbird.feature.mail.message.rule.RuleAction
import net.thunderbird.feature.mail.message.rule.RuleConditions

/**
 * Validates the JSON returned by the model before it becomes a rule.
 *
 * A response without a usable condition or action returns [RuleInterpretation.NotUnderstood], so nothing is saved.
 */
internal object AiRuleParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @Suppress("ReturnCount")
    fun parse(raw: String): RuleInterpretation {
        val payload = extractObject(raw) ?: return RuleInterpretation.NotUnderstood
        val response = runCatching { json.decodeFromString<RuleResponse>(payload) }.getOrNull()
            ?: return RuleInterpretation.NotUnderstood

        val action = response.action.toAction(response.folder) ?: return RuleInterpretation.NotUnderstood
        val conditions = RuleConditions(
            senders = response.senders.orEmpty()
                .map { it.trim().lowercase(Locale.ROOT) }
                .filter { it.isNotEmpty() }
                .distinct(),
            subjectWords = response.subjectWords.normalize(),
            hasAttachment = response.hasAttachment,
            semanticCategory = response.semanticCategory?.trim()?.takeIf { it.isNotEmpty() },
        )
        return if (conditions.isUsable) {
            RuleInterpretation.Success(conditions = conditions, action = action)
        } else {
            RuleInterpretation.NotUnderstood
        }
    }

    private fun extractObject(raw: String): String? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return raw.substring(start, end + 1)
    }

    private fun List<String>?.normalize(): List<String> =
        orEmpty().map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    private fun String?.toAction(folder: String?): RuleAction? = when (this?.trim()?.uppercase(Locale.ROOT)) {
        "MOVE" -> folder?.trim()?.takeIf { it.isNotEmpty() }?.let { RuleAction.MoveToFolder(it) }
        "MARK_READ" -> RuleAction.MarkAsRead
        "STAR" -> RuleAction.Star
        "ARCHIVE" -> RuleAction.Archive
        else -> null
    }

    @Serializable
    private data class RuleResponse(
        val senders: List<String>? = null,
        val subjectWords: List<String>? = null,
        val hasAttachment: Boolean? = null,
        val semanticCategory: String? = null,
        val action: String? = null,
        val folder: String? = null,
    )
}
