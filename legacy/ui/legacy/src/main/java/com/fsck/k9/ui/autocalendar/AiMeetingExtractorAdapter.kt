package com.fsck.k9.ui.autocalendar

import java.time.LocalDate
import net.thunderbird.feature.ai.AiMeetingExtractor
import net.thunderbird.feature.ai.AiMeetingResult
import net.thunderbird.feature.mail.message.autocalendar.BillMessage
import net.thunderbird.feature.mail.message.autocalendar.ExtractedMeeting
import net.thunderbird.feature.mail.message.autocalendar.MeetingExtraction
import net.thunderbird.feature.mail.message.autocalendar.MeetingExtractor

/** Connects the automatic calendar to the AI extraction of meetings, which checks the consent of the account itself. */
class AiMeetingExtractorAdapter(
    private val aiExtractor: AiMeetingExtractor,
) : MeetingExtractor {

    override suspend fun extract(accountUuid: String, message: BillMessage, today: LocalDate): MeetingExtraction =
        when (val result = aiExtractor.extract(accountUuid, message.subject, message.text, today)) {
            is AiMeetingResult.Found -> {
                val meeting = result.meeting
                MeetingExtraction.Found(
                    ExtractedMeeting(
                        title = meeting.title,
                        start = meeting.start,
                        durationMinutes = meeting.durationMinutes,
                        location = meeting.location,
                        confidence = meeting.confidence,
                    ),
                )
            }
            AiMeetingResult.NotAMeeting -> MeetingExtraction.NotAMeeting
            AiMeetingResult.NoConsent -> MeetingExtraction.NoConsent
            AiMeetingResult.NotConfigured -> MeetingExtraction.NotConfigured
            is AiMeetingResult.Failed -> MeetingExtraction.Failed
        }
}
