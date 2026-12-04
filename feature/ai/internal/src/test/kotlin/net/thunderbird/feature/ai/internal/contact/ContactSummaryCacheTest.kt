package net.thunderbird.feature.ai.internal.contact

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import kotlin.test.Test
import kotlinx.coroutines.test.runTest

class ContactSummaryCacheTest {
    @Test
    fun `round trip ignores the case of the address`() = runTest {
        val cache = InMemoryContactSummaryCache()

        cache.put("Ana@X.com", ContactSummary("texto", 5))

        assertThat(cache.get("ana@x.com")).isEqualTo(ContactSummary("texto", 5))
        assertThat(cache.get("bob@x.com")).isNull()
    }

    @Test
    fun `putting again replaces the summary`() = runTest {
        val cache = InMemoryContactSummaryCache()
        cache.put("a@x.com", ContactSummary("velho", 1))

        cache.put("a@x.com", ContactSummary("novo", 2))

        assertThat(cache.get("a@x.com")).isEqualTo(ContactSummary("novo", 2))
    }

    @Test
    fun `the oldest summary leaves when the limit is passed`() = runTest {
        val cache = InMemoryContactSummaryCache(maxEntries = 2)
        cache.put("a@x.com", ContactSummary("a", 1))
        cache.put("b@x.com", ContactSummary("b", 2))
        cache.put("c@x.com", ContactSummary("c", 3))

        assertThat(cache.get("a@x.com")).isNull()
        assertThat(cache.get("b@x.com")).isEqualTo(ContactSummary("b", 2))
        assertThat(cache.get("c@x.com")).isEqualTo(ContactSummary("c", 3))
    }

    @Test
    fun `the entries survive the serialized form`() {
        val entries = listOf("a@x.com" to ContactSummary("linha 1\nlinha 2 | com barra", 9))

        assertThat(ContactSummaryCodec.decode(ContactSummaryCodec.encode(entries))).isEqualTo(entries)
        assertThat(ContactSummaryCodec.decode("lixo")).isEqualTo(emptyList())
    }
}
