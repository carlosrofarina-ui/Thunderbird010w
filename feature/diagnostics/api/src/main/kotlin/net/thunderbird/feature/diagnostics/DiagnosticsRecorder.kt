package net.thunderbird.feature.diagnostics

import kotlinx.serialization.Serializable

/**
 * The kind of problem recorded in the local diagnostics log.
 */
@Serializable
enum class DiagnosticsErrorKind {
    /**
     * An exception that reached the global uncaught exception handler.
     */
    Crash,

    /**
     * An error that was handled by the app but is worth keeping, such as a failure in a background task.
     */
    Error,
}

/**
 * Writes a problem to the local diagnostics log.
 *
 * Nothing is sent anywhere: the entry stays in the app storage until the user clears it or shares the report.
 * Implementations must never throw, because they are also called from the uncaught exception handler.
 */
interface DiagnosticsRecorder {
    fun record(throwable: Throwable, kind: DiagnosticsErrorKind = DiagnosticsErrorKind.Crash)
}
