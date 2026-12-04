package net.thunderbird.feature.ai.internal

import java.time.LocalDateTime
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import net.thunderbird.feature.ai.AiBillExtractor
import net.thunderbird.feature.ai.AiComposeAssistant
import net.thunderbird.feature.ai.AiFeatureAvailability
import net.thunderbird.feature.ai.AiMeetingExtractor
import net.thunderbird.core.featureflag.FeatureFlagProvider
import net.thunderbird.core.featureflag.keys.GeneratedFeatureFlagKey
import net.thunderbird.feature.ai.AiMessageSummary
import net.thunderbird.feature.ai.contact.AiContactPanel
import net.thunderbird.feature.ai.AiMessageTextSummarizer
import net.thunderbird.feature.ai.AiQuickReplySuggestions
import net.thunderbird.feature.ai.AiTaskExtractor
import net.thunderbird.feature.ai.AiTextGenerator
import net.thunderbird.feature.ai.attachment.AiAttachmentSummary
import net.thunderbird.feature.ai.briefing.DailyBriefingSettingsRepository
import net.thunderbird.feature.ai.internal.attachment.AiAttachmentViewModel
import net.thunderbird.feature.ai.internal.attachment.AndroidPdfTextReader
import net.thunderbird.feature.ai.internal.attachment.AttachmentTextExtractor
import net.thunderbird.feature.ai.internal.attachment.DefaultAiAttachmentSummary
import net.thunderbird.feature.ai.internal.attachment.DefaultAttachmentTextExtractor
import net.thunderbird.feature.ai.internal.autocalendar.AutoCalendarHistoryViewModel
import net.thunderbird.feature.ai.internal.autocalendar.AutoCalendarSettingsViewModel
import net.thunderbird.feature.ai.internal.backup.AndroidBackupFileGateway
import net.thunderbird.feature.ai.internal.backup.BackupCipher
import net.thunderbird.feature.ai.internal.backup.BackupFileGateway
import net.thunderbird.feature.ai.internal.backup.BackupViewModel
import net.thunderbird.feature.ai.internal.backup.DefaultMandaiBackupRepository
import net.thunderbird.feature.ai.internal.backup.MandaiBackupRepository
import net.thunderbird.feature.ai.internal.backup.MandaiBackupSerializer
import net.thunderbird.feature.ai.internal.backup.Pbkdf2AesGcmBackupCipher
import net.thunderbird.feature.ai.internal.bill.DefaultAiBillExtractor
import net.thunderbird.feature.ai.internal.briefing.BriefingClock
import net.thunderbird.feature.ai.internal.briefing.BriefingViewModel
import net.thunderbird.feature.ai.internal.briefing.DailyBriefingConfigStore
import net.thunderbird.feature.ai.internal.briefing.DefaultBriefingClock
import net.thunderbird.feature.ai.internal.briefing.DefaultDailyBriefingConfigStore
import net.thunderbird.feature.ai.internal.briefing.DefaultDailyBriefingSettingsRepository
import net.thunderbird.feature.ai.internal.calendar.AiCalendarViewModel
import net.thunderbird.feature.ai.internal.client.AiChatClient
import net.thunderbird.feature.ai.internal.client.OpenAiCompatibleChatClient
import net.thunderbird.feature.ai.internal.compose.AiComposeViewModel
import net.thunderbird.feature.ai.internal.compose.DefaultAiComposeAssistant
import net.thunderbird.feature.ai.internal.compose.LocalDateTimeProvider
import net.thunderbird.feature.ai.internal.copilot.CopilotAskViewModel
import net.thunderbird.feature.ai.internal.copilot.CopilotDigestViewModel
import net.thunderbird.feature.ai.internal.copilot.CopilotViewModel
import net.thunderbird.feature.ai.internal.focus.DefaultFocusConfigStore
import net.thunderbird.feature.ai.internal.focus.DefaultFocusStore
import net.thunderbird.feature.ai.internal.focus.DefaultFocusUrgencyClassifier
import net.thunderbird.feature.ai.internal.focus.FocusConfigStore
import net.thunderbird.feature.ai.internal.focus.FocusViewModel
import net.thunderbird.feature.ai.internal.meeting.DefaultAiMeetingExtractor
import net.thunderbird.feature.ai.internal.navigation.DefaultAiSettingsNavigation
import net.thunderbird.feature.ai.internal.navigation.DefaultAutoCalendarNavigation
import net.thunderbird.feature.ai.internal.navigation.DefaultCopilotNavigation
import net.thunderbird.feature.ai.internal.navigation.DefaultDailyBriefingNavigation
import net.thunderbird.feature.ai.internal.navigation.DefaultFocusNavigation
import net.thunderbird.feature.ai.internal.navigation.DefaultMandaiBackupNavigation
import net.thunderbird.feature.ai.internal.contact.ConfigContactSummaryCache
import net.thunderbird.feature.ai.internal.contact.ContactPanelViewModel
import net.thunderbird.feature.ai.internal.contact.ContactSummaryCache
import net.thunderbird.feature.ai.internal.contact.ContactSummaryConfigStore
import net.thunderbird.feature.ai.internal.contact.DefaultAiContactPanel
import net.thunderbird.feature.ai.internal.contact.DefaultContactSummaryConfigStore
import net.thunderbird.feature.ai.internal.navigation.DefaultWeeklyReportNavigation
import net.thunderbird.feature.ai.internal.quickreply.AiQuickReplyViewModel
import net.thunderbird.feature.ai.internal.quickreply.DefaultAiQuickReplySuggestions
import net.thunderbird.feature.ai.internal.quickreply.DefaultQuickReplyCache
import net.thunderbird.feature.ai.internal.quickreply.QuickReplyCache
import net.thunderbird.feature.ai.internal.report.DefaultWeeklyReportAvailability
import net.thunderbird.feature.ai.internal.report.DefaultWeeklyReportConfigStore
import net.thunderbird.feature.ai.internal.report.DefaultWeeklyReportSettingsRepository
import net.thunderbird.feature.ai.internal.report.WeeklyReportConfigStore
import net.thunderbird.feature.ai.internal.report.WeeklyReportLoader
import net.thunderbird.feature.ai.internal.report.WeeklyReportLoading
import net.thunderbird.feature.ai.internal.report.WeeklyReportViewModel
import net.thunderbird.feature.ai.internal.rule.AiRuleInterpreter
import net.thunderbird.feature.ai.internal.rule.AiRulesViewModel
import net.thunderbird.feature.ai.internal.rule.DefaultAiRuleInterpreter
import net.thunderbird.feature.ai.internal.rule.DefaultAiRuleSemanticClassifier
import net.thunderbird.feature.ai.internal.search.AiSearchViewModel
import net.thunderbird.feature.ai.internal.search.DefaultAiSearchAssistant
import net.thunderbird.feature.ai.internal.settings.AiSettingsConfigStore
import net.thunderbird.feature.ai.internal.settings.AiSettingsRepository
import net.thunderbird.feature.ai.internal.settings.AndroidKeystoreSecretCipher
import net.thunderbird.feature.ai.internal.settings.DefaultAiSettingsConfigStore
import net.thunderbird.feature.ai.internal.settings.DefaultAiSettingsRepository
import net.thunderbird.feature.ai.internal.settings.SecretCipher
import net.thunderbird.feature.ai.internal.signature.DefaultSignatureAiSuggester
import net.thunderbird.feature.ai.internal.summary.AiConsentConfigStore
import net.thunderbird.feature.ai.internal.summary.AiConsentRepository
import net.thunderbird.feature.ai.internal.summary.AiSummaryViewModel
import net.thunderbird.feature.ai.internal.summary.DefaultAiConsentConfigStore
import net.thunderbird.feature.ai.internal.summary.DefaultAiConsentRepository
import net.thunderbird.feature.ai.internal.summary.DefaultAiMessageSummary
import net.thunderbird.feature.ai.internal.summary.DefaultAiMessageTextSummarizer
import net.thunderbird.feature.ai.internal.task.DefaultAiTaskExtractor
import net.thunderbird.feature.ai.internal.task.TaskListViewModel
import net.thunderbird.feature.ai.internal.telegram.DefaultTelegramMessaging
import net.thunderbird.feature.ai.internal.telegram.DefaultTelegramStateConfigStore
import net.thunderbird.feature.ai.internal.telegram.DefaultTelegramStateStore
import net.thunderbird.feature.ai.internal.telegram.ResourceTelegramTextProvider
import net.thunderbird.feature.ai.internal.telegram.TelegramBotClient
import net.thunderbird.feature.ai.internal.telegram.TelegramClient
import net.thunderbird.feature.ai.internal.telegram.TelegramStateConfigStore
import net.thunderbird.feature.ai.internal.telegram.TelegramStateStore
import net.thunderbird.feature.ai.internal.telegram.TelegramTextProvider
import net.thunderbird.feature.ai.internal.thread.AiThreadSummaryCache
import net.thunderbird.feature.ai.internal.thread.AiThreadSummaryViewModel
import net.thunderbird.feature.ai.internal.thread.InMemoryAiThreadSummaryCache
import net.thunderbird.feature.ai.internal.translate.AiTranslateViewModel
import net.thunderbird.feature.ai.internal.translate.DeviceLanguageProvider
import net.thunderbird.feature.ai.internal.ui.AiSettingsViewModel
import net.thunderbird.feature.ai.internal.usage.AiPriceTable
import net.thunderbird.feature.ai.internal.usage.AiUsageConfigStore
import net.thunderbird.feature.ai.internal.usage.AiUsageNotifier
import net.thunderbird.feature.ai.internal.usage.AiUsageRecorder
import net.thunderbird.feature.ai.internal.usage.AiUsageRepository
import net.thunderbird.feature.ai.internal.usage.AiUsageViewModel
import net.thunderbird.feature.ai.internal.usage.AndroidAiUsageNotifier
import net.thunderbird.feature.ai.internal.usage.DefaultAiUsageConfigStore
import net.thunderbird.feature.ai.internal.usage.DefaultAiUsageRecorder
import net.thunderbird.feature.ai.internal.usage.DefaultAiUsageRepository
import net.thunderbird.feature.ai.internal.voice.AndroidVoiceSpeaker
import net.thunderbird.feature.ai.internal.voice.ResourceVoiceTextProvider
import net.thunderbird.feature.ai.internal.voice.VoiceCommandExecutor
import net.thunderbird.feature.ai.internal.voice.VoiceSpeaker
import net.thunderbird.feature.ai.internal.voice.VoiceTextProvider
import net.thunderbird.feature.ai.navigation.AiSettingsNavigation
import net.thunderbird.feature.ai.navigation.AutoCalendarNavigation
import net.thunderbird.feature.ai.navigation.CopilotNavigation
import net.thunderbird.feature.ai.navigation.DailyBriefingNavigation
import net.thunderbird.feature.ai.navigation.FocusNavigation
import net.thunderbird.feature.ai.navigation.MandaiBackupNavigation
import net.thunderbird.feature.ai.navigation.WeeklyReportNavigation
import net.thunderbird.feature.ai.report.WeeklyReportAvailability
import net.thunderbird.feature.ai.report.WeeklyReportSettingsRepository
import net.thunderbird.feature.ai.search.AiSearchAssistant
import net.thunderbird.feature.ai.telegram.TelegramMessaging
import net.thunderbird.feature.focus.FocusController
import net.thunderbird.feature.focus.FocusStore
import net.thunderbird.feature.focus.FocusUrgencyClassifier
import net.thunderbird.feature.mail.message.rule.MailRuleStore
import net.thunderbird.feature.mail.message.rule.RuleEngine
import net.thunderbird.feature.mail.message.rule.RuleHistoryStore
import net.thunderbird.feature.mail.message.rule.RuleSemanticClassifier
import net.thunderbird.feature.mail.message.signature.SignatureAiSuggester
import okhttp3.OkHttpClient
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

private const val READ_TIMEOUT_SECONDS = 120L
private const val TELEGRAM_READ_TIMEOUT_SECONDS = 30L

val featureAiModule = module {
    factory<AiFeatureAvailability> {
        DefaultAiFeatureAvailability(featureFlagProvider = get())
    }

    single<SecretCipher> { AndroidKeystoreSecretCipher() }
    single<AiSettingsConfigStore> { DefaultAiSettingsConfigStore(provider = get()) }
    single<AiSettingsRepository> {
        DefaultAiSettingsRepository(configStore = get(), secretCipher = get())
    }
    single<DailyBriefingConfigStore> { DefaultDailyBriefingConfigStore(provider = get()) }
    single<DailyBriefingSettingsRepository> {
        DefaultDailyBriefingSettingsRepository(configStore = get())
    }

    single<BackupCipher> { Pbkdf2AesGcmBackupCipher() }
    single { MandaiBackupSerializer() }
    single<BackupFileGateway> { AndroidBackupFileGateway(context = get()) }
    single<MandaiBackupRepository> {
        DefaultMandaiBackupRepository(
            aiSettingsRepository = get(),
            autoCalendarSettingsRepository = get(),
            autoCalendarEntryStore = get(),
            taskSettingsRepository = get(),
            emailTaskStore = get(),
            replyTemplateStore = get(),
            followUpReminderStore = get(),
            briefingSettingsRepository = get(),
            mailRuleStore = get(),
            signatureStore = get(),
            signatureAccountSource = get(),
            subscriptionHistoryStore = get(),
            focusStore = get(),
            weeklyReportSettingsRepository = get(),
            cipher = get(),
            serializer = get(),
        )
    }
    viewModel { BackupViewModel(repository = get(), fileGateway = get()) }

    single<AiPriceTable> { AiPriceTable() }
    single<AiUsageConfigStore> { DefaultAiUsageConfigStore(provider = get()) }
    single<AiUsageRepository> { DefaultAiUsageRepository(configStore = get()) }
    single<AiUsageNotifier> { AndroidAiUsageNotifier(context = get()) }
    // Always records: the monthly cap is enforced from these totals, so the "ai_usage" flag (which only shows the
    // report screen) must not stop the spending from being counted.
    single<AiUsageRecorder> {
        DefaultAiUsageRecorder(
            repository = get(),
            priceTable = get(),
        )
    }

    single<AiChatClient> {
        OpenAiCompatibleChatClient(
            okHttpClient = OkHttpClient.Builder()
                .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .build(),
            ioDispatcher = Dispatchers.IO,
            usageRecorder = get(),
        )
    }
    factory<AiTextGenerator> {
        DefaultAiTextGenerator(
            availability = get(),
            settingsRepository = get(),
            chatClient = get(),
            usageRepository = get(),
            usageNotifier = get(),
        )
    }

    single<AiSettingsNavigation> { DefaultAiSettingsNavigation() }
    single<AutoCalendarNavigation> { DefaultAutoCalendarNavigation() }
    single<DailyBriefingNavigation> { DefaultDailyBriefingNavigation() }
    single<MandaiBackupNavigation> { DefaultMandaiBackupNavigation() }
    single<FocusNavigation> { DefaultFocusNavigation() }
    viewModel {
        FocusViewModel(
            store = get(),
            controller = get(),
            actions = get(),
            mailbox = get(),
            context = get(),
        )
    }
    single<BriefingClock> { DefaultBriefingClock() }
    single<WeeklyReportConfigStore> { DefaultWeeklyReportConfigStore(provider = get()) }
    single<WeeklyReportSettingsRepository> { DefaultWeeklyReportSettingsRepository(configStore = get()) }
    single<WeeklyReportAvailability> { DefaultWeeklyReportAvailability(featureFlagProvider = get()) }
    single<WeeklyReportNavigation> { DefaultWeeklyReportNavigation() }
    single<WeeklyReportLoading> {
        WeeklyReportLoader(
            mailSource = get(),
            taskStore = get(),
            subscriptionHistory = get(),
            ruleHistory = get(),
            usageRepository = get(),
        )
    }
    single<ContactSummaryConfigStore> { DefaultContactSummaryConfigStore(provider = get()) }
    single<ContactSummaryCache> { ConfigContactSummaryCache(store = get()) }
    single<AiContactPanel> { DefaultAiContactPanel() }
    viewModel { (address: String) ->
        ContactPanelViewModel(
            address = address,
            mailSource = get(),
            taskStore = get(),
            entryStore = get(),
            summaryCache = get(),
            focusStore = get(),
            isFocusEnabled = {
                get<FeatureFlagProvider>().provide(GeneratedFeatureFlagKey.FOCUS_MODE).isEnabled()
            },
            textGenerator = get(),
            availability = get(),
            consentRepository = get(),
            clock = get(),
        )
    }
    viewModel {
        WeeklyReportViewModel(
            loader = get(),
            textGenerator = get(),
            availability = get(),
            consentRepository = get(),
            clock = get(),
            settingsRepository = get(),
        )
    }
    viewModel {
        BriefingViewModel(
            entryStore = get(),
            mailbox = get(),
            followUpStore = get(),
            taskStore = get(),
            textGenerator = get(),
            availability = get(),
            consentRepository = get(),
            clock = get(),
        )
    }
    viewModel {
        AutoCalendarSettingsViewModel(
            settingsRepository = get(),
            calendarWriter = get(),
            calendarPermission = get(),
        )
    }
    viewModel {
        AutoCalendarHistoryViewModel(entryStore = get(), actions = get(), notifier = get())
    }
    single<CopilotNavigation> { DefaultCopilotNavigation() }
    single<VoiceSpeaker> { AndroidVoiceSpeaker(context = get()) }
    single<VoiceTextProvider> { ResourceVoiceTextProvider(context = get()) }
    single {
        VoiceCommandExecutor(
            mailbox = get(),
            entryStore = get(),
            followUpStore = get(),
            taskStore = get(),
            clock = get(),
            voiceTextProvider = get(),
            textGenerator = get(),
        )
    }
    viewModel { CopilotViewModel(mailbox = get()) }
    viewModel {
        CopilotDigestViewModel(
            mailbox = get(),
            availability = get(),
            settingsRepository = get(),
            consentRepository = get(),
            textGenerator = get(),
        )
    }
    viewModel {
        CopilotAskViewModel(
            availability = get(),
            settingsRepository = get(),
            consentRepository = get(),
            textGenerator = get(),
            mailbox = get(),
            voiceCommandExecutor = get(),
        )
    }
    viewModel {
        AiSettingsViewModel(
            settingsRepository = get(),
            chatClient = get(),
            telegramMessaging = get(),
            telegramScheduler = get(),
            tasksSettingsRepository = get(),
            briefingSettingsRepository = get(),
            usageRepository = get(),
        )
    }
    viewModel {
        AiUsageViewModel(
            usageRepository = get(),
            settingsRepository = get(),
        )
    }

    single<TelegramClient> {
        TelegramBotClient(
            okHttpClient = OkHttpClient.Builder()
                .readTimeout(TELEGRAM_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .build(),
            ioDispatcher = Dispatchers.IO,
        )
    }
    single<TelegramStateConfigStore> { DefaultTelegramStateConfigStore(provider = get()) }
    single<TelegramStateStore> { DefaultTelegramStateStore(configStore = get()) }
    single<TelegramTextProvider> { ResourceTelegramTextProvider(context = get()) }
    single<TelegramMessaging> {
        DefaultTelegramMessaging(
            availability = get(),
            settingsRepository = get(),
            client = get(),
            stateStore = get(),
            textProvider = get(),
        )
    }

    single<AiConsentConfigStore> { DefaultAiConsentConfigStore(provider = get()) }
    single<AiConsentRepository> { DefaultAiConsentRepository(configStore = get()) }
    single<SignatureAiSuggester> {
        DefaultSignatureAiSuggester(
            textGenerator = get(),
            consentRepository = get(),
        )
    }
    single<AiMessageSummary> { DefaultAiMessageSummary() }
    single<AttachmentTextExtractor> {
        DefaultAttachmentTextExtractor(pdfTextReader = AndroidPdfTextReader(context = get()))
    }
    single<AiAttachmentSummary> { DefaultAiAttachmentSummary() }
    viewModel {
        AiAttachmentViewModel(
            availability = get(),
            settingsRepository = get(),
            consentRepository = get(),
            usageRepository = get(),
            textGenerator = get(),
            textExtractor = get(),
        )
    }
    single<AiMessageTextSummarizer> {
        DefaultAiMessageTextSummarizer(
            availability = get(),
            settingsRepository = get(),
            consentRepository = get(),
            textGenerator = get(),
        )
    }
    single<AiBillExtractor> {
        DefaultAiBillExtractor(
            availability = get(),
            settingsRepository = get(),
            consentRepository = get(),
            textGenerator = get(),
        )
    }
    single<AiMeetingExtractor> {
        DefaultAiMeetingExtractor(
            availability = get(),
            settingsRepository = get(),
            consentRepository = get(),
            textGenerator = get(),
        )
    }
    single<AiTaskExtractor> {
        DefaultAiTaskExtractor(
            availability = get(),
            settingsRepository = get(),
            consentRepository = get(),
            textGenerator = get(),
        )
    }
    viewModel { TaskListViewModel(store = get()) }
    viewModel {
        AiSummaryViewModel(
            availability = get(),
            settingsRepository = get(),
            consentRepository = get(),
            textGenerator = get(),
            backgroundDispatcher = Dispatchers.Default,
        )
    }

    viewModel {
        AiCalendarViewModel(
            availability = get(),
            settingsRepository = get(),
            consentRepository = get(),
            textGenerator = get(),
            localDateTimeProvider = get(),
            backgroundDispatcher = Dispatchers.Default,
        )
    }

    single<AiThreadSummaryCache> { InMemoryAiThreadSummaryCache() }
    viewModel {
        AiThreadSummaryViewModel(
            availability = get(),
            settingsRepository = get(),
            consentRepository = get(),
            textGenerator = get(),
            cache = get(),
            backgroundDispatcher = Dispatchers.Default,
        )
    }

    single<QuickReplyCache> { DefaultQuickReplyCache() }
    single<AiQuickReplySuggestions> { DefaultAiQuickReplySuggestions() }
    viewModel {
        AiQuickReplyViewModel(
            availability = get(),
            settingsRepository = get(),
            consentRepository = get(),
            textGenerator = get(),
            cache = get(),
            backgroundDispatcher = Dispatchers.Default,
        )
    }

    single<DeviceLanguageProvider> {
        DeviceLanguageProvider { Locale.getDefault().getDisplayLanguage(Locale.ENGLISH) }
    }
    viewModel {
        AiTranslateViewModel(
            availability = get(),
            settingsRepository = get(),
            consentRepository = get(),
            textGenerator = get(),
            deviceLanguageProvider = get(),
            backgroundDispatcher = Dispatchers.Default,
        )
    }

    single<FocusConfigStore> { DefaultFocusConfigStore(provider = get()) }
    single<FocusStore> { DefaultFocusStore(configStore = get()) }
    single { FocusController(store = get()) }
    single<FocusUrgencyClassifier> {
        DefaultFocusUrgencyClassifier(
            availability = get(),
            settingsRepository = get(),
            consentRepository = get(),
            textGenerator = get(),
        )
    }

    single<AiRuleInterpreter> { DefaultAiRuleInterpreter(textGenerator = get()) }
    single<RuleSemanticClassifier> {
        DefaultAiRuleSemanticClassifier(
            availability = get(),
            settingsRepository = get(),
            consentRepository = get(),
            textGenerator = get(),
        )
    }
    viewModel {
        AiRulesViewModel(
            interpreter = get(),
            ruleStore = get<MailRuleStore>(),
            historyStore = get<RuleHistoryStore>(),
            engine = get<RuleEngine>(),
        )
    }

    single<AiComposeAssistant> { DefaultAiComposeAssistant() }
    single<AiSearchAssistant> { DefaultAiSearchAssistant() }
    viewModel {
        AiSearchViewModel(
            availability = get(),
            settingsRepository = get(),
            usageRepository = get(),
            textGenerator = get(),
        )
    }
    single<LocalDateTimeProvider> { LocalDateTimeProvider { LocalDateTime.now() } }
    viewModel {
        AiComposeViewModel(
            availability = get(),
            settingsRepository = get(),
            consentRepository = get(),
            textGenerator = get(),
            localDateTimeProvider = get(),
        )
    }
}
