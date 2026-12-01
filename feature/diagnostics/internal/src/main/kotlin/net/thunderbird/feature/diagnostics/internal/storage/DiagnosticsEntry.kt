package net.thunderbird.feature.diagnostics.internal.storage

import kotlinx.serialization.Serializable
import net.thunderbird.feature.diagnostics.DiagnosticsErrorKind

/**
 * One problem kept in the local diagnostics log. Every text field is already sanitized.
 */
@Serializable
internal data class DiagnosticsEntry(
    val timestampMillis: Long,
    val kind: DiagnosticsErrorKind,
    val exceptionType: String,
    val message: String,
    val stackTrace: String,
)
