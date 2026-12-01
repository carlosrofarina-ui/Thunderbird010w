package net.thunderbird.feature.diagnostics.internal.storage

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.doesNotContain
import assertk.assertions.isEqualTo
import org.junit.Test

class SensitiveDataFilterTest {

    @Test
    fun `sanitize should replace e-mail addresses`() {
        val result = SensitiveDataFilter.sanitize("Could not deliver to carlos@example.com")

        assertThat(result).contains("[email]")
        assertThat(result).doesNotContain("carlos@example.com")
    }

    @Test
    fun `sanitize should replace provider api keys`() {
        val result = SensitiveDataFilter.sanitize("Request failed for sk-or-v1-abcdefghijklmnop")

        assertThat(result).contains("[api-key]")
        assertThat(result).doesNotContain("sk-or-v1-abcdefghijklmnop")
    }

    @Test
    fun `sanitize should keep only the bearer prefix`() {
        val result = SensitiveDataFilter.sanitize("Authorization: Bearer abcdefghijklmnop")

        assertThat(result).contains("Bearer [redacted]")
        assertThat(result).doesNotContain("abcdefghijklmnop")
    }

    @Test
    fun `sanitize should redact key value pairs`() {
        val result = SensitiveDataFilter.sanitize("url?api_key=secret-value&token: other-value")

        assertThat(result).doesNotContain("secret-value")
        assertThat(result).doesNotContain("other-value")
    }

    @Test
    fun `sanitize should remove credentials from a url`() {
        val result = SensitiveDataFilter.sanitize("https://user:password@example.com/path")

        assertThat(result).doesNotContain("password")
        assertThat(result).contains("https://[redacted]@")
    }

    @Test
    fun `sanitize should replace long opaque tokens`() {
        val result = SensitiveDataFilter.sanitize("value 0123456789abcdefghijklmnopqrstuvwxyzABCD")

        assertThat(result).contains("[token]")
    }

    @Test
    fun `sanitize should keep ordinary exception text`() {
        val result = SensitiveDataFilter.sanitize("NullPointerException: boom")

        assertThat(result).isEqualTo("NullPointerException: boom")
    }

    @Test
    fun `firstLine should return the first non blank line`() {
        assertThat(SensitiveDataFilter.firstLine("\n\n  first line  \nsecond", "Fallback")).isEqualTo("first line")
    }

    @Test
    fun `firstLine should use the fallback for blank text`() {
        assertThat(SensitiveDataFilter.firstLine("   \n", "Fallback")).isEqualTo("Fallback")
    }

    @Test
    fun `firstLine should cap very long lines`() {
        val result = SensitiveDataFilter.firstLine("a".repeat(300), "Fallback")

        assertThat(result.length).isEqualTo(200)
    }
}
