package net.thunderbird.feature.diagnostics.internal.storage

import assertk.assertThat
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotEmpty
import assertk.assertions.isTrue
import java.io.File
import net.thunderbird.feature.diagnostics.DiagnosticsErrorKind
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileDiagnosticsStorageTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var directory: File

    @Before
    fun setUp() {
        directory = temporaryFolder.newFolder("diagnostics")
    }

    @Test
    fun `append should keep the entry for a later read`() {
        val testSubject = FileDiagnosticsStorage(directory)
        val entry = entry(timestamp = 10, message = "boom")

        testSubject.append(entry)

        assertThat(testSubject.read()).isEqualTo(listOf(entry))
    }

    @Test
    fun `read should ignore corrupt lines`() {
        val testSubject = FileDiagnosticsStorage(directory)
        testSubject.append(entry(timestamp = 10, message = "boom"))
        File(directory, "diagnostics.log").appendText("this is not json\n")

        assertThat(testSubject.read()).isEqualTo(listOf(entry(timestamp = 10, message = "boom")))
    }

    @Test
    fun `append should rotate the log and keep only the newest entries`() {
        val testSubject = FileDiagnosticsStorage(directory, maxFileBytes = 400, maxRotatedFiles = 2)

        for (index in 1..12) {
            testSubject.append(entry(timestamp = index.toLong(), message = "message ".repeat(20)))
        }

        val files = directory.listFiles().orEmpty()
        val entries = testSubject.read()

        assertThat(files.size).isEqualTo(3)
        assertThat(entries).isNotEmpty()
        assertThat(entries.last().timestampMillis).isEqualTo(12)
        assertThat(entries.any { it.timestampMillis == 1L }).isFalse()
    }

    @Test
    fun `clear should delete every log file`() {
        val testSubject = FileDiagnosticsStorage(directory, maxFileBytes = 1, maxRotatedFiles = 2)
        repeat(3) { index ->
            testSubject.append(entry(timestamp = index.toLong(), message = "boom"))
        }

        testSubject.clear()

        assertThat(testSubject.read()).isEmpty()
        assertThat(directory.listFiles().orEmpty().isEmpty()).isTrue()
    }

    private fun entry(timestamp: Long, message: String) = DiagnosticsEntry(
        timestampMillis = timestamp,
        kind = DiagnosticsErrorKind.Crash,
        exceptionType = "java.lang.IllegalStateException",
        message = message,
        stackTrace = "stack ".repeat(20),
    )
}
