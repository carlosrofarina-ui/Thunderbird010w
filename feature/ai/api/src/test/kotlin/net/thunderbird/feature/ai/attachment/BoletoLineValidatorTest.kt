package net.thunderbird.feature.ai.attachment

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import java.time.LocalDate
import org.junit.Test

class BoletoLineValidatorTest {

    private val today = LocalDate.of(2026, 1, 5)

    @Test
    fun `should validate a 47 digit bank slip line`() {
        val code = BoletoLineValidator.validate(
            "34191234546789012345767890123457613220000123456",
            today,
        )

        assertThat(code).isEqualTo(
            BoletoCode(
                kind = BoletoKind.BankSlip,
                linhaDigitavel = "34191234546789012345767890123457613220000123456",
                barcode = "34196132200001234561234567890123456789012345",
                amountCents = 123456,
                dueDate = LocalDate.of(2026, 1, 10),
            ),
        )
    }

    @Test
    fun `should accept a formatted bank slip line`() {
        val code = BoletoLineValidator.validate(
            "34191.23454 67890.123457 67890.123457 6 13220000123456",
            today,
        )

        assertThat(code?.barcode).isEqualTo("34196132200001234561234567890123456789012345")
        assertThat(code?.amountCents).isEqualTo(123456L)
        assertThat(code?.dueDate).isEqualTo(LocalDate.of(2026, 1, 10))
    }

    @Test
    fun `should reject a bank slip line with a wrong check digit`() {
        assertThat(
            BoletoLineValidator.validate("34191234546789012345767890123457613220000123457", today),
        ).isNull()
    }

    @Test
    fun `should validate a 48 digit tax bill line with module 10`() {
        val code = BoletoLineValidator.validate("816000000009111111111113222222222226333333333339", today)

        assertThat(code?.kind).isEqualTo(BoletoKind.TaxBill)
        assertThat(code?.barcode).isEqualTo("81600000000111111111112222222222233333333333")
    }

    @Test
    fun `should validate a 48 digit tax bill line with module 11`() {
        val code = BoletoLineValidator.validate("818000000004222222222224333333333336444444444448", today)

        assertThat(code?.kind).isEqualTo(BoletoKind.TaxBill)
        assertThat(code?.barcode).isEqualTo("81800000000222222222223333333333344444444444")
    }

    @Test
    fun `should reject a tax bill line with a wrong block check digit`() {
        assertThat(
            BoletoLineValidator.validate("816000000009111111111113222222222226333333333338", today),
        ).isNull()
    }

    @Test
    fun `should validate an invoice access key`() {
        val code = BoletoLineValidator.validate("35260112345678000199650010000001231000001232", today)

        assertThat(code?.kind).isEqualTo(BoletoKind.InvoiceKey)
        assertThat(code?.barcode).isEqualTo("35260112345678000199650010000001231000001232")
    }

    @Test
    fun `should reject an invoice access key with a wrong check digit`() {
        assertThat(
            BoletoLineValidator.validate("35260112345678000199650010000001231000001233", today),
        ).isNull()
    }

    @Test
    fun `should validate a 44 digit barcode`() {
        val code = BoletoLineValidator.validate("34196132200001234561234567890123456789012345", today)

        assertThat(code?.kind).isEqualTo(BoletoKind.BankSlip)
        assertThat(code?.amountCents).isEqualTo(123456L)
        assertThat(code?.dueDate).isEqualTo(LocalDate.of(2026, 1, 10))
    }

    @Test
    fun `should reject text without a valid code`() {
        assertThat(BoletoLineValidator.validate("1234567890123456789012345678901234567890123", today)).isNull()
    }
}
