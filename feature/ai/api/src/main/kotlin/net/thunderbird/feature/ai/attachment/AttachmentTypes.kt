package net.thunderbird.feature.ai.attachment

private val SUMMARIZABLE_EXTENSIONS = setOf("pdf", "txt", "text", "log", "md", "csv", "xlsx")

private val SUMMARIZABLE_MIME_TYPES = setOf(
    "application/pdf",
    "text/plain",
    "text/csv",
    "application/csv",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
)

/** The lowercase extension of [displayName] without the dot, or `null` when there is none. */
fun attachmentExtension(displayName: String?): String? {
    return displayName
        ?.substringAfterLast('.', missingDelimiterValue = "")
        ?.lowercase()
        ?.takeIf { it.isNotEmpty() }
}

/**
 * Whether the attachment can be turned into text locally and summarized. Images and archives are left out.
 */
fun isSummarizableAttachment(displayName: String?, mimeType: String?): Boolean {
    val extension = attachmentExtension(displayName)
    if (extension != null && extension in SUMMARIZABLE_EXTENSIONS) return true

    val normalizedMimeType = mimeType
        ?.substringBefore(';')
        ?.trim()
        ?.lowercase()
    return normalizedMimeType != null && normalizedMimeType in SUMMARIZABLE_MIME_TYPES
}
