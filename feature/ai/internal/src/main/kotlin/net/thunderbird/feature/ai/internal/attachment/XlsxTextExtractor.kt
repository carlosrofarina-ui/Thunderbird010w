package net.thunderbird.feature.ai.internal.attachment

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Reads the first sheet of a simple `.xlsx` file. XLSX is a ZIP of XML files, so no spreadsheet library is needed:
 * shared strings, inline strings and plain cell values are joined with tabs, one line per row.
 */
internal object XlsxTextExtractor {
    private const val MAX_UNCOMPRESSED_BYTES = 8 * 1024 * 1024
    private const val MAX_ROWS = 500
    private const val SHEET_ENTRY = "xl/worksheets/sheet1.xml"
    private const val SHARED_STRINGS_ENTRY = "xl/sharedStrings.xml"
    private const val BUFFER_SIZE = 8 * 1024
    private const val CELL_SEPARATOR = "\t"
    private const val ROW_SEPARATOR = "\n"

    private val wantedEntries = setOf(SHEET_ENTRY, SHARED_STRINGS_ENTRY)
    private val rowPattern = Regex("<row\\b[^>]*>(.*?)</row>", RegexOption.DOT_MATCHES_ALL)
    private val cellPattern = Regex("<c\\b([^>]*)>(.*?)</c>", RegexOption.DOT_MATCHES_ALL)
    private val valuePattern = Regex("<v\\b[^>]*>(.*?)</v>", RegexOption.DOT_MATCHES_ALL)
    private val textPattern = Regex("<t\\b[^>]*>(.*?)</t>", RegexOption.DOT_MATCHES_ALL)
    private val sharedStringPattern = Regex("<si\\b[^>]*>(.*?)</si>", RegexOption.DOT_MATCHES_ALL)
    private val typePattern = Regex("""\bt\s*=\s*"([^"]*)"""")

    @Suppress("ReturnCount")
    fun extract(bytes: ByteArray): String? {
        val entries = readEntries(bytes) ?: return null
        val sheet = entries[SHEET_ENTRY] ?: return null
        val sharedStrings = parseSharedStrings(entries[SHARED_STRINGS_ENTRY].orEmpty())

        val rows = rowPattern.findAll(sheet)
            .take(MAX_ROWS)
            .map { row -> cells(row.groupValues[1], sharedStrings).joinToString(CELL_SEPARATOR) }
            .filter { it.isNotBlank() }
            .toList()

        return rows.takeIf { it.isNotEmpty() }?.joinToString(ROW_SEPARATOR)
    }

    private fun cells(row: String, sharedStrings: List<String>): List<String> {
        return cellPattern.findAll(row).map { cell ->
            val attributes = cell.groupValues[1]
            val body = cell.groupValues[2]
            when (typePattern.find(attributes)?.groupValues?.get(1)?.lowercase()) {
                "s" -> value(body)?.toIntOrNull()?.let(sharedStrings::getOrNull).orEmpty()

                "inlinestr" -> textPattern.findAll(body).joinToString("") {
                    unescape(it.groupValues[1])
                }

                else -> value(body)?.let(::unescape).orEmpty()
            }
        }.toList()
    }

    private fun value(body: String): String? = valuePattern.find(body)?.groupValues?.get(1)?.trim()

    private fun parseSharedStrings(xml: String): List<String> {
        return sharedStringPattern.findAll(xml).map { match ->
            textPattern.findAll(match.groupValues[1]).joinToString("") {
                unescape(it.groupValues[1])
            }
        }.toList()
    }

    @Suppress("ReturnCount")
    private fun readEntries(bytes: ByteArray): Map<String, String>? {
        val entries = mutableMapOf<String, String>()
        var totalBytes = 0

        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name in wantedEntries) {
                        val data = readAtMost(zip, MAX_UNCOMPRESSED_BYTES - totalBytes) ?: return null
                        totalBytes += data.size
                        entries[entry.name] = String(data, Charsets.UTF_8)
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        } catch (_: IOException) {
            return null
        }

        return entries
    }

    @Suppress("ReturnCount")
    private fun readAtMost(input: InputStream, limit: Int): ByteArray? {
        if (limit <= 0) return null

        val output = ByteArrayOutputStream()
        val buffer = ByteArray(BUFFER_SIZE)
        var read = input.read(buffer)
        while (read >= 0) {
            output.write(buffer, 0, read)
            if (output.size() > limit) return null
            read = input.read(buffer)
        }
        return output.toByteArray()
    }

    private fun unescape(value: String): String = value
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&amp;", "&")
}
