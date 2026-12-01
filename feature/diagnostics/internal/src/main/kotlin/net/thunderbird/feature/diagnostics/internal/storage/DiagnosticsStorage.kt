package net.thunderbird.feature.diagnostics.internal.storage

internal interface DiagnosticsStorage {
    fun append(entry: DiagnosticsEntry)

    fun read(): List<DiagnosticsEntry>

    fun clear()
}
