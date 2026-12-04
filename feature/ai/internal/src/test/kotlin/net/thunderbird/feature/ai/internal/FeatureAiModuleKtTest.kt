package net.thunderbird.feature.ai.internal

import android.content.Context
import java.time.ZoneId
import kotlinx.coroutines.CoroutineDispatcher
import net.thunderbird.core.configstore.backend.ConfigBackendProvider
import net.thunderbird.core.featureflag.FeatureFlagProvider
import net.thunderbird.feature.ai.contact.ContactMailSource
import net.thunderbird.feature.ai.copilot.CopilotMailbox
import net.thunderbird.feature.ai.report.WeeklyMailSource
import net.thunderbird.feature.ai.telegram.TelegramScheduler
import net.thunderbird.feature.focus.FocusActions
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryActions
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryStore
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarNotifier
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarSettingsRepository
import net.thunderbird.feature.mail.message.autocalendar.CalendarPermission
import net.thunderbird.feature.mail.message.autocalendar.CalendarWriter
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStore
import net.thunderbird.feature.mail.message.autocalendar.TaskSettingsRepository
import net.thunderbird.feature.mail.message.followup.FollowUpReminderStore
import net.thunderbird.feature.mail.message.replytemplate.ReplyTemplateStore
import net.thunderbird.feature.mail.message.rule.MailRuleStore
import net.thunderbird.feature.mail.message.rule.RuleEngine
import net.thunderbird.feature.mail.message.rule.RuleHistoryStore
import net.thunderbird.feature.mail.message.rule.RuleSemanticClassifier
import net.thunderbird.feature.mail.message.subscription.SubscriptionHistoryStore
import okhttp3.OkHttpClient
import org.junit.Test
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.test.KoinTest
import org.koin.test.verify.verify

class FeatureAiModuleKtTest : KoinTest {

    @OptIn(KoinExperimentalAPI::class)
    @Test
    fun `should have a valid di module`() {
        featureAiModule.verify(
            extraTypes = listOf(
                FeatureFlagProvider::class,
                ConfigBackendProvider::class,
                OkHttpClient::class,
                CoroutineDispatcher::class,
                CopilotMailbox::class,
                AutoCalendarSettingsRepository::class,
                CalendarWriter::class,
                CalendarPermission::class,
                AutoCalendarEntryStore::class,
                AutoCalendarEntryActions::class,
                AutoCalendarNotifier::class,
                Context::class,
                TelegramScheduler::class,
                TaskSettingsRepository::class,
                EmailTaskStore::class,
                FollowUpReminderStore::class,
                ReplyTemplateStore::class,
                MailRuleStore::class,
                RuleHistoryStore::class,
                RuleEngine::class,
                RuleSemanticClassifier::class,
                FocusActions::class,
                ZoneId::class,
                WeeklyMailSource::class,
                ContactMailSource::class,
                String::class,
                Function0::class,
                SubscriptionHistoryStore::class,
            ),
        )
    }
}
