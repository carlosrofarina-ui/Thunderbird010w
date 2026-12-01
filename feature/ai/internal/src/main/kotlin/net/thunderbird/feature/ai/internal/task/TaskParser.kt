package net.thunderbird.feature.ai.internal.task

import java.time.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import net.thunderbird.feature.ai.AiTask

/**
 * Reads the JSON the AI provider returns for [TaskPrompt]. The provider sometimes wraps it in a Markdown code block
 * or adds a sentence around it, so only the outermost `{…}` is parsed.
 *
 * Returns `null` when no task was found or the answer can't be understood. Tasks with an empty description or a
 * confidence below [MIN_CONFIDENCE] are dropped, and so is an implausible due date (the task keeps no deadline).
 * Nothing from the answer is ever logged.
 */
internal object TaskParser {
    const val MIN_CONFIDENCE = 0.6
    const val MAX_TASKS = 5
    const val MAX_DAYS_IN_FUTURE = 365L
    const val MAX_DESCRIPTION_LENGTH = 200

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @Suppress("ReturnCount")
    fun parse(raw: String, today: LocalDate): List<AiTask>? {
        val obj = jsonObjectIn(raw) ?: return null
        if (obj.text("found") == "false") return null
        val array = obj["tasks"] as? JsonArray ?: return null
        val tasks = array.mapNotNull { element ->
            (element as? JsonObject)?.let { toTask(it, today) }
        }
            .distinctBy { it.description.lowercase() }
            .take(MAX_TASKS)
        return tasks.takeIf { it.isNotEmpty() }
    }

    private fun jsonObjectIn(raw: String): JsonObject? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching { json.parseToJsonElement(raw.substring(start, end + 1)).jsonObject }.getOrNull()
    }

    @Suppress("ReturnCount")
    private fun toTask(obj: JsonObject, today: LocalDate): AiTask? {
        val description = obj.text("description")?.take(MAX_DESCRIPTION_LENGTH) ?: return null
        val confidence = obj.text("confidence")?.toDoubleOrNull() ?: return null
        if (confidence !in MIN_CONFIDENCE..1.0) return null
        return AiTask(
            description = description,
            dueDate = obj.text("due_date")?.let { plausibleDate(it, today) },
            confidence = confidence,
        )
    }

    private fun plausibleDate(value: String, today: LocalDate): LocalDate? {
        val date = runCatching { LocalDate.parse(value) }.getOrNull() ?: return null
        return date.takeIf { !it.isBefore(today) && !it.isAfter(today.plusDays(MAX_DAYS_IN_FUTURE)) }
    }

    /** The trimmed text of [key], or `null` when it is missing, `null` or blank. */
    private fun JsonObject.text(key: String): String? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        return primitive.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
    }
}
