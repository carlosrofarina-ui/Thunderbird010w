package net.thunderbird.feature.ai.internal.quickreply

/**
 * Keeps the suggestions of recently opened messages in memory, so going back to a message does not call the provider
 * again. Nothing is written to disk.
 */
internal interface QuickReplyCache {
    fun get(messageKey: String): List<String>?

    fun put(messageKey: String, suggestions: List<String>)
}

internal class DefaultQuickReplyCache(
    maxEntries: Int = DEFAULT_MAX_ENTRIES,
) : QuickReplyCache {
    private val maxEntries = maxEntries.coerceAtLeast(1)
    private val entries = LinkedHashMap<String, List<String>>(this.maxEntries, LOAD_FACTOR, true)

    @Synchronized
    override fun get(messageKey: String): List<String>? = entries[messageKey]

    @Synchronized
    override fun put(messageKey: String, suggestions: List<String>) {
        entries[messageKey] = suggestions
        while (entries.size > this.maxEntries) {
            val eldest = entries.keys.firstOrNull() ?: break
            entries.remove(eldest)
        }
    }

    private companion object {
        const val DEFAULT_MAX_ENTRIES = 50
        const val LOAD_FACTOR = 0.75f
    }
}
