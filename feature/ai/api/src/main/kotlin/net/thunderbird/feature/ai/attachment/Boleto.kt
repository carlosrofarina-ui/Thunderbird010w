package net.thunderbird.feature.ai.attachment

import java.time.LocalDate

/** The kind of payment code found in an attachment. */
enum class BoletoKind {
    /** A bank slip ("boleto bancário"), with a 47 digit line or a 44 digit barcode. */
    BankSlip,

    /** A tax/utility bill ("conta de arrecadação"), with a 48 digit line. */
    TaxBill,

    /** The 44 digit access key of an electronic invoice ("nota fiscal eletrônica"). */
    InvoiceKey,
}

/**
 * A payment code that passed the check digit validation.
 *
 * @param linhaDigitavel The 47/48 digit line as typed, or `null` when only the barcode was found.
 * @param barcode The 44 digit barcode (for a bank slip or tax bill) or the access key (for an invoice).
 * @param amountCents The amount in cents when the code carries it.
 * @param dueDate The due date when the code carries it.
 */
data class BoletoCode(
    val kind: BoletoKind,
    val linhaDigitavel: String?,
    val barcode: String,
    val amountCents: Long?,
    val dueDate: LocalDate?,
)

/**
 * The bill or invoice information read from the text of an attachment.
 *
 * @param linhaDigitavel The validated payment line, or `null` for an invoice access key.
 * @param barcode The validated barcode or invoice access key.
 */
data class BoletoInfo(
    val kind: BoletoKind,
    val beneficiary: String?,
    val amountCents: Long?,
    val dueDate: LocalDate?,
    val linhaDigitavel: String?,
    val barcode: String?,
)
