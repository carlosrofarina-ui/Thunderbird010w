package net.thunderbird.feature.ai.internal.thread

import net.thunderbird.feature.ai.AiThreadMessage

/**
 * Keeps the latest summary of each conversation while the app runs, so reopening it does not call the provider
 * again. A summary is only reused while the conversation is unchanged.
 */
internal interface AiThreadSummaryCache {
    fun get(threadKey: String, fingerprint: String): ParsedThreadSummary?

    fun put(threadKey: String, fingerprint: String, summary: ParsedThreadSummary)
}

/**
 * Identifies the content of a conversation. It changes when a message arrives, leaves or is edited.
 */
internal fun fingerprintOf(messages: List<AiThreadMessage>): String {
    val newest = messages.maxOfOrNull { it.date ?: Long.MIN_VALUE }
    return "${messages.size}:$newest:${messages.hashCode()}"
}

internal class InMemoryAiThreadSummaryCache(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
) : AiThreadSummaryCache {

    private data class Entry(val fingerprint: String, val summary: ParsedThreadSummary)

    private val entries = object : LinkedHashMap<String, Entry>(maxEntries, LOAD_FACTOR, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?): Boolean = size > maxEntries
    }

    @Synchronized
    override fun get(threadKey: String, fingerprint: String): ParsedThreadSummary? {
        return entries[threadKey]?.takeIf { it.fingerprint == fingerprint }?.summary
    }

    @Synchronized
    override fun put(threadKey: String, fingerprint: String, summary: ParsedThreadSummary) {
        entries[threadKey] = Entry(fingerprint, summary)
    }

    private companion object {
        const val DEFAULT_MAX_ENTRIES = 30
        const val LOAD_FACTOR = 0.75f
    }
}
