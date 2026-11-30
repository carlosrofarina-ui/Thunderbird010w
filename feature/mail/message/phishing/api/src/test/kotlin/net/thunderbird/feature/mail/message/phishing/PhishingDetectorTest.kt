package net.thunderbird.feature.mail.message.phishing

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import kotlin.test.Test

class PhishingDetectorTest {

    private fun analyze(
        name: String? = null,
        from: String = "x@empresa.com.br",
        replyTo: List<String> = emptyList(),
        html: String? = null,
    ) = PhishingDetector.analyze(name, from, replyTo, html)

    @Test
    fun `should flag display name with another domain`() {
        val result = analyze(name = "suporte@banco.com.br", from = "x@outro.ru")

        assertThat(result).containsExactly(PhishingReason.DisplayNameMismatch("banco.com.br", "outro.ru"))
    }

    @Test
    fun `should flag display name with bare domain`() {
        val result = analyze(name = "Banco www.banco.com.br", from = "x@outro.ru")

        assertThat(result).containsExactly(PhishingReason.DisplayNameMismatch("www.banco.com.br", "outro.ru"))
    }

    @Test
    fun `should accept display name with subdomain of sender domain`() {
        assertThat(analyze(name = "suporte@empresa.com.br", from = "x@mail.empresa.com.br")).isEmpty()
    }

    @Test
    fun `should accept plain names and names with abbreviations`() {
        assertThat(analyze(name = "Maria da Silva", from = "maria@gmail.com")).isEmpty()
        assertThat(analyze(name = "ACME S.A.", from = "x@acme.com")).isEmpty()
    }

    @Test
    fun `should not alert for a tracker link alone`() {
        val html = """<a href="http://evil.ru/login">https://www.banco.com.br/entrar</a>"""

        assertThat(analyze(html = html)).isEmpty()
    }

    @Test
    fun `should alert for link mismatch together with reply-to mismatch`() {
        val html = """<a href="http://evil.ru/login">https://www.banco.com.br/entrar</a>"""

        assertThat(analyze(replyTo = listOf("fraude@gmail.com"), html = html)).containsExactly(
            PhishingReason.ReplyToMismatch("empresa.com.br", "gmail.com"),
            PhishingReason.LinkTextMismatch("www.banco.com.br", "evil.ru"),
        )
    }

    @Test
    fun `should flag link with credentials trick`() {
        val html = """<a href="http://banco.com.br@evil.ru/">banco.com.br</a>"""

        assertThat(analyze(html = html)).containsExactly(
            PhishingReason.CredentialsLink("evil.ru"),
            PhishingReason.LinkTextMismatch("banco.com.br", "evil.ru"),
        )
    }

    @Test
    fun `should accept link text on a subdomain of the real domain`() {
        val html = """<a href="https://click.empresa.com/x?u=1&amp;v=2">www.empresa.com/oferta</a>"""

        assertThat(analyze(html = html)).isEmpty()
    }

    @Test
    fun `should accept links with descriptive text and mailto`() {
        val html = """<a href="https://evil.ru/x">Clique aqui</a> <a href="mailto:a@b.com">a@b.com</a>"""

        assertThat(analyze(html = html)).isEmpty()
    }

    @Test
    fun `should not alert for reply-to alone`() {
        assertThat(analyze(replyTo = listOf("fraude@gmail.com"))).isEmpty()
    }

    @Test
    fun `should accept reply-to on same registrable domain`() {
        assertThat(analyze(replyTo = listOf("atendimento@suporte.empresa.com.br"))).isEmpty()
    }

    @Test
    fun `should flag ip address link`() {
        val html = """<a href="http://192.168.4.7:8080/a">Abrir</a>"""

        assertThat(analyze(html = html)).containsExactly(PhishingReason.IpAddressLink("192.168.4.7"))
    }

    @Test
    fun `should flag punycode link`() {
        val html = """<a href='https://xn--bnco-9na.com/'>Abrir</a>"""

        assertThat(analyze(html = html)).containsExactly(PhishingReason.PunycodeLink("xn--bnco-9na.com"))
    }

    @Test
    fun `should return nothing for a normal message`() {
        val html = """<p>Olá</p><a href="https://empresa.com.br/fatura">https://empresa.com.br/fatura</a>"""

        assertThat(analyze(name = "Empresa", html = html)).isEmpty()
    }

    @Test
    fun `should compute registrable domains`() {
        assertThat(PhishingDetector.registrableDomain("a.b.banco.com.br")).isEqualTo("banco.com.br")
        assertThat(PhishingDetector.registrableDomain("www.example.co.uk")).isEqualTo("example.co.uk")
        assertThat(PhishingDetector.registrableDomain("mail.google.com")).isEqualTo("google.com")
        assertThat(PhishingDetector.registrableDomain("localhost")).isEqualTo("localhost")
    }
}
