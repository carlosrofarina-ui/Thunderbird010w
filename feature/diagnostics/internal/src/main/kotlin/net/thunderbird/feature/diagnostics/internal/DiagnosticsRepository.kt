package net.thunderbird.feature.diagnostics.internal

import java.io.File
import net.thunderbird.feature.diagnostics.DiagnosticsErrorKind
import net.thunderbird.feature.diagnostics.internal.storage.DiagnosticsEntry

internal interface DiagnosticsRepository {
    fun record(throwable: Throwable, kind: DiagnosticsErrorKind)

    fun recent(limit: Int = DEFAULT_ENTRY_LIMIT): List<DiagnosticsEntry>

    fun clear()

    fun export(): File?
}

internal const val DEFAULT_ENTRY_LIMIT = 20
