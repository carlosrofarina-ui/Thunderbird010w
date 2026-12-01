package net.thunderbird.feature.mail.message.subscription

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import org.junit.Test

class ListUnsubscribeParserTest {

    @Test
    fun `should use the one-click HTTPS URL when the post header is present`() {
        val result = ListUnsubscribeParser.parse(
            listUnsubscribe = listOf("<mailto:unsubscribe@example.com>, <https://example.com/unsubscribe>"),
            listUnsubscribePost = listOf("List-Unsubscribe=One-Click"),
        )

        assertThat(result).isEqualTo(UnsubscribeMethod.OneClick("https://example.com/unsubscribe"))
    }

    @Test
    fun `should accept the post header in a different case and with spaces`() {
        val result = ListUnsubscribeParser.parse(
            listUnsubscribe = listOf("<https://example.com/unsubscribe>"),
            listUnsubscribePost = listOf("  list-unsubscribe=one-click  "),
        )

        assertThat(result).isEqualTo(UnsubscribeMethod.OneClick("https://example.com/unsubscribe"))
    }

    @Test
    fun `should not use one-click without an HTTPS URL`() {
        val result = ListUnsubscribeParser.parse(
            listUnsubscribe = listOf("<mailto:unsubscribe@example.com>"),
            listUnsubscribePost = listOf("List-Unsubscribe=One-Click"),
        )

        assertThat(result).isEqualTo(UnsubscribeMethod.Mailto("mailto:unsubscribe@example.com"))
    }

    @Test
    fun `should fall back to mailto when one-click is absent`() {
        val result = ListUnsubscribeParser.parse(
            listUnsubscribe = listOf("<https://example.com/unsubscribe>, <mailto:unsubscribe@example.com>"),
            listUnsubscribePost = emptyList(),
        )

        assertThat(result).isEqualTo(UnsubscribeMethod.Mailto("mailto:unsubscribe@example.com"))
    }

    @Test
    fun `should use the HTTPS link when there is no mailto`() {
        val result = ListUnsubscribeParser.parse(
            listUnsubscribe = listOf("<https://example.com/unsubscribe>"),
            listUnsubscribePost = emptyList(),
        )

        assertThat(result).isEqualTo(UnsubscribeMethod.Link("https://example.com/unsubscribe"))
    }

    @Test
    fun `should combine multiple header values`() {
        val result = ListUnsubscribeParser.parse(
            listUnsubscribe = listOf(
                "<mailto:unsubscribe@example.com>",
                "<https://example.com/unsubscribe>",
            ),
            listUnsubscribePost = listOf("List-Unsubscribe=One-Click"),
        )

        assertThat(result).isEqualTo(UnsubscribeMethod.OneClick("https://example.com/unsubscribe"))
    }

    @Test
    fun `should ignore unsafe or invalid entries`() {
        val result = ListUnsubscribeParser.parse(
            listUnsubscribe = listOf(
                "<http://example.com/unsubscribe>",
                "<javascript:alert(1)>",
                "<not a uri>",
                "<https://example.com/unsubscribe>",
            ),
            listUnsubscribePost = listOf("List-Unsubscribe=One-Click"),
        )

        assertThat(result).isEqualTo(UnsubscribeMethod.OneClick("https://example.com/unsubscribe"))
    }

    @Test
    fun `should accept entries without angle brackets`() {
        val result = ListUnsubscribeParser.parse(
            listUnsubscribe = listOf("mailto:unsubscribe@example.com"),
            listUnsubscribePost = emptyList(),
        )

        assertThat(result).isEqualTo(UnsubscribeMethod.Mailto("mailto:unsubscribe@example.com"))
    }

    @Test
    fun `should return null without a usable header`() {
        assertThat(ListUnsubscribeParser.parse(emptyList(), emptyList())).isNull()
        assertThat(ListUnsubscribeParser.parse(listOf(""), listOf("List-Unsubscribe=One-Click"))).isNull()
    }
}
