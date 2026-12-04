package net.thunderbird.feature.ai.internal.contact

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import net.thunderbird.core.configstore.BaseConfigStore
import net.thunderbird.core.configstore.Config
import net.thunderbird.core.configstore.ConfigDefinition
import net.thunderbird.core.configstore.ConfigId
import net.thunderbird.core.configstore.ConfigKey
import net.thunderbird.core.configstore.ConfigMapper
import net.thunderbird.core.configstore.ConfigMigration
import net.thunderbird.core.configstore.ConfigMigrationResult
import net.thunderbird.core.configstore.ConfigStore
import net.thunderbird.core.configstore.backend.ConfigBackendProvider

/** An AI summary of the relationship with a contact and when it was generated. */
internal data class ContactSummary(val text: String, val generatedAtMillis: Long)

/** Keeps the latest summary of each contact, so reopening the panel does not call the provider again. */
internal interface ContactSummaryCache {
    suspend fun get(address: String): ContactSummary?

    suspend fun put(address: String, summary: ContactSummary)
}

internal class InMemoryContactSummaryCache(private val maxEntries: Int = MAX_ENTRIES) : ContactSummaryCache {
    private val entries = LinkedHashMap<String, ContactSummary>()
    private val mutex = Mutex()

    override suspend fun get(address: String): ContactSummary? = mutex.withLock { entries[address.key()] }

    override suspend fun put(address: String, summary: ContactSummary) {
        mutex.withLock {
            entries.remove(address.key())
            entries[address.key()] = summary
            while (entries.size > maxEntries) entries.remove(entries.keys.first())
        }
    }
}

internal const val MAX_ENTRIES = 50

private fun String.key() = trim().lowercase()

/** One summary per line: `address<TAB>millis<TAB>escaped text`. Oldest first. */
internal object ContactSummaryCodec {
    fun encode(entries: List<Pair<String, ContactSummary>>): String = entries.joinToString("\n") { (address, summary) ->
        listOf(address, summary.generatedAtMillis.toString(), escape(summary.text)).joinToString("\t")
    }

    fun decode(raw: String): List<Pair<String, ContactSummary>> = raw.lines().mapNotNull { line ->
        val parts = line.split("\t")
        val millis = parts.getOrNull(1)?.toLongOrNull()
        if (parts.size != PARTS || millis == null) null else parts[0] to ContactSummary(unescape(parts[2]), millis)
    }

    private const val PARTS = 3

    private fun escape(text: String) = text.replace("\\", "\\\\").replace("\n", "\\n").replace("\t", "\\t")

    private fun unescape(text: String): String = buildString {
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '\\' && i + 1 < text.length) {
                append(
                    when (text[i + 1]) {
                        'n' -> '\n'
                        't' -> '\t'
                        else -> text[i + 1]
                    },
                )
                i += 2
            } else {
                append(c)
                i++
            }
        }
    }
}

internal interface ContactSummaryConfigStore : ConfigStore<String>

/** Uses its own backend, so it gets its own storage file: two stores on one backend file crash the app. */
internal class DefaultContactSummaryConfigStore(
    provider: ConfigBackendProvider,
) : BaseConfigStore<String>(provider, ContactSummaryConfigDefinition()),
    ContactSummaryConfigStore

private val SUMMARIES = ConfigKey.StringKey("contact_summaries")

private class ContactSummaryConfigDefinition : ConfigDefinition<String> {
    override val version: Int = 1
    override val id: ConfigId = ConfigId(backend = "ai_contact_summary", feature = "summaries")
    override val defaultValue: String = ""
    override val keys: List<ConfigKey<*>> = listOf(SUMMARIES)
    override val mapper: ConfigMapper<String> = object : ConfigMapper<String> {
        override fun toConfig(obj: String): Config = Config().apply { this[SUMMARIES] = obj }

        override fun fromConfig(config: Config): String = config[SUMMARIES] ?: ""
    }
    override val migration: ConfigMigration = object : ConfigMigration {
        override suspend fun migrate(
            currentVersion: Int,
            newVersion: Int,
            current: Config,
        ): ConfigMigrationResult = ConfigMigrationResult.NoOp
    }
}

internal class ConfigContactSummaryCache(
    private val store: ContactSummaryConfigStore,
    private val maxEntries: Int = MAX_ENTRIES,
) : ContactSummaryCache {
    override suspend fun get(address: String): ContactSummary? =
        ContactSummaryCodec.decode(store.config.first()).lastOrNull { it.first == address.key() }?.second

    override suspend fun put(address: String, summary: ContactSummary) {
        val kept = ContactSummaryCodec.decode(store.config.first()).filter { it.first != address.key() }
        store.update { ContactSummaryCodec.encode((kept + (address.key() to summary)).takeLast(maxEntries)) }
    }
}
