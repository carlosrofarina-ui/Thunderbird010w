package net.thunderbird.feature.ai.search

import java.time.ZoneId

/**
 * A search condition produced from [AiSearchFilters], independent of the legacy search implementation.
 */
data class AiSearchCondition(
    val field: AiSearchField,
    val attribute: AiSearchAttribute,
    val value: String,
)

enum class AiSearchField {
    Sender,
    Recipient,
    Text,
    Date,
    AttachmentCount,
    AttachmentName,
    Read,
    Flagged,
}

enum class AiSearchAttribute {
    Contains,
    Equals,
    GreaterThanOrEqual,
    LessThanOrEqual,
}

/**
 * Converts the filters into the conditions of the existing local search.
 *
 * Text conditions are kept as [AiSearchField.Text] and expanded by the legacy layer to subject or content, because
 * that expansion is specific to the search implementation.
 */
fun AiSearchFilters.toConditions(zoneId: ZoneId = ZoneId.systemDefault()): List<AiSearchCondition> = buildList {
    senders.cleanValues().forEach { add(AiSearchCondition(AiSearchField.Sender, AiSearchAttribute.Contains, it)) }
    recipients.cleanValues().forEach { add(AiSearchCondition(AiSearchField.Recipient, AiSearchAttribute.Contains, it)) }
    text.cleanValues().forEach { add(AiSearchCondition(AiSearchField.Text, AiSearchAttribute.Contains, it)) }

    from?.let { day ->
        val start = day.atStartOfDay(zoneId).toInstant().toEpochMilli()
        add(AiSearchCondition(AiSearchField.Date, AiSearchAttribute.GreaterThanOrEqual, start.toString()))
    }
    to?.let { day ->
        val end = day.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli() - 1
        add(AiSearchCondition(AiSearchField.Date, AiSearchAttribute.LessThanOrEqual, end.toString()))
    }

    hasAttachment?.let { hasAttachment ->
        add(
            AiSearchCondition(
                AiSearchField.AttachmentCount,
                if (hasAttachment) AiSearchAttribute.GreaterThanOrEqual else AiSearchAttribute.Equals,
                if (hasAttachment) "1" else "0",
            ),
        )
    }

    attachmentType?.trim()?.removePrefix(".")?.lowercase()?.takeIf { it.isNotBlank() }?.let { type ->
        add(AiSearchCondition(AiSearchField.AttachmentName, AiSearchAttribute.Contains, "%$type%"))
    }

    unread?.let { isUnread ->
        add(AiSearchCondition(AiSearchField.Read, AiSearchAttribute.Equals, if (isUnread) "0" else "1"))
    }

    starred?.let { isStarred ->
        add(AiSearchCondition(AiSearchField.Flagged, AiSearchAttribute.Equals, if (isStarred) "1" else "0"))
    }
}

private fun List<String>.cleanValues(): List<String> = map { it.trim() }.filter { it.isNotEmpty() }.distinct()
