package net.thunderbird.feature.ai.attachment

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import java.time.LocalDate
import org.junit.Test

class BoletoParserTest {

    private val today = LocalDate.of(2026, 1, 5)

    @Test
    fun `should read the fields of a bank slip`() {
        val text = """
            Beneficiário: Enel Distribuição
            Vencimento: 10/01/2026
            Valor do documento: R$ 1.234,56
            Linha digitável: 34191.23454 67890.123457 67890.123457 6 13220000123456
        """.trimIndent()

        val boleto = BoletoParser.parse(text, today)

        assertThat(boleto).isEqualTo(
            BoletoInfo(
                kind = BoletoKind.BankSlip,
                beneficiary = "Enel Distribuição",
                amountCents = 123456,
                dueDate = LocalDate.of(2026, 1, 10),
                linhaDigitavel = "34191234546789012345767890123457613220000123456",
                barcode = "34196132200001234561234567890123456789012345",
            ),
        )
    }

    @Test
    fun `should use the code values when the labels are missing`() {
        val boleto = BoletoParser.parse(
            "Segue o boleto 34191.23454 67890.123457 67890.123457 6 13220000123456",
            today,
        )

        assertThat(boleto?.amountCents).isEqualTo(123456L)
        assertThat(boleto?.dueDate).isEqualTo(LocalDate.of(2026, 1, 10))
    }

    @Test
    fun `should read an invoice access key`() {
        val text = """
            DANFE
            Emitente: Distribuidora ABC Ltda
            CHAVE DE ACESSO: 3526 0112 3456 7800 0199 6500 1000 0001 2310 0000 1232
        """.trimIndent()

        val boleto = BoletoParser.parse(text, today)

        assertThat(boleto?.kind).isEqualTo(BoletoKind.InvoiceKey)
        assertThat(boleto?.beneficiary).isEqualTo("Distribuidora ABC Ltda")
        assertThat(boleto?.linhaDigitavel).isNull()
        assertThat(boleto?.barcode).isEqualTo("35260112345678000199650010000001231000001232")
    }

    @Test
    fun `should ignore a code with a wrong check digit`() {
        val text = """
            Beneficiário: Enel
            Vencimento: 10/01/2026
            Linha digitável: 34191.23454 67890.123457 67890.123457 6 13220000123457
        """.trimIndent()

        assertThat(BoletoParser.parse(text, today)).isNull()
    }

    @Test
    fun `should return null for a text without a code`() {
        assertThat(BoletoParser.parse("Reunião amanhã às 10h na sala 3", today)).isNull()
    }
}
