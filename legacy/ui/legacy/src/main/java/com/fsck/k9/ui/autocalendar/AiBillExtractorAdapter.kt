package com.fsck.k9.ui.autocalendar

import java.time.LocalDate
import net.thunderbird.feature.ai.AiBillExtractor
import net.thunderbird.feature.ai.AiBillResult
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCategory
import net.thunderbird.feature.mail.message.autocalendar.BillExtraction
import net.thunderbird.feature.mail.message.autocalendar.BillExtractor
import net.thunderbird.feature.mail.message.autocalendar.BillMessage
import net.thunderbird.feature.mail.message.autocalendar.ExtractedBill

/** Connects the automatic calendar to the AI extraction, which checks the consent of the account itself. */
class AiBillExtractorAdapter(
    private val aiExtractor: AiBillExtractor,
) : BillExtractor {

    override suspend fun extract(accountUuid: String, message: BillMessage, today: LocalDate): BillExtraction =
        when (val result = aiExtractor.extract(accountUuid, message.subject, message.text, today)) {
            is AiBillResult.Found -> {
                val bill = result.bill
                BillExtraction.Found(
                    ExtractedBill(
                        category = AutoCalendarCategory.BillsAndInvoices,
                        issuer = bill.issuer,
                        amountCents = bill.amountCents,
                        dueDate = bill.dueDate,
                        paymentCode = bill.paymentCode,
                        confidence = bill.confidence,
                    ),
                )
            }
            AiBillResult.NotABill -> BillExtraction.NotABill
            AiBillResult.NoConsent -> BillExtraction.NoConsent
            AiBillResult.NotConfigured -> BillExtraction.NotConfigured
            is AiBillResult.Failed -> BillExtraction.Failed
        }
}
