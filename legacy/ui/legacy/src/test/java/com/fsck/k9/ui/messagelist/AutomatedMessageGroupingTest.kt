package com.fsck.k9.ui.messagelist

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isSameInstanceAs
import org.junit.Test

class AutomatedMessageGroupingTest {
    private data class Item(
        val id: Int,
        val sender: String?,
        val protected: Boolean = false,
        val hidden: Int = 0,
    )

    private fun List<Item>.group(expanded: Set<String> = emptySet()) = groupAutomated(
        expandedKeys = expanded,
        automatedKeyOf = { it.sender },
        isProtected = { it.protected },
        markGroup = { item, hidden -> item.copy(hidden = hidden) },
    )

    @Test
    fun `collapses three or more messages of one automated sender into the first one`() {
        val items = listOf(Item(1, "a"), Item(2, null), Item(3, "a"), Item(4, "a"), Item(5, "a"))

        assertThat(items.group()).containsExactly(Item(1, "a", hidden = 3), Item(2, null))
    }

    @Test
    fun `keeps senders with fewer than three messages`() {
        val items = listOf(Item(1, "a"), Item(2, "a"), Item(3, null))

        assertThat(items.group()).isSameInstanceAs(items)
    }

    @Test
    fun `never hides nor counts protected messages`() {
        val items = listOf(
            Item(1, "a", protected = true),
            Item(2, "a"),
            Item(3, "a"),
            Item(4, "a"),
            Item(5, "a", protected = true),
        )

        assertThat(items.group()).containsExactly(
            Item(1, "a", protected = true),
            Item(2, "a", hidden = 2),
            Item(5, "a", protected = true),
        )
    }

    @Test
    fun `protected messages do not reach the minimum group size`() {
        val items = listOf(Item(1, "a", protected = true), Item(2, "a"), Item(3, "a"))

        assertThat(items.group()).isSameInstanceAs(items)
    }

    @Test
    fun `expanded senders are shown in full`() {
        val items = listOf(Item(1, "a"), Item(2, "a"), Item(3, "a"), Item(4, "b"), Item(5, "b"), Item(6, "b"))

        assertThat(items.group(expanded = setOf("a"))).containsExactly(
            Item(1, "a"),
            Item(2, "a"),
            Item(3, "a"),
            Item(4, "b", hidden = 2),
        )
    }
}
