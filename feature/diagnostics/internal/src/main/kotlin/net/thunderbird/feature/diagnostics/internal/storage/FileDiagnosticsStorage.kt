package net.thunderbird.feature.diagnostics.internal.storage

import java.io.File
import kotlinx.serialization.json.Json

/**
 * Keeps a small rotating log with one JSON entry per line.
 *
 * The current file is `diagnostics.log`. When it grows past [maxFileBytes] it becomes `diagnostics.log.1`, the
 * previous `.1` becomes `.2` and so on, keeping at most [maxRotatedFiles] rotated files. Old entries are dropped,
 * which keeps the disk usage bounded without touching the message database.
 */
internal class FileDiagnosticsStorage(
    private val directory: File,
    private val maxFileBytes: Long = DEFAULT_MAX_FILE_BYTES,
    private val maxRotatedFiles: Int = DEFAULT_MAX_ROTATED_FILES,
    private val json: Json = Json { ignoreUnknownKeys = true },
) : DiagnosticsStorage {

    private val lock = Any()
    private val currentFile: File
        get() = File(directory, CURRENT_FILE_NAME)

    override fun append(entry: DiagnosticsEntry) {
        synchronized(lock) {
            directory.mkdirs()
            val line = json.encodeToString(DiagnosticsEntry.serializer(), entry)
            if (currentFile.exists() && currentFile.length() + line.toByteArray(Charsets.UTF_8).size > maxFileBytes) {
                rotate()
            }
            currentFile.appendText(line + "\n", Charsets.UTF_8)
        }
    }

    override fun read(): List<DiagnosticsEntry> = synchronized(lock) {
        (maxRotatedFiles downTo 1)
            .map { File(directory, "$CURRENT_FILE_NAME.$it") }
            .filter { it.exists() }
            .plus(currentFile)
            .filter { it.exists() }
            .flatMap { readFile(it) }
    }

    override fun clear() {
        synchronized(lock) {
            currentFile.delete()
            for (index in 1..maxRotatedFiles) {
                File(directory, "$CURRENT_FILE_NAME.$index").delete()
            }
        }
    }

    private fun rotate() {
        if (maxRotatedFiles <= 0) {
            currentFile.delete()
            return
        }
        for (index in maxRotatedFiles downTo 1) {
            val target = File(directory, "$CURRENT_FILE_NAME.$index")
            target.delete()
            val source = if (index == 1) currentFile else File(directory, "$CURRENT_FILE_NAME.${index - 1}")
            if (source.exists()) {
                source.renameTo(target)
            }
        }
    }

    private fun readFile(file: File): List<DiagnosticsEntry> = file.readLines(Charsets.UTF_8).mapNotNull { line ->
        if (line.isBlank()) {
            null
        } else {
            runCatching { json.decodeFromString(DiagnosticsEntry.serializer(), line) }.getOrNull()
        }
    }

    private companion object {
        const val CURRENT_FILE_NAME = "diagnostics.log"
        const val DEFAULT_MAX_FILE_BYTES = 64L * 1024L
        const val DEFAULT_MAX_ROTATED_FILES = 2
    }
}
