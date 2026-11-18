package net.thunderbird.feature.mail.message.replytemplate.internal

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import net.thunderbird.core.configstore.ConfigId
import net.thunderbird.core.configstore.backend.ConfigBackend
import net.thunderbird.core.configstore.backend.ConfigBackendProvider
import net.thunderbird.core.configstore.testing.TestConfigBackend
import net.thunderbird.feature.mail.message.replytemplate.ReplyTemplate
import org.junit.Test

class DefaultReplyTemplateStoreTest {

    private val backend = TestConfigBackend()
    private var nextId = 0
    private val testSubject = DefaultReplyTemplateStore(
        configStore = DefaultReplyTemplateConfigStore(
            provider = object : ConfigBackendProvider {
                override fun provide(id: ConfigId): ConfigBackend = backend
            },
        ),
        idGenerator = { "id-${nextId++}" },
    )

    @Test
    fun `should seed the default templates on first use`() {
        assertThat(testSubject.getTemplates()).isEqualTo(DefaultReplyTemplates.ALL)
    }

    @Test
    fun `should add a new template at the end`() {
        val template = ReplyTemplate(id = testSubject.newId(), title = "Agradecimento", body = "Muito obrigado!")

        testSubject.save(template)

        assertThat(testSubject.getTemplates().last()).isEqualTo(template)
        assertThat(testSubject.getTemplates().size).isEqualTo(DefaultReplyTemplates.ALL.size + 1)
    }

    @Test
    fun `should replace a template with the same id`() {
        val edited = DefaultReplyTemplates.ALL.first().copy(body = "Recebido, obrigado.")

        testSubject.save(edited)

        assertThat(testSubject.getTemplates().first()).isEqualTo(edited)
        assertThat(testSubject.getTemplates().size).isEqualTo(DefaultReplyTemplates.ALL.size)
    }

    @Test
    fun `should not bring the defaults back after deleting all templates`() {
        DefaultReplyTemplates.ALL.forEach { testSubject.delete(it.id) }

        assertThat(testSubject.getTemplates()).isEmpty()
    }

    @Test
    fun `should keep line breaks and special characters`() {
        val template = ReplyTemplate(id = "x", title = "Aspas \"e\" vírgulas, ok", body = "Linha 1\nLinha 2\n\nFim")

        testSubject.save(template)

        assertThat(testSubject.getTemplates().map { it.body }).containsExactly(
            *DefaultReplyTemplates.ALL.map { it.body }.toTypedArray(),
            "Linha 1\nLinha 2\n\nFim",
        )
    }

    @Test
    fun `should ignore broken stored data`() {
        assertThat(ReplyTemplateCodec.decode("not json")).isEmpty()
        assertThat(ReplyTemplateCodec.decode("""[{"id":"a","title":"t"}]""")).isEmpty()
    }
}
