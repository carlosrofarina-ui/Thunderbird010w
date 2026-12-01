package net.thunderbird.feature.ai.internal.backup

import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.isTrue
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import net.thunderbird.components.ui.testing.coroutines.MainDispatcherHelper

@OptIn(ExperimentalCoroutinesApi::class)
class BackupViewModelTest {

    private val mainDispatcher = MainDispatcherHelper(UnconfinedTestDispatcher())
    private val repository = FakeMandaiBackupRepository()
    private val fileGateway = FakeBackupFileGateway()
    private val testSubject = BackupViewModel(
        repository = repository,
        fileGateway = fileGateway,
        now = { FIXED_TIME_MILLIS },
    )

    @BeforeTest
    fun setUp() {
        mainDispatcher.setUp()
    }

    @AfterTest
    fun tearDown() {
        mainDispatcher.tearDown()
    }

    @Test
    fun `should refuse the secrets without a password`() = runTest {
        testSubject.effect.test {
            testSubject.event(BackupContract.Event.OnIncludeSecretsChange(true))
            testSubject.event(BackupContract.Event.OnExportClick)

            assertThat(testSubject.state.value.exportError)
                .isEqualTo(BackupContract.BackupError.SecretsWithoutPassword)
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `should refuse a short password`() = runTest {
        testSubject.event(BackupContract.Event.OnExportPasswordChange("abc"))
        testSubject.event(BackupContract.Event.OnExportClick)

        assertThat(testSubject.state.value.exportError)
            .isEqualTo(BackupContract.BackupError.PasswordTooShort)
    }

    @Test
    fun `should suggest a dated file name and start the export`() = runTest {
        testSubject.effect.test {
            testSubject.event(BackupContract.Event.OnExportClick)

            assertThat(awaitItem()).isEqualTo(
                BackupContract.Effect.PickExportFile(expectedFileName()),
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `should export the settings to the picked file`() = runTest {
        repository.createBackupHandler = { _, _ -> BACKUP_CONTENT }
        testSubject.event(BackupContract.Event.OnIncludeSecretsChange(true))
        testSubject.event(BackupContract.Event.OnExportPasswordChange("a-strong-password"))
        testSubject.event(BackupContract.Event.OnExportFilePicked(EXPORT_URI))

        assertThat(repository.createCalls.first().first).isEqualTo("a-strong-password")
        assertThat(repository.createCalls.first().second).isTrue()
        assertThat(fileGateway.written[EXPORT_URI]).isEqualTo(BACKUP_CONTENT)
        assertThat(testSubject.state.value.exportDone).isTrue()
        assertThat(testSubject.state.value.isExporting).isFalse()
    }

    @Test
    fun `should show an error when the export file cannot be written`() = runTest {
        fileGateway.writeFailure = IllegalStateException("disk full")
        testSubject.event(BackupContract.Event.OnExportFilePicked(EXPORT_URI))

        assertThat(testSubject.state.value.exportError).isEqualTo(BackupContract.BackupError.IoError)
        assertThat(testSubject.state.value.exportDone).isFalse()
    }

    @Test
    fun `should ask for the import file`() = runTest {
        testSubject.effect.test {
            testSubject.event(BackupContract.Event.OnImportClick)

            assertThat(awaitItem()).isEqualTo(BackupContract.Effect.PickImportFile)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `should retry the same file after the password is typed`() = runTest {
        repository.readBackupHandler = { _, password ->
            if (password == null) {
                BackupReadResult.Failure(BackupFailure.PasswordRequired)
            } else {
                BackupReadResult.Success(samplePayload(), samplePreview())
            }
        }

        testSubject.event(BackupContract.Event.OnImportFilePicked(IMPORT_URI))
        assertThat(testSubject.state.value.importError).isEqualTo(BackupContract.BackupError.PasswordRequired)

        testSubject.event(BackupContract.Event.OnImportPasswordChange("a-strong-password"))
        testSubject.event(BackupContract.Event.OnRetryImportClick)

        assertThat(testSubject.state.value.preview).isNotNull()
        assertThat(testSubject.state.value.pendingImport).isEqualTo(samplePayload())
    }

    @Test
    fun `should restore only after the confirmation`() = runTest {
        repository.readBackupHandler = { _, _ ->
            BackupReadResult.Success(samplePayload(), samplePreview())
        }
        testSubject.event(BackupContract.Event.OnImportFilePicked(IMPORT_URI))
        assertThat(repository.restored).isNull()

        testSubject.event(BackupContract.Event.OnConfirmImportClick)

        assertThat(repository.restored).isEqualTo(samplePayload())
        assertThat(testSubject.state.value.importDone).isTrue()
        assertThat(testSubject.state.value.preview).isNull()
    }

    @Test
    fun `should not restore when the preview is dismissed`() = runTest {
        repository.readBackupHandler = { _, _ ->
            BackupReadResult.Success(samplePayload(), samplePreview())
        }
        testSubject.event(BackupContract.Event.OnImportFilePicked(IMPORT_URI))

        testSubject.event(BackupContract.Event.OnDismissImportClick)

        assertThat(repository.restored).isNull()
        assertThat(testSubject.state.value.preview).isNull()
    }

    @Test
    fun `should not restore an invalid file`() = runTest {
        repository.readBackupHandler = { _, _ ->
            BackupReadResult.Failure(BackupFailure.InvalidFile)
        }

        testSubject.event(BackupContract.Event.OnImportFilePicked(IMPORT_URI))

        assertThat(testSubject.state.value.importError)
            .isEqualTo(BackupContract.BackupError.InvalidFile)
        assertThat(testSubject.state.value.preview).isNull()
        assertThat(repository.restored).isNull()
    }

    @Test
    fun `should show a clear error when the file cannot be read`() = runTest {
        fileGateway.readFailure = IllegalStateException("gone")

        testSubject.event(BackupContract.Event.OnImportFilePicked(IMPORT_URI))

        assertThat(testSubject.state.value.importError).isEqualTo(BackupContract.BackupError.IoError)
        assertThat(repository.restored).isNull()
    }

    @Test
    fun `should report a failure while restoring`() = runTest {
        repository.readBackupHandler = { _, _ ->
            BackupReadResult.Success(samplePayload(), samplePreview())
        }
        repository.restoreFailure = IllegalStateException("storage")
        testSubject.event(BackupContract.Event.OnImportFilePicked(IMPORT_URI))

        testSubject.event(BackupContract.Event.OnConfirmImportClick)

        assertThat(testSubject.state.value.importError)
            .isEqualTo(BackupContract.BackupError.RestoreFailed)
        assertThat(testSubject.state.value.importDone).isFalse()
    }

    @Test
    fun `should never restore after reading a file with a wrong password`() = runTest {
        repository.readBackupHandler = { _, _ ->
            BackupReadResult.Failure(BackupFailure.WrongPassword)
        }

        testSubject.event(BackupContract.Event.OnImportFilePicked(IMPORT_URI))

        assertThat(testSubject.state.value.importError).isEqualTo(BackupContract.BackupError.WrongPassword)
        assertThat(testSubject.state.value.pendingImport).isNull()
        assertThat(repository.restored).isNull()
    }

    @Test
    fun `should keep the last import uri for a new attempt`() = runTest {
        repository.readBackupHandler = { _, _ ->
            BackupReadResult.Failure(BackupFailure.WrongPassword)
        }
        testSubject.event(BackupContract.Event.OnImportFilePicked(IMPORT_URI))

        assertThat(testSubject.state.value.lastImportUri).isEqualTo(IMPORT_URI)
    }

    private fun expectedFileName(): String {
        val formatted = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date(FIXED_TIME_MILLIS))
        return "mandai-backup-$formatted.json"
    }

    private companion object {
        const val EXPORT_URI = "content://export/backup.json"
        const val IMPORT_URI = "content://import/backup.json"
        const val BACKUP_CONTENT = "{\"format\":\"mandai-backup\"}"
        const val FIXED_TIME_MILLIS = 1_798_000_000_000L
    }
}
