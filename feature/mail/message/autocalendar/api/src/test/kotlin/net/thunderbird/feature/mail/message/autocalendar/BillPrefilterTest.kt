package net.thunderbird.feature.mail.message.autocalendar

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import org.junit.Test

class BillPrefilterTest {

    private fun input(
        subject: String = "",
        preview: String = "",
        email: String = "cobranca@empresa.com.br",
        name: String = "Empresa",
    ) = BillPrefilterInput(senderName = name, senderEmail = email, subject = subject, preview = preview)

    @Test
    fun `should accept a typical electricity bill`() {
        val result = BillPrefilter().evaluate(
            input(subject = "Sua fatura de energia vence em 10/12", preview = "Valor a pagar: R$ 123,45"),
        )

        assertThat(result.isCandidate).isTrue()
        assertThat(result.reason).isEqualTo(BillPrefilterReason.Keywords)
    }

    @Test
    fun `a boleto by itself is not enough, but with payment words it is`() {
        assertThat(BillPrefilter().evaluate(input(subject = "Seu boleto")).isCandidate).isFalse()
        assertThat(BillPrefilter().evaluate(input(subject = "Boleto para pagamento")).isCandidate).isTrue()
    }

    @Test
    fun `a boleto from an allowed sender passes`() {
        val prefilter = BillPrefilter(allowedSenders = setOf("empresa.com.br"))

        assertThat(prefilter.evaluate(input(subject = "Seu boleto")).isCandidate).isTrue()
    }

    @Test
    fun `an invoice that closed, arrived or is available passes`() {
        val prefilter = BillPrefilter()

        listOf("Sua fatura fechou", "Sua fatura chegou", "Sua fatura está disponível").forEach {
            assertThat(prefilter.evaluate(input(subject = it)).isCandidate).isTrue()
        }
    }

    @Test
    fun `should recognize other recurring charges`() {
        val prefilter = BillPrefilter()

        listOf(
            "Mensalidade vence dia 10",
            "Boleto do condomínio",
            "IPTU 2026: cobrança",
            "IPVA com vencimento próximo",
        ).forEach { assertThat(prefilter.evaluate(input(subject = it)).isCandidate).isTrue() }
    }

    @Test
    fun `should not match inside other words`() {
        val prefilter = BillPrefilter()

        assertThat(prefilter.evaluate(input(subject = "Faturamento e vencimento")).score).isEqualTo(2)
        assertThat(prefilter.evaluate(input(subject = "Isso me convence em minutos")).score).isEqualTo(0)
        assertThat(prefilter.evaluate(input(subject = "Faturamento disponível")).isCandidate).isFalse()
    }

    @Test
    fun `plural forms should match`() {
        assertThat(BillPrefilter().evaluate(input(subject = "Seus boletos e faturas")).score).isEqualTo(4)
    }

    @Test
    fun `payment alone is a weak signal`() {
        assertThat(BillPrefilter().evaluate(input(subject = "Pagamento recebido")).isCandidate).isFalse()
    }

    @Test
    fun `should ignore accents and case`() {
        val result = BillPrefilter().evaluate(input(subject = "LINHA DIGITÁVEL do seu Código de Barras"))

        assertThat(result.isCandidate).isTrue()
    }

    @Test
    fun `should recognize 2a via with the ordinal sign`() {
        val result = BillPrefilter().evaluate(input(subject = "2ª via da conta de luz"))

        assertThat(result.isCandidate).isTrue()
    }

    @Test
    fun `should recognize utility bills`() {
        val prefilter = BillPrefilter()

        listOf("conta de água", "conta de gás", "conta de telefone", "conta de internet").forEach { term ->
            val result = prefilter.evaluate(input(subject = "Sua $term vence hoje"))
            assertThat(result.isCandidate).isTrue()
        }
    }

    @Test
    fun `should reject a marketing message with a single weak word`() {
        val result = BillPrefilter().evaluate(input(subject = "Fatura de novidades da semana"))

        assertThat(result.isCandidate).isFalse()
        assertThat(result.reason).isEqualTo(BillPrefilterReason.NotABill)
        assertThat(result.score).isEqualTo(2)
    }

    @Test
    fun `should reject an ordinary message`() {
        val result = BillPrefilter().evaluate(input(subject = "Almoço amanhã?", preview = "Vamos às 12h"))

        assertThat(result.isCandidate).isFalse()
        assertThat(result.score).isEqualTo(0)
    }

    @Test
    fun `should count each keyword once`() {
        val result = BillPrefilter().evaluate(input(subject = "fatura fatura fatura", preview = "fatura"))

        assertThat(result.isCandidate).isFalse()
        assertThat(result.score).isEqualTo(2)
    }

    @Test
    fun `should accept one weak word from an allowed domain`() {
        val prefilter = BillPrefilter(allowedSenders = setOf("empresa.com.br"))

        val result = prefilter.evaluate(input(subject = "Sua fatura está disponível"))

        assertThat(result.isCandidate).isTrue()
        assertThat(result.reason).isEqualTo(BillPrefilterReason.AllowedSender)
    }

    @Test
    fun `should accept a subdomain of an allowed domain`() {
        val prefilter = BillPrefilter(allowedSenders = setOf("empresa.com.br"))

        val result = prefilter.evaluate(input(subject = "Fatura disponível", email = "no-reply@mail.empresa.com.br"))

        assertThat(result.isCandidate).isTrue()
    }

    @Test
    fun `should not mistake a lookalike domain for an allowed one`() {
        val prefilter = BillPrefilter(allowedSenders = setOf("empresa.com.br"))

        val result = prefilter.evaluate(input(subject = "Sua fatura", email = "x@naoempresa.com.br"))

        assertThat(result.isCandidate).isFalse()
    }

    @Test
    fun `should accept an allowed exact address`() {
        val prefilter = BillPrefilter(allowedSenders = setOf("Cobranca@Empresa.com.br".lowercase()))

        assertThat(prefilter.evaluate(input(subject = "Vencimento")).isCandidate).isTrue()
    }

    @Test
    fun `should still need a keyword when the sender is allowed`() {
        val prefilter = BillPrefilter(allowedSenders = setOf("empresa.com.br"))

        assertThat(prefilter.evaluate(input(subject = "Bom dia")).isCandidate).isFalse()
    }

    @Test
    fun `ignored sender should win over keywords and the allowed list`() {
        val prefilter = BillPrefilter(
            allowedSenders = setOf("empresa.com.br"),
            ignoredSenders = setOf("cobranca@empresa.com.br"),
        )

        val result = prefilter.evaluate(input(subject = "Boleto com vencimento e valor a pagar"))

        assertThat(result.isCandidate).isFalse()
        assertThat(result.reason).isEqualTo(BillPrefilterReason.IgnoredSender)
    }

    @Test
    fun `a rule with a leading at sign should work as a domain`() {
        val prefilter = BillPrefilter(ignoredSenders = setOf("@empresa.com.br"))

        assertThat(prefilter.evaluate(input(subject = "Boleto")).isCandidate).isFalse()
    }

    @Test
    fun `a missing sender address should not match any rule`() {
        val prefilter = BillPrefilter(ignoredSenders = setOf("empresa.com.br"))

        assertThat(prefilter.evaluate(input(subject = "Boleto vence em 10/12", email = "")).isCandidate).isTrue()
    }
}
