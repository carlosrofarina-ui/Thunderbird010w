package net.thunderbird.feature.diagnostics.internal

import net.thunderbird.feature.diagnostics.DiagnosticsErrorKind
import net.thunderbird.feature.diagnostics.DiagnosticsRecorder

internal class DefaultDiagnosticsRecorder(
    private val repository: DiagnosticsRepository,
    private val isEnabled: () -> Boolean,
) : DiagnosticsRecorder {

    @Suppress("TooGenericExceptionCaught", "SwallowedException")
    override fun record(throwable: Throwable, kind: DiagnosticsErrorKind) {
        try {
            if (isEnabled()) {
                repository.record(throwable, kind)
            }
        } catch (ignored: Throwable) {
            // This also runs from the uncaught exception handler; recording must never throw.
        }
    }
}
