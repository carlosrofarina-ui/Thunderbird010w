package net.thunderbird.feature.ai.internal.attachment

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import net.thunderbird.core.ui.contract.mvi.observeWithoutEffect
import net.thunderbird.feature.ai.attachment.AiAttachmentSummary
import net.thunderbird.feature.ai.attachment.BoletoInfo
import net.thunderbird.feature.ai.internal.R
import net.thunderbird.feature.ai.internal.attachment.AiAttachmentContract.Event
import net.thunderbird.feature.ai.internal.calendar.openCalendarEvent
import org.koin.compose.viewmodel.koinViewModel

internal class DefaultAiAttachmentSummary : AiAttachmentSummary {
    @Composable
    override fun Content(
        accountId: String,
        messageKey: String,
        attachmentKey: String,
        fileName: String,
        mimeType: String?,
        contentProvider: suspend () -> ByteArray?,
        onClose: () -> Unit,
        modifier: Modifier,
    ) {
        val viewModel: AiAttachmentContract.ViewModel =
            koinViewModel<AiAttachmentViewModel>(key = attachmentKey)
        val (stateHolder, dispatch) = viewModel.observeWithoutEffect()
        val context = LocalContext.current

        LaunchedEffect(attachmentKey) {
            dispatch(Event.OnSummarizeClick(accountId, fileName, mimeType, contentProvider))
        }

        AiAttachmentContent(
            state = stateHolder.value,
            fileName = fileName,
            onEvent = { dispatch(it) },
            onClose = onClose,
            onCopyCode = { code -> copyCode(context, code) },
            onAddToCalendar = { boleto -> addToCalendar(context, boleto, fileName) },
            modifier = modifier,
        )
    }
}

@Suppress("MagicNumber")
private fun copyCode(context: Context, code: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(CLIP_LABEL, code))
    Toast.makeText(context, R.string.ai_internal_attachment_copied, Toast.LENGTH_SHORT).show()
}

@Suppress("MagicNumber")
private fun addToCalendar(context: Context, boleto: BoletoInfo, fileName: String) {
    val dueDate = boleto.dueDate ?: return
    val beneficiary = boleto.beneficiary ?: fileName
    val title = context.getString(R.string.ai_internal_attachment_calendar_title, beneficiary)
    val description = context.getString(
        R.string.ai_internal_attachment_calendar_description,
        boleto.amountCents?.let(::formatBoletoAmount).orEmpty(),
        boleto.linhaDigitavel ?: boleto.barcode.orEmpty(),
    )

    val isOpened = openCalendarEvent(
        context = context,
        title = title,
        start = dueDate.atTime(9, 0),
        end = dueDate.atTime(9, 30),
        isAllDay = false,
        description = description,
    )
    if (!isOpened) {
        Toast.makeText(context, R.string.ai_internal_attachment_no_calendar, Toast.LENGTH_SHORT).show()
    }
}

private const val CLIP_LABEL = "boleto"
