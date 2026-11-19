package net.thunderbird.feature.mail.message.replytemplate.internal

import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import net.thunderbird.feature.mail.message.replytemplate.ReplyTemplate
import net.thunderbird.feature.mail.message.replytemplate.ReplyTemplateStore

internal class DefaultReplyTemplateStore(
    private val configStore: ReplyTemplateConfigStore,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) : ReplyTemplateStore {

    override fun getTemplates(): List<ReplyTemplate> = runBlocking {
        val config = configStore.config.first()
        if (config.isSeeded) {
            config.templates
        } else {
            val seeded = DefaultReplyTemplates.ALL
            configStore.update { ReplyTemplateConfig(templates = seeded, isSeeded = true) }
            seeded
        }
    }

    override fun save(template: ReplyTemplate) {
        val current = getTemplates()
        val updated = if (current.any { it.id == template.id }) {
            current.map { if (it.id == template.id) template else it }
        } else {
            current + template
        }
        write(updated)
    }

    override fun delete(id: String) {
        write(getTemplates().filterNot { it.id == id })
    }

    override fun newId(): String = idGenerator()

    private fun write(templates: List<ReplyTemplate>) = runBlocking {
        configStore.update { ReplyTemplateConfig(templates = templates, isSeeded = true) }
    }
}

internal object DefaultReplyTemplates {
    val ALL = listOf(
        ReplyTemplate(
            id = "default-received",
            title = "Confirmo o recebimento",
            body = "Olá,\n\nConfirmo o recebimento. Obrigado!",
        ),
        ReplyTemplate(
            id = "default-attached",
            title = "Segue em anexo",
            body = "Olá,\n\nSegue em anexo o documento solicitado.\n\nQualquer dúvida, estou à disposição.",
        ),
        ReplyTemplate(
            id = "default-soon",
            title = "Retorno em breve",
            body = "Olá,\n\nObrigado pela mensagem. Vou verificar e retorno em breve.",
        ),
    )
}
