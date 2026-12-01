package net.thunderbird.feature.diagnostics.internal

import net.thunderbird.feature.diagnostics.internal.storage.DiagnosticsEntry
import net.thunderbird.feature.diagnostics.internal.storage.DiagnosticsStorage

internal class FakeDiagnosticsStorage : DiagnosticsStorage {
    val entries = mutableListOf<DiagnosticsEntry>()

    override fun append(entry: DiagnosticsEntry) {
        entries += entry
    }

    override fun read(): List<DiagnosticsEntry> = entries.toList()

    override fun clear() {
        entries.clear()
    }
}
