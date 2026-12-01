package net.thunderbird.feature.ai.attachment

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.DateTimeException
import java.time.LocalDate

/**
 * Reads a bill or invoice from the plain text of an attachment.
 *
 * A code is only accepted after [BoletoLineValidator] confirms every check digit, so a line with a typo does not
 * turn an ordinary text into a bill. The text is never logged or stored.
 */
@Suppress("MagicNumber")
object BoletoParser {
    private const val CENTS_FACTOR = 100
    private const val MAX_NAME_LENGTH = 80
    private const val MIN_NAME_LENGTH = 2
    private const val AMOUNT_GROUP = 1
    private const val DUE_DAY_GROUP = 1
    private const val DUE_MONTH_GROUP = 2
    private const val DUE_YEAR_GROUP = 3

    private val codeCandidate = Regex("""\d[\d.\s-]{25,120}""")
    private val beneficiaryPattern = Regex(
        """(?i)(?:benefici[aá]rio|cedente|emitente|raz[aã]o\s+social)\s*[:\-]\s*([^\n\r]{3,120})""",
    )
    private val beneficiaryTail = Regex(
        """(?i)\s+(?:cnpj|cpf|ag[êe]ncia|conta|vencimento|valor|nosso\s+n[uú]mero|endere[çc]o)\b.*""",
    )
    private val amountPattern = Regex(
        """(?i)(?:valor\s+do\s+documento|valor\s+a\s+pagar|valor\s+cobrado|valor\s+total|""" +
            """total\s+a\s+pagar|\(=\)\s*valor\s+do\s+documento)[^0-9]{0,20}([0-9][0-9.,]*)""",
    )
    private val dueDatePattern = Regex(
        """(?i)(?:vencimento|data\s+de\s+vencimento|venc\.?)\s*[:\-]?\s*(\d{2})/(\d{2})/(\d{4})""",
    )
    private val whitespace = Regex("""\s{2,}""")

    fun parse(text: String, today: LocalDate): BoletoInfo? {
        val code = findCode(text, today) ?: return null

        return BoletoInfo(
            kind = code.kind,
            beneficiary = findBeneficiary(text),
            amountCents = findAmountCents(text) ?: code.amountCents,
            dueDate = findDueDate(text) ?: code.dueDate,
            linhaDigitavel = code.linhaDigitavel,
            barcode = code.barcode,
        )
    }

    @Suppress("ReturnCount")
    private fun findCode(text: String, today: LocalDate): BoletoCode? {
        for (match in codeCandidate.findAll(text)) {
            val digits = match.value.filter(Char::isDigit)
            BoletoLineValidator.validate(digits, today)?.let { return it }
            if (digits.length <= 48) continue

            for (length in intArrayOf(47, 48, 44)) {
                var start = 0
                while (start + length <= digits.length) {
                    val code = BoletoLineValidator.validate(digits.substring(start, start + length), today)
                    if (code != null) return code
                    start++
                }
            }
        }
        return null
    }

    private fun findBeneficiary(text: String): String? {
        val raw = beneficiaryPattern.find(text)?.groupValues?.get(AMOUNT_GROUP) ?: return null
        val cleaned = raw
            .replace(beneficiaryTail, "")
            .replace(whitespace, " ")
            .trim()
        return cleaned
            .take(MAX_NAME_LENGTH)
            .takeIf { it.length >= MIN_NAME_LENGTH }
    }

    private fun findAmountCents(text: String): Long? {
        val raw = amountPattern.find(text)?.groupValues?.get(AMOUNT_GROUP) ?: return null
        return parseAmountCents(raw)
    }

    private fun findDueDate(text: String): LocalDate? {
        val match = dueDatePattern.find(text) ?: return null
        return try {
            LocalDate.of(
                match.groupValues[DUE_YEAR_GROUP].toInt(),
                match.groupValues[DUE_MONTH_GROUP].toInt(),
                match.groupValues[DUE_DAY_GROUP].toInt(),
            )
        } catch (_: DateTimeException) {
            null
        }
    }

    @Suppress("ReturnCount")
    private fun parseAmountCents(raw: String): Long? {
        val cleaned = raw.filter { it.isDigit() || it == '.' || it == ',' || it == '-' }
        if (cleaned.isBlank()) return null

        val lastComma = cleaned.lastIndexOf(',')
        val lastDot = cleaned.lastIndexOf('.')
        val normalized = when {
            lastComma >= 0 && lastDot >= 0 ->
                if (lastComma > lastDot) cleaned.replace(".", "").replace(',', '.') else cleaned.replace(",", "")

            lastComma >= 0 -> decimalOrThousands(cleaned, ',')

            lastDot >= 0 -> decimalOrThousands(cleaned, '.')

            else -> cleaned
        }

        val amount = normalized.toBigDecimalOrNull() ?: return null
        val cents = amount.multiply(BigDecimal(CENTS_FACTOR)).setScale(0, RoundingMode.HALF_UP)
        return cents.toLong().takeIf { it > 0 }
    }

    /** A single separator followed by exactly three digits is a thousands separator, otherwise a decimal one. */
    private fun decimalOrThousands(value: String, separator: Char): String {
        val parts = value.split(separator)
        val isThousands = parts.size > 2 || (parts.size == 2 && parts[1].length == 3 && parts[0].length in 1..3)
        return if (isThousands) value.replace(separator.toString(), "") else value.replace(separator, '.')
    }
}
