package net.thunderbird.feature.diagnostics.internal

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.doesNotContain
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import java.io.File
import net.thunderbird.feature.diagnostics.DiagnosticsErrorKind
import net.thunderbird.feature.diagnostics.internal.storage.DiagnosticsEntry
import net.thunderbird.feature.diagnostics.internal.storage.DiagnosticsStorage
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DefaultDiagnosticsRepositoryTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val storage = FakeDiagnosticsStorage()
    private var now = 1_000L
    private lateinit var testSubject: DefaultDiagnosticsRepository

    @Before
    fun setUp() {
        testSubject = DefaultDiagnosticsRepository(
            storage = storage,
            exportDirectory = temporaryFolder.root.resolve("export"),
            appVersion = "1.2.3",
            clock = { now },
        )
    }

    @Test
    fun `record should sanitize the message and the stack trace`() {
        testSubject.record(
            IllegalStateException("failed for carlos@example.com with sk-or-v1-abcdefghijklmnop"),
            DiagnosticsErrorKind.Error,
        )

        val entry = storage.entries.single()
        assertThat(entry.kind).isEqualTo(DiagnosticsErrorKind.Error)
        assertThat(entry.message).doesNotContain("carlos@example.com")
        assertThat(entry.message).contains("[email]")
        assertThat(entry.stackTrace).doesNotContain("carlos@example.com")
        assertThat(entry.stackTrace).doesNotContain("sk-or-v1-abcdefghijklmnop")
    }

    @Test
    fun `recent should return the newest entries first and respect the limit`() {
        testSubject.record(IllegalStateException("first"), DiagnosticsErrorKind.Crash)
        now = 2_000L
        testSubject.record(IllegalStateException("second"), DiagnosticsErrorKind.Crash)
        now = 3_000L
        testSubject.record(IllegalStateException("third"), DiagnosticsErrorKind.Crash)

        val result = testSubject.recent(limit = 2)

        assertThat(result.map { it.timestampMillis }).isEqualTo(listOf(3_000L, 2_000L))
        assertThat(result.size).isEqualTo(2)
    }

    @Test
    fun `clear should empty the storage`() {
        testSubject.record(IllegalStateException("boom"), DiagnosticsErrorKind.Crash)

        testSubject.clear()

        assertThat(storage.entries).isEqualTo(emptyList())
        assertThat(testSubject.recent(limit = 20)).isEqualTo(emptyList())
    }

    @Test
    fun `export should write a sanitized report`() {
        storage.entries += DiagnosticsEntry(
            timestampMillis = 1_000L,
            kind = DiagnosticsErrorKind.Crash,
            exceptionType = "java.lang.IllegalStateException",
            message = "failed for carlos@example.com",
            stackTrace = "token=super-secret",
        )

        val file = testSubject.export()

        val text = requireNotNull(file).readText()
        assertThat(text).contains("MandAI diagnostics report")
        assertThat(text).contains("App version: 1.2.3")
        assertThat(text).doesNotContain("carlos@example.com")
        assertThat(text).doesNotContain("super-secret")
    }

    @Test
    fun `export should return null when there is nothing to share`() {
        assertThat(testSubject.export()).isNull()
    }

    @Test
    fun `record should not throw when the storage fails`() {
        val failing = object : DiagnosticsStorage {
            override fun append(entry: DiagnosticsEntry) = throw IllegalStateException("disk full")

            override fun read(): List<DiagnosticsEntry> = emptyList()

            override fun clear() = Unit
        }
        val repository = DefaultDiagnosticsRepository(
            storage = failing,
            exportDirectory = temporaryFolder.root.resolve("export"),
            appVersion = "1.2.3",
        )

        repository.record(IllegalStateException("boom"), DiagnosticsErrorKind.Crash)

        assertThat(File(temporaryFolder.root, "export").exists()).isFalse()
    }
}
