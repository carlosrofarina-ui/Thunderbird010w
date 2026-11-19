package net.thunderbird.feature.mail.message.replytemplate

/**
 * A reusable piece of text the user inserts while writing a message, e.g. "Confirmo o recebimento".
 */
data class ReplyTemplate(
    val id: String,
    val title: String,
    val body: String,
)

/**
 * Keeps the user's reply templates on this device. The functions block while reading or writing storage; the data is
 * small.
 */
interface ReplyTemplateStore {
    /** All templates, in the order they were created. The first call seeds a few default templates. */
    fun getTemplates(): List<ReplyTemplate>

    /** Adds the template, or replaces the one with the same id. */
    fun save(template: ReplyTemplate)

    fun delete(id: String)

    /** A new unique id for a template that is about to be saved. */
    fun newId(): String
}
