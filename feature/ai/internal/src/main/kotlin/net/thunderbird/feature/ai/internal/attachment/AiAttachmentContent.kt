package net.thunderbird.feature.ai.internal.attachment

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import net.thunderbird.components.ui.bolt.atom.CircularProgressIndicator
import net.thunderbird.components.ui.bolt.atom.button.ButtonFilled
import net.thunderbird.components.ui.bolt.atom.button.ButtonIcon
import net.thunderbird.components.ui.bolt.atom.button.ButtonIconDefaults
import net.thunderbird.components.ui.bolt.atom.button.ButtonOutlined
import net.thunderbird.components.ui.bolt.atom.icon.Icons
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextBodySmall
import net.thunderbird.components.ui.bolt.atom.text.TextTitleSmall
import net.thunderbird.components.ui.bolt.organism.AlertDialog
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.feature.ai.attachment.BoletoInfo
import net.thunderbird.feature.ai.internal.R
import net.thunderbird.feature.ai.internal.attachment.AiAttachmentContract.Event
import net.thunderbird.feature.ai.internal.attachment.AiAttachmentContract.Phase
import net.thunderbird.feature.ai.internal.attachment.AiAttachmentContract.State
import net.thunderbird.feature.ai.internal.attachment.AiAttachmentContract.Warning
import net.thunderbird.feature.ai.internal.ui.AiCardError
import net.thunderbird.feature.ai.internal.ui.AiOnCard
import net.thunderbird.feature.ai.internal.ui.AiOnCardVariant
import net.thunderbird.feature.ai.internal.ui.AiSparkleIcon
import net.thunderbird.feature.ai.internal.ui.aiErrorMessage
import net.thunderbird.feature.ai.internal.ui.aiSurface

private val DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy")

/**
 * The "smart attachment" card: the extracted text summary, the bill/invoice fields and the copy/calendar actions.
 * It is a pure function of [State] so the screen logic stays testable without Koin or network.
 */
@Suppress("LongMethod")
@Composable
internal fun AiAttachmentContent(
    state: State,
    fileName: String,
    onEvent: (Event) -> Unit,
    onClose: () -> Unit,
    onCopyCode: (String) -> Unit,
    onAddToCalendar: (BoletoInfo) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasNothingToShow = state.phase == Phase.Idle &&
        state.boleto == null &&
        state.warning == null &&
        state.summary.isEmpty()
    if (hasNothingToShow) return

    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
        modifier = modifier
            .padding(horizontal = BoltTheme.spacings.double, vertical = BoltTheme.spacings.half)
            .aiSurface()
            .padding(BoltTheme.spacings.double),
    ) {
        AttachmentHeader(
            fileName = fileName,
            onClose = {
                onEvent(Event.OnClose)
                onClose()
            },
        )

        when (state.phase) {
            Phase.Extracting -> ProgressLine(text = stringResource(R.string.ai_internal_attachment_extracting))
            Phase.Running -> ProgressLine(text = stringResource(R.string.ai_internal_attachment_summarizing))
            else -> Unit
        }

        if (state.summary.isNotEmpty()) {
            TextBodyMedium(
                text = state.summary,
                color = AiOnCard,
                modifier = Modifier.testTag(AiAttachmentTestTags.SUMMARY),
            )
        }

        if (state.isTextTruncated) {
            TextBodySmall(
                text = stringResource(R.string.ai_internal_attachment_truncated),
                color = AiOnCardVariant,
            )
        }

        state.boleto?.let { boleto ->
            BoletoSection(
                boleto = boleto,
                onCopyCode = onCopyCode,
                onAddToCalendar = onAddToCalendar,
            )
        }

        state.warning?.let { warning ->
            TextBodyMedium(
                text = warningText(warning),
                color = AiCardError,
                modifier = Modifier.testTag(AiAttachmentTestTags.WARNING),
            )
        }

        if (state.phase is Phase.Failed) {
            TextBodyMedium(
                text = aiErrorMessage(state.phase.error) + state.errorDetail?.let { " ($it)" }.orEmpty(),
                color = AiCardError,
                modifier = Modifier.testTag(AiAttachmentTestTags.ERROR),
            )
            ButtonOutlined(
                text = stringResource(R.string.ai_internal_attachment_retry),
                onClick = { onEvent(Event.OnRetry) },
            )
        }
    }

    if (state.isConsentDialogVisible) {
        AlertDialog(
            title = stringResource(R.string.ai_internal_consent_title),
            text = stringResource(R.string.ai_internal_consent_text),
            confirmText = stringResource(R.string.ai_internal_consent_accept),
            onConfirmClick = { onEvent(Event.OnConsentAccept) },
            onDismissRequest = { onEvent(Event.OnConsentDecline) },
            dismissText = stringResource(R.string.ai_internal_consent_decline),
            onDismissClick = { onEvent(Event.OnConsentDecline) },
        )
    }
}

@Composable
private fun AttachmentHeader(fileName: String, onClose: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        modifier = Modifier.fillMaxWidth(),
    ) {
        AiSparkleIcon(modifier = Modifier.size(20.dp))
        Column(modifier = Modifier.weight(1f)) {
            TextTitleSmall(
                text = stringResource(R.string.ai_internal_attachment_title),
                color = AiOnCard,
            )
            TextBodySmall(
                text = fileName,
                color = AiOnCardVariant,
            )
        }
        ButtonIcon(
            onClick = onClose,
            imageVector = Icons.Outlined.Close,
            contentDescription = stringResource(R.string.ai_internal_attachment_close),
            colors = ButtonIconDefaults.buttonIconColors(contentColor = AiOnCardVariant),
            modifier = Modifier.testTag(AiAttachmentTestTags.CLOSE),
        )
    }
}

@Composable
private fun ProgressLine(text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
    ) {
        CircularProgressIndicator(modifier = Modifier.size(BoltTheme.spacings.triple))
        TextBodyMedium(text = text, color = AiOnCardVariant)
    }
}

@Composable
private fun BoletoSection(
    boleto: BoletoInfo,
    onCopyCode: (String) -> Unit,
    onAddToCalendar: (BoletoInfo) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half)) {
        TextTitleSmall(
            text = stringResource(R.string.ai_internal_attachment_boleto_title),
            color = AiOnCard,
        )
        boleto.beneficiary?.let {
            TextBodyMedium(
                text = stringResource(R.string.ai_internal_attachment_beneficiary, it),
                color = AiOnCard,
                modifier = Modifier.testTag(AiAttachmentTestTags.BENEFICIARY),
            )
        }
        boleto.amountCents?.let {
            TextBodyMedium(
                text = stringResource(R.string.ai_internal_attachment_amount, formatBoletoAmount(it)),
                color = AiOnCard,
                modifier = Modifier.testTag(AiAttachmentTestTags.AMOUNT),
            )
        }
        boleto.dueDate?.let {
            TextBodyMedium(
                text = stringResource(R.string.ai_internal_attachment_due_date, formatBoletoDate(it)),
                color = AiOnCard,
                modifier = Modifier.testTag(AiAttachmentTestTags.DUE_DATE),
            )
        }

        val code = boleto.linhaDigitavel ?: boleto.barcode
        if (code != null) {
            TextBodySmall(
                text = stringResource(R.string.ai_internal_attachment_code, code),
                color = AiOnCardVariant,
                modifier = Modifier.testTag(AiAttachmentTestTags.CODE),
            )
            ButtonOutlined(
                text = stringResource(R.string.ai_internal_attachment_copy),
                onClick = { onCopyCode(code) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(AiAttachmentTestTags.COPY),
            )
            if (boleto.dueDate != null) {
                ButtonFilled(
                    text = stringResource(R.string.ai_internal_attachment_add_calendar),
                    onClick = { onAddToCalendar(boleto) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(AiAttachmentTestTags.ADD_CALENDAR),
                )
            }
        }
    }
}

@Composable
private fun warningText(warning: Warning): String = stringResource(
    when (warning) {
        Warning.NotConfigured -> R.string.ai_internal_attachment_warning_not_configured
        Warning.MonthlyLimitReached -> R.string.ai_internal_attachment_warning_limit
        Warning.NoText -> R.string.ai_internal_attachment_warning_no_text
        Warning.Failed -> R.string.ai_internal_attachment_warning_failed
    },
)

internal fun formatBoletoAmount(cents: Long): String {
    val amount = cents / 100.0
    return NumberFormat.getCurrencyInstance(Locale.forLanguageTag("pt-BR")).format(amount)
}

internal fun formatBoletoDate(date: LocalDate): String = DATE_FORMAT.format(date)

internal object AiAttachmentTestTags {
    const val SUMMARY = "AiAttachmentSummary"
    const val WARNING = "AiAttachmentWarning"
    const val ERROR = "AiAttachmentError"
    const val BENEFICIARY = "AiAttachmentBeneficiary"
    const val AMOUNT = "AiAttachmentAmount"
    const val DUE_DATE = "AiAttachmentDueDate"
    const val CODE = "AiAttachmentCode"
    const val COPY = "AiAttachmentCopy"
    const val ADD_CALENDAR = "AiAttachmentAddCalendar"
    const val CLOSE = "AiAttachmentClose"
}
