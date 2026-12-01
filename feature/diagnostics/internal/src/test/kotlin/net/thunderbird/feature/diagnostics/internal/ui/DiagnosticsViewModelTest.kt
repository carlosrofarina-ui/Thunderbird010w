package net.thunderbird.feature.diagnostics.internal.ui

import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import net.thunderbird.components.ui.testing.coroutines.MainDispatcherHelper
import net.thunderbird.feature.diagnostics.DiagnosticsErrorKind
import net.thunderbird.feature.diagnostics.internal.FakeDiagnosticsRepository
import net.thunderbird.feature.diagnostics.internal.storage.DiagnosticsEntry
import net.thunderbird.feature.diagnostics.internal.ui.DiagnosticsContract.Effect
import net.thunderbird.feature.diagnostics.internal.ui.DiagnosticsContract.Event

@OptIn(ExperimentalCoroutinesApi::class)
class DiagnosticsViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val mainDispatcher = MainDispatcherHelper(dispatcher)
    private val repository = FakeDiagnosticsRepository()

    @BeforeTest
    fun setUp() {
        mainDispatcher.setUp()
    }

    @AfterTest
    fun tearDown() {
        mainDispatcher.tearDown()
    }

    @Test
    fun `should load the recent entries newest first`() = runTest {
        repository.stored += entry(timestamp = 1_000L)
        repository.stored += entry(timestamp = 2_000L)

        val testSubject = createTestSubject()

        assertThat(testSubject.state.value.entries.map { it.timestampMillis }).containsExactly(2_000L, 1_000L)
        assertThat(testSubject.state.value.isLoading).isFalse()
    }

    @Test
    fun `should clear the entries`() = runTest {
        repository.stored += entry(timestamp = 1_000L)
        val testSubject = createTestSubject()

        testSubject.event(Event.OnClearClick)

        assertThat(repository.clearCount).isEqualTo(1)
        assertThat(testSubject.state.value.entries).isEmpty()
        assertThat(testSubject.state.value.isLoading).isFalse()
    }

    @Test
    fun `should share the exported file`() = runTest {
        val file = File("mandai-diagnostics.txt")
        repository.exportFile = file
        val testSubject = createTestSubject()

        testSubject.effect.test {
            testSubject.event(Event.OnShareClick)

            assertThat(awaitItem()).isEqualTo(Effect.ShareReport(file))
        }
    }

    @Test
    fun `should not share when there is no file`() = runTest {
        val testSubject = createTestSubject()

        testSubject.effect.test {
            testSubject.event(Event.OnShareClick)

            expectNoEvents()
        }
    }

    @Test
    fun `should navigate back`() = runTest {
        val testSubject = createTestSubject()

        testSubject.effect.test {
            testSubject.event(Event.OnBackClick)

            assertThat(awaitItem()).isEqualTo(Effect.NavigateBack)
        }
    }

    @Test
    fun `should stop loading when the repository fails`() = runTest {
        repository.loadFailure = IllegalStateException("disk full")

        val testSubject = createTestSubject()

        assertThat(testSubject.state.value.entries).isEmpty()
        assertThat(testSubject.state.value.isLoading).isFalse()
    }

    private fun createTestSubject() = DiagnosticsViewModel(
        repository = repository,
        backgroundDispatcher = dispatcher,
    )

    private fun entry(timestamp: Long) = DiagnosticsEntry(
        timestampMillis = timestamp,
        kind = DiagnosticsErrorKind.Crash,
        exceptionType = "java.lang.IllegalStateException",
        message = "boom",
        stackTrace = "stack",
    )
}
