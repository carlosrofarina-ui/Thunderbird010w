package net.thunderbird.feature.mail.message.autocalendar

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.doesNotContain
import assertk.assertions.isEqualTo
import assertk.assertions.isLessThanOrEqualTo
import org.junit.Test

class AutoCalendarEventTextTest {

    @Test
    fun `title should have the issuer and the amount`() {
        val title = AutoCalendarEventText.title(AutoCalendarCategory.BillsAndInvoices, " Enel ", "R$ 123,45")

        assertThat(title).isEqualTo("Vence: Enel - R$ 123,45")
    }

    @Test
    fun `title should work without amount or issuer`() {
        val title = AutoCalendarEventText.title(AutoCalendarCategory.BillsAndInvoices, "  ", null)

        assertThat(title).isEqualTo("Vence: conta")
    }

    @Test
    fun `title should be limited`() {
        val title = AutoCalendarEventText.title(AutoCalendarCategory.BillsAndInvoices, "x".repeat(300), null)

        assertThat(title.length).isLessThanOrEqualTo(80)
    }

    @Test
    fun `description should have sender, subject and amount`() {
        val text = AutoCalendarEventText.description("enel@example.com", "Sua fatura", "R$ 10,00", "123", false)

        assertThat(text).contains("Remetente: enel@example.com")
        assertThat(text).contains("Assunto: Sua fatura")
        assertThat(text).contains("Valor: R$ 10,00")
    }

    @Test
    fun `description should not have the payment code by default`() {
        val text = AutoCalendarEventText.description("a@b.c", "s", null, "34191.79001 01043.510047", false)

        assertThat(text).doesNotContain("34191")
    }

    @Test
    fun `description should have the payment code when asked`() {
        val text = AutoCalendarEventText.description("a@b.c", "s", null, "34191.79001 01043.510047", true)

        assertThat(text).contains("34191.79001 01043.510047")
    }

    @Test
    fun `description should skip the amount line when there is no amount`() {
        val text = AutoCalendarEventText.description("a@b.c", "s", null, null, true)

        assertThat(text).doesNotContain("Valor:")
    }

    @Test
    fun `should format the amount in reais`() {
        assertThat(AutoCalendarEventText.amount(5)).isEqualTo("R$ 0,05")
        assertThat(AutoCalendarEventText.amount(12_345)).isEqualTo("R$ 123,45")
        assertThat(AutoCalendarEventText.amount(123_456_789)).isEqualTo("R$ 1.234.567,89")
    }
}
