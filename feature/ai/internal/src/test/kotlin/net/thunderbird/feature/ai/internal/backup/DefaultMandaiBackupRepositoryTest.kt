package net.thunderbird.feature.ai.internal.backup

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.containsExactly
import assertk.assertions.doesNotContain
import assertk.assertions.hasSize
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isInstanceOf
import assertk.assertions.isNull
import assertk.assertions.isTrue
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import net.thunderbird.feature.ai.internal.FakeAiSettingsRepository
import net.thunderbird.feature.ai.internal.settings.AiSettings
import net.thunderbird.feature.ai.report.WeeklyReportSettings
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCandidate
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCategory
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntry
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryStatus
import net.thunderbird.feature.mail.message.autocalendar.EmailTask
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStatus
import net.thunderbird.feature.mail.message.autocalendar.MeetingDetails
import net.thunderbird.feature.mail.message.autocalendar.TaskSettings
import net.thunderbird.feature.mail.message.followup.FollowUpReminder
import net.thunderbird.feature.mail.message.replytemplate.ReplyTemplate
import net.thunderbird.feature.mail.message.rule.RuleAction
import net.thunderbird.feature.mail.message.signature.SignatureCatalog

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultMandaiBackupRepositoryTest {

    private val serializer = MandaiBackupSerializer()

    @Test
    fun `should leave the secrets out when they are not included`() = runTest {
        val fixture = Fixture()

        val json = fixture.testSubject.createBackup(password = null, includeSecrets = false)

        assertThat(json).doesNotContain(SECRET_API_KEY)
        val envelope = serializer.decodeEnvelope(json)
        assertThat(envelope.encrypted).isFalse()
        assertThat(serializer.decodePayload(envelope.payload).secrets).isNull()
    }

    @Test
    fun `should encrypt the secrets when they are included`() = runTest {
        val fixture = Fixture()

        val json = fixture.testSubject.createBackup(password = PASSWORD, includeSecrets = true)

        assertThat(json).doesNotContain(SECRET_API_KEY)
        val envelope = serializer.decodeEnvelope(json)
        assertThat(envelope.encrypted).isTrue()
        assertThat(envelope.iterations).isEqualTo(Pbkdf2AesGcmBackupCipher.ITERATIONS)

        val result = fixture.testSubject.readBackup(json, PASSWORD)
        assertThat(result).isInstanceOf(BackupReadResult.Success::class)
        val payload = (result as BackupReadResult.Success).payload
        assertThat(payload.secrets?.apiKey).isEqualTo(SECRET_API_KEY)
        assertThat(payload.secrets?.telegramBotToken).isEqualTo(SECRET_BOT_TOKEN)
    }

    @Test
    fun `should refuse to include the secrets without a password`() = runTest {
        val fixture = Fixture()

        assertFailsWith<IllegalArgumentException> {
            fixture.testSubject.createBackup(password = null, includeSecrets = true)
        }
    }

    @Test
    fun `should ask for the password of an encrypted file`() = runTest {
        val fixture = Fixture()
        val json = fixture.testSubject.createBackup(password = PASSWORD, includeSecrets = true)

        val withoutPassword = fixture.testSubject.readBackup(json, null)
        val withBlankPassword = fixture.testSubject.readBackup(json, "")

        assertThat(withoutPassword).isEqualTo(BackupReadResult.Failure(BackupFailure.PasswordRequired))
        assertThat(withBlankPassword).isEqualTo(BackupReadResult.Failure(BackupFailure.PasswordRequired))
    }

    @Test
    fun `should refuse a wrong password`() = runTest {
        val fixture = Fixture()
        val json = fixture.testSubject.createBackup(password = PASSWORD, includeSecrets = true)

        val result = fixture.testSubject.readBackup(json, "another password")

        assertThat(result).isEqualTo(BackupReadResult.Failure(BackupFailure.WrongPassword))
    }

    @Test
    fun `should refuse a file that is not a backup`() = runTest {
        val fixture = Fixture()

        val result = fixture.testSubject.readBackup("not a backup at all", null)

        assertThat(result).isEqualTo(BackupReadResult.Failure(BackupFailure.InvalidFile))
    }

    @Test
    fun `should refuse a backup from a newer version`() = runTest {
        val fixture = Fixture()
        val json = serializer.encodeEnvelope(
            BackupEnvelope(
                version = MandaiBackupFormat.VERSION + 1,
                createdAtMillis = 1L,
                encrypted = false,
                payload = "{}",
            ),
        )

        val result = fixture.testSubject.readBackup(json, null)

        assertThat(result).isEqualTo(BackupReadResult.Failure(BackupFailure.UnsupportedVersion))
    }

    @Test
    fun `should refuse a payload with an invalid date`() = runTest {
        val fixture = Fixture()
        val payload = samplePayloadWithoutSecrets().copy(
            autoCalendarEntries = listOf(sampleAutoCalendarEntryBackup().copy(dueDate = "not-a-date")),
        )
        val json = plainEnvelope(payload)

        val result = fixture.testSubject.readBackup(json, null)

        assertThat(result).isEqualTo(BackupReadResult.Failure(BackupFailure.InvalidFile))
    }

    @Test
    fun `should refuse a payload with an unknown category`() = runTest {
        val fixture = Fixture()
        val payload = samplePayloadWithoutSecrets().copy(
            autoCalendarEntries = listOf(sampleAutoCalendarEntryBackup().copy(category = "unknown")),
        )
        val json = plainEnvelope(payload)

        val result = fixture.testSubject.readBackup(json, null)

        assertThat(result).isEqualTo(BackupReadResult.Failure(BackupFailure.InvalidFile))
    }

    @Test
    fun `should tell what the file will replace`() = runTest {
        val fixture = Fixture()
        val json = plainEnvelope(samplePayloadWithoutSecrets())

        val result = fixture.testSubject.readBackup(json, null)

        val success = result as BackupReadResult.Success
        assertThat(success.preview.hasSecrets).isFalse()
        assertThat(success.preview.sections.map { it.section }).containsExactly(
            BackupSection.Ai,
            BackupSection.AutoCalendar,
            BackupSection.AutoCalendarHistory,
            BackupSection.Tasks,
            BackupSection.ReplyTemplates,
            BackupSection.FollowUps,
            BackupSection.Briefing,
        )
        assertThat(success.preview.sections.first { it.section == BackupSection.Tasks }.itemCount).isEqualTo(1)
    }

    @Test
    fun `should replace the stored settings and lists`() = runTest {
        val fixture = Fixture()
        val payload = samplePayloadWithoutSecrets()

        fixture.testSubject.restore(payload)

        assertThat(fixture.autoCalendar.updates.last().calendarId).isEqualTo(42)
        assertThat(fixture.autoCalendar.updates.last().categories).isEqualTo(
            setOf(AutoCalendarCategory.BillsAndInvoices, AutoCalendarCategory.Meetings),
        )
        assertThat(fixture.entries.getAll()).containsExactly(payload.autoCalendarEntries.first().toEntryForTest())
        assertThat(fixture.tasks.getAll().map { it.id }).containsExactly(payload.tasks.first().id)
        assertThat(fixture.templates.getTemplates().map { it.id })
            .containsExactly(payload.replyTemplates.first().id)
        assertThat(fixture.followUps.getAll().map { it.key }).containsExactly(payload.followUps.first().key)
        assertThat(fixture.taskSettings.updates.last().enabled).isFalse()
        assertThat(fixture.briefing.saved.last()).isEqualTo(
            net.thunderbird.feature.ai.briefing.DailyBriefingSettings(enabled = false, hour = 8, minute = 15),
        )
    }

    @Test
    fun `should restore the weekly report settings and show the section`() = runTest {
        val fixture = Fixture()
        val payload = samplePayloadWithoutSecrets().copy(
            weeklyReport = WeeklyReportBackup(enabled = false, dayOfWeek = 5, hour = 18, minute = 30),
        )

        val preview = fixture.testSubject.readBackup(plainEnvelope(payload), null) as BackupReadResult.Success
        fixture.testSubject.restore(payload)

        assertThat(preview.preview.sections.map { it.section }).contains(BackupSection.WeeklyReport)
        assertThat(fixture.weeklyReport.current)
            .isEqualTo(WeeklyReportSettings(enabled = false, dayOfWeek = 5, hour = 18, minute = 30))
    }

    @Test
    fun `should keep the installed weekly report settings when the backup is older`() = runTest {
        val fixture = Fixture()
        fixture.weeklyReport.current = WeeklyReportSettings(dayOfWeek = 3)

        fixture.testSubject.restore(samplePayloadWithoutSecrets())

        assertThat(fixture.weeklyReport.current.dayOfWeek).isEqualTo(3)
    }

    @Test
    fun `should refuse a backup with an impossible notification day`() = runTest {
        val fixture = Fixture()
        val payload = samplePayloadWithoutSecrets().copy(
            weeklyReport = WeeklyReportBackup(enabled = true, dayOfWeek = 9, hour = 8, minute = 0),
        )

        val result = fixture.testSubject.readBackup(plainEnvelope(payload), null)

        assertThat(result).isEqualTo(BackupReadResult.Failure(BackupFailure.InvalidFile))
    }

    @Test
    fun `should empty the lists when the backup has none`() = runTest {
        val fixture = Fixture()
        val payload = samplePayloadWithoutSecrets().copy(
            autoCalendarEntries = emptyList(),
            tasks = emptyList(),
            replyTemplates = emptyList(),
            followUps = emptyList(),
        )

        fixture.testSubject.restore(payload)

        assertThat(fixture.entries.getAll()).isEmpty()
        assertThat(fixture.tasks.getAll()).isEmpty()
        assertThat(fixture.templates.getTemplates()).isEmpty()
        assertThat(fixture.followUps.getAll()).isEmpty()
    }

    @Test
    fun `should keep the installed secrets when the backup has none`() = runTest {
        val fixture = Fixture()

        fixture.testSubject.restore(samplePayloadWithoutSecrets())

        val saved = fixture.ai.saved.last()
        assertThat(saved.apiKey).isEqualTo(SECRET_API_KEY)
        assertThat(saved.telegramBotToken).isEqualTo(SECRET_BOT_TOKEN)
        assertThat(saved.telegramChatId).isEqualTo(SECRET_CHAT_ID)
    }

    @Test
    fun `should back up and restore the monthly spending limit`() = runTest {
        val fixture = Fixture(aiSettings = AiSettings(apiKey = SECRET_API_KEY, monthlyLimitUsd = 12.5))

        val text = fixture.testSubject.createBackup(password = null, includeSecrets = false)
        val payload = (fixture.testSubject.readBackup(text, password = null) as BackupReadResult.Success).payload
        val other = Fixture(aiSettings = AiSettings(apiKey = SECRET_API_KEY, monthlyLimitUsd = 0.0))
        other.testSubject.restore(payload)

        assertThat(payload.ai.monthlyLimitUsd).isEqualTo(12.5)
        assertThat(other.ai.saved.last().monthlyLimitUsd).isEqualTo(12.5)
    }

    @Test
    fun `should keep the installed limit when an old backup has none`() = runTest {
        val fixture = Fixture(aiSettings = AiSettings(apiKey = SECRET_API_KEY, monthlyLimitUsd = 7.0))

        fixture.testSubject.restore(samplePayloadWithoutSecrets())

        assertThat(fixture.ai.saved.last().monthlyLimitUsd).isEqualTo(7.0)
    }

    @Test
    fun `should ignore an invalid limit in the file`() = runTest {
        val fixture = Fixture(aiSettings = AiSettings(apiKey = SECRET_API_KEY, monthlyLimitUsd = 7.0))
        val payload = samplePayloadWithoutSecrets().let { it.copy(ai = it.ai.copy(monthlyLimitUsd = -3.0)) }

        fixture.testSubject.restore(payload)

        assertThat(fixture.ai.saved.last().monthlyLimitUsd).isEqualTo(7.0)
    }

    @Test
    fun `should back up the rules, signatures and cancelled subscriptions`() = runTest {
        val fixture = Fixture()

        val text = fixture.testSubject.createBackup(password = null, includeSecrets = false)
        val payload = (fixture.testSubject.readBackup(text, password = null) as BackupReadResult.Success).payload

        assertThat(payload.mailRules.orEmpty().map { it.id }).containsExactly("old-rule")
        assertThat(payload.mailRules.orEmpty().single().actionFolder).isEqualTo("Faturas")
        val catalog = payload.signatureCatalogs.orEmpty().single()
        assertThat(catalog.accountId).isEqualTo(FakeSignatureAccountSource.ACCOUNT_ID)
        assertThat(catalog.signatures.map { it.id }).containsExactly("sig-1", "sig-2")
        assertThat(payload.cancelledSubscriptions.orEmpty().single().address).isEqualTo("news@loja.com")
    }

    @Test
    fun `should restore the rules, signatures and cancelled subscriptions replacing the installed ones`() = runTest {
        val source = Fixture()
        val text = source.testSubject.createBackup(password = null, includeSecrets = false)
        val payload = (source.testSubject.readBackup(text, password = null) as BackupReadResult.Success).payload
        val target = Fixture()
        target.mailRules.save(sampleMailRule(id = "other", action = RuleAction.Star))
        target.signatures.saveCatalog(FakeSignatureAccountSource.ACCOUNT_ID, SignatureCatalog())
        target.subscriptions.clear()

        target.testSubject.restore(payload)

        assertThat(target.mailRules.getAll()).containsExactly(sampleMailRule(id = "old-rule"))
        assertThat(target.signatures.getCatalog(FakeSignatureAccountSource.ACCOUNT_ID))
            .isEqualTo(sampleSignatureCatalog())
        assertThat(target.subscriptions.all().map { it.address }).containsExactly("news@loja.com")
    }

    @Test
    fun `should list the new sections in the preview when the file has them`() = runTest {
        val fixture = Fixture()
        val payload = samplePayloadWithoutSecrets().copy(
            mailRules = listOf(sampleMailRule().toBackup()),
            signatureCatalogs = listOf(sampleSignatureCatalog().toBackup("account")),
            cancelledSubscriptions = listOf(sampleCancelledSubscription().toBackup()),
        )

        val success = fixture.testSubject.readBackup(plainEnvelope(payload), null) as BackupReadResult.Success

        val counts = success.preview.sections.associate { it.section to it.itemCount }
        assertThat(counts[BackupSection.MailRules]).isEqualTo(1)
        assertThat(counts[BackupSection.Signatures]).isEqualTo(2)
        assertThat(counts[BackupSection.SubscriptionHistory]).isEqualTo(1)
    }

    @Test
    fun `should restore every kind of rule action`() = runTest {
        val actions = listOf(RuleAction.MarkAsRead, RuleAction.Star, RuleAction.Archive, RuleAction.MoveToFolder("X"))
        val rules = actions.mapIndexed { index, action -> sampleMailRule(id = "r$index", action = action).toBackup() }
        val fixture = Fixture()

        fixture.testSubject.restore(samplePayloadWithoutSecrets().copy(mailRules = rules))

        assertThat(fixture.mailRules.getAll().map { it.action }).isEqualTo(actions)
    }

    @Test
    fun `should refuse a rule with an unknown action`() = runTest {
        val fixture = Fixture()
        val bad = sampleMailRule().toBackup().copy(actionType = "delete_everything")
        val json = plainEnvelope(samplePayloadWithoutSecrets().copy(mailRules = listOf(bad)))

        val result = fixture.testSubject.readBackup(json, null)

        assertThat((result as BackupReadResult.Failure).failure).isEqualTo(BackupFailure.InvalidFile)
    }

    @Test
    fun `should refuse a signature default that points to a missing signature`() = runTest {
        val fixture = Fixture()
        val bad = sampleSignatureCatalog().toBackup("account").copy(newMessageSignatureId = "missing")
        val json = plainEnvelope(samplePayloadWithoutSecrets().copy(signatureCatalogs = listOf(bad)))

        val result = fixture.testSubject.readBackup(json, null)

        assertThat((result as BackupReadResult.Failure).failure).isEqualTo(BackupFailure.InvalidFile)
    }

    @Test
    fun `should keep the installed rules, signatures and subscriptions when the backup is older than them`() = runTest {
        val fixture = Fixture()
        val old = samplePayloadWithoutSecrets()
        assertThat(old.mailRules).isNull()

        fixture.testSubject.restore(old)

        assertThat(fixture.mailRules.getAll().map { it.id }).containsExactly("old-rule")
        assertThat(fixture.signatures.getCatalog(FakeSignatureAccountSource.ACCOUNT_ID))
            .isEqualTo(sampleSignatureCatalog())
        assertThat(fixture.subscriptions.all()).hasSize(1)
    }

    private fun plainEnvelope(payload: BackupPayload): String = serializer.encodeEnvelope(
        BackupEnvelope(
            createdAtMillis = 1L,
            encrypted = false,
            payload = serializer.encodePayload(payload),
        ),
    )

    private class Fixture(
        aiSettings: AiSettings = AiSettings(
            isEnabled = false,
            apiKey = SECRET_API_KEY,
            telegramBotToken = SECRET_BOT_TOKEN,
            telegramChatId = SECRET_CHAT_ID,
        ),
    ) {
        val ai = FakeAiSettingsRepository(aiSettings)
        val autoCalendar = FakeAutoCalendarSettingsRepository()
        val entries = FakeAutoCalendarEntryStore()
        val taskSettings = FakeTaskSettingsRepository(initial = TaskSettings(enabled = true))
        val tasks = FakeEmailTaskStore(initial = listOf(oldTask()))
        val templates = FakeReplyTemplateStore(initial = listOf(oldTemplate()))
        val followUps = FakeFollowUpReminderStore(initial = listOf(oldFollowUp()))
        val briefing = FakeDailyBriefingSettingsRepository()
        val weeklyReport = FakeWeeklyReportSettingsRepository()
        val mailRules = FakeMailRuleStore(initial = listOf(sampleMailRule(id = "old-rule")))
        val signatures = FakeSignatureStore(
            initial = mapOf(FakeSignatureAccountSource.ACCOUNT_ID to sampleSignatureCatalog()),
        )
        val subscriptions = FakeSubscriptionHistoryStore(initial = listOf(sampleCancelledSubscription()))
        val testSubject = DefaultMandaiBackupRepository(
            aiSettingsRepository = ai,
            autoCalendarSettingsRepository = autoCalendar,
            autoCalendarEntryStore = entries,
            taskSettingsRepository = taskSettings,
            emailTaskStore = tasks,
            replyTemplateStore = templates,
            followUpReminderStore = followUps,
            briefingSettingsRepository = briefing,
            mailRuleStore = mailRules,
            signatureStore = signatures,
            signatureAccountSource = FakeSignatureAccountSource(),
            subscriptionHistoryStore = subscriptions,
            weeklyReportSettingsRepository = weeklyReport,
            cipher = Pbkdf2AesGcmBackupCipher(),
            serializer = MandaiBackupSerializer(),
            ioDispatcher = Dispatchers.Unconfined,
            now = { 1_000L },
        )
    }

    private companion object {
        const val SECRET_API_KEY = "secret-api-key"
        const val SECRET_BOT_TOKEN = "secret-bot-token"
        const val SECRET_CHAT_ID = "12345"
        const val PASSWORD = "a-strong-password"
    }
}

private fun oldTask() = EmailTask(
    id = "old-task",
    accountUuid = "account",
    messageId = "folder:0",
    description = "Old",
    dueDate = null,
    sender = "sender",
    subject = "subject",
    status = EmailTaskStatus.Open,
    createdAtMillis = 1L,
)

private fun oldTemplate() = ReplyTemplate(id = "old-template", title = "Old", body = "Old body")

private fun oldFollowUp() = FollowUpReminder(
    key = "old-key",
    accountId = "account",
    messageIdHeader = "old-message",
    subject = "Old",
    dueMillis = 1L,
)

private fun AutoCalendarEntryBackup.toEntryForTest(): AutoCalendarEntry = AutoCalendarEntry(
    candidate = AutoCalendarCandidate(
        accountUuid = accountUuid,
        messageId = messageId,
        category = AutoCalendarCategory.fromKey(category)!!,
        dueDate = LocalDate.parse(dueDate),
        amountCents = amountCents,
        issuer = issuer,
        meeting = meetingStartTime?.let {
            MeetingDetails(
                startTime = LocalTime.parse(it),
                durationMinutes = meetingDurationMinutes ?: MeetingDetails.DEFAULT_DURATION_MINUTES,
                location = meetingLocation,
                uid = meetingUid,
                sequence = meetingSequence ?: 0,
            )
        },
    ),
    status = AutoCalendarEntryStatus.valueOf(status),
    eventId = eventId,
    updatedAtMillis = updatedAtMillis,
    sender = sender,
    subject = subject,
    paymentCode = paymentCode,
)
