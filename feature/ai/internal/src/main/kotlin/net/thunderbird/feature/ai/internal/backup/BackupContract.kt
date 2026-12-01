package net.thunderbird.feature.ai.internal.backup

import net.thunderbird.core.ui.contract.mvi.BaseViewModel

internal interface BackupContract {

    abstract class ViewModel(initialState: State) : BaseViewModel<State, Event, Effect>(initialState = initialState)

    data class State(
        val includeSecrets: Boolean = false,
        val exportPassword: String = "",
        val importPassword: String = "",
        val isExporting: Boolean = false,
        val isImporting: Boolean = false,
        val exportDone: Boolean = false,
        val importDone: Boolean = false,
        val preview: BackupPreview? = null,
        val pendingImport: BackupPayload? = null,
        val exportError: BackupError? = null,
        val importError: BackupError? = null,
        val lastImportUri: String? = null,
    )

    sealed interface BackupError {
        data object PasswordTooShort : BackupError

        data object SecretsWithoutPassword : BackupError

        data object InvalidFile : BackupError

        data object UnsupportedVersion : BackupError

        data object PasswordRequired : BackupError

        data object WrongPassword : BackupError

        data object IoError : BackupError

        data object RestoreFailed : BackupError
    }

    sealed interface Event {
        data class OnIncludeSecretsChange(val include: Boolean) : Event

        data class OnExportPasswordChange(val password: String) : Event

        data class OnImportPasswordChange(val password: String) : Event

        data object OnExportClick : Event

        data class OnExportFilePicked(val uri: String) : Event

        data object OnExportCanceled : Event

        data object OnImportClick : Event

        data class OnImportFilePicked(val uri: String) : Event

        data object OnImportCanceled : Event

        data object OnRetryImportClick : Event

        data object OnConfirmImportClick : Event

        data object OnDismissImportClick : Event
    }

    sealed interface Effect {
        data class PickExportFile(val suggestedFileName: String) : Effect

        data object PickImportFile : Effect
    }
}
