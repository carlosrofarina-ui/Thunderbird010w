package net.thunderbird.feature.ai.internal.meeting

import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import net.thunderbird.feature.ai.AiMeeting

/**
 * Reads the JSON the AI provider returns for [MeetingPrompt]. The provider sometimes wraps it in a Markdown code block
 * or adds a sentence around it, so only the outermost `{…}` is parsed.
 *
 * Returns `null` when no meeting was found, the answer can't be understood, the title or the start is missing, the
 * start has a date but no time, the date is implausible or the confidence is below [MIN_CONFIDENCE]. Nothing from the
 * answer is ever logged.
 */
internal object MeetingParser {
    const val MIN_CONFIDENCE = 0.6
    const val MAX_DAYS_IN_FUTURE = 365L
    const val DEFAULT_DURATION_MINUTES = 60
    const val MAX_DURATION_MINUTES = 24 * 60

    private const val MAX_TITLE_LENGTH = 80
    private const val MAX_LOCATION_LENGTH = 200
    private const val DATE_TIME_LENGTH = 16

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parse(raw: String, today: LocalDate): AiMeeting? {
        val obj = jsonObjectIn(raw) ?: return null
        return runCatching { toMeeting(obj, today) }.getOrNull()
    }

    private fun jsonObjectIn(raw: String): JsonObject? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching { json.parseToJsonElement(raw.substring(start, end + 1)).jsonObject }.getOrNull()
    }

    @Suppress("ReturnCount")
    private fun toMeeting(obj: JsonObject, today: LocalDate): AiMeeting? {
        if (obj.text("found") == "false") return null
        val title = obj.text("title")?.take(MAX_TITLE_LENGTH) ?: return null
        val start = obj.text("start")?.let(::parseDateTime) ?: return null
        val confidence = obj.text("confidence")?.toDoubleOrNull() ?: return null
        val plausible = !start.toLocalDate().isBefore(today) &&
            !start.toLocalDate().isAfter(today.plusDays(MAX_DAYS_IN_FUTURE))
        if (confidence !in MIN_CONFIDENCE..1.0 || !plausible) return null

        return AiMeeting(
            title = title,
            start = start,
            durationMinutes = durationOf(obj),
            location = obj.text("location")?.take(MAX_LOCATION_LENGTH),
            confidence = confidence,
        )
    }

    private fun durationOf(obj: JsonObject): Int {
        val minutes = obj.text("duration_minutes")?.toDoubleOrNull()?.toInt()
        return minutes?.takeIf { it in 1..MAX_DURATION_MINUTES } ?: DEFAULT_DURATION_MINUTES
    }

    /** The trimmed text of [key], or `null` when it is missing, `null` or blank. */
    private fun JsonObject.text(key: String): String? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        return primitive.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
    }

    /** Only a date and a time count: `YYYY-MM-DDTHH:MM`, with optional seconds and offset ignored. */
    private fun parseDateTime(value: String): LocalDateTime? {
        val hasTime = 'T' in value && value.length >= DATE_TIME_LENGTH
        return if (hasTime) runCatching { LocalDateTime.parse(value.take(DATE_TIME_LENGTH)) }.getOrNull() else null
    }
}
