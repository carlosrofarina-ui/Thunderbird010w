package net.thunderbird.feature.ai.internal.backup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import net.thunderbird.components.ui.bolt.atom.button.ButtonFilled
import net.thunderbird.components.ui.bolt.atom.button.ButtonOutlined
import net.thunderbird.components.ui.bolt.atom.card.CardOutlined
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextTitleMedium
import net.thunderbird.components.ui.bolt.atom.textfield.TextFieldOutlinedPassword
import net.thunderbird.components.ui.bolt.molecule.input.SwitchInput
import net.thunderbird.components.ui.bolt.organism.TopAppBarWithBackButton
import net.thunderbird.components.ui.bolt.template.Scaffold
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.contract.mvi.observe
import net.thunderbird.feature.ai.internal.R
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun MandaiBackupScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BackupContract.ViewModel = koinViewModel<BackupViewModel>(),
) {
    var pendingExportFileName by remember { mutableStateOf<String?>(null) }
    var shouldPickImportFile by remember { mutableStateOf(false) }

    val (state, dispatch) = viewModel.observe { effect ->
        when (effect) {
            is BackupContract.Effect.PickExportFile -> pendingExportFileName = effect.suggestedFileName
            BackupContract.Effect.PickImportFile -> shouldPickImportFile = true
        }
    }

    val createDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(MandaiBackupFormat.FILE_MIME_TYPE),
    ) { uri ->
        if (uri != null) {
            dispatch(BackupContract.Event.OnExportFilePicked(uri.toString()))
        } else {
            dispatch(BackupContract.Event.OnExportCanceled)
        }
    }

    val openDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            dispatch(BackupContract.Event.OnImportFilePicked(uri.toString()))
        } else {
            dispatch(BackupContract.Event.OnImportCanceled)
        }
    }

    LaunchedEffect(pendingExportFileName) {
        pendingExportFileName?.let { fileName ->
            pendingExportFileName = null
            createDocument.launch(fileName)
        }
    }

    LaunchedEffect(shouldPickImportFile) {
        if (shouldPickImportFile) {
            shouldPickImportFile = false
            openDocument.launch(arrayOf(MandaiBackupFormat.FILE_MIME_TYPE, "text/plain", "*/*"))
        }
    }

    Scaffold(
        topBar = {
            TopAppBarWithBackButton(
                title = stringResource(R.string.ai_internal_backup_title),
                onBackClick = onBack,
            )
        },
        modifier = modifier,
    ) { innerPadding ->
        MandaiBackupContent(
            state = state.value,
            onEvent = { dispatch(it) },
            modifier = Modifier.padding(innerPadding),
        )
    }
}

@Composable
internal fun MandaiBackupContent(
    state: BackupContract.State,
    onEvent: (BackupContract.Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = BoltTheme.spacings.double),
    ) {
        ExportCard(state = state, onEvent = onEvent)
        ImportCard(state = state, onEvent = onEvent)
    }
}

@Composable
private fun ExportCard(
    state: BackupContract.State,
    onEvent: (BackupContract.Event) -> Unit,
) {
    CardOutlined(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = BoltTheme.spacings.double),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
            modifier = Modifier.padding(BoltTheme.spacings.double),
        ) {
            TextTitleMedium(text = stringResource(R.string.ai_internal_backup_export_title))
            TextBodyMedium(text = stringResource(R.string.ai_internal_backup_export_text))
            TextBodyMedium(text = stringResource(R.string.ai_internal_backup_privacy_notice))
            SwitchInput(
                text = stringResource(R.string.ai_internal_backup_include_secrets),
                checked = state.includeSecrets,
                onCheckedChange = { onEvent(BackupContract.Event.OnIncludeSecretsChange(it)) },
            )
            if (state.includeSecrets) {
                TextBodyMedium(text = stringResource(R.string.ai_internal_backup_include_secrets_hint))
            }
            TextFieldOutlinedPassword(
                value = state.exportPassword,
                onValueChange = { onEvent(BackupContract.Event.OnExportPasswordChange(it)) },
                label = stringResource(R.string.ai_internal_backup_password),
                modifier = Modifier.fillMaxWidth(),
            )
            TextBodyMedium(text = stringResource(R.string.ai_internal_backup_password_hint))
            ButtonFilled(
                text = stringResource(R.string.ai_internal_backup_export),
                onClick = { onEvent(BackupContract.Event.OnExportClick) },
                enabled = !state.isExporting,
            )
            statusText(
                isRunning = state.isExporting,
                runningText = stringResource(R.string.ai_internal_backup_exporting),
                isDone = state.exportDone,
                doneText = stringResource(R.string.ai_internal_backup_export_done),
            )?.let { TextBodyMedium(text = it) }
            backupErrorMessage(state.exportError)?.let { TextBodyMedium(text = it) }
        }
    }
}

@Composable
private fun ImportCard(
    state: BackupContract.State,
    onEvent: (BackupContract.Event) -> Unit,
) {
    CardOutlined(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = BoltTheme.spacings.double),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
            modifier = Modifier.padding(BoltTheme.spacings.double),
        ) {
            TextTitleMedium(text = stringResource(R.string.ai_internal_backup_import_title))
            TextBodyMedium(text = stringResource(R.string.ai_internal_backup_import_text))
            TextFieldOutlinedPassword(
                value = state.importPassword,
                onValueChange = { onEvent(BackupContract.Event.OnImportPasswordChange(it)) },
                label = stringResource(R.string.ai_internal_backup_import_password),
                modifier = Modifier.fillMaxWidth(),
            )
            ButtonOutlined(
                text = stringResource(R.string.ai_internal_backup_import),
                onClick = { onEvent(BackupContract.Event.OnImportClick) },
                enabled = !state.isImporting,
            )
            if (state.isImporting) {
                TextBodyMedium(text = stringResource(R.string.ai_internal_backup_importing))
            }
            if (state.importDone) {
                TextBodyMedium(text = stringResource(R.string.ai_internal_backup_import_done))
            }
            backupErrorMessage(state.importError)?.let { TextBodyMedium(text = it) }
            if (state.importError.isPasswordError() && state.lastImportUri != null) {
                ButtonOutlined(
                    text = stringResource(R.string.ai_internal_backup_retry),
                    onClick = { onEvent(BackupContract.Event.OnRetryImportClick) },
                    enabled = !state.isImporting,
                )
            }
            state.preview?.let { preview ->
                ImportPreview(preview = preview, isImporting = state.isImporting, onEvent = onEvent)
            }
        }
    }
}

@Composable
private fun ImportPreview(
    preview: BackupPreview,
    isImporting: Boolean,
    onEvent: (BackupContract.Event) -> Unit,
) {
    TextTitleMedium(text = stringResource(R.string.ai_internal_backup_preview_title))
    preview.sections.forEach { section ->
        TextBodyMedium(
            text = stringResource(
                R.string.ai_internal_backup_section_count,
                section.section.label(),
                section.itemCount,
            ),
        )
    }
    ButtonFilled(
        text = stringResource(R.string.ai_internal_backup_confirm),
        onClick = { onEvent(BackupContract.Event.OnConfirmImportClick) },
        enabled = !isImporting,
    )
    ButtonOutlined(
        text = stringResource(R.string.ai_internal_backup_cancel),
        onClick = { onEvent(BackupContract.Event.OnDismissImportClick) },
        enabled = !isImporting,
    )
}

@Composable
private fun statusText(
    isRunning: Boolean,
    runningText: String,
    isDone: Boolean,
    doneText: String,
): String? = when {
    isRunning -> runningText
    isDone -> doneText
    else -> null
}

@Composable
private fun backupErrorMessage(error: BackupContract.BackupError?): String? = when (error) {
    null -> null

    BackupContract.BackupError.PasswordTooShort -> stringResource(R.string.ai_internal_backup_error_password_too_short)

    BackupContract.BackupError.SecretsWithoutPassword ->
        stringResource(R.string.ai_internal_backup_error_secrets_without_password)

    BackupContract.BackupError.InvalidFile -> stringResource(R.string.ai_internal_backup_error_invalid_file)

    BackupContract.BackupError.UnsupportedVersion ->
        stringResource(R.string.ai_internal_backup_error_unsupported_version)

    BackupContract.BackupError.PasswordRequired -> stringResource(R.string.ai_internal_backup_error_password_required)

    BackupContract.BackupError.WrongPassword -> stringResource(R.string.ai_internal_backup_error_wrong_password)

    BackupContract.BackupError.IoError -> stringResource(R.string.ai_internal_backup_error_io)

    BackupContract.BackupError.RestoreFailed -> stringResource(R.string.ai_internal_backup_error_restore)
}

@Composable
private fun BackupSection.label(): String = stringResource(
    when (this) {
        BackupSection.Ai -> R.string.ai_internal_backup_section_ai
        BackupSection.Secrets -> R.string.ai_internal_backup_section_secrets
        BackupSection.AutoCalendar -> R.string.ai_internal_backup_section_auto_calendar
        BackupSection.AutoCalendarHistory -> R.string.ai_internal_backup_section_auto_calendar_history
        BackupSection.Tasks -> R.string.ai_internal_backup_section_tasks
        BackupSection.ReplyTemplates -> R.string.ai_internal_backup_section_reply_templates
        BackupSection.FollowUps -> R.string.ai_internal_backup_section_follow_ups
        BackupSection.Briefing -> R.string.ai_internal_backup_section_briefing
        BackupSection.WeeklyReport -> R.string.ai_internal_backup_section_weekly_report
        BackupSection.MailRules -> R.string.ai_internal_backup_section_mail_rules
        BackupSection.Signatures -> R.string.ai_internal_backup_section_signatures
        BackupSection.SubscriptionHistory -> R.string.ai_internal_backup_section_subscription_history
        BackupSection.Focus -> R.string.ai_internal_backup_section_focus
    },
)

private fun BackupContract.BackupError?.isPasswordError(): Boolean =
    this == BackupContract.BackupError.PasswordRequired || this == BackupContract.BackupError.WrongPassword
