package net.thunderbird.feature.mail.message.senderlogo.internal

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import org.junit.Test

class IconLinkParserTest {

    private val testSubject = IconLinkParser

    @Test
    fun `touch icon comes before larger regular icons`() {
        val html = """
            <head>
              <link rel="icon" href="/favicon-32.png" sizes="32x32">
              <link rel="icon" href="/favicon-192.png" sizes="192x192" type="image/png">
              <link rel="apple-touch-icon" href="/touch.png">
            </head>
        """.trimIndent()

        assertThat(testSubject.parse(html).map { it.href })
            .containsExactly("/touch.png", "/favicon-192.png", "/favicon-32.png")
    }

    @Test
    fun `svg and data icons are skipped`() {
        val html = """
            <link rel="icon" href="/logo.svg" type="image/svg+xml">
            <link rel="icon" href="/logo2.svg?v=2">
            <link rel="icon" href="data:image/png;base64,AAAA">
            <link rel="shortcut icon" href="/favicon.ico">
        """.trimIndent()

        assertThat(testSubject.parse(html).map { it.href }).containsExactly("/favicon.ico")
    }

    @Test
    fun `attribute order, quotes and entities are handled`() {
        val html = """
            <LINK HREF='https://cdn.example.com/icon.ico?h=96&amp;w=96' SIZES="96x96" REL='icon'/>
            <link href=/plain.png rel=icon>
        """.trimIndent()

        assertThat(testSubject.parse(html).map { it.href })
            .containsExactly("https://cdn.example.com/icon.ico?h=96&w=96", "/plain.png")
    }

    @Test
    fun `stylesheets and other links are ignored`() {
        val html = """
            <link rel="stylesheet" href="/style.css">
            <link rel="preload" href="/font.woff2">
        """.trimIndent()

        assertThat(testSubject.parse(html)).isEmpty()
    }
}
