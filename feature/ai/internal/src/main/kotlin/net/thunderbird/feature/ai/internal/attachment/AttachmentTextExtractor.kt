package net.thunderbird.feature.ai.internal.attachment

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.thunderbird.feature.ai.attachment.attachmentExtension
import net.thunderbird.feature.ai.attachment.isSummarizableAttachment

internal const val ATTACHMENT_MAX_BYTES = 24L * 1024 * 1024
internal const val ATTACHMENT_MAX_CHARS = 12_000
internal const val ATTACHMENT_MAX_PAGES = 30

private const val PDF_EXTENSION = "pdf"
private const val XLSX_EXTENSION = "xlsx"
private const val PDF_MIME_TYPE = "application/pdf"
private const val XLSX_MIME_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

internal data class ExtractedAttachmentText(
    val text: String,
    val isTruncated: Boolean,
    val pageCount: Int? = null,
)

internal sealed interface ExtractionResult {
    data class Success(val content: ExtractedAttachmentText) : ExtractionResult
    data object Unsupported : ExtractionResult
    data object TooLarge : ExtractionResult
    data object Empty : ExtractionResult
    data object Failed : ExtractionResult
}

internal interface AttachmentTextExtractor {
    suspend fun extract(displayName: String?, mimeType: String?, bytes: ByteArray): ExtractionResult
}

internal interface PdfTextReader {
    fun extract(bytes: ByteArray, maxPages: Int): ExtractedAttachmentText
}

/**
 * Turns the bytes of a supported attachment into plain text, on the device. The file itself never leaves the app;
 * only the text returned here is sent to the AI provider, already truncated by [maxChars].
 */
internal class DefaultAttachmentTextExtractor(
    private val pdfTextReader: PdfTextReader,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val maxBytes: Long = ATTACHMENT_MAX_BYTES,
    private val maxChars: Int = ATTACHMENT_MAX_CHARS,
    private val maxPages: Int = ATTACHMENT_MAX_PAGES,
    private val xlsxTextExtractor: (ByteArray) -> String? = XlsxTextExtractor::extract,
) : AttachmentTextExtractor {

    @Suppress("ReturnCount")
    override suspend fun extract(
        displayName: String?,
        mimeType: String?,
        bytes: ByteArray,
    ): ExtractionResult = withContext(ioDispatcher) {
        if (bytes.size > maxBytes) return@withContext ExtractionResult.TooLarge
        if (!isSummarizableAttachment(displayName, mimeType)) return@withContext ExtractionResult.Unsupported

        val extracted = runCatching { extractText(displayName, mimeType, bytes) }
            .getOrElse { return@withContext ExtractionResult.Failed }
            ?: return@withContext ExtractionResult.Failed

        val text = extracted.text.trim()
        if (text.isEmpty()) return@withContext ExtractionResult.Empty

        val isTruncated = extracted.isTruncated || text.length > maxChars
        ExtractionResult.Success(
            extracted.copy(
                text = if (text.length > maxChars) text.take(maxChars) else text,
                isTruncated = isTruncated,
            ),
        )
    }

    @Suppress("ReturnCount")
    private fun extractText(displayName: String?, mimeType: String?, bytes: ByteArray): ExtractedAttachmentText? {
        val extension = attachmentExtension(displayName)
        val normalizedMimeType = mimeType?.substringBefore(';')?.trim()?.lowercase()

        return when {
            extension == PDF_EXTENSION || normalizedMimeType == PDF_MIME_TYPE ->
                pdfTextReader.extract(bytes, maxPages)

            extension == XLSX_EXTENSION || normalizedMimeType == XLSX_MIME_TYPE ->
                xlsxTextExtractor(bytes)?.let { ExtractedAttachmentText(text = it, isTruncated = false) }

            else -> ExtractedAttachmentText(text = TextDecoding.decode(bytes), isTruncated = false)
        }
    }
}
