package net.thunderbird.feature.diagnostics.internal

import assertk.assertThat
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import net.thunderbird.feature.diagnostics.DiagnosticsErrorKind
import org.junit.Test

class DefaultDiagnosticsRecorderTest {

    private val repository = FakeDiagnosticsRepository()

    @Test
    fun `record should do nothing when the feature is off`() {
        val testSubject = DefaultDiagnosticsRecorder(repository = repository, isEnabled = { false })

        testSubject.record(IllegalStateException("boom"), DiagnosticsErrorKind.Crash)

        assertThat(repository.recorded).isEmpty()
    }

    @Test
    fun `record should store the error when the feature is on`() {
        val testSubject = DefaultDiagnosticsRecorder(repository = repository, isEnabled = { true })
        val throwable = IllegalStateException("boom")

        testSubject.record(throwable, DiagnosticsErrorKind.Error)

        assertThat(repository.recorded.single().throwable).isEqualTo(throwable)
        assertThat(repository.recorded.single().kind).isEqualTo(DiagnosticsErrorKind.Error)
    }

    @Test
    fun `record should not throw when the flag check fails`() {
        val testSubject = DefaultDiagnosticsRecorder(
            repository = repository,
            isEnabled = { throw IllegalStateException("no flags") },
        )

        testSubject.record(IllegalStateException("boom"), DiagnosticsErrorKind.Crash)

        assertThat(repository.recorded).isEmpty()
    }
}
