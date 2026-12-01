package net.thunderbird.feature.mail.message.rule.internal

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.hasSize
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import kotlinx.coroutines.test.runTest
import net.thunderbird.core.configstore.ConfigId
import net.thunderbird.core.configstore.backend.ConfigBackend
import net.thunderbird.core.configstore.backend.ConfigBackendProvider
import net.thunderbird.core.configstore.testing.TestConfigBackend
import net.thunderbird.feature.mail.message.rule.RuleAction
import net.thunderbird.feature.mail.message.rule.RuleHistoryEntry
import net.thunderbird.feature.mail.message.rule.RuleHistoryStore
import org.junit.Test

class DefaultRuleHistoryStoreTest {

    private val testSubject = DefaultRuleHistoryStore(
        configStore = DefaultRuleHistoryConfigStore(
            provider = object : ConfigBackendProvider {
                override fun provide(id: ConfigId): ConfigBackend = TestConfigBackend()
            },
        ),
    )

    private fun entry(id: String, appliedAt: Long, action: RuleAction = RuleAction.MarkAsRead): RuleHistoryEntry =
        RuleHistoryEntry(
            id = id,
            ruleId = "rule",
            ruleTitle = "Boletos",
            accountUuid = "acc",
            messageId = "message-$id",
            messageSubject = "Seu boleto",
            sender = "Fornecedor",
            action = action,
            sourceFolderId = 1L,
            targetFolderId = 2L,
            rfcMessageId = "<$id@example.com>",
            appliedAtMillis = appliedAt,
        )

    @Test
    fun `should start empty`() = runTest {
        assertThat(testSubject.getAll()).isEmpty()
    }

    @Test
    fun `should list the newest entries first`() = runTest {
        testSubject.add(entry("old", 1))
        testSubject.add(entry("new", 2))

        assertThat(testSubject.getAll().map { it.id }).containsExactly("new", "old")
    }

    @Test
    fun `should keep every field used by undo`() = runTest {
        val original = entry("move", 5, RuleAction.MoveToFolder("Financeiro"))

        testSubject.add(original)

        val stored = testSubject.getAll().single()
        assertThat(stored.action).isEqualTo(RuleAction.MoveToFolder("Financeiro"))
        assertThat(stored.sourceFolderId).isEqualTo(1L)
        assertThat(stored.targetFolderId).isEqualTo(2L)
        assertThat(stored.rfcMessageId).isEqualTo("<move@example.com>")
        assertThat(stored.undoneAtMillis).isNull()
    }

    @Test
    fun `should mark an entry as undone`() = runTest {
        testSubject.add(entry("a", 1))

        testSubject.markUndone("a", 99)

        assertThat(testSubject.getAll().single().undoneAtMillis).isEqualTo(99)
    }

    @Test
    fun `should keep at most the maximum number of entries`() = runTest {
        repeat(RuleHistoryStore.MAX_ENTRIES + 5) { index ->
            testSubject.add(entry("e$index", index.toLong()))
        }

        val entries = testSubject.getAll()
        assertThat(entries).hasSize(RuleHistoryStore.MAX_ENTRIES)
        assertThat(entries.first().id).isEqualTo("e${RuleHistoryStore.MAX_ENTRIES + 4}")
        assertThat(entries.last().id).isEqualTo("e5")
        assertThat(entries.first().undoneAtMillis).isNull()
        assertThat(entries.first().appliedAtMillis).isNotNull()
    }
}
