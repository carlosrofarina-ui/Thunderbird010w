package net.thunderbird.feature.mail.message.rule.internal

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.hasSize
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import kotlinx.coroutines.test.runTest
import net.thunderbird.core.configstore.Config
import net.thunderbird.core.configstore.ConfigId
import net.thunderbird.core.configstore.ConfigKey
import net.thunderbird.core.configstore.backend.ConfigBackend
import net.thunderbird.core.configstore.backend.ConfigBackendProvider
import net.thunderbird.core.configstore.testing.TestConfigBackend
import net.thunderbird.feature.mail.message.rule.MailRule
import net.thunderbird.feature.mail.message.rule.RuleAction
import net.thunderbird.feature.mail.message.rule.RuleConditions
import org.junit.Test

class DefaultMailRuleStoreTest {

    private fun store(backend: TestConfigBackend = TestConfigBackend()): DefaultMailRuleStore =
        DefaultMailRuleStore(
            configStore = DefaultMailRuleConfigStore(
                provider = object : ConfigBackendProvider {
                    override fun provide(id: ConfigId): ConfigBackend = backend
                },
            ),
        )

    private fun rule(id: String, enabled: Boolean = true): MailRule = MailRule(
        id = id,
        title = "Rule $id",
        description = "description $id",
        conditions = RuleConditions(subjectWords = listOf("boleto")),
        action = RuleAction.MoveToFolder("Financeiro"),
        isEnabled = enabled,
        createdAtMillis = id.hashCode().toLong(),
    )

    @Test
    fun `should start empty`() = runTest {
        assertThat(store().getAll()).isEmpty()
    }

    @Test
    fun `should keep the creation order and replace a rule in place`() = runTest {
        val testSubject = store()

        testSubject.save(rule("a"))
        testSubject.save(rule("b"))
        testSubject.save(rule("a").copy(title = "Changed"))

        assertThat(testSubject.getAll().map { it.id }).containsExactly("a", "b")
        assertThat(testSubject.getAll().first().title).isEqualTo("Changed")
    }

    @Test
    fun `should enable, disable and delete a rule`() = runTest {
        val testSubject = store()
        testSubject.save(rule("a"))
        testSubject.save(rule("b"))

        testSubject.setEnabled("a", false)
        assertThat(testSubject.getAll().first { it.id == "a" }.isEnabled).isFalse()

        testSubject.delete("b")
        assertThat(testSubject.getAll()).hasSize(1)
        assertThat(testSubject.getAll().single().id).isEqualTo("a")
    }

    @Test
    fun `should keep the condition fields and the action`() = runTest {
        val testSubject = store()
        val original = MailRule(
            id = "full",
            title = "Newsletters",
            description = "newsletters do fornecedor",
            conditions = RuleConditions(
                senders = listOf("fornecedor.com"),
                subjectWords = listOf("newsletter"),
                hasAttachment = true,
                semanticCategory = "promoção",
            ),
            action = RuleAction.Star,
            createdAtMillis = 7L,
        )

        testSubject.save(original)

        assertThat(testSubject.getAll().single()).isEqualTo(original)
    }

    @Test
    fun `should return an empty list when the stored JSON is broken`() = runTest {
        val backend = TestConfigBackend(
            Config().apply { this[ConfigKey.StringKey("mail_rules_json")] = "{not json" },
        )

        assertThat(store(backend).getAll()).isEmpty()
    }

    @Test
    fun `should drop an item that cannot be read but keep the others`() = runTest {
        val backend = TestConfigBackend(
            Config().apply {
                this[ConfigKey.StringKey("mail_rules_json")] = """
                    [
                      {"id":"ok","title":"Ok","description":"",
                       "conditions":{"subjectWords":["boleto"]},"action":{"type":"STAR"}},
                      {"id":"broken","conditions":{},"action":{"type":"MOVE","folder":""}}
                    ]
                """.trimIndent()
            },
        )

        val rules = store(backend).getAll()

        assertThat(rules).hasSize(1)
        assertThat(rules.single().id).isEqualTo("ok")
        assertThat(rules.single().action).isEqualTo(RuleAction.Star)
        assertThat(rules.single().isEnabled).isTrue()
    }
}
