package net.thunderbird.feature.ai.internal.calendar

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** A calendar event found in a message, in the device's local time. */
internal data class ExtractedEvent(
    val title: String,
    val start: LocalDateTime,
    val end: LocalDateTime,
    val isAllDay: Boolean,
    val location: String?,
)

/**
 * Reads the JSON the AI provider returns for [CalendarEventPrompt]. The provider sometimes wraps it in a Markdown code
 * block or adds a sentence around it, so only the outermost `{…}` is parsed. Returns `null` when no event was found or
 * the answer can't be understood.
 */
internal object CalendarEventParser {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parse(raw: String, zone: ZoneId = ZoneId.systemDefault()): ExtractedEvent? {
        val obj = jsonObjectIn(raw) ?: return null
        return runCatching { toEvent(obj, zone) }.getOrNull()
    }

    private fun jsonObjectIn(raw: String): JsonObject? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching { json.parseToJsonElement(raw.substring(start, end + 1)).jsonObject }.getOrNull()
    }

    private fun toEvent(obj: JsonObject, zone: ZoneId): ExtractedEvent? {
        val isFound = obj.text("found") != "false"
        val title = obj.text("title")
        val startRaw = obj.text("start")
        if (!isFound || title == null || startRaw == null) return null

        val endRaw = obj.text("end")
        val location = obj.text("location")
        return if ('T' in startRaw) {
            timedEvent(title, startRaw, endRaw, location, zone)
        } else {
            allDayEvent(title, startRaw, endRaw, location)
        }
    }

    private fun timedEvent(
        title: String,
        startRaw: String,
        endRaw: String?,
        location: String?,
        zone: ZoneId,
    ): ExtractedEvent? {
        val start = parseDateTime(startRaw, zone) ?: return null
        val end = endRaw?.let { parseDateTime(it, zone) }?.takeIf { it.isAfter(start) }
            ?: start.plusHours(1)
        return ExtractedEvent(title, start, end, isAllDay = false, location = location)
    }

    private fun allDayEvent(title: String, startRaw: String, endRaw: String?, location: String?): ExtractedEvent? {
        val day = parseDate(startRaw) ?: return null
        val lastDay = endRaw?.let { parseDate(it.substringBefore('T')) }?.takeIf { !it.isBefore(day) } ?: day
        return ExtractedEvent(
            title = title,
            start = day.atStartOfDay(),
            end = lastDay.plusDays(1).atStartOfDay(),
            isAllDay = true,
            location = location,
        )
    }

    /** The trimmed text of [key], or `null` when it is missing, `null` or blank. */
    private fun JsonObject.text(key: String): String? =
        this[key]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

    private fun parseDate(value: String): LocalDate? = runCatching {
        LocalDate.parse(value.take(DATE_LENGTH))
    }.getOrNull()

    private fun parseDateTime(value: String, zone: ZoneId): LocalDateTime? =
        runCatching { LocalDateTime.parse(value) }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(value).atZoneSameInstant(zone).toLocalDateTime() }.getOrNull()
            ?: runCatching { LocalDateTime.parse(value.take(DATE_TIME_LENGTH)) }.getOrNull()

    private const val DATE_LENGTH = 10
    private const val DATE_TIME_LENGTH = 16
}
