package net.thunderbird.feature.ai.attachment

import assertk.assertThat
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import org.junit.Test

class AttachmentTypesTest {

    @Test
    fun `should accept the supported extensions`() {
        assertThat(isSummarizableAttachment("relatorio.pdf", null)).isTrue()
        assertThat(isSummarizableAttachment("nota.txt", null)).isTrue()
        assertThat(isSummarizableAttachment("dados.csv", null)).isTrue()
        assertThat(isSummarizableAttachment("planilha.XLSX", null)).isTrue()
    }

    @Test
    fun `should accept the supported mime types`() {
        assertThat(isSummarizableAttachment(null, "application/pdf")).isTrue()
        assertThat(isSummarizableAttachment(null, "text/plain; charset=utf-8")).isTrue()
        assertThat(isSummarizableAttachment(null, "text/csv")).isTrue()
        assertThat(
            isSummarizableAttachment(
                null,
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            ),
        ).isTrue()
    }

    @Test
    fun `should reject every other type`() {
        assertThat(isSummarizableAttachment("foto.jpg", "image/jpeg")).isFalse()
        assertThat(isSummarizableAttachment("video.mp4", "video/mp4")).isFalse()
        assertThat(isSummarizableAttachment("arquivo.zip", "application/zip")).isFalse()
        assertThat(isSummarizableAttachment(null, null)).isFalse()
    }
}
