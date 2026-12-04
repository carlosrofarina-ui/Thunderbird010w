package net.thunderbird.feature.ai

/**
 * What the app asked the AI provider to do.
 *
 * [isAutomatic] marks the calls the app makes on its own, without the user touching anything for that specific call.
 * They are the first ones blocked when the monthly spending cap is reached.
 */
enum class AiPurpose(val isAutomatic: Boolean) {
    /** A single message summary. */
    Summary(isAutomatic = false),

    /** A summary of every message of a conversation. */
    ThreadSummary(isAutomatic = false),

    /** Drafting or refining text in the composer. */
    Compose(isAutomatic = false),

    /** Finding the date of an event in a message. */
    CalendarEvent(isAutomatic = false),

    /** Finding bills, invoices and meetings in new messages. */
    AutoCalendar(isAutomatic = true),

    /** Translating a received message. */
    Translate(isAutomatic = false),

    /** Short reply suggestions shown at the end of a message. */
    QuickReply(isAutomatic = false),

    /** Finding tasks and to-dos in new messages. */
    Tasks(isAutomatic = true),

    /** The summary of the daily briefing notification. */
    Briefing(isAutomatic = true),

    /** The AssistAI hub. */
    Copilot(isAutomatic = false),

    /** Turning a natural-language question into structured search filters. */
    Search(isAutomatic = false),

    /** Interpreting a mail rule and classifying messages into its semantic category. */
    Rules(isAutomatic = true),

    /** Summarizing the text extracted from an attachment. */
    Attachment(isAutomatic = false),

    /** Checking a message for phishing signs. */
    Phishing(isAutomatic = true),

    /** Picking one of the user's signatures when no rule matches the recipient. */
    Signature(isAutomatic = true),

    /** The highlights paragraph of the weekly report. It receives only totals and sender names. */
    Report(isAutomatic = true),

    /** The relationship summary of the contact panel. It receives only subjects and short previews. */
    Contact(isAutomatic = false),

    /** The connection test in the AI settings. */
    ConnectionTest(isAutomatic = false),

    /** Dictating and running the spoken commands of the AssistAI. */
    Voice(isAutomatic = false),

    /** Deciding whether a new message is urgent enough to break through the focus mode. */
    Focus(isAutomatic = true),

    /** Any call that did not identify its purpose. */
    General(isAutomatic = false),
}
