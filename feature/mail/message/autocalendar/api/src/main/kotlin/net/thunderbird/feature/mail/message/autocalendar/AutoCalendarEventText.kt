package net.thunderbird.feature.mail.message.autocalendar

/**
 * Builds the title and the description of an event. The text is in Portuguese on purpose: it is written into the
 * user's calendar and not shown by the app.
 */
object AutoCalendarEventText {
    private const val MAX_TITLE_LENGTH = 80
    private val WHITESPACE = Regex("\\s+")

    fun title(category: AutoCalendarCategory, issuer: String, amountText: String?): String {
        val prefix = when (category) {
            AutoCalendarCategory.BillsAndInvoices -> "Vence"
        }
        val name = issuer.trim().replace(WHITESPACE, " ").ifEmpty { "conta" }
        val amount = amountText?.trim()?.takeIf { it.isNotEmpty() }
        val title = if (amount != null) "$prefix: $name - $amount" else "$prefix: $name"
        return title.take(MAX_TITLE_LENGTH)
    }

    /**
     * @param paymentCode The "linha digitavel". Only written when [includePaymentCode] is on.
     */
    fun description(
        sender: String,
        subject: String,
        amountText: String?,
        paymentCode: String?,
        includePaymentCode: Boolean,
    ): String = buildList {
        add("Remetente: ${sender.trim()}")
        add("Assunto: ${subject.trim()}")
        amountText?.trim()?.takeIf { it.isNotEmpty() }?.let { add("Valor: $it") }
        if (includePaymentCode) {
            paymentCode?.trim()?.takeIf { it.isNotEmpty() }?.let { add("Linha digitável: $it") }
        }
        add("")
        add("Adicionado automaticamente pelo MandAI.")
    }.joinToString("\n")
}
