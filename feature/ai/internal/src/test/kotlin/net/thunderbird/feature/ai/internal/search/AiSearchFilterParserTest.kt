package net.thunderbird.feature.ai.internal.search

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import assertk.assertions.isTrue
import java.time.LocalDate
import kotlin.test.Test
import net.thunderbird.feature.ai.search.AiSearchFolder

class AiSearchFilterParserTest {

    private val today = LocalDate.of(2026, 12, 1)

    @Test
    fun `should read a plain JSON answer`() {
        val raw = """
            {"senders":["fornecedor.com"],"recipients":[],"text":["boleto"],
            "from":"2026-10-01","to":"2026-10-31","hasAttachment":true}
        """.trimIndent()

        val filters = AiSearchFilterParser.parse(raw, today)

        assertThat(filters?.senders.orEmpty()).containsExactly("fornecedor.com")
        assertThat(filters?.text.orEmpty()).containsExactly("boleto")
        assertThat(filters?.from).isEqualTo(LocalDate.of(2026, 10, 1))
        assertThat(filters?.to).isEqualTo(LocalDate.of(2026, 10, 31))
        assertThat(filters?.hasAttachment).isEqualTo(true)
    }

    @Test
    fun `should read JSON inside a code block and ignore unknown fields`() {
        val raw = """
            Here it is:
            ```json
            {"text":["relatório"],"unknown":{"nested":true},"folder":"SENT"}
            ```
        """.trimIndent()

        val filters = AiSearchFilterParser.parse(raw, today)

        assertThat(filters?.text.orEmpty()).containsExactly("relatório")
        assertThat(filters?.folder).isEqualTo(AiSearchFolder.Sent)
    }

    @Test
    fun `should turn a month name into the month range`() {
        val raw = """{"from":"outubro","to":"outubro"}"""

        val filters = AiSearchFilterParser.parse(raw, today)

        assertThat(filters?.from).isEqualTo(LocalDate.of(2026, 10, 1))
        assertThat(filters?.to).isEqualTo(LocalDate.of(2026, 10, 31))
    }

    @Test
    fun `should normalize the attachment type and the account`() {
        val raw = """{"attachmentType":".PDF","account":" Me@Example.com "}"""

        val filters = AiSearchFilterParser.parse(raw, today)

        assertThat(filters?.attachmentType).isEqualTo("pdf")
        assertThat(filters?.account).isEqualTo("me@example.com")
    }

    @Test
    fun `should clean blank values`() {
        val raw = """{"senders":[" a@example.com ","","a@example.com"],"text":[]}"""

        val filters = AiSearchFilterParser.parse(raw, today)

        assertThat(filters?.senders.orEmpty()).containsExactly("a@example.com")
    }

    @Test
    fun `should swap a period written backwards`() {
        val raw = """{"from":"2026-10-31","to":"2026-10-01"}"""

        val filters = AiSearchFilterParser.parse(raw, today)

        assertThat(filters?.from).isEqualTo(LocalDate.of(2026, 10, 1))
        assertThat(filters?.to).isEqualTo(LocalDate.of(2026, 10, 31))
    }

    @Test
    fun `should return null for an invalid, empty or unfiltered answer`() {
        assertThat(AiSearchFilterParser.parse("not JSON", today)).isNull()
        assertThat(AiSearchFilterParser.parse("", today)).isNull()
        assertThat(AiSearchFilterParser.parse("{}", today)).isNull()
        assertThat(AiSearchFilterParser.parse("""{"folder":"NOWHERE"}""", today)).isNull()
        assertThat(AiSearchFilterParser.parse("""{"senders":[""]}""", today)).isNull()
    }

    @Test
    fun `should only send the question and today in the prompt`() {
        val prompt = AiSearchPrompt.build("boletos não pagos deste mês", today)

        assertThat(prompt.contains("2026-12-01")).isTrue()
        assertThat(prompt.contains("boletos não pagos deste mês")).isTrue()
        assertThat(prompt.contains("inclusive from/to dates")).isTrue()
    }
}
