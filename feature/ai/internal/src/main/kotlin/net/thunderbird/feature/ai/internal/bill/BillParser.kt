package net.thunderbird.feature.ai.internal.bill

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.thunderbird.feature.ai.AiBill

/**
 * Reads the JSON the AI provider returns for [BillPrompt]. The provider sometimes wraps it in a Markdown code block
 * or adds a sentence around it, so only the outermost `{…}` is parsed.
 *
 * Returns `null` when no bill was found, the answer can't be understood, a required field is missing, the due date
 * is implausible or the confidence is below [MIN_CONFIDENCE]. Nothing from the answer is ever logged.
 */
internal object BillParser {
    const val MIN_CONFIDENCE = 0.6
    const val MAX_DAYS_IN_PAST = 30L
    const val MAX_DAYS_IN_FUTURE = 730L

    private const val BILL_CATEGORY = "bill"
    private const val MAX_ISSUER_LENGTH = 60
    private const val MIN_CODE_DIGITS = 20
    private const val MAX_CODE_LENGTH = 70
    private const val DATE_LENGTH = 10
    private const val CENTS_FACTOR = 100

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }
    private val codeCharacters = Regex("[0-9 .\\-]+")
    private val currencyNoise = Regex("[^0-9.,\\-]")

    fun parse(raw: String, today: LocalDate): AiBill? {
        val obj = jsonObjectIn(raw) ?: return null
        return runCatching { toBill(obj, today) }.getOrNull()
    }

    private fun jsonObjectIn(raw: String): JsonObject? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching { json.parseToJsonElement(raw.substring(start, end + 1)).jsonObject }.getOrNull()
    }

    @Suppress("ReturnCount")
    private fun toBill(obj: JsonObject, today: LocalDate): AiBill? {
        if (obj.text("found") == "false") return null
        val category = obj.text("category")?.lowercase() ?: BILL_CATEGORY
        if (category != BILL_CATEGORY) return null
        val issuer = obj.text("issuer")?.take(MAX_ISSUER_LENGTH) ?: return null
        val due = obj.text("due")?.let(::parseDate) ?: return null
        val confidence = obj.text("confidence")?.toDoubleOrNull() ?: return null
        val plausible = !due.isBefore(today.minusDays(MAX_DAYS_IN_PAST)) &&
            !due.isAfter(today.plusDays(MAX_DAYS_IN_FUTURE))
        if (confidence !in MIN_CONFIDENCE..1.0 || !plausible) return null

        return AiBill(
            issuer = issuer,
            amountCents = obj.text("amount")?.let(::parseAmountCents),
            dueDate = due,
            paymentCode = obj.text("payment_code")?.let(::cleanPaymentCode),
            category = category,
            confidence = confidence,
        )
    }

    /** The trimmed text of [key], or `null` when it is missing, `null` or blank. */
    private fun JsonObject.text(key: String): String? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        return primitive.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
    }

    private fun parseDate(value: String): LocalDate? = runCatching { LocalDate.parse(value.take(DATE_LENGTH)) }
        .getOrNull()

    /**
     * Accepts `123.45`, `1234.5`, `R$ 1.234,56` and `1234`. Returns `null` for zero, negative or unreadable amounts.
     */
    fun parseAmountCents(value: String): Long? {
        val cleaned = value.replace(currencyNoise, "")
        val lastComma = cleaned.lastIndexOf(',')
        val lastDot = cleaned.lastIndexOf('.')
        val normalized = when {
            lastComma >= 0 && lastDot >= 0 ->
                if (lastComma > lastDot) cleaned.replace(".", "").replace(',', '.') else cleaned.replace(",", "")

            lastComma >= 0 -> decimalOrThousands(cleaned, ',')

            lastDot >= 0 -> decimalOrThousands(cleaned, '.')

            else -> cleaned
        }
        val amount = runCatching { BigDecimal(normalized) }.getOrNull() ?: return null
        val cents = amount.multiply(BigDecimal(CENTS_FACTOR)).setScale(0, RoundingMode.HALF_UP)
        return cents.toLong().takeIf { it > 0 }
    }

    /** A single separator followed by exactly three digits is a thousands separator, otherwise a decimal one. */
    private fun decimalOrThousands(value: String, separator: Char): String {
        val parts = value.split(separator)
        val isThousands = parts.size > 2 || (parts.size == 2 && parts[1].length == 3 && parts[0].length in 1..3)
        return if (isThousands) value.replace(separator.toString(), "") else value.replace(separator, '.')
    }

    private fun cleanPaymentCode(value: String): String? {
        val code = value.trim()
        val digits = code.count { it.isDigit() }
        return code.takeIf { digits >= MIN_CODE_DIGITS && it.length <= MAX_CODE_LENGTH && codeCharacters.matches(it) }
    }
}
