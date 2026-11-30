package net.thunderbird.feature.mail.message.autocalendar

import java.time.LocalDate

/** The parts of a message the AI needs. Never logged and never stored by the periodic check. */
data class BillMessage(
    val sender: String,
    val subject: String,
    val text: String,
    /** The `.ics` invitation of the message, read locally and never sent to the AI. */
    val invite: MeetingInvite? = null,
)

sealed interface BillMessageLoad {
    data class Loaded(val message: BillMessage) : BillMessageLoad

    /** The message is gone or its body is not on the device yet. */
    data object Unavailable : BillMessageLoad

    /** The message is encrypted or signed: it never goes to the AI provider. */
    data object Protected : BillMessageLoad
}

/** Reads one message from the local mailbox. Never contacts a server. */
interface BillMessageSource {
    suspend fun load(accountUuid: String, messageId: String): BillMessageLoad
}

data class ExtractedBill(
    val category: AutoCalendarCategory,
    val issuer: String,
    val amountCents: Long?,
    val dueDate: LocalDate,
    val paymentCode: String?,
    val confidence: Double,
)

sealed interface BillExtraction {
    data class Found(val bill: ExtractedBill) : BillExtraction

    /** Not a bill, an unusable answer, or a confidence too low to trust. */
    data object NotABill : BillExtraction

    /** The user did not agree to send this account's messages to the AI. Asked again on a later run. */
    data object NoConsent : BillExtraction

    /** The AI assistant is off or incomplete: the whole run stops. */
    data object NotConfigured : BillExtraction

    /** The provider could not be reached or refused: the whole run stops and tries again later. */
    data object Failed : BillExtraction
}

/** Asks the AI provider for the bill in a message, after checking consent. */
interface BillExtractor {
    suspend fun extract(accountUuid: String, message: BillMessage, today: LocalDate): BillExtraction
}

/** Tells the user what happened. Notifications carry no message text beyond the issuer, amount and due date. */
interface AutoCalendarNotifier {
    /** "Add" and "Ignore" buttons. */
    fun notifySuggestion(entry: AutoCalendarEntry)

    /** "Undo" button. */
    fun notifyAdded(entry: AutoCalendarEntry)

    fun cancel(accountUuid: String, messageId: String)

    /** "Meeting cancelled", for a meeting that was in the calendar or suggested. */
    fun notifyCancelled(entry: AutoCalendarEntry) = Unit

    /** "Meeting updated", with an "Undo" button. */
    fun notifyUpdated(entry: AutoCalendarEntry) = Unit
}
