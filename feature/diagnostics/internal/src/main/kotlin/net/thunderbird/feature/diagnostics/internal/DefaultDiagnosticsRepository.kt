package net.thunderbird.feature.diagnostics.internal

import java.io.File
import java.time.Instant
import net.thunderbird.feature.diagnostics.DiagnosticsErrorKind
import net.thunderbird.feature.diagnostics.internal.storage.DiagnosticsEntry
import net.thunderbird.feature.diagnostics.internal.storage.DiagnosticsStorage
import net.thunderbird.feature.diagnostics.internal.storage.SensitiveDataFilter

internal class DefaultDiagnosticsRepository(
    private val storage: DiagnosticsStorage,
    private val exportDirectory: File,
    private val appVersion: String,
    private val clock: () -> Long = System::currentTimeMillis,
) : DiagnosticsRepository {

    @Suppress("TooGenericExceptionCaught", "SwallowedException")
    override fun record(throwable: Throwable, kind: DiagnosticsErrorKind) {
        try {
            storage.append(
                DiagnosticsEntry(
                    timestampMillis = clock(),
                    kind = kind,
                    exceptionType = throwable::class.qualifiedName
                        ?: throwable::class.simpleName
                        ?: "Throwable",
                    message = SensitiveDataFilter.sanitize(throwable.message.orEmpty()).take(MAX_MESSAGE_LENGTH),
                    stackTrace = SensitiveDataFilter.sanitize(throwable.stackTraceToString())
                        .take(MAX_STACK_TRACE_LENGTH),
                ),
            )
        } catch (ignored: Throwable) {
            // This also runs from the uncaught exception handler; recording must never throw.
        }
    }

    override fun recent(limit: Int): List<DiagnosticsEntry> = storage.read()
        .sortedByDescending { it.timestampMillis }
        .take(limit.coerceAtLeast(0))

    override fun clear() {
        storage.clear()
    }

    override fun export(): File? {
        val entries = recent(EXPORT_ENTRY_LIMIT)
        if (entries.isEmpty()) return null

        exportDirectory.mkdirs()
        val file = File(exportDirectory, EXPORT_FILE_NAME)
        file.writeText(buildReport(entries), Charsets.UTF_8)
        return file
    }

    private fun buildReport(entries: List<DiagnosticsEntry>): String = buildString {
        appendLine("MandAI diagnostics report")
        appendLine("Generated: ${Instant.ofEpochMilli(clock())}")
        appendLine("App version: $appVersion")
        appendLine("Errors: ${entries.size}")
        entries.forEach { entry ->
            appendLine()
            appendLine("--- ${Instant.ofEpochMilli(entry.timestampMillis)} | ${entry.kind} | ${entry.exceptionType}")
            appendLine(SensitiveDataFilter.sanitize(entry.message))
            appendLine(SensitiveDataFilter.sanitize(entry.stackTrace))
        }
    }

    private companion object {
        const val MAX_MESSAGE_LENGTH = 500
        const val MAX_STACK_TRACE_LENGTH = 6_000
        const val EXPORT_ENTRY_LIMIT = 100
        const val EXPORT_FILE_NAME = "mandai-diagnostics.txt"
    }
}
