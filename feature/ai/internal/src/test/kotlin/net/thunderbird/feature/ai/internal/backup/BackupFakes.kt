package net.thunderbird.feature.ai.internal.backup

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import net.thunderbird.feature.ai.briefing.DailyBriefingSettings
import net.thunderbird.feature.ai.briefing.DailyBriefingSettingsRepository
import net.thunderbird.feature.ai.report.WeeklyReportSettings
import net.thunderbird.feature.ai.report.WeeklyReportSettingsRepository
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntry
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryStore
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarSettings
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarSettingsRepository
import net.thunderbird.feature.mail.message.autocalendar.EmailTask
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStatus
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStore
import net.thunderbird.feature.mail.message.autocalendar.TaskSettings
import net.thunderbird.feature.mail.message.autocalendar.TaskSettingsRepository
import net.thunderbird.feature.mail.message.followup.FollowUpReminder
import net.thunderbird.feature.mail.message.followup.FollowUpReminderStore
import net.thunderbird.feature.mail.message.replytemplate.ReplyTemplate
import net.thunderbird.feature.mail.message.replytemplate.ReplyTemplateStore
import net.thunderbird.feature.mail.message.rule.MailRule
import net.thunderbird.feature.mail.message.rule.MailRuleStore
import net.thunderbird.feature.mail.message.rule.RuleAction
import net.thunderbird.feature.mail.message.rule.RuleConditions
import net.thunderbird.feature.mail.message.signature.Signature
import net.thunderbird.feature.mail.message.signature.SignatureAccount
import net.thunderbird.feature.mail.message.signature.SignatureAccountSource
import net.thunderbird.feature.mail.message.signature.SignatureCatalog
import net.thunderbird.feature.mail.message.signature.SignatureRule
import net.thunderbird.feature.mail.message.signature.SignatureStore
import net.thunderbird.feature.mail.message.subscription.CancelledSubscription
import net.thunderbird.feature.mail.message.subscription.SubscriptionHistoryStore
import net.thunderbird.feature.mail.message.subscription.SubscriptionKey

internal class FakeAutoCalendarSettingsRepository(
    initial: AutoCalendarSettings = AutoCalendarSettings(),
) : AutoCalendarSettingsRepository {
    private val state = MutableStateFlow(initial)
    val updates = mutableListOf<AutoCalendarSettings>()

    override val settings: Flow<AutoCalendarSettings> = state

    override suspend fun update(transform: (AutoCalendarSettings) -> AutoCalendarSettings) {
        val updated = transform(state.value).sanitized()
        updates.add(updated)
        state.value = updated
    }
}

internal class FakeAutoCalendarEntryStore : AutoCalendarEntryStore {
    private val entries = linkedMapOf<Pair<String, String>, AutoCalendarEntry>()

    override suspend fun get(accountUuid: String, messageId: String): AutoCalendarEntry? =
        entries[accountUuid to messageId]

    override suspend fun getAll(): List<AutoCalendarEntry> = entries.values.toList()

    override suspend fun put(entry: AutoCalendarEntry) {
        entries[entry.candidate.accountUuid to entry.candidate.messageId] = entry
    }

    override suspend fun remove(accountUuid: String, messageId: String) {
        entries.remove(accountUuid to messageId)
    }
}

internal class FakeTaskSettingsRepository(
    initial: TaskSettings = TaskSettings(),
) : TaskSettingsRepository {
    private val state = MutableStateFlow(initial)
    val updates = mutableListOf<TaskSettings>()

    override val settings: Flow<TaskSettings> = state

    override suspend fun update(transform: (TaskSettings) -> TaskSettings) {
        val updated = transform(state.value)
        updates.add(updated)
        state.value = updated
    }
}

internal class FakeEmailTaskStore(
    initial: List<EmailTask> = emptyList(),
) : EmailTaskStore {
    private val tasks = initial.associateBy { it.id }.toMutableMap()

    override suspend fun getAll(): List<EmailTask> = tasks.values.toList()

    override suspend fun get(id: String): EmailTask? = tasks[id]

    override suspend fun putAll(tasks: List<EmailTask>) {
        tasks.forEach { newTask -> this.tasks[newTask.id] = newTask }
    }

    override suspend fun updateStatus(id: String, status: EmailTaskStatus) {
        tasks[id]?.let { tasks[id] = it.copy(status = status) }
    }

    override suspend fun markNotified(ids: Collection<String>, dueDate: java.time.LocalDate) {
        ids.forEach { id -> tasks[id]?.let { tasks[id] = it.copy(notifiedForDueDate = dueDate) } }
    }

    override suspend fun remove(id: String) {
        tasks.remove(id)
    }
}

internal class FakeReplyTemplateStore(
    initial: List<ReplyTemplate> = emptyList(),
) : ReplyTemplateStore {
    private val templates = initial.toMutableList()

    override fun getTemplates(): List<ReplyTemplate> = templates.toList()

    override fun save(template: ReplyTemplate) {
        val index = templates.indexOfFirst { it.id == template.id }
        if (index >= 0) {
            templates[index] = template
        } else {
            templates.add(template)
        }
    }

    override fun delete(id: String) {
        templates.removeAll { it.id == id }
    }

    override fun newId(): String = "template-${templates.size}-${templates.hashCode()}"
}

internal class FakeFollowUpReminderStore(
    initial: List<FollowUpReminder> = emptyList(),
) : FollowUpReminderStore {
    private val reminders = initial.associateBy { it.key }.toMutableMap()

    override fun add(reminder: FollowUpReminder) {
        reminders[reminder.key] = reminder
    }

    override fun get(key: String): FollowUpReminder? = reminders[key]

    override fun getAll(): List<FollowUpReminder> = reminders.values.toList()

    override fun remove(key: String) {
        reminders.remove(key)
    }
}

internal class FakeDailyBriefingSettingsRepository(
    initial: DailyBriefingSettings = DailyBriefingSettings(),
) : DailyBriefingSettingsRepository {
    private val state = MutableStateFlow(initial)
    val saved = mutableListOf<DailyBriefingSettings>()

    override val settings: Flow<DailyBriefingSettings> = state

    override suspend fun save(settings: DailyBriefingSettings) {
        saved.add(settings)
        state.value = settings
    }
}

internal class FakeBackupFileGateway(
    var readContent: String = "",
    var readFailure: Exception? = null,
    var writeFailure: Exception? = null,
) : BackupFileGateway {
    val written = linkedMapOf<String, String>()
    val readUris = mutableListOf<String>()

    override suspend fun read(uri: String): String {
        readUris.add(uri)
        readFailure?.let { throw it }
        return readContent
    }

    override suspend fun write(uri: String, content: String) {
        writeFailure?.let { throw it }
        written[uri] = content
    }
}

internal class FakeMandaiBackupRepository(
    var createBackupHandler: (String?, Boolean) -> String = { _, _ -> "{}" },
    var readBackupHandler: (String?, String?) -> BackupReadResult = { _, _ ->
        BackupReadResult.Failure(BackupFailure.InvalidFile)
    },
    var restoreFailure: Exception? = null,
) : MandaiBackupRepository {
    val createCalls = mutableListOf<Pair<String?, Boolean>>()
    val readCalls = mutableListOf<Pair<String?, String?>>()
    var restored: BackupPayload? = null

    override suspend fun createBackup(password: String?, includeSecrets: Boolean): String {
        createCalls.add(password to includeSecrets)
        return createBackupHandler(password, includeSecrets)
    }

    override suspend fun readBackup(text: String, password: String?): BackupReadResult {
        readCalls.add(text to password)
        return readBackupHandler(text, password)
    }

    override suspend fun restore(payload: BackupPayload) {
        restoreFailure?.let { throw it }
        restored = payload
    }
}

internal fun sampleAiBackup() = AiBackup(
    enabled = true,
    threadSummaryEnabled = true,
    quickRepliesEnabled = false,
    baseUrl = "https://openrouter.ai/api/v1",
    model = "openrouter/auto",
    telegramEnabled = true,
)

internal fun sampleSecretsBackup() = SecretsBackup(
    apiKey = "secret-api-key",
    telegramBotToken = "secret-bot-token",
    telegramChatId = "12345",
)

internal fun sampleAutoCalendarBackup() = AutoCalendarBackup(
    mode = "ask",
    calendarId = 42,
    reminderMinutes = listOf(1440, 0),
    reminderHour = 9,
    meetingReminderMinutes = listOf(15),
    categories = listOf("bills", "meetings"),
    intervalMinutes = 60,
    includePaymentCode = false,
    enabled = true,
    allowedSenders = listOf("billing@example.com"),
    ignoredSenders = listOf("spam.example.com"),
)

internal fun sampleAutoCalendarEntryBackup() = AutoCalendarEntryBackup(
    accountUuid = "account-1",
    messageId = "folder:1",
    category = "meetings",
    dueDate = "2026-12-01",
    amountCents = null,
    issuer = "Team meeting",
    status = "Suggested",
    eventId = null,
    updatedAtMillis = 1_000L,
    sender = "boss@example.com",
    subject = "Weekly sync",
    paymentCode = null,
    meetingStartTime = "10:30",
    meetingDurationMinutes = 30,
    meetingLocation = "Room 1",
    meetingUid = "uid-1",
    meetingSequence = 2,
)

internal fun sampleEmailTaskBackup() = EmailTaskBackup(
    id = "task-1",
    accountUuid = "account-1",
    messageId = "folder:1",
    description = "Send the report",
    dueDate = "2026-12-02",
    sender = "boss@example.com",
    subject = "Report",
    status = "Open",
    createdAtMillis = 2_000L,
    notifiedForDueDate = null,
)

internal fun sampleReplyTemplateBackup() = ReplyTemplateBackup(
    id = "template-1",
    title = "Confirm",
    body = "Confirmed, thank you.",
)

internal fun sampleFollowUpBackup() = FollowUpBackup(
    key = "account-1|message-1",
    accountId = "account-1",
    messageIdHeader = "message-1",
    subject = "Proposal",
    dueMillis = 3_000L,
)

internal fun sampleBriefingBackup() = BriefingBackup(enabled = false, hour = 8, minute = 15)

internal fun samplePayload() = BackupPayload(
    ai = sampleAiBackup(),
    secrets = sampleSecretsBackup(),
    autoCalendar = sampleAutoCalendarBackup(),
    autoCalendarEntries = listOf(sampleAutoCalendarEntryBackup()),
    taskSettings = TaskSettingsBackup(enabled = false),
    tasks = listOf(sampleEmailTaskBackup()),
    replyTemplates = listOf(sampleReplyTemplateBackup()),
    followUps = listOf(sampleFollowUpBackup()),
    briefing = sampleBriefingBackup(),
)

internal fun samplePayloadWithoutSecrets() = samplePayload().copy(secrets = null)

internal fun samplePreview(hasSecrets: Boolean = true) = BackupPreview(
    sections = listOf(
        BackupPreviewSection(BackupSection.Ai, itemCount = 1),
        BackupPreviewSection(BackupSection.AutoCalendarHistory, itemCount = 1),
    ),
    hasSecrets = hasSecrets,
)

internal class FakeMailRuleStore(initial: List<MailRule> = emptyList()) : MailRuleStore {
    private val state = MutableStateFlow(initial)

    override val rules: Flow<List<MailRule>> = state

    override suspend fun getAll(): List<MailRule> = state.value

    override suspend fun save(rule: MailRule) {
        val current = state.value
        state.value = if (current.any { it.id == rule.id }) {
            current.map { if (it.id == rule.id) rule else it }
        } else {
            current + rule
        }
    }

    override suspend fun setEnabled(id: String, enabled: Boolean) {
        state.value = state.value.map { if (it.id == id) it.copy(isEnabled = enabled) else it }
    }

    override suspend fun delete(id: String) {
        state.value = state.value.filterNot { it.id == id }
    }
}

internal class FakeSignatureStore(initial: Map<String, SignatureCatalog> = emptyMap()) : SignatureStore {
    val catalogs = initial.toMutableMap()

    override fun getCatalog(accountId: String): SignatureCatalog = catalogs[accountId] ?: SignatureCatalog()

    override fun saveCatalog(accountId: String, catalog: SignatureCatalog) {
        catalogs[accountId] = catalog
    }

    override fun newId(): String = "new-id"
}

internal class FakeSignatureAccountSource(private val ids: List<String> = listOf(ACCOUNT_ID)) : SignatureAccountSource {
    override suspend fun accounts(): List<SignatureAccount> =
        ids.map { SignatureAccount(it, "Account $it", emptyList()) }

    companion object {
        const val ACCOUNT_ID = "account"
    }
}

internal class FakeSubscriptionHistoryStore(initial: List<CancelledSubscription> = emptyList()) :
    SubscriptionHistoryStore {
    var entries = initial

    override fun all(): List<CancelledSubscription> = entries

    override fun record(accountId: String, address: String, cancelledAtMillis: Long) {
        entries = entries + CancelledSubscription(
            key = SubscriptionKey.of(accountId, address),
            accountId = accountId,
            address = address,
            cancelledAtMillis = cancelledAtMillis,
        )
    }

    override fun clear() {
        entries = emptyList()
    }
}

internal fun sampleMailRule(id: String = "rule-1", action: RuleAction = RuleAction.MoveToFolder("Faturas")) = MailRule(
    id = id,
    title = "Faturas",
    description = "Mover faturas do banco",
    conditions = RuleConditions(senders = listOf("banco.com"), subjectWords = listOf("fatura")),
    action = action,
    isEnabled = false,
    createdAtMillis = 5L,
)

internal fun sampleSignatureCatalog() = SignatureCatalog(
    signatures = listOf(
        Signature(id = "sig-1", name = "Completa", body = "<b>Ana</b>", isHtml = true, sourceIdentityEmail = "a@x.com"),
        Signature(id = "sig-2", name = "Curta", body = "Ana"),
    ),
    rules = listOf(SignatureRule(id = "r-1", domain = "empresa.com", signatureId = "sig-1")),
    newMessageSignatureId = "sig-1",
    replySignatureId = "sig-2",
    aiSuggestEnabled = true,
    migratedIdentityEmails = setOf("a@x.com"),
)

internal fun sampleCancelledSubscription() = CancelledSubscription(
    key = SubscriptionKey.of("account", "news@loja.com"),
    accountId = "account",
    address = "news@loja.com",
    cancelledAtMillis = 9L,
)

internal class FakeWeeklyReportSettingsRepository : WeeklyReportSettingsRepository {
    private val state = MutableStateFlow(WeeklyReportSettings())

    var current: WeeklyReportSettings
        get() = state.value
        set(value) {
            state.value = value
        }

    override val settings: Flow<WeeklyReportSettings> = state

    override suspend fun save(settings: WeeklyReportSettings) {
        state.value = settings
    }
}
