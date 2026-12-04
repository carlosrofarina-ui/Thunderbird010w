package com.fsck.k9.ui

import android.app.Activity
import android.content.Context
import androidx.work.WorkerParameters
import app.k9mail.core.ui.compose.common.window.FoldableStateObserver
import app.k9mail.legacy.mailstore.MessageStoreManager
import app.k9mail.legacy.message.controller.MessagingControllerMailChecker
import com.fsck.k9.controller.MessagingController
import com.fsck.k9.notification.FocusNotificationGate
import com.fsck.k9.notification.NotificationController
import com.fsck.k9.notification.NotificationExtraActionProvider
import com.fsck.k9.ui.focus.DefaultFocusActions
import com.fsck.k9.ui.focus.DefaultFocusNotificationGate
import com.fsck.k9.ui.focus.FocusBanner
import com.fsck.k9.ui.focus.FocusEndWorker
import com.fsck.k9.ui.focus.FocusExitNotifier
import com.fsck.k9.ui.focus.FocusScheduler
import com.fsck.k9.ui.autocalendar.AiBillExtractorAdapter
import com.fsck.k9.ui.autocalendar.AiMeetingExtractorAdapter
import com.fsck.k9.ui.autocalendar.AutoCalendarNotifications
import com.fsck.k9.ui.autocalendar.AutoCalendarScheduler
import com.fsck.k9.ui.autocalendar.AutoCalendarWorker
import com.fsck.k9.ui.autocalendar.LegacyAutoCalendarMailbox
import com.fsck.k9.ui.autocalendar.LegacyBillMessageSource
import com.fsck.k9.ui.briefing.DailyBriefingScheduler
import com.fsck.k9.ui.briefing.DailyBriefingWorker
import com.fsck.k9.ui.contact.LegacyContactMailSource
import com.fsck.k9.ui.copilot.LegacyCopilotMailbox
import com.fsck.k9.ui.report.LegacyWeeklyMailSource
import com.fsck.k9.ui.report.WeeklyReportScheduler
import com.fsck.k9.ui.report.WeeklyReportWorker
import com.fsck.k9.ui.tasks.AiTaskExtractorAdapter
import com.fsck.k9.ui.tasks.LegacyTaskMailbox
import com.fsck.k9.ui.tasks.TasksNotifications
import com.fsck.k9.ui.tasks.TasksScheduler
import com.fsck.k9.ui.tasks.TasksWorker
import com.fsck.k9.ui.notification.AiSummaryNotificationActionProvider
import com.fsck.k9.ui.helper.DisplayHtmlUiFactory
import com.fsck.k9.ui.helper.SizeFormatter
import com.fsck.k9.ui.messagelist.LegacyMessageListFragment
import com.fsck.k9.ui.rule.LegacyRuleActionExecutor
import com.fsck.k9.ui.rule.LegacyRuleMailbox
import com.fsck.k9.ui.rule.MailRuleScheduler
import com.fsck.k9.ui.rule.MailRuleWorker
import com.fsck.k9.ui.messagelist.MessageListFragment
import com.fsck.k9.ui.messagelist.MessageListFragmentBridgeContract
import com.fsck.k9.ui.messageview.LinkTextHandler
import com.fsck.k9.ui.followup.FollowUpScheduler
import com.fsck.k9.ui.followup.FollowUpWorker
import com.fsck.k9.ui.sendlater.SendLaterScheduler
import com.fsck.k9.ui.sendlater.SendLaterWorker
import com.fsck.k9.ui.settings.AboutViewModel
import com.fsck.k9.ui.share.ShareIntentBuilder
import com.fsck.k9.ui.telegram.TelegramAlertForwarder
import com.fsck.k9.ui.telegram.TelegramAlertsScheduler
import com.fsck.k9.ui.telegram.TelegramAlertsWorker
import com.fsck.k9.ui.snooze.SnoozeController
import com.fsck.k9.ui.snooze.SnoozeWorker
import com.fsck.k9.ui.subscription.LegacySubscriptionRepository
import com.fsck.k9.ui.subscription.LegacyUnsubscribeSender
import com.fsck.k9.ui.signature.LegacySignatureAccountSource
import net.thunderbird.core.common.inject.getList
import net.thunderbird.core.featureflag.FeatureFlagProvider
import net.thunderbird.core.featureflag.keys.GeneratedFeatureFlagKey
import net.thunderbird.feature.ai.contact.ContactMailSource
import net.thunderbird.feature.ai.copilot.CopilotMailbox
import net.thunderbird.feature.ai.report.WeeklyMailSource
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryActions
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarMailbox
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarNotifier
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarProcessor
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarScanner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import net.thunderbird.feature.focus.FocusActions
import net.thunderbird.feature.mail.message.autocalendar.BillExtractor
import net.thunderbird.feature.mail.message.autocalendar.BillMessageSource
import net.thunderbird.feature.mail.message.autocalendar.MeetingExtractor
import net.thunderbird.feature.ai.telegram.TelegramScheduler
import net.thunderbird.feature.mail.message.autocalendar.TaskExtractor
import net.thunderbird.feature.mail.message.autocalendar.TaskMailbox
import net.thunderbird.feature.mail.message.autocalendar.TaskNotifier
import net.thunderbird.feature.mail.message.autocalendar.TaskProcessor
import net.thunderbird.feature.mail.message.autocalendar.TaskScanner
import net.thunderbird.feature.mail.message.rule.MailRuleStore
import net.thunderbird.feature.mail.message.rule.RuleActionExecutor
import net.thunderbird.feature.mail.message.rule.RuleEngine
import net.thunderbird.feature.mail.message.rule.RuleMailbox
import net.thunderbird.feature.mail.message.subscription.SubscriptionRepository
import net.thunderbird.feature.mail.message.subscription.UnsubscribeSender
import net.thunderbird.feature.mail.message.signature.SignatureAccountSource
import org.koin.core.module.dsl.viewModel
import org.koin.core.qualifier.named
import org.koin.dsl.module

val uiModule = module {
    single<CopilotMailbox> {
        LegacyCopilotMailbox(accountManager = get(), messageListRepository = get(), messagingController = get())
    }
    single<SubscriptionRepository> {
        LegacySubscriptionRepository(
            accountManager = get(),
            messageListRepository = get(),
            messageRepository = get(),
            messagingController = get(),
            historyStore = get(),
        )
    }
    single<UnsubscribeSender> {
        LegacyUnsubscribeSender(
            accountManager = get(),
            messagingController = get(),
        )
    }
    single<SignatureAccountSource> {
        LegacySignatureAccountSource(accountManager = get())
    }
    single<AutoCalendarMailbox> {
        LegacyAutoCalendarMailbox(accountManager = get(), messageListRepository = get())
    }
    factory { AutoCalendarScanner(mailbox = get(), scanStore = get(), entryStore = get()) }
    single<AutoCalendarNotifier> { AutoCalendarNotifications(context = get(), telegramForwarder = get()) }
    factory { AutoCalendarEntryActions(entryStore = get(), writer = get(), settingsRepository = get()) }
    factory<BillMessageSource> { LegacyBillMessageSource(messagingController = get()) }
    factory<BillExtractor> { AiBillExtractorAdapter(aiExtractor = get()) }
    factory<MeetingExtractor> { AiMeetingExtractorAdapter(aiExtractor = get()) }
    factory {
        AutoCalendarProcessor(
            scanStore = get(),
            entryStore = get(),
            source = get(),
            extractor = get(),
            actions = get(),
            notifier = get(),
            meetingExtractor = get(),
        )
    }
    single {
        AutoCalendarScheduler(workManager = get(), settingsRepository = get(), availability = get())
    }
    factory { (parameters: WorkerParameters) ->
        AutoCalendarWorker(
            context = get(),
            parameters = parameters,
            availability = get(),
            settingsRepository = get(),
            scanner = get(),
            processor = get(),
        )
    }
    single<RuleMailbox> {
        LegacyRuleMailbox(accountManager = get(), messageListRepository = get())
    }
    factory<RuleActionExecutor> {
        LegacyRuleActionExecutor(
            accountManager = get(),
            messageStoreManager = get<MessageStoreManager>(),
            messageListRepository = get(),
            messagingController = get(),
        )
    }
    single {
        MailRuleScheduler(workManager = get(), ruleStore = get<MailRuleStore>(), availability = get())
    }
    factory { (parameters: WorkerParameters) ->
        MailRuleWorker(
            context = get(),
            parameters = parameters,
            availability = get(),
            ruleStore = get<MailRuleStore>(),
            engine = get<RuleEngine>(),
        )
    }
    single<TaskMailbox> {
        LegacyTaskMailbox(accountManager = get(), messageListRepository = get())
    }
    factory { TaskScanner(mailbox = get(), scanStore = get()) }
    single<TaskNotifier> { TasksNotifications(context = get()) }
    factory<TaskExtractor> { AiTaskExtractorAdapter(aiExtractor = get()) }
    factory {
        TaskProcessor(
            scanStore = get(),
            taskStore = get(),
            source = get(),
            extractor = get(),
        )
    }
    single {
        TasksScheduler(workManager = get(), settingsRepository = get(), availability = get())
    }
    factory { (parameters: WorkerParameters) ->
        TasksWorker(
            context = get(),
            parameters = parameters,
            availability = get(),
            settingsRepository = get(),
            scanner = get(),
            processor = get(),
            taskStore = get(),
            notifier = get(),
        )
    }
    single<NotificationExtraActionProvider> {
        AiSummaryNotificationActionProvider(context = get(), featureFlagProvider = get(), summarizer = get())
    }
    single { FocusScheduler(workManager = get(), featureFlagProvider = get()) }
    single {
        FocusExitNotifier(
            context = get(),
            notificationManager = get(),
            resourceProvider = get(),
            controller = get(),
        )
    }
    single {
        FocusBanner(featureFlagProvider = get(), store = get(), controller = get(), actions = get())
    }
    single<FocusActions> {
        DefaultFocusActions(controller = get(), scheduler = get(), exitNotifier = get())
    }
    single<FocusNotificationGate> {
        DefaultFocusNotificationGate(
            featureFlagProvider = get(),
            controller = get(),
            store = get(),
            classifier = get(),
            exitNotifier = get(),
            notificationController = lazy { get<NotificationController>() },
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        )
    }
    factory { (parameters: WorkerParameters) ->
        FocusEndWorker(context = get(), parameters = parameters, exitNotifier = get())
    }
    single { SendLaterScheduler(scheduledSendStore = get(), workManager = get()) }
    factory { (parameters: WorkerParameters) ->
        SendLaterWorker(
            context = get(),
            parameters = parameters,
            scheduledSendStore = get(),
            messagingController = get(),
        )
    }
    single {
        DailyBriefingScheduler(
            workManager = get(),
            settingsRepository = get(),
            availability = get(),
        )
    }
    factory { (parameters: WorkerParameters) ->
        DailyBriefingWorker(
            context = get(),
            parameters = parameters,
            availability = get(),
            settingsRepository = get(),
            notificationResourceProvider = get(),
            notificationManager = get(),
        )
    }
    single<ContactMailSource> {
        LegacyContactMailSource(
            accountManager = get(),
            messageStoreManager = get(),
            followUpReminderStore = get(),
        )
    }
    single<WeeklyMailSource> {
        LegacyWeeklyMailSource(
            accountManager = get(),
            messageStoreManager = get(),
            followUpReminderStore = get(),
        )
    }
    single {
        WeeklyReportScheduler(
            workManager = get(),
            settingsRepository = get(),
            availability = get(),
        )
    }
    factory { (parameters: WorkerParameters) ->
        WeeklyReportWorker(
            context = get(),
            parameters = parameters,
            availability = get(),
            settingsRepository = get(),
            notificationResourceProvider = get(),
            notificationManager = get(),
        )
    }
    single { FollowUpScheduler(followUpReminderStore = get(), workManager = get()) }
    factory { (parameters: WorkerParameters) ->
        FollowUpWorker(
            context = get(),
            parameters = parameters,
            followUpReminderStore = get(),
            messageStoreManager = get(),
            accountManager = get(),
            notificationActionCreator = get(),
            notificationResourceProvider = get(),
            notificationManager = get(),
            telegramForwarder = get(),
        )
    }
    single { TelegramAlertForwarder(messaging = get()) }
    single<TelegramScheduler> { TelegramAlertsScheduler(workManager = get()) }
    factory { (parameters: WorkerParameters) ->
        TelegramAlertsWorker(
            context = get(),
            parameters = parameters,
            messaging = get(),
            mailbox = get(),
        )
    }
    single {
        SnoozeController(snoozedMessageStore = get(), messageListRepository = get(), workManager = get())
    }
    factory { (parameters: WorkerParameters) ->
        SnoozeWorker(
            context = get(),
            parameters = parameters,
            snoozedMessageStore = get(),
            messageListRepository = get(),
            accountManager = get(),
            notificationChannelManager = get(),
            notificationActionCreator = get(),
            notificationResourceProvider = get(),
            notificationManager = get(),
        )
    }
    factory {
        DisplayHtmlUiFactory(
            cssClassNameProvider = get(),
            cssStyleProviders = getList(),
            messageReaderHtmlSettingsProvider = get(),
            messageComposerHtmlSettingsProvider = get(),
        )
    }
    single<MessagingControllerMailChecker> { get<MessagingController>() }
    viewModel { AboutViewModel(appVersionProvider = get()) }
    factory(named("MessageView")) { get<DisplayHtmlUiFactory>().createForMessageView() }
    factory { (context: Context) -> SizeFormatter(context.resources) }
    factory { ShareIntentBuilder(resourceProvider = get(), textPartFinder = get(), quoteDateFormatter = get()) }
    factory { LinkTextHandler(context = get(), clipboardManager = get()) }
    factory { (activity: Activity) ->
        FoldableStateObserver(activity = activity, logger = get())
    }
    factory<MessageListFragmentBridgeContract.Factory> {
        val featureFlagProvider = get<FeatureFlagProvider>()
        if (featureFlagProvider.provide(GeneratedFeatureFlagKey.ENABLE_MESSAGE_LIST_NEW_STATE).isEnabled()) {
            MessageListFragment.Factory
        } else {
            LegacyMessageListFragment.Factory
        }
    }
}
