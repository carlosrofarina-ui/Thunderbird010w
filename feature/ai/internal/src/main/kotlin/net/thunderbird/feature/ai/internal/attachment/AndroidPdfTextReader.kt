package net.thunderbird.feature.ai.internal.attachment

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayInputStream

/**
 * Extracts the text of a PDF with PDFBox-Android (Apache 2.0). `PdfRenderer` only draws pages, so it cannot be used
 * here. Only the first [maxPages] pages are read; the file itself stays on the device.
 */
internal class AndroidPdfTextReader(context: Context) : PdfTextReader {
    private val applicationContext = context.applicationContext

    @Volatile
    private var isInitialized = false

    override fun extract(bytes: ByteArray, maxPages: Int): ExtractedAttachmentText {
        initialize()
        PDDocument.load(ByteArrayInputStream(bytes)).use { document ->
            val pageCount = document.numberOfPages
            if (pageCount <= 0) return ExtractedAttachmentText(text = "", isTruncated = false, pageCount = 0)

            val stripper = PDFTextStripper().apply {
                startPage = 1
                endPage = minOf(pageCount, maxPages)
            }
            return ExtractedAttachmentText(
                text = stripper.getText(document),
                isTruncated = pageCount > maxPages,
                pageCount = pageCount,
            )
        }
    }

    private fun initialize() {
        if (isInitialized) return
        synchronized(this) {
            if (isInitialized) return
            PDFBoxResourceLoader.init(applicationContext)
            isInitialized = true
        }
    }
}
