package net.thunderbird.feature.mail.message.senderlogo.internal

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import org.junit.Test

class LogoDomainResolverTest {

    private val testSubject = LogoDomainResolver

    @Test
    fun `company address resolves to its domain`() {
        assertThat(testSubject.resolve("compras@empresa.com")).isEqualTo("empresa.com")
    }

    @Test
    fun `country second level domain keeps three labels`() {
        assertThat(testSubject.resolve("fabio@empresa.com.br")).isEqualTo("empresa.com.br")
        assertThat(testSubject.resolve("info@shop.co.uk")).isEqualTo("shop.co.uk")
    }

    @Test
    fun `subdomains are reduced to the registrable domain`() {
        assertThat(testSubject.resolve("no-reply@mail.empresa.com.br")).isEqualTo("empresa.com.br")
        assertThat(testSubject.resolve("bounce@a1b2c3.news.example.com")).isEqualTo("example.com")
    }

    @Test
    fun `short country domain without second level keeps two labels`() {
        assertThat(testSubject.resolve("hello@startup.io")).isEqualTo("startup.io")
    }

    @Test
    fun `domain is lowercased`() {
        assertThat(testSubject.resolve("Carlos@Empresa.COM.BR")).isEqualTo("empresa.com.br")
    }

    @Test
    fun `free mail providers get no logo`() {
        assertThat(testSubject.resolve("someone@gmail.com")).isNull()
        assertThat(testSubject.resolve("someone@hotmail.com")).isNull()
        assertThat(testSubject.resolve("someone@outlook.com")).isNull()
        assertThat(testSubject.resolve("someone@yahoo.com.br")).isNull()
        assertThat(testSubject.resolve("someone@uol.com.br")).isNull()
    }

    @Test
    fun `invalid addresses resolve to null`() {
        assertThat(testSubject.resolve("")).isNull()
        assertThat(testSubject.resolve("no-at-sign")).isNull()
        assertThat(testSubject.resolve("user@localhost")).isNull()
        assertThat(testSubject.resolve("user@bad_domain.com")).isNull()
        assertThat(testSubject.resolve("user@192.168.0.1x")).isNull()
    }
}
