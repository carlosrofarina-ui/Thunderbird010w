package net.thunderbird.feature.mail.message.invite

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Minimal iCalendar (RFC 5545) reader for the first VEVENT of an invitation. Handles folded lines, `TZID`, UTC
 * (`Z`) and floating times, all-day dates (`VALUE=DATE`), `DTEND` or `DURATION`, and escaped text. Returns `null`
 * when there is no usable event.
 */
@Suppress("TooManyFunctions")
object IcsParser {

    // Each guard rejects one missing or unreadable required field; early returns keep that readable.
    @Suppress("ReturnCount")
    fun parse(ics: String, deviceZone: ZoneId = ZoneId.systemDefault()): CalendarInvite? {
        val lines = unfold(ics)
        val event = firstEvent(lines) ?: return null

        val summary = event["SUMMARY"]?.let { unescape(it.value) }?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val startProp = event["DTSTART"] ?: return null
        val start = parseTime(startProp, deviceZone) ?: return null

        val endProp = event["DTEND"]
        val durationProp = event["DURATION"]
        val parsedEnd = when {
            endProp != null -> parseTime(endProp, deviceZone)?.dateTime
            durationProp != null -> parseDuration(durationProp.value)?.let { start.dateTime.plus(it) }
            else -> null
        }
        val defaultEnd = if (start.isAllDay) start.dateTime.plusDays(1) else start.dateTime.plusHours(1)
        val end = parsedEnd?.takeIf { it.isAfter(start.dateTime) } ?: defaultEnd

        return CalendarInvite(
            summary = summary,
            start = start.dateTime,
            end = end,
            isAllDay = start.isAllDay,
            location = event["LOCATION"]?.let { unescape(it.value).trim() }?.takeIf { it.isNotEmpty() },
            description = event["DESCRIPTION"]?.let { unescape(it.value).trim() }?.takeIf { it.isNotEmpty() },
            organizer = event["ORGANIZER"]?.let { organizerOf(it) },
            uid = uidOf(event),
            sequence = sequenceOf(event),
            isCancelled = isCancelled(event, lines),
        )
    }

    private fun uidOf(event: Map<String, Property>): String? =
        event["UID"]?.value?.trim()?.takeIf { it.isNotEmpty() }

    private fun sequenceOf(event: Map<String, Property>): Int =
        event["SEQUENCE"]?.value?.trim()?.toIntOrNull()?.coerceAtLeast(0) ?: 0

    private fun isCancelled(event: Map<String, Property>, lines: List<String>): Boolean =
        event["STATUS"]?.value?.trim().equals("CANCELLED", ignoreCase = true) ||
            calendarMethod(lines).equals("CANCEL", ignoreCase = true)

    /** The `METHOD` of the calendar object (it sits before the first event), or `null` when there is none. */
    private fun calendarMethod(lines: List<String>): String? = lines
        .takeWhile { !it.trim().equals("BEGIN:VEVENT", ignoreCase = true) }
        .firstOrNull { it.trim().startsWith("METHOD:", ignoreCase = true) }
        ?.trim()
        ?.substring("METHOD:".length)
        ?.trim()

    internal data class Property(val name: String, val params: Map<String, String>, val value: String)

    private data class Time(val dateTime: LocalDateTime, val isAllDay: Boolean)

    internal fun unfold(ics: String): List<String> {
        val result = mutableListOf<String>()
        for (raw in ics.replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
            if ((raw.startsWith(" ") || raw.startsWith("\t")) && result.isNotEmpty()) {
                result[result.lastIndex] = result.last() + raw.substring(1)
            } else if (raw.isNotEmpty()) {
                result.add(raw)
            }
        }
        return result
    }

    private fun firstEvent(lines: List<String>): Map<String, Property>? {
        var inEvent = false
        var nested = 0
        val props = mutableMapOf<String, Property>()
        for (line in lines) {
            val upper = line.trim().uppercase()
            when {
                !inEvent -> if (upper == "BEGIN:VEVENT") inEvent = true
                upper == "END:VEVENT" && nested == 0 -> return props.takeIf { it.isNotEmpty() }
                upper.startsWith("BEGIN:") -> nested++
                upper.startsWith("END:") -> if (nested > 0) nested--
                nested == 0 -> parseProperty(line)?.let { props.putIfAbsent(it.name, it) }
            }
        }
        return props.takeIf { inEvent && it.isNotEmpty() }
    }

    internal fun parseProperty(line: String): Property? {
        val colon = indexOfUnquoted(line, ':')
        if (colon <= 0) return null
        val parts = line.substring(0, colon).split(';')
        val params = parts.drop(1).mapNotNull { param ->
            val eq = param.indexOf('=')
            if (eq <= 0) null else param.substring(0, eq).uppercase() to param.substring(eq + 1).trim('"')
        }.toMap()
        return Property(parts[0].trim().uppercase(), params, line.substring(colon + 1))
    }

    private fun indexOfUnquoted(text: String, char: Char): Int {
        var quoted = false
        for (i in text.indices) {
            if (text[i] == '"') {
                quoted = !quoted
            } else if (text[i] == char && !quoted) {
                return i
            }
        }
        return -1
    }

    @Suppress("ReturnCount")
    private fun parseTime(prop: Property, deviceZone: ZoneId): Time? {
        val value = prop.value.trim()
        if (prop.params["VALUE"].equals("DATE", ignoreCase = true) || value.length == DATE_LENGTH) {
            val date = runCatching { LocalDate.parse(value.take(DATE_LENGTH), BASIC_DATE) }.getOrNull() ?: return null
            return Time(date.atStartOfDay(), isAllDay = true)
        }
        val local = runCatching { LocalDateTime.parse(value.take(DATE_TIME_LENGTH), BASIC_DATE_TIME) }.getOrNull()
            ?: return null
        val tzid = prop.params["TZID"]
        val sourceZone: ZoneId = when {
            value.endsWith("Z", ignoreCase = true) -> ZoneOffset.UTC
            tzid != null -> zoneOf(tzid) ?: deviceZone
            else -> deviceZone
        }
        return Time(local.atZone(sourceZone).withZoneSameInstant(deviceZone).toLocalDateTime(), isAllDay = false)
    }

    private fun zoneOf(tzid: String): ZoneId? {
        val cleaned = tzid.trim().removePrefix("/")
        return runCatching { ZoneId.of(cleaned) }.getOrNull()
            ?: WINDOWS_ZONES[cleaned]?.let { runCatching { ZoneId.of(it) }.getOrNull() }
    }

    internal fun parseDuration(value: String): Duration? {
        val match = DURATION_REGEX.matchEntire(value.trim()) ?: return null
        val groups = match.groupValues
        val negative = groups[1] == "-"
        val weeks = groups[2].toLongOrNull() ?: 0
        val days = groups[3].toLongOrNull() ?: 0
        var duration = Duration.ofDays(weeks * DAYS_PER_WEEK + days)
            .plusHours(groups[4].toLongOrNull() ?: 0)
            .plusMinutes(groups[5].toLongOrNull() ?: 0)
            .plusSeconds(groups[6].toLongOrNull() ?: 0)
        if (negative) duration = duration.negated()
        return duration.takeIf { !it.isZero && !it.isNegative }
    }

    internal fun unescape(text: String): String = buildString {
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '\\' && i + 1 < text.length) {
                val next = text[i + 1]
                append(if (next == 'n' || next == 'N') '\n' else next)
                i += 2
            } else {
                append(c)
                i++
            }
        }
    }

    private fun organizerOf(prop: Property): String? {
        prop.params["CN"]?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        val value = prop.value.trim()
        return (if (value.startsWith("mailto:", ignoreCase = true)) value.substring(MAILTO_LENGTH) else value)
            .takeIf { it.isNotEmpty() }
    }

    private const val DATE_LENGTH = 8
    private const val DATE_TIME_LENGTH = 15
    private const val DAYS_PER_WEEK = 7
    private const val MAILTO_LENGTH = 7
    private val BASIC_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd")
    private val BASIC_DATE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
    private val DURATION_REGEX =
        Regex("^([+-]?)P(?:(\\d+)W)?(?:(\\d+)D)?(?:T(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?)?$", RegexOption.IGNORE_CASE)

    /** Common Windows time zone names that Outlook writes in TZID. */
    private val WINDOWS_ZONES = mapOf(
        "E. South America Standard Time" to "America/Sao_Paulo",
        "SA Eastern Standard Time" to "America/Cayenne",
        "Pacific Standard Time" to "America/Los_Angeles",
        "Mountain Standard Time" to "America/Denver",
        "Central Standard Time" to "America/Chicago",
        "Eastern Standard Time" to "America/New_York",
        "GMT Standard Time" to "Europe/London",
        "W. Europe Standard Time" to "Europe/Berlin",
        "Romance Standard Time" to "Europe/Paris",
        "UTC" to "UTC",
    )
}
