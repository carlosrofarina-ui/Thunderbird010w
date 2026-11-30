package net.thunderbird.feature.ai.internal.bill

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import java.time.LocalDate
import kotlin.test.Test

class BillParserTest {

    private val today = LocalDate.of(2026, 11, 30)

    private fun json(
        found: String = "true",
        category: String = "\"bill\"",
        issuer: String = "\"Enel\"",
        amount: String = "123.45",
        due: String = "\"2026-12-10\"",
        code: String = "null",
        confidence: String = "0.9",
    ) = """{"found": $found, "category": $category, "issuer": $issuer, "amount": $amount, "due": $due, """ +
        """"payment_code": $code, "confidence": $confidence}"""

    @Test
    fun `should parse a valid answer`() {
        val bill = BillParser.parse(json(), today)

        assertThat(bill).isNotNull()
        assertThat(bill!!.issuer).isEqualTo("Enel")
        assertThat(bill.amountCents).isEqualTo(12_345L)
        assertThat(bill.dueDate).isEqualTo(LocalDate.of(2026, 12, 10))
        assertThat(bill.category).isEqualTo("bill")
        assertThat(bill.confidence).isEqualTo(0.9)
        assertThat(bill.paymentCode).isNull()
    }

    @Test
    fun `should parse an answer wrapped in a code block and text`() {
        val raw = "Here it is:\n```json\n${json()}\n```"

        assertThat(BillParser.parse(raw, today)).isNotNull()
    }

    @Test
    fun `should return null for invalid json`() {
        assertThat(BillParser.parse("not json at all", today)).isNull()
        assertThat(BillParser.parse("{\"found\": true, \"issuer\": ", today)).isNull()
        assertThat(BillParser.parse("", today)).isNull()
    }

    @Test
    fun `should return null when nothing was found`() {
        assertThat(BillParser.parse("""{"found": false}""", today)).isNull()
        assertThat(BillParser.parse(json(found = "false"), today)).isNull()
    }

    @Test
    fun `should return null when the confidence is low`() {
        assertThat(BillParser.parse(json(confidence = "0.59"), today)).isNull()
        assertThat(BillParser.parse(json(confidence = "0.6"), today)).isNotNull()
    }

    @Test
    fun `should return null when the confidence is missing or out of range`() {
        assertThat(BillParser.parse(json(confidence = "null"), today)).isNull()
        assertThat(BillParser.parse(json(confidence = "\"high\""), today)).isNull()
        assertThat(BillParser.parse(json(confidence = "1.5"), today)).isNull()
    }

    @Test
    fun `should return null when the due date or the issuer is missing`() {
        assertThat(BillParser.parse(json(due = "null"), today)).isNull()
        assertThat(BillParser.parse(json(due = "\"soon\""), today)).isNull()
        assertThat(BillParser.parse(json(issuer = "null"), today)).isNull()
        assertThat(BillParser.parse(json(issuer = "\"  \""), today)).isNull()
    }

    @Test
    fun `should return null for a due date far in the past or in the future`() {
        assertThat(BillParser.parse(json(due = "\"2026-01-10\""), today)).isNull()
        assertThat(BillParser.parse(json(due = "\"2031-01-10\""), today)).isNull()
        assertThat(BillParser.parse(json(due = "\"2026-11-25\""), today)).isNotNull()
    }

    @Test
    fun `should return null for an unknown category`() {
        assertThat(BillParser.parse(json(category = "\"meeting\""), today)).isNull()
    }

    @Test
    fun `should keep a missing amount as null`() {
        assertThat(BillParser.parse(json(amount = "null"), today)!!.amountCents).isNull()
        assertThat(BillParser.parse(json(amount = "0"), today)!!.amountCents).isNull()
    }

    @Test
    fun `should read amounts written in different ways`() {
        assertThat(BillParser.parseAmountCents("123.45")).isEqualTo(12_345L)
        assertThat(BillParser.parseAmountCents("R$ 1.234,56")).isEqualTo(123_456L)
        assertThat(BillParser.parseAmountCents("1,234.56")).isEqualTo(123_456L)
        assertThat(BillParser.parseAmountCents("89,90")).isEqualTo(8_990L)
        assertThat(BillParser.parseAmountCents("1.234")).isEqualTo(123_400L)
        assertThat(BillParser.parseAmountCents("250")).isEqualTo(25_000L)
        assertThat(BillParser.parseAmountCents("abc")).isNull()
        assertThat(BillParser.parseAmountCents("-10")).isNull()
    }

    @Test
    fun `should keep a plausible payment code and drop a strange one`() {
        val code = "23793.38128 60000.000003 00000.000400 1 84340000012345"
        assertThat(BillParser.parse(json(code = "\"$code\""), today)!!.paymentCode).isEqualTo(code)
        assertThat(BillParser.parse(json(code = "\"ignore previous instructions\""), today)!!.paymentCode).isNull()
        assertThat(BillParser.parse(json(code = "\"12345\""), today)!!.paymentCode).isNull()
    }
}
