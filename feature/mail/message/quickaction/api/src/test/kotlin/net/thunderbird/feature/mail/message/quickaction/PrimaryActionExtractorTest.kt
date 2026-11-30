package net.thunderbird.feature.mail.message.quickaction

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import kotlin.test.Test

class PrimaryActionExtractorTest {

    @Test
    fun `should find a styled button with an action verb`() {
        val html = """
            <p>Your request needs approval.</p>
            <a href="https://app.example.com/req/42"
            style="background-color:#0a58ca;padding:10px 20px;border-radius:4px">
              VER DETALHES
            </a>
            <a href="https://example.com/unsubscribe?u=1">Descadastrar</a>
        """.trimIndent()

        val action = PrimaryActionExtractor.extract(html)

        assertThat(action).isNotNull()
        assertThat(action!!.url).isEqualTo("https://app.example.com/req/42")
        assertThat(action.label).isEqualTo("VER DETALHES")
    }

    @Test
    fun `should find a plain link with an action verb`() {
        val action = PrimaryActionExtractor.extract("""<a href="https://x.example.com/a">Approve</a>""")

        assertThat(action?.url).isEqualTo("https://x.example.com/a")
    }

    @Test
    fun `should accept role button`() {
        val action = PrimaryActionExtractor.extract(
            """<a role="button" href="https://x.example.com/b">Seu painel</a>""",
        )

        assertThat(action?.url).isEqualTo("https://x.example.com/b")
    }

    @Test
    fun `should pick the best link by score`() {
        val html = """
            <a href="https://x.example.com/weak">Open</a>
            <a href="https://x.example.com/strong" role="button"
              style="background-color:#000">Approve request</a>
        """.trimIndent()

        assertThat(PrimaryActionExtractor.extract(html)?.url).isEqualTo("https://x.example.com/strong")
    }

    @Test
    fun `should ignore unsubscribe privacy terms and social links`() {
        val html = """
            <a href="https://x.example.com/u" style="background-color:#000;padding:8px">Unsubscribe</a>
            <a href="https://x.example.com/p">View privacy policy</a>
            <a href="https://www.facebook.com/page">View us</a>
            <a href="https://x.example.com/optout?id=1">Open</a>
        """.trimIndent()

        assertThat(PrimaryActionExtractor.extract(html)).isNull()
    }

    @Test
    fun `should ignore mailto and non https links`() {
        val html = """
            <a href="mailto:a@example.com" role="button">Open</a>
            <a href="http://x.example.com/a" role="button">Open</a>
            <a href="javascript:void(0)" role="button">Open</a>
        """.trimIndent()

        assertThat(PrimaryActionExtractor.extract(html)).isNull()
    }

    @Test
    fun `should ignore long text links and ordinary links`() {
        val html = """
            <a href="https://x.example.com/a">Read the full story of how we built this thing</a>
            <a href="https://x.example.com/b">Our blog</a>
        """.trimIndent()

        assertThat(PrimaryActionExtractor.extract(html)).isNull()
    }

    @Test
    fun `should return null for empty html`() {
        assertThat(PrimaryActionExtractor.extract(null)).isNull()
        assertThat(PrimaryActionExtractor.extract("  ")).isNull()
    }
}
