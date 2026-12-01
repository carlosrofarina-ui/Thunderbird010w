package net.thunderbird.feature.ai.internal.search

import java.text.Normalizer
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * Reads the period of a search request. The AI is asked for absolute dates, but the same parser is used to validate
 * what it returns and to understand the relative expressions users type.
 */
@Suppress("TooManyFunctions")
internal object AiSearchDateParser {

    fun parseStart(raw: String, today: LocalDate): LocalDate? = parseRange(raw, today)?.start

    fun parseEnd(raw: String, today: LocalDate): LocalDate? = parseRange(raw, today)?.endInclusive

    fun parseRange(raw: String, today: LocalDate): ClosedRange<LocalDate>? {
        val text = raw.normalize()
        if (text.isEmpty()) return null

        return parseIsoDate(text)?.let { it..it }
            ?: parseYearMonth(text)?.toRange()
            ?: parseSlashMonth(text)?.toRange()
            ?: fixedRange(text, today)
            ?: parseWeek(text, today)
            ?: parseLastDays(text, today)
            ?: parseMonthName(text, today)
    }

    private fun parseIsoDate(text: String): LocalDate? {
        if (!text.matches(Regex("\\d{4}-\\d{1,2}-\\d{1,2}"))) return null
        val parts = text.split('-')
        return runCatching {
            LocalDate.of(parts[0].toInt(), parts[1].toInt(), parts[2].toInt())
        }.getOrNull()
    }

    private fun parseYearMonth(text: String): YearMonth? {
        if (!text.matches(Regex("\\d{4}-\\d{1,2}"))) return null
        val parts = text.split('-')
        return runCatching { YearMonth.of(parts[0].toInt(), parts[1].toInt()) }.getOrNull()
    }

    private fun parseSlashMonth(text: String): YearMonth? {
        if (!text.matches(Regex("\\d{1,2}/\\d{4}"))) return null
        val parts = text.split('/')
        return runCatching { YearMonth.of(parts[1].toInt(), parts[0].toInt()) }.getOrNull()
    }

    private fun fixedRange(text: String, today: LocalDate): ClosedRange<LocalDate>? {
        return when (text) {
            "hoje", "today" -> today..today
            "ontem", "yesterday" -> today.minusDays(1).let { it..it }
            "amanha", "tomorrow" -> today.plusDays(1).let { it..it }
            "este mes", "mes atual", "this month" -> YearMonth.from(today).toRange()
            "mes passado", "last month" -> YearMonth.from(today).minusMonths(1).toRange()
            "este ano", "this year" -> today.withDayOfYear(1)..today.withDayOfYear(today.lengthOfYear())
            else -> null
        }
    }

    private fun parseWeek(text: String, today: LocalDate): ClosedRange<LocalDate>? {
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        return when (text) {
            "esta semana", "this week" -> monday..monday.plusDays(DAYS_IN_WEEK - 1)
            "semana passada", "last week" -> monday.minusDays(DAYS_IN_WEEK)..monday.minusDays(1)
            else -> null
        }
    }

    private fun parseLastDays(text: String, today: LocalDate): ClosedRange<LocalDate>? {
        val days = Regex("(?:ultimos|last)\\s+(\\d{1,3})\\s+(?:dias|days)")
            .matchEntire(text)
            ?.groupValues
            ?.get(1)
            ?.toIntOrNull()
            ?.takeIf { it > 0 }
            ?: return null
        return today.minusDays((days - 1).toLong())..today
    }

    private fun parseMonthName(text: String, today: LocalDate): ClosedRange<LocalDate>? {
        val tokens = text.split(Regex("[\\s/,]+")).filter { it.isNotEmpty() && it !in FILLER_WORDS }
        val month = tokens.firstNotNullOfOrNull { MONTHS[it] } ?: return null
        val explicitYear = tokens.mapNotNull { it.toIntOrNull() }.firstOrNull { it in MIN_YEAR..MAX_YEAR }
        val year = explicitYear ?: if (month > today.month) today.year - 1 else today.year
        return YearMonth.of(year, month).toRange()
    }

    private fun YearMonth.toRange(): ClosedRange<LocalDate> = atDay(1)..atEndOfMonth()

    private fun String.normalize(): String {
        val lower = trim().lowercase(Locale.ROOT)
        val decomposed = Normalizer.normalize(lower, Normalizer.Form.NFD)
        return decomposed.replace(Regex("\\p{Mn}+"), "").trim()
    }

    private const val MIN_YEAR = 1900
    private const val MAX_YEAR = 2200
    private const val DAYS_IN_WEEK = 7L

    private val FILLER_WORDS = setOf("de", "do", "da", "of", "em", "in")

    private val MONTHS: Map<String, Month> = buildMap {
        Month.entries.forEach { month ->
            put(month.name.lowercase(Locale.ROOT), month)
        }
        put("janeiro", Month.JANUARY)
        put("fevereiro", Month.FEBRUARY)
        put("marco", Month.MARCH)
        put("abril", Month.APRIL)
        put("maio", Month.MAY)
        put("junho", Month.JUNE)
        put("julho", Month.JULY)
        put("agosto", Month.AUGUST)
        put("setembro", Month.SEPTEMBER)
        put("outubro", Month.OCTOBER)
        put("novembro", Month.NOVEMBER)
        put("dezembro", Month.DECEMBER)
        put("jan", Month.JANUARY)
        put("fev", Month.FEBRUARY)
        put("feb", Month.FEBRUARY)
        put("abr", Month.APRIL)
        put("apr", Month.APRIL)
        put("mai", Month.MAY)
        put("may", Month.MAY)
        put("jun", Month.JUNE)
        put("jul", Month.JULY)
        put("ago", Month.AUGUST)
        put("aug", Month.AUGUST)
        put("set", Month.SEPTEMBER)
        put("sep", Month.SEPTEMBER)
        put("out", Month.OCTOBER)
        put("oct", Month.OCTOBER)
        put("nov", Month.NOVEMBER)
        put("dez", Month.DECEMBER)
        put("dec", Month.DECEMBER)
    }
}
