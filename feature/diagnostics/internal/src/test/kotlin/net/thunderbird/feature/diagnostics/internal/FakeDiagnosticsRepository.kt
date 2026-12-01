package net.thunderbird.feature.diagnostics.internal

import java.io.File
import net.thunderbird.feature.diagnostics.DiagnosticsErrorKind
import net.thunderbird.feature.diagnostics.internal.storage.DiagnosticsEntry

internal class FakeDiagnosticsRepository : DiagnosticsRepository {
    data class Recorded(val throwable: Throwable, val kind: DiagnosticsErrorKind)

    val recorded = mutableListOf<Recorded>()
    val stored = mutableListOf<DiagnosticsEntry>()
    var exportFile: File? = null
    var loadFailure: Throwable? = null
    var clearCount: Int = 0

    override fun record(throwable: Throwable, kind: DiagnosticsErrorKind) {
        recorded += Recorded(throwable = throwable, kind = kind)
    }

    override fun recent(limit: Int): List<DiagnosticsEntry> {
        loadFailure?.let { throw it }
        return stored.sortedByDescending { it.timestampMillis }.take(limit)
    }

    override fun clear() {
        clearCount += 1
        stored.clear()
    }

    override fun export(): File? = exportFile
}
