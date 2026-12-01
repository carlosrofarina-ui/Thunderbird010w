package net.thunderbird.feature.ai.internal.quickreply

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive

/**
 * Reads the suggestions the provider was asked to return as a JSON array of strings. Surrounding prose and a code
 * fence are tolerated, because models do not always follow the format exactly.
 */
internal object QuickReplyParser {
    private const val MAX_LENGTH = 300

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parse(output: String, max: Int = 3): List<String> {
        if (max <= 0) return emptyList()

        val start = output.indexOf('[')
        val end = output.lastIndexOf(']')
        if (start < 0 || end <= start) return emptyList()

        val element = runCatching { json.parseToJsonElement(output.substring(start, end + 1)) }.getOrNull()
        val array = element as? JsonArray ?: return emptyList()

        return array
            .mapNotNull { (it as? JsonPrimitive)?.takeIf { primitive -> primitive.isString }?.content }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { it.take(MAX_LENGTH) }
            .distinct()
            .take(max)
    }
}
