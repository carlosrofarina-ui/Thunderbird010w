package net.thunderbird.feature.ai.internal.attachment

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Test

class XlsxTextExtractorTest {

    @Test
    fun `should read shared strings, inline strings and numbers`() {
        val text = requireNotNull(XlsxTextExtractor.extract(workbook()))

        assertThat(text).contains("Fornecedor")
        assertThat(text).contains("Nota Fiscal")
        assertThat(text).contains("1234.56")
    }

    @Test
    fun `should return null for an invalid zip`() {
        assertThat(XlsxTextExtractor.extract("not a zip".toByteArray())).isNull()
    }

    private fun workbook(): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("xl/sharedStrings.xml"))
            zip.write(
                """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <si><t>Fornecedor</t></si>
                    </sst>
                """.trimIndent().toByteArray(),
            )
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            zip.write(
                """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <worksheet>
                      <sheetData>
                        <row r="1">
                          <c r="A1" t="s"><v>0</v></c>
                          <c r="B1" t="inlineStr"><is><t>Nota Fiscal</t></is></c>
                        </row>
                        <row r="2">
                          <c r="A2"><v>1234.56</v></c>
                        </row>
                      </sheetData>
                    </worksheet>
                """.trimIndent().toByteArray(),
            )
            zip.closeEntry()
        }
        return output.toByteArray()
    }
}
