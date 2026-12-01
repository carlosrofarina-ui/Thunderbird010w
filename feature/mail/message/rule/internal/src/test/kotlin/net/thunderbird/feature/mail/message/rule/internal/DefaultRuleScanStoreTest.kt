package net.thunderbird.feature.mail.message.rule.internal

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.hasSize
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import kotlinx.coroutines.test.runTest
import net.thunderbird.core.configstore.Config
import net.thunderbird.core.configstore.ConfigId
import net.thunderbird.core.configstore.ConfigKey
import net.thunderbird.core.configstore.backend.ConfigBackend
import net.thunderbird.core.configstore.backend.ConfigBackendProvider
import net.thunderbird.core.configstore.testing.TestConfigBackend
import org.junit.Test

class DefaultRuleScanStoreTest {

    private fun store(backend: TestConfigBackend = TestConfigBackend()): DefaultRuleScanStore =
        DefaultRuleScanStore(
            configStore = DefaultRuleScanConfigStore(
                provider = object : ConfigBackendProvider {
                    override fun provide(id: ConfigId): ConfigBackend = backend
                },
            ),
        )

    @Test
    fun `should start with no cursor and nothing evaluated`() = runTest {
        assertThat(store().getCursor("acc")).isNull()
        assertThat(store().getEvaluated()).isEmpty()
    }

    @Test
    fun `should keep one cursor per account`() = runTest {
        val testSubject = store()

        testSubject.setCursor("a", 100)
        testSubject.setCursor("b", 200)
        testSubject.setCursor("a", 300)

        assertThat(testSubject.getCursor("a")).isEqualTo(300)
        assertThat(testSubject.getCursor("b")).isEqualTo(200)
    }

    @Test
    fun `should not evaluate the same message twice`() = runTest {
        val testSubject = store()

        testSubject.markEvaluated("acc", listOf("m1", "m2"), 1)
        testSubject.markEvaluated("acc", listOf("m1", "m3"), 2)

        assertThat(testSubject.getEvaluated().map { it.messageId }).containsExactly("m1", "m2", "m3")
    }

    @Test
    fun `should tell accounts apart`() = runTest {
        val testSubject = store()

        testSubject.markEvaluated("a", listOf("m1"), 1)
        testSubject.markEvaluated("b", listOf("m1"), 1)

        assertThat(testSubject.getEvaluated()).hasSize(2)
    }

    @Test
    fun `should return empty when the stored JSON is broken`() = runTest {
        val backend = TestConfigBackend(
            Config().apply {
                this[ConfigKey.StringKey("mail_rule_scan_cursors_json")] = "{"
                this[ConfigKey.StringKey("mail_rule_scan_evaluated_json")] = "[{"
            },
        )

        val testSubject = store(backend)

        assertThat(testSubject.getCursor("acc")).isNull()
        assertThat(testSubject.getEvaluated()).isEmpty()
    }
}
