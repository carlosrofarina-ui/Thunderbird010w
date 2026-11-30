package net.thunderbird.feature.ai

import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Finds a meeting or appointment with a date and a start time in the text of a message, without any UI, for the
 * automatic calendar.
 *
 * The message text leaves the device. Only call this for accounts where the user agreed to it; the implementation
 * checks that again and never sends anything without consent.
 */
interface AiMeetingExtractor {
    suspend fun extract(accountId: String, subject: String?, text: String, today: LocalDate): AiMeetingResult
}

/**
 * @param start Date and time the meeting starts, as the message says, in the local time of the device.
 * @param durationMinutes The length given in the message, or 60 when it does not say.
 * @param location Place or link of the call, `null` when the message has none.
 * @param confidence Between 0 and 1, as reported by the AI provider.
 */
data class AiMeeting(
    val title: String,
    val start: LocalDateTime,
    val durationMinutes: Int,
    val location: String?,
    val confidence: Double,
)

sealed interface AiMeetingResult {
    data class Found(val meeting: AiMeeting) : AiMeetingResult

    /** No meeting with a date and a time, an answer that could not be understood, or a confidence that is too low. */
    data object NotAMeeting : AiMeetingResult

    /** The user hasn't yet agreed to send messages of this account to the AI provider. */
    data object NoConsent : AiMeetingResult

    /** The assistant or the automatic calendar is disabled, or the settings are incomplete. */
    data object NotConfigured : AiMeetingResult

    data class Failed(val error: AiError) : AiMeetingResult
}
