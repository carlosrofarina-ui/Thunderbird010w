package net.thunderbird.feature.ai

/**
 * The user-facing features that rely on the AI assistant.
 */
enum class AiFeature {
    /**
     * Summarize the messages of a conversation.
     */
    Summarize,

    /**
     * Summarize every message of a conversation, with decisions, pending items and who is doing what.
     */
    ThreadSummary,

    /**
     * Draft and refine message text.
     */
    Compose,

    /**
     * Find a date in a message and offer to add it to the calendar.
     */
    CalendarEvent,

    /**
     * Periodically find bills and invoices in new messages and add their due dates to the calendar.
     */
    AutoCalendar,

    /**
     * Translate a received message into the language of the device.
     */
    Translate,

    /**
     * Forward alerts to Telegram and share messages and summaries to WhatsApp.
     */
    Messaging,

    /**
     * Suggest up to three short replies at the end of a message, with one tap to answer.
     */
    QuickReply,

    /**
     * Periodically find tasks and to-dos in new messages and list them for the user.
     */
    Tasks,

    /**
     * Send a daily notification with the meetings of the day, important unread messages, overdue follow-ups, tasks and
     * a short summary made by the AI.
     */
    Briefing,

    /**
     * Record the cost of each AI call, show a usage report and enforce an optional monthly spending cap.
     */
    Usage,

    /**
     * Turn a natural-language question into structured filters for the local search.
     */
    Search,

    /**
     * Turn a rule written in natural language into structured conditions and an action, and apply it to new messages.
     */
    Rules,

    /**
     * Summarize a PDF, text, CSV or XLSX attachment and read bills and invoices from it.
     */
    Attachment,

    /**
     * Dictate into the AssistAI and the composer, and run the spoken action commands.
     */
    Voice,

    /**
     * Decide whether a new message is urgent while the focus mode holds notifications.
     */
    Focus,
}
