package net.thunderbird.feature.ai.internal.search

import java.time.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import net.thunderbird.feature.ai.search.AiSearchFilters
import net.thunderbird.feature.ai.search.AiSearchFolder

/**
 * Validates the JSON returned by the model before it becomes a search.
 *
 * A response without a usable filter returns `null`, so the caller can fall back to the ordinary search.
 */
internal object AiSearchFilterParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @Suppress("ReturnCount")
    fun parse(raw: String, today: LocalDate): AiSearchFilters? {
        val payload = extractObject(raw) ?: return null
        val response = runCatching { json.decodeFromString<AiSearchResponse>(payload) }.getOrNull() ?: return null

        val rawFrom = AiSearchDateParser.parseStart(response.from.orEmpty().substringBefore('T'), today)
        val rawTo = AiSearchDateParser.parseEnd(response.to.orEmpty().substringBefore('T'), today)
        val (from, to) = if (rawFrom != null && rawTo != null && rawFrom > rawTo) {
            rawTo to rawFrom
        } else {
            rawFrom to rawTo
        }

        val filters = AiSearchFilters(
            senders = response.senders.cleanStrings(),
            recipients = response.recipients.cleanStrings(),
            text = response.text.cleanStrings(),
            from = from,
            to = to,
            hasAttachment = response.hasAttachment,
            attachmentType = normalizeAttachmentType(response.attachmentType),
            unread = response.unread,
            starred = response.starred,
            folder = response.folder?.trim()?.takeIf { it.isNotEmpty() }?.let { AiSearchFolder.fromToken(it) },
            account = response.account?.trim()?.lowercase()?.takeIf { it.isNotEmpty() },
        )

        return filters.takeUnless { it.isEmpty }
    }

    private fun extractObject(raw: String): String? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return raw.substring(start, end + 1)
    }

    private fun List<String>?.cleanStrings(): List<String> {
        return orEmpty()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
    }

    private fun normalizeAttachmentType(raw: String?): String? {
        return raw
            ?.trim()
            ?.removePrefix(".")
            ?.lowercase()
            ?.takeIf { it.matches(Regex("[a-z0-9]{1,10}")) }
    }

    @Serializable
    private data class AiSearchResponse(
        val senders: List<String>? = null,
        val recipients: List<String>? = null,
        val text: List<String>? = null,
        val from: String? = null,
        val to: String? = null,
        val hasAttachment: Boolean? = null,
        val attachmentType: String? = null,
        val unread: Boolean? = null,
        val starred: Boolean? = null,
        val folder: String? = null,
        val account: String? = null,
    )
}
