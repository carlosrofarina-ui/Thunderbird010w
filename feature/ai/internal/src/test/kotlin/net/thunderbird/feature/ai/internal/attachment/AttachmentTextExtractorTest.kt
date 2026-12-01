package net.thunderbird.feature.ai.internal.attachment

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isTrue
import kotlinx.coroutines.test.runTest
import org.junit.Test

class AttachmentTextExtractorTest {

    @Test
    fun `should read a pdf with the page limit`() = runTest {
        val reader = FakePdfTextReader(result = ExtractedAttachmentText("Relatório", false, 2))
        val testSubject = DefaultAttachmentTextExtractor(pdfTextReader = reader)

        val result = testSubject.extract("relatorio.pdf", "application/pdf", byteArrayOf(1, 2, 3))

        assertThat(result).isEqualTo(ExtractionResult.Success(ExtractedAttachmentText("Relatório", false, 2)))
        assertThat(reader.maxPages).isEqualTo(30)
    }

    @Test
    fun `should truncate text that is too long`() = runTest {
        val reader = FakePdfTextReader(ExtractedAttachmentText("x".repeat(50), false, 1))
        val testSubject = DefaultAttachmentTextExtractor(pdfTextReader = reader, maxChars = 10)

        val result = testSubject.extract("relatorio.pdf", null, byteArrayOf(1))

        val content = (result as ExtractionResult.Success).content
        assertThat(content.text).isEqualTo("x".repeat(10))
        assertThat(content.isTruncated).isTrue()
    }

    @Test
    fun `should reject an attachment above the size limit`() = runTest {
        val reader = FakePdfTextReader(ExtractedAttachmentText("texto", false, 1))
        val testSubject = DefaultAttachmentTextExtractor(pdfTextReader = reader, maxBytes = 4L)

        assertThat(testSubject.extract("a.pdf", null, byteArrayOf(1, 2, 3, 4, 5)))
            .isEqualTo(ExtractionResult.TooLarge)
    }

    @Test
    fun `should reject an unsupported type`() = runTest {
        val testSubject = DefaultAttachmentTextExtractor(pdfTextReader = FakePdfTextReader())

        assertThat(testSubject.extract("foto.jpg", "image/jpeg", byteArrayOf(1)))
            .isEqualTo(ExtractionResult.Unsupported)
    }

    @Test
    fun `should turn a reader failure into a failed result`() = runTest {
        val testSubject = DefaultAttachmentTextExtractor(
            pdfTextReader = FakePdfTextReader(error = IllegalStateException("boom")),
        )

        assertThat(testSubject.extract("a.pdf", null, byteArrayOf(1))).isEqualTo(ExtractionResult.Failed)
    }

    @Test
    fun `should read a text file as UTF-8`() = runTest {
        val testSubject = DefaultAttachmentTextExtractor(pdfTextReader = FakePdfTextReader())

        val result = testSubject.extract("nota.txt", "text/plain", "Ação".toByteArray(Charsets.UTF_8))

        assertThat((result as ExtractionResult.Success).content.text).isEqualTo("Ação")
    }

    @Test
    fun `should read a text file in Windows-1252`() = runTest {
        val testSubject = DefaultAttachmentTextExtractor(pdfTextReader = FakePdfTextReader())

        val result = testSubject.extract("nota.txt", null, byteArrayOf(0xE7.toByte()))

        assertThat((result as ExtractionResult.Success).content.text).isEqualTo("ç")
    }

    @Test
    fun `should report blank text as empty`() = runTest {
        val testSubject = DefaultAttachmentTextExtractor(pdfTextReader = FakePdfTextReader())

        assertThat(testSubject.extract("nota.txt", null, "   ".toByteArray()))
            .isEqualTo(ExtractionResult.Empty)
    }

    private class FakePdfTextReader(
        private val result: ExtractedAttachmentText = ExtractedAttachmentText("texto", false, 1),
        private val error: RuntimeException? = null,
    ) : PdfTextReader {
        var maxPages: Int? = null

        override fun extract(bytes: ByteArray, maxPages: Int): ExtractedAttachmentText {
            this.maxPages = maxPages
            if (error != null) throw error
            return result
        }
    }
}
