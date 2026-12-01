package net.thunderbird.feature.ai.internal.backup

import androidx.lifecycle.viewModelScope
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

@Suppress("TooGenericExceptionCaught")
internal class BackupViewModel(
    private val repository: MandaiBackupRepository,
    private val fileGateway: BackupFileGateway,
    private val now: () -> Long = System::currentTimeMillis,
) : BackupContract.ViewModel(initialState = BackupContract.State()) {

    override fun event(event: BackupContract.Event) {
        when (event) {
            is BackupContract.Event.OnIncludeSecretsChange -> updateState {
                it.copy(includeSecrets = event.include, exportError = null)
            }

            is BackupContract.Event.OnExportPasswordChange -> updateState {
                it.copy(exportPassword = event.password, exportError = null)
            }

            is BackupContract.Event.OnImportPasswordChange -> updateState {
                it.copy(importPassword = event.password, importError = null)
            }

            BackupContract.Event.OnExportClick -> startExport()

            is BackupContract.Event.OnExportFilePicked -> export(event.uri)

            BackupContract.Event.OnExportCanceled -> Unit

            BackupContract.Event.OnImportClick -> startImport()

            is BackupContract.Event.OnImportFilePicked -> {
                updateState { it.copy(lastImportUri = event.uri) }
                readImport(event.uri)
            }

            BackupContract.Event.OnImportCanceled -> Unit

            BackupContract.Event.OnRetryImportClick -> retryImport()

            BackupContract.Event.OnConfirmImportClick -> confirmImport()

            BackupContract.Event.OnDismissImportClick -> updateState {
                it.copy(
                    preview = null,
                    pendingImport = null,
                    importError = null,
                )
            }
        }
    }

    private fun startExport() {
        val state = state.value
        when {
            state.includeSecrets && state.exportPassword.isBlank() -> updateState {
                it.copy(exportError = BackupContract.BackupError.SecretsWithoutPassword)
            }

            state.exportPassword.isNotEmpty() && state.exportPassword.length < MIN_PASSWORD_LENGTH -> updateState {
                it.copy(exportError = BackupContract.BackupError.PasswordTooShort)
            }

            else -> {
                updateState {
                    it.copy(exportError = null, exportDone = false)
                }
                emitEffect(BackupContract.Effect.PickExportFile(fileName()))
            }
        }
    }

    private fun export(uri: String) {
        val state = state.value
        updateState {
            it.copy(isExporting = true, exportDone = false, exportError = null)
        }

        viewModelScope.launch {
            try {
                val content = repository.createBackup(
                    password = state.exportPassword.takeIf { it.isNotEmpty() },
                    includeSecrets = state.includeSecrets,
                )
                fileGateway.write(uri, content)
                updateState {
                    it.copy(
                        isExporting = false,
                        exportDone = true,
                        exportPassword = "",
                    )
                }
            } catch (_: IllegalArgumentException) {
                updateState {
                    it.copy(
                        isExporting = false,
                        exportError = BackupContract.BackupError.SecretsWithoutPassword,
                    )
                }
            } catch (_: Exception) {
                updateState {
                    it.copy(
                        isExporting = false,
                        exportError = BackupContract.BackupError.IoError,
                    )
                }
            }
        }
    }

    private fun startImport() {
        updateState {
            it.copy(
                importError = null,
                importDone = false,
                preview = null,
                pendingImport = null,
            )
        }
        emitEffect(BackupContract.Effect.PickImportFile)
    }

    private fun retryImport() {
        val uri = state.value.lastImportUri
        if (uri == null) {
            startImport()
        } else {
            readImport(uri)
        }
    }

    private fun readImport(uri: String) {
        val password = state.value.importPassword.takeIf { it.isNotEmpty() }
        updateState {
            it.copy(
                isImporting = true,
                importDone = false,
                importError = null,
                preview = null,
                pendingImport = null,
            )
        }

        viewModelScope.launch {
            try {
                val text = fileGateway.read(uri)
                when (val result = repository.readBackup(text, password)) {
                    is BackupReadResult.Success -> updateState {
                        it.copy(
                            isImporting = false,
                            preview = result.preview,
                            pendingImport = result.payload,
                            importError = null,
                        )
                    }

                    is BackupReadResult.Failure -> updateState {
                        it.copy(
                            isImporting = false,
                            preview = null,
                            pendingImport = null,
                            importError = result.failure.toError(),
                        )
                    }
                }
            } catch (_: Exception) {
                updateState {
                    it.copy(
                        isImporting = false,
                        importError = BackupContract.BackupError.IoError,
                    )
                }
            }
        }
    }

    private fun confirmImport() {
        val payload = state.value.pendingImport ?: return
        updateState {
            it.copy(isImporting = true, importError = null, importDone = false)
        }

        viewModelScope.launch {
            try {
                repository.restore(payload)
                updateState {
                    it.copy(
                        isImporting = false,
                        importDone = true,
                        preview = null,
                        pendingImport = null,
                        importError = null,
                        lastImportUri = null,
                    )
                }
            } catch (_: Exception) {
                updateState {
                    it.copy(
                        isImporting = false,
                        importError = BackupContract.BackupError.RestoreFailed,
                    )
                }
            }
        }
    }

    private fun fileName(): String {
        val formatted = SimpleDateFormat(FILE_NAME_DATE_PATTERN, Locale.US).format(Date(now()))
        return "mandai-backup-$formatted.${MandaiBackupFormat.FILE_EXTENSION}"
    }

    private fun BackupFailure.toError(): BackupContract.BackupError = when (this) {
        BackupFailure.InvalidFile -> BackupContract.BackupError.InvalidFile
        BackupFailure.UnsupportedVersion -> BackupContract.BackupError.UnsupportedVersion
        BackupFailure.PasswordRequired -> BackupContract.BackupError.PasswordRequired
        BackupFailure.WrongPassword -> BackupContract.BackupError.WrongPassword
        BackupFailure.IoError -> BackupContract.BackupError.IoError
    }

    private companion object {
        const val MIN_PASSWORD_LENGTH = 8
        const val FILE_NAME_DATE_PATTERN = "yyyyMMdd-HHmm"
    }
}
