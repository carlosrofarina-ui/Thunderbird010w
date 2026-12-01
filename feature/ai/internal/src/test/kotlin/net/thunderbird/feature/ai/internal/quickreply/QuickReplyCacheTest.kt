package net.thunderbird.feature.ai.internal.quickreply

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isNull
import kotlin.test.Test

class QuickReplyCacheTest {

    @Test
    fun `should return what was stored for a message`() {
        val testSubject = DefaultQuickReplyCache()

        testSubject.put("message-1", listOf("Sim", "Não"))

        assertThat(testSubject.get("message-1").orEmpty()).containsExactly("Sim", "Não")
    }

    @Test
    fun `should return null for a message that was not stored`() {
        val testSubject = DefaultQuickReplyCache()

        assertThat(testSubject.get("message-1")).isNull()
    }

    @Test
    fun `should drop the least recently used entry when full`() {
        val testSubject = DefaultQuickReplyCache(maxEntries = 2)
        testSubject.put("first", listOf("a"))
        testSubject.put("second", listOf("b"))

        testSubject.get("first")
        testSubject.put("third", listOf("c"))

        assertThat(testSubject.get("first").orEmpty()).containsExactly("a")
        assertThat(testSubject.get("second")).isNull()
        assertThat(testSubject.get("third").orEmpty()).containsExactly("c")
    }
}
