package net.thunderbird.feature.ai.internal.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import net.thunderbird.components.ui.bolt.PreviewWithThemes
import net.thunderbird.components.ui.bolt.atom.button.ButtonFilled
import net.thunderbird.components.ui.bolt.atom.button.ButtonOutlined
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextTitleMedium
import net.thunderbird.components.ui.bolt.atom.textfield.TextFieldOutlinedPassword
import net.thunderbird.components.ui.bolt.atom.textfield.TextFieldOutlinedSelect
import net.thunderbird.components.ui.bolt.molecule.input.SwitchInput
import net.thunderbird.components.ui.bolt.molecule.input.TextInput
import net.thunderbird.components.ui.bolt.organism.TopAppBarWithBackButton
import net.thunderbird.components.ui.bolt.template.Scaffold
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.contract.mvi.observe
import net.thunderbird.feature.ai.AiFeature
import net.thunderbird.feature.ai.AiFeatureAvailability
import net.thunderbird.feature.ai.briefing.DailyBriefingSettings
import net.thunderbird.feature.ai.internal.R
import net.thunderbird.feature.ai.internal.rule.AiRulesScreen
import net.thunderbird.feature.ai.internal.ui.AiSettingsContract.ConnectionTest
import net.thunderbird.feature.ai.internal.ui.AiSettingsContract.Effect
import net.thunderbird.feature.ai.internal.ui.AiSettingsContract.Event
import net.thunderbird.feature.ai.internal.ui.AiSettingsContract.State
import net.thunderbird.feature.ai.internal.ui.AiSettingsContract.TelegramTest
import net.thunderbird.feature.ai.internal.usage.AiUsageScreen
import net.thunderbird.feature.ai.telegram.TelegramFailure
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import net.thunderbird.feature.ai.R as ApiR

@Suppress("MultipleEmitters")
@Composable
internal fun AiSettingsScreen(
    onBack: () -> Unit,
    onOpenAutoCalendar: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AiSettingsContract.ViewModel = koinViewModel<AiSettingsViewModel>(),
) {
    val availability = koinInject<AiFeatureAvailability>()
    val (state, dispatch) = viewModel.observe { effect ->
        when (effect) {
            Effect.NavigateBack -> onBack()
        }
    }
    var showUsage by rememberSaveable { mutableStateOf(false) }
    var showRules by rememberSaveable { mutableStateOf(false) }

    if (showUsage) {
        AiUsageScreen(
            onBack = { showUsage = false },
            modifier = modifier,
        )
        return
    }
    if (showRules) {
        AiRulesScreen(
            onBack = { showRules = false },
            modifier = modifier,
        )
        return
    }

    Scaffold(
        topBar = {
            TopAppBarWithBackButton(
                title = stringResource(ApiR.string.ai_settings_title),
                onBackClick = { dispatch(Event.OnBackClick) },
            )
        },
        modifier = modifier,
    ) { innerPadding ->
        AiSettingsContent(
            state = state.value,
            onEvent = { dispatch(it) },
            modifier = Modifier.padding(innerPadding),
            onOpenAutoCalendar = onOpenAutoCalendar.takeIf {
                availability.isAvailable(AiFeature.AutoCalendar)
            },
            showTelegram = availability.isAvailable(AiFeature.Messaging),
            showThreadSummary = availability.isAvailable(AiFeature.ThreadSummary),
            showQuickReplies = availability.isAvailable(AiFeature.QuickReply),
            showTasks = availability.isAvailable(AiFeature.Tasks),
            showBriefing = availability.isAvailable(AiFeature.Briefing),
            onOpenUsage = if (availability.isAvailable(AiFeature.Usage)) {
                { showUsage = true }
            } else {
                null
            },
            onOpenRules = if (availability.isAvailable(AiFeature.Rules)) {
                { showRules = true }
            } else {
                null
            },
        )
    }
}

@Suppress("LongMethod")
@Composable
internal fun AiSettingsContent(
    state: State,
    onEvent: (Event) -> Unit,
    modifier: Modifier = Modifier,
    onOpenAutoCalendar: (() -> Unit)? = null,
    showTelegram: Boolean = false,
    showThreadSummary: Boolean = false,
    showQuickReplies: Boolean = false,
    showTasks: Boolean = false,
    showBriefing: Boolean = false,
    onOpenUsage: (() -> Unit)? = null,
    onOpenRules: (() -> Unit)? = null,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(vertical = BoltTheme.spacings.double),
    ) {
        TextBodyMedium(
            text = stringResource(R.string.ai_internal_settings_privacy_notice),
            modifier = Modifier.padding(horizontal = BoltTheme.spacings.double),
        )
        if (state.usageWarning) {
            TextBodyMedium(
                text = stringResource(R.string.ai_internal_usage_warning),
                modifier = Modifier
                    .padding(horizontal = BoltTheme.spacings.double)
                    .testTag(AiSettingsTestTags.USAGE_WARNING),
            )
        }
        AiSettingsSwitches(
            state = state,
            onEvent = onEvent,
            showThreadSummary = showThreadSummary,
            showQuickReplies = showQuickReplies,
            showTasks = showTasks,
        )
        TextInput(
            onTextChange = { onEvent(Event.OnBaseUrlChange(it)) },
            text = state.baseUrl,
            label = stringResource(R.string.ai_internal_settings_base_url),
            errorMessage = if (state.isBaseUrlInvalid) {
                stringResource(R.string.ai_internal_settings_base_url_error)
            } else {
                null
            },
            modifier = Modifier.testTag(AiSettingsTestTags.BASE_URL),
        )
        TextInput(
            onTextChange = { onEvent(Event.OnModelChange(it)) },
            text = state.model,
            label = stringResource(R.string.ai_internal_settings_model),
            modifier = Modifier.testTag(AiSettingsTestTags.MODEL),
        )
        TextFieldOutlinedPassword(
            value = state.apiKey,
            onValueChange = { onEvent(Event.OnApiKeyChange(it)) },
            label = stringResource(R.string.ai_internal_settings_api_key),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BoltTheme.spacings.double)
                .testTag(AiSettingsTestTags.API_KEY),
        )
        // Only shown when the flag ai_messaging is on. Saved together with the other settings.
        if (showTelegram) TelegramSection(state = state, onEvent = onEvent)
        if (showBriefing) BriefingSection(state = state, onEvent = onEvent)
        AiSettingsActions(state = state, onEvent = onEvent)
        SettingsEntries(
            onOpenAutoCalendar = onOpenAutoCalendar,
            onOpenUsage = onOpenUsage,
            onOpenRules = onOpenRules,
        )
    }
}

@Composable
private fun SettingsEntries(
    onOpenAutoCalendar: (() -> Unit)?,
    onOpenUsage: (() -> Unit)?,
    onOpenRules: (() -> Unit)?,
) {
    // Only shown when the flag ai_calendar_auto is on.
    if (onOpenAutoCalendar != null) {
        AutoCalendarEntry(onClick = onOpenAutoCalendar)
    }
    // Only shown when the flag ai_usage is on.
    if (onOpenUsage != null) {
        AiSettingsEntry(
            title = stringResource(R.string.ai_internal_usage_title),
            text = stringResource(R.string.ai_internal_usage_intro),
            onClick = onOpenUsage,
            testTag = AiSettingsTestTags.USAGE,
        )
    }
    // Only shown when the flag ai_rules is on.
    if (onOpenRules != null) {
        AiSettingsEntry(
            title = stringResource(R.string.ai_internal_rules_title),
            text = stringResource(R.string.ai_internal_rules_entry_text),
            onClick = onOpenRules,
            testTag = AiSettingsTestTags.RULES,
        )
    }
}

@Composable
private fun AiSettingsEntry(
    title: String,
    text: String,
    onClick: () -> Unit,
    testTag: String,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
        modifier = Modifier.padding(horizontal = BoltTheme.spacings.double),
    ) {
        TextTitleMedium(text = title)
        TextBodyMedium(text = text)
        ButtonOutlined(
            text = title,
            onClick = onClick,
            modifier = Modifier.testTag(testTag),
        )
    }
}

@Composable
private fun AiSettingsSwitches(
    state: State,
    onEvent: (Event) -> Unit,
    showThreadSummary: Boolean,
    showQuickReplies: Boolean,
    showTasks: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default)) {
        SwitchInput(
            text = stringResource(R.string.ai_internal_settings_enabled),
            checked = state.isEnabled,
            onCheckedChange = { onEvent(Event.OnEnabledChange(it)) },
            modifier = Modifier.testTag(AiSettingsTestTags.ENABLED),
        )
        if (showThreadSummary) {
            SwitchInput(
                text = stringResource(R.string.ai_internal_settings_thread_summary),
                checked = state.isThreadSummaryEnabled,
                onCheckedChange = { onEvent(Event.OnThreadSummaryEnabledChange(it)) },
                modifier = Modifier.testTag(AiSettingsTestTags.THREAD_SUMMARY),
            )
        }
        if (showQuickReplies) {
            SwitchInput(
                text = stringResource(R.string.ai_internal_settings_quick_replies),
                checked = state.quickRepliesEnabled,
                onCheckedChange = { onEvent(Event.OnQuickRepliesChange(it)) },
                modifier = Modifier.testTag(AiSettingsTestTags.QUICK_REPLIES),
            )
        }
        if (showTasks) {
            SwitchInput(
                text = stringResource(R.string.ai_internal_settings_tasks),
                checked = state.isTasksEnabled,
                onCheckedChange = { onEvent(Event.OnTasksEnabledChange(it)) },
                modifier = Modifier.testTag(AiSettingsTestTags.TASKS),
            )
        }
    }
}

@Composable
private fun BriefingSection(state: State, onEvent: (Event) -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        modifier = Modifier.padding(horizontal = BoltTheme.spacings.double),
    ) {
        TextTitleMedium(text = stringResource(R.string.ai_internal_briefing_settings_title))
        TextBodyMedium(text = stringResource(R.string.ai_internal_briefing_settings_text))
        SwitchInput(
            text = stringResource(R.string.ai_internal_briefing_settings_enabled),
            checked = state.briefingEnabled,
            onCheckedChange = { onEvent(Event.OnBriefingEnabledChange(it)) },
            modifier = Modifier.testTag(AiSettingsTestTags.BRIEFING_ENABLED),
        )
        TextFieldOutlinedSelect(
            options = HOUR_OPTIONS,
            selectedOption = state.briefingHour,
            onValueChange = { onEvent(Event.OnBriefingHourChange(it)) },
            optionToStringTransformation = { "%02d".format(it) },
            label = stringResource(R.string.ai_internal_briefing_settings_hour),
            isEnabled = state.briefingEnabled,
            modifier = Modifier.testTag(AiSettingsTestTags.BRIEFING_HOUR),
        )
        TextFieldOutlinedSelect(
            options = MINUTE_OPTIONS,
            selectedOption = state.briefingMinute,
            onValueChange = { onEvent(Event.OnBriefingMinuteChange(it)) },
            optionToStringTransformation = { "%02d".format(it) },
            label = stringResource(R.string.ai_internal_briefing_settings_minute),
            isEnabled = state.briefingEnabled,
            modifier = Modifier.testTag(AiSettingsTestTags.BRIEFING_MINUTE),
        )
    }
}

private val HOUR_OPTIONS: ImmutableList<Int> = (DailyBriefingSettings.FIRST_HOUR..DailyBriefingSettings.LAST_HOUR)
    .toList()
    .toImmutableList()
private val MINUTE_OPTIONS: ImmutableList<Int> = (DailyBriefingSettings.FIRST_MINUTE..DailyBriefingSettings.LAST_MINUTE)
    .toList()
    .toImmutableList()

@Composable
private fun TelegramSection(state: State, onEvent: (Event) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default)) {
        Column(
            verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
            modifier = Modifier.padding(horizontal = BoltTheme.spacings.double),
        ) {
            TextTitleMedium(text = stringResource(R.string.ai_internal_telegram_section_title))
            TextBodyMedium(text = stringResource(R.string.ai_internal_telegram_section_text))
        }
        SwitchInput(
            text = stringResource(R.string.ai_internal_telegram_enabled),
            checked = state.telegramEnabled,
            onCheckedChange = { onEvent(Event.OnTelegramEnabledChange(it)) },
            modifier = Modifier.testTag(AiSettingsTestTags.TELEGRAM_ENABLED),
        )
        TextFieldOutlinedPassword(
            value = state.telegramBotToken,
            onValueChange = { onEvent(Event.OnTelegramBotTokenChange(it)) },
            label = stringResource(R.string.ai_internal_telegram_token),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = BoltTheme.spacings.double)
                .testTag(AiSettingsTestTags.TELEGRAM_TOKEN),
        )
        TextInput(
            onTextChange = { onEvent(Event.OnTelegramChatIdChange(it)) },
            text = state.telegramChatId,
            label = stringResource(R.string.ai_internal_telegram_chat_id),
            modifier = Modifier.testTag(AiSettingsTestTags.TELEGRAM_CHAT_ID),
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
            modifier = Modifier.padding(horizontal = BoltTheme.spacings.double),
        ) {
            ButtonOutlined(
                text = stringResource(R.string.ai_internal_telegram_test),
                onClick = { onEvent(Event.OnTelegramTestClick) },
                enabled = state.telegramTest != TelegramTest.Running,
                modifier = Modifier.testTag(AiSettingsTestTags.TELEGRAM_TEST),
            )
            telegramTestMessage(state.telegramTest)?.let { message ->
                TextBodyMedium(
                    text = message,
                    modifier = Modifier.testTag(AiSettingsTestTags.TELEGRAM_TEST_RESULT),
                )
            }
        }
    }
}

@Composable
private fun telegramTestMessage(test: TelegramTest): String? = when (test) {
    TelegramTest.Idle -> null

    TelegramTest.Running -> stringResource(R.string.ai_internal_telegram_test_running)

    TelegramTest.Success -> stringResource(R.string.ai_internal_telegram_test_success)

    TelegramTest.NotConfigured -> stringResource(R.string.ai_internal_telegram_error_not_configured)

    is TelegramTest.Failure -> stringResource(
        when (test.reason) {
            TelegramFailure.Network -> R.string.ai_internal_telegram_error_network
            TelegramFailure.Unauthorized -> R.string.ai_internal_telegram_error_unauthorized
            TelegramFailure.RateLimited -> R.string.ai_internal_telegram_error_rate_limited
            TelegramFailure.Server -> R.string.ai_internal_telegram_error_server
            TelegramFailure.InvalidResponse -> R.string.ai_internal_telegram_error_invalid_response
        },
    )
}

@Composable
private fun AutoCalendarEntry(onClick: () -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
        modifier = Modifier.padding(horizontal = BoltTheme.spacings.double),
    ) {
        TextTitleMedium(text = stringResource(R.string.ai_internal_autocal_entry_title))
        TextBodyMedium(text = stringResource(R.string.ai_internal_autocal_entry_text))
        ButtonOutlined(
            text = stringResource(R.string.ai_internal_autocal_entry_title),
            onClick = onClick,
            modifier = Modifier.testTag(AiSettingsTestTags.AUTO_CALENDAR),
        )
    }
}

@Composable
private fun AiSettingsActions(
    state: State,
    onEvent: (Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = BoltTheme.spacings.double),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default)) {
            ButtonFilled(
                text = stringResource(R.string.ai_internal_settings_save),
                onClick = { onEvent(Event.OnSaveClick) },
                modifier = Modifier.testTag(AiSettingsTestTags.SAVE),
            )
            ButtonOutlined(
                text = stringResource(R.string.ai_internal_settings_test),
                onClick = { onEvent(Event.OnTestConnectionClick) },
                enabled = state.connectionTest != ConnectionTest.Running,
                modifier = Modifier.testTag(AiSettingsTestTags.TEST_CONNECTION),
            )
        }
        if (state.isSaved) {
            TextBodyMedium(text = stringResource(R.string.ai_internal_settings_saved))
        }
        connectionTestMessage(state.connectionTest)?.let { message ->
            TextBodyMedium(
                text = message,
                modifier = Modifier.testTag(AiSettingsTestTags.TEST_RESULT),
            )
        }
    }
}

@Composable
private fun connectionTestMessage(connectionTest: ConnectionTest): String? = when (connectionTest) {
    ConnectionTest.Idle -> null
    ConnectionTest.Running -> stringResource(R.string.ai_internal_settings_test_running)
    ConnectionTest.Success -> stringResource(R.string.ai_internal_settings_test_success)
    is ConnectionTest.Failure -> aiErrorMessage(connectionTest.error)
}

internal object AiSettingsTestTags {
    const val ENABLED = "AiSettingsEnabled"
    const val THREAD_SUMMARY = "AiSettingsThreadSummary"
    const val QUICK_REPLIES = "AiSettingsQuickReplies"
    const val TASKS = "AiSettingsTasks"
    const val BRIEFING_ENABLED = "AiSettingsBriefingEnabled"
    const val BRIEFING_HOUR = "AiSettingsBriefingHour"
    const val BRIEFING_MINUTE = "AiSettingsBriefingMinute"
    const val BASE_URL = "AiSettingsBaseUrl"
    const val MODEL = "AiSettingsModel"
    const val API_KEY = "AiSettingsApiKey"
    const val AUTO_CALENDAR = "AiSettingsAutoCalendar"
    const val USAGE = "AiSettingsUsage"
    const val RULES = "AiSettingsRules"
    const val USAGE_WARNING = "AiSettingsUsageWarning"
    const val TELEGRAM_ENABLED = "AiSettingsTelegramEnabled"
    const val TELEGRAM_TOKEN = "AiSettingsTelegramToken"
    const val TELEGRAM_CHAT_ID = "AiSettingsTelegramChatId"
    const val TELEGRAM_TEST = "AiSettingsTelegramTest"
    const val TELEGRAM_TEST_RESULT = "AiSettingsTelegramTestResult"
    const val SAVE = "AiSettingsSave"
    const val TEST_CONNECTION = "AiSettingsTestConnection"
    const val TEST_RESULT = "AiSettingsTestResult"
}

@PreviewLightDark
@Composable
private fun AiSettingsContentPreview() {
    PreviewWithThemes {
        AiSettingsContent(
            state = State(isEnabled = true, connectionTest = ConnectionTest.Success),
            onEvent = {},
            showTelegram = true,
            showQuickReplies = true,
            showTasks = true,
            showBriefing = true,
        )
    }
}
