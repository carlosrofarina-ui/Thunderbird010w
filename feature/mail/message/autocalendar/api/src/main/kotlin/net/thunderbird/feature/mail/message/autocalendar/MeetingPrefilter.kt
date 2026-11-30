package net.thunderbird.feature.mail.message.autocalendar

/**
 * What the meeting pre-filter looks at: the header data and the preview that the message list already has, plus
 * whether the message has attachments (a calendar invitation travels as a `text/calendar` part or an `.ics` file).
 */
data class MeetingPrefilterInput(
    val senderName: String,
    val senderEmail: String,
    val subject: String,
    val preview: String,
    val hasAttachments: Boolean = false,
)

enum class MeetingPrefilterReason {
    /** The sender is on the ignored list. */
    IgnoredSender,

    /** The message has attachments and the text talks about an invitation or a meeting: probably an `.ics`. */
    CalendarAttachment,

    /** The sender is on the allowed list and the text has meeting words and a date or a time. */
    AllowedSender,

    /** The keywords and the date or time signals reach the score threshold. */
    Keywords,

    /** Not enough signals; the message is not worth a look. */
    NotAMeeting,
    ;

    /** Pending records share the reason type of the bills. */
    fun toPendingReason(): BillPrefilterReason = when (this) {
        AllowedSender -> BillPrefilterReason.AllowedSender
        else -> BillPrefilterReason.Keywords
    }
}

data class MeetingPrefilterResult(
    val isCandidate: Boolean,
    val reason: MeetingPrefilterReason,
    val score: Int,
)

/**
 * Cheap local check that decides whether a message may announce a meeting or an appointment, in Portuguese and
 * English. Text is compared without accents and case, and keywords only match as whole words.
 *
 * A message passes when it has attachments and an invitation word (the `.ics` is read later, without AI), or when
 * its keywords plus the date and time signals reach [KEYWORD_THRESHOLD] and it has at least one date or time signal.
 * "Meeting" alone, with no date or time, does not pass.
 *
 * @param allowedSenders Addresses or domains, already lowercase (see [AutoCalendarSettings.sanitized]).
 * @param ignoredSenders Same format; wins over everything else.
 */
class MeetingPrefilter(
    private val allowedSenders: Set<String> = emptySet(),
    private val ignoredSenders: Set<String> = emptySet(),
) {

    fun evaluate(input: MeetingPrefilterInput): MeetingPrefilterResult {
        val email = input.senderEmail.trim().lowercase()
        return if (BillPrefilter.matchesSender(email, ignoredSenders)) {
            MeetingPrefilterResult(false, MeetingPrefilterReason.IgnoredSender, 0)
        } else {
            evaluateText(input, allowed = BillPrefilter.matchesSender(email, allowedSenders))
        }
    }

    private fun evaluateText(input: MeetingPrefilterInput, allowed: Boolean): MeetingPrefilterResult {
        val text = BillPrefilter.normalize("${input.subject} ${input.preview}")
        val hasTime = TIME.containsMatchIn(text)
        val hasDate = DATE.containsMatchIn(text)
        val hasWhen = hasTime || hasDate
        val keywords = KEYWORDS.filter { (pattern, _) -> pattern.containsMatchIn(text) }.sumOf { (_, weight) -> weight }
        val score = keywords + (if (hasTime) 1 else 0) + (if (hasDate) 1 else 0)
        return when {
            input.hasAttachments && INVITATION_WORD.containsMatchIn(text) ->
                MeetingPrefilterResult(true, MeetingPrefilterReason.CalendarAttachment, score)

            allowed && hasWhen && score >= ALLOWED_SENDER_THRESHOLD ->
                MeetingPrefilterResult(true, MeetingPrefilterReason.AllowedSender, score)

            hasWhen && score >= KEYWORD_THRESHOLD ->
                MeetingPrefilterResult(true, MeetingPrefilterReason.Keywords, score)

            else -> MeetingPrefilterResult(false, MeetingPrefilterReason.NotAMeeting, score)
        }
    }

    companion object {
        const val KEYWORD_THRESHOLD = 4
        const val ALLOWED_SENDER_THRESHOLD = 3

        private const val STRONG = 3
        private const val MEDIUM = 2
        private const val WEAK = 1

        private fun word(term: String) = Regex("(?<![a-z0-9])${Regex.escape(term)}s?(?![a-z0-9])")

        private val INVITATION_WORD = Regex(
            "(?<![a-z0-9])(convite|invitation|invite|reuniao|meeting|calendar|calendario|agenda|ics|evento|event|" +
                "compromisso|appointment)s?(?![a-z0-9])",
        )

        /** "15h", "15h30", "9:30", "3pm", "3 pm". */
        private val TIME = Regex(
            "(?<![0-9:])([01]?[0-9]|2[0-3])h([0-5][0-9])?(?![a-z0-9])|" +
                "(?<![0-9:])([01]?[0-9]|2[0-3]):[0-5][0-9](?![0-9])|" +
                "(?<![0-9])(1[0-2]|0?[1-9]) ?(am|pm)(?![a-z])",
        )

        /** "10/12", "2026-12-10", "hoje", "amanha", a weekday or a month name. */
        private val DATE = Regex(
            "(?<![0-9])[0-9]{1,2}/[0-9]{1,2}(?![0-9])|(?<![0-9])[0-9]{4}-[0-9]{2}-[0-9]{2}(?![0-9])|" +
                "(?<![a-z0-9])(hoje|amanha|today|tomorrow|segunda|terca|quarta|quinta|sexta|sabado|domingo|" +
                "monday|tuesday|wednesday|thursday|friday|saturday|sunday|janeiro|fevereiro|marco|abril|maio|" +
                "junho|julho|agosto|setembro|outubro|novembro|dezembro|january|february|march|april|june|july|" +
                "august|september|october|november|december)(?![a-z0-9])",
        )

        /** Normalized terms (no accents, lowercase) with their weights. */
        private val KEYWORDS: List<Pair<Regex, Int>> = listOf(
            "convite para" to STRONG,
            "convite de reuniao" to STRONG,
            "convite atualizado" to STRONG,
            "convite:" to STRONG,
            "invitation:" to STRONG,
            "invitation to" to STRONG,
            "updated invitation" to STRONG,
            "meeting invitation" to STRONG,
            "reuniao do teams" to STRONG,
            "microsoft teams" to STRONG,
            "teams.microsoft.com" to STRONG,
            "meet.google.com" to STRONG,
            "google meet" to STRONG,
            "zoom.us" to STRONG,
            "join the meeting" to STRONG,
            "participe da reuniao" to STRONG,
            "entrar na reuniao" to STRONG,
            "videochamada" to STRONG,
            "video call" to STRONG,
            "videoconferencia" to STRONG,
            "reuniao" to MEDIUM,
            "meeting" to MEDIUM,
            "convite" to MEDIUM,
            "invitation" to MEDIUM,
            "call" to MEDIUM,
            "agendado" to MEDIUM,
            "agendada" to MEDIUM,
            "scheduled" to MEDIUM,
            "compromisso" to MEDIUM,
            "appointment" to MEDIUM,
            "entrevista" to MEDIUM,
            "interview" to MEDIUM,
            "webinar" to MEDIUM,
            "teams" to MEDIUM,
            "zoom" to MEDIUM,
            "agenda" to WEAK,
            "calendar" to WEAK,
            "evento" to WEAK,
            "event" to WEAK,
        ).map { (term, weight) -> word(term) to weight }
    }
}
