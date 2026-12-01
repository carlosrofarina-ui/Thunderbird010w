package net.thunderbird.feature.ai.telegram

/**
 * The kinds of alerts that can be forwarded to a Telegram chat.
 */
enum class TelegramAlertType {
    /** An important received message chosen by the local ranking. */
    ImportantEmail,

    /** A meeting or appointment found in a message. */
    Appointment,

    /** A follow-up reminder whose time has come without an answer. */
    FollowUp,

    /** A message flagged by the local phishing heuristics. */
    Phishing,
}

/**
 * One alert to forward to the chat configured by the user.
 *
 * @property messageKey Stable identity of the related message, when there is one. Kept only to map a reply in the
 * Telegram chat back to the message.
 */
data class TelegramAlert(
    val type: TelegramAlertType,
    val title: String,
    val body: String,
    val messageKey: String? = null,
)

sealed interface TelegramSendResult {
    data object Sent : TelegramSendResult

    /** The alert was already forwarded before, e.g. the same important message. */
    data object Skipped : TelegramSendResult

    /** The bot token or the chat ID is missing, or Telegram is switched off. */
    data object NotConfigured : TelegramSendResult

    /** The feature flag is off in this build. */
    data object NotAvailable : TelegramSendResult

    data class Failed(val reason: TelegramFailure) : TelegramSendResult
}

enum class TelegramFailure {
    /** The Bot API could not be reached. */
    Network,

    /** Telegram rejected the bot token. */
    Unauthorized,

    /** Telegram refused the request because of usage limits. */
    RateLimited,

    /** Telegram answered with an error. */
    Server,

    /** Telegram answered in a format that could not be understood. */
    InvalidResponse,
}

/**
 * A reply the user sent in the Telegram chat to a message the app forwarded.
 *
 * The reply only becomes an e-mail reply after the user confirms it in the app.
 */
data class TelegramPendingReply(
    val messageKey: String,
    val text: String,
    val alertType: TelegramAlertType,
)

/**
 * Sends the chosen alerts to the chat configured by the user and reads the replies to them.
 *
 * Neither the bot token, the chat ID nor any message text is ever logged.
 */
interface TelegramMessaging {
    /** Whether the Telegram integration is switched on by the feature flags of this build. */
    fun isAvailable(): Boolean

    /**
     * Sends a short test message using the values currently typed in the settings, even before they are saved.
     */
    suspend fun sendTest(botToken: String, chatId: String): TelegramSendResult

    /**
     * Forwards [alert] using the saved settings. Does nothing when the integration is off or incomplete.
     */
    suspend fun forward(alert: TelegramAlert): TelegramSendResult

    /**
     * Reads the replies sent to forwarded messages since the last call.
     */
    suspend fun pollReplies(): List<TelegramPendingReply>
}
