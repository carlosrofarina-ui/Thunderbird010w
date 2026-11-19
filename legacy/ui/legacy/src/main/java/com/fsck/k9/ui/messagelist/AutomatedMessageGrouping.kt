package com.fsck.k9.ui.messagelist

/**
 * Collapses automated messages (e.g. `no-reply@` senders) so a burst of them takes a single row in the message list.
 *
 * Senders with at least [MIN_GROUP_SIZE] collapsible messages keep only their first message (in list order), which
 * receives the number of hidden messages. Protected messages (starred, pinned, ...) are never hidden nor counted.
 * Senders whose key is in [expandedKeys] are shown in full.
 *
 * Pure function: the caller supplies how to read the sender key, what is protected and how to mark the kept item.
 */
internal fun <T> List<T>.groupAutomated(
    expandedKeys: Set<String>,
    automatedKeyOf: (T) -> String?,
    isProtected: (T) -> Boolean,
    markGroup: (item: T, hiddenCount: Int) -> T,
): List<T> {
    val collapsibleCounts = asSequence()
        .filterNot(isProtected)
        .mapNotNull(automatedKeyOf)
        .filterNot { it in expandedKeys }
        .groupingBy { it }
        .eachCount()
        .filterValues { it >= MIN_GROUP_SIZE }
    if (collapsibleCounts.isEmpty()) return this

    val seen = mutableSetOf<String>()
    return mapNotNull { item ->
        val key = if (isProtected(item)) null else automatedKeyOf(item)
        val count = key?.let { collapsibleCounts[it] }
        when {
            key == null || count == null -> item
            seen.add(key) -> markGroup(item, count - 1)
            else -> null
        }
    }
}

internal const val MIN_GROUP_SIZE = 3

/**
 * Remembers, for the lifetime of the process, which automated senders the user expanded in the message list.
 */
object AutomatedGroupExpansion {
    private val expanded = mutableSetOf<String>()

    @Synchronized
    fun expand(key: String) {
        expanded.add(key)
    }

    @Synchronized
    fun expandedKeys(): Set<String> = expanded.toSet()
}
