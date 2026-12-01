package net.thunderbird.feature.ai.attachment

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * Validates the Brazilian payment codes used by bills and invoices:
 *
 * - bank slip ("boleto bancário") line, 47 digits, module 10 on each field and module 11 on the general digit;
 * - tax/utility bill ("arrecadação") line, 48 digits, module 10 or 11 on each block;
 * - bank slip barcode, 44 digits, module 11 on the general digit;
 * - electronic invoice ("NF-e") access key, 44 digits, module 11 on the last digit.
 *
 * Nothing here reads the network or keeps the text; [validate] only returns data after every check digit matches.
 */
@Suppress("MagicNumber", "TooManyFunctions")
object BoletoLineValidator {
    private const val BANK_SLIP_LINE_LENGTH = 47
    private const val TAX_BILL_LINE_LENGTH = 48
    private const val BARCODE_LENGTH = 44
    private const val NEW_FACTOR_START = 1000
    private val OLD_FACTOR_BASE_DATE = LocalDate.of(1997, 10, 7)
    private val NEW_FACTOR_BASE_DATE = LocalDate.of(2025, 2, 22)

    fun validate(raw: String, today: LocalDate? = null): BoletoCode? {
        val digits = raw.filter(Char::isDigit)
        return when (digits.length) {
            BANK_SLIP_LINE_LENGTH -> validateBankSlipLine(digits, today)
            TAX_BILL_LINE_LENGTH -> validateTaxBillLine(digits)
            BARCODE_LENGTH -> validateBarcodeOrInvoiceKey(digits, today)
            else -> null
        }
    }

    @Suppress("ReturnCount")
    private fun validateBankSlipLine(digits: String, today: LocalDate?): BoletoCode? {
        val fieldOne = digits.substring(0, 10)
        val fieldTwo = digits.substring(10, 21)
        val fieldThree = digits.substring(21, 32)
        val generalDigit = digits[32].digitToInt()
        val fieldFive = digits.substring(33, 47)

        if (module10(fieldOne.substring(0, 9)) != fieldOne[9].digitToInt()) return null
        if (module10(fieldTwo.substring(0, 10)) != fieldTwo[10].digitToInt()) return null
        if (module10(fieldThree.substring(0, 10)) != fieldThree[10].digitToInt()) return null

        val freeField = fieldOne.substring(4, 9) + fieldTwo.substring(0, 10) + fieldThree.substring(0, 10)
        val withoutGeneralDigit = digits.substring(0, 4) + fieldFive + freeField
        if (module11Boleto(withoutGeneralDigit) != generalDigit) return null

        val barcode = digits.substring(0, 4) + generalDigit + fieldFive + freeField
        return BoletoCode(
            kind = BoletoKind.BankSlip,
            linhaDigitavel = digits,
            barcode = barcode,
            amountCents = amountFromBarcode(barcode),
            dueDate = dueDateFromBarcode(barcode, today),
        )
    }

    @Suppress("ReturnCount")
    private fun validateTaxBillLine(digits: String): BoletoCode? {
        val blocks = (0 until 4).map { index -> digits.substring(index * 12, index * 12 + 12) }
        val useModule11 = when (digits[2]) {
            '8', '9' -> true
            '6', '7' -> false
            else -> return null
        }

        for (block in blocks) {
            val data = block.substring(0, 11)
            val digit = block[11].digitToInt()
            val expected = if (useModule11) module11TaxBill(data) else module10(data)
            if (expected != digit) return null
        }

        val barcode = blocks.joinToString(separator = "") { it.substring(0, 11) }
        return BoletoCode(
            kind = BoletoKind.TaxBill,
            linhaDigitavel = digits,
            barcode = barcode,
            amountCents = null,
            dueDate = null,
        )
    }

    @Suppress("ReturnCount")
    private fun validateBarcodeOrInvoiceKey(digits: String, today: LocalDate?): BoletoCode? {
        if (isInvoiceAccessKey(digits)) {
            return BoletoCode(
                kind = BoletoKind.InvoiceKey,
                linhaDigitavel = null,
                barcode = digits,
                amountCents = null,
                dueDate = null,
            )
        }

        if (module11Boleto(digits.substring(0, 4) + digits.substring(5)) != digits[4].digitToInt()) return null
        if (digits.startsWith("000")) return null

        return BoletoCode(
            kind = BoletoKind.BankSlip,
            linhaDigitavel = null,
            barcode = digits,
            amountCents = amountFromBarcode(digits),
            dueDate = dueDateFromBarcode(digits, today),
        )
    }

    /**
     * An invoice access key starts with the state code (11..53), then the year and month of the issue. That shape
     * tells it apart from a bank slip barcode before the check digit is tested.
     */
    @Suppress("ReturnCount")
    private fun isInvoiceAccessKey(digits: String): Boolean {
        val state = digits.substring(0, 2).toIntOrNull() ?: return false
        val month = digits.substring(4, 6).toIntOrNull() ?: return false
        if (state !in 11..53 || month !in 1..12) return false
        return module11InvoiceKey(digits.substring(0, 43)) == digits[43].digitToInt()
    }

    private fun amountFromBarcode(barcode: String): Long? {
        val amount = barcode.substring(9, 19).toLongOrNull() ?: return null
        return amount.takeIf { it > 0 }
    }

    private fun dueDateFromBarcode(barcode: String, today: LocalDate?): LocalDate? {
        val factor = barcode.substring(5, 9).toIntOrNull() ?: return null
        return dueDate(factor, today)
    }

    @Suppress("ReturnCount")
    private fun dueDate(factor: Int, today: LocalDate?): LocalDate? {
        if (factor == 0) return null

        val oldDate = OLD_FACTOR_BASE_DATE.plusDays(factor.toLong())
        if (factor < NEW_FACTOR_START) return oldDate

        val newDate = NEW_FACTOR_BASE_DATE.plusDays((factor - NEW_FACTOR_START).toLong())
        if (today == null) return newDate

        val oldDistance = abs(ChronoUnit.DAYS.between(today, oldDate))
        val newDistance = abs(ChronoUnit.DAYS.between(today, newDate))
        return if (oldDistance <= newDistance) oldDate else newDate
    }

    private fun module10(digits: String): Int {
        var sum = 0
        var weight = 2
        for (index in digits.indices.reversed()) {
            val product = digits[index].digitToInt() * weight
            sum += product / 10 + product % 10
            weight = if (weight == 2) 1 else 2
        }
        return (10 - sum % 10) % 10
    }

    private fun module11Boleto(digits: String): Int {
        var sum = 0
        var weight = 2
        for (index in digits.indices.reversed()) {
            sum += digits[index].digitToInt() * weight
            weight = if (weight == 9) 2 else weight + 1
        }
        val digit = 11 - sum % 11
        return if (digit == 0 || digit == 10 || digit == 11) 1 else digit
    }

    private fun module11TaxBill(digits: String): Int {
        var sum = 0
        var weight = 2
        for (index in digits.indices.reversed()) {
            sum += digits[index].digitToInt() * weight
            weight = if (weight == 9) 2 else weight + 1
        }
        val digit = 11 - sum % 11
        return if (digit == 0 || digit == 10 || digit == 11) 0 else digit
    }

    private fun module11InvoiceKey(digits: String): Int {
        var sum = 0
        var weight = 2
        for (index in digits.indices.reversed()) {
            sum += digits[index].digitToInt() * weight
            weight = if (weight == 9) 2 else weight + 1
        }
        val digit = 11 - sum % 11
        return if (digit >= 10) 0 else digit
    }
}
