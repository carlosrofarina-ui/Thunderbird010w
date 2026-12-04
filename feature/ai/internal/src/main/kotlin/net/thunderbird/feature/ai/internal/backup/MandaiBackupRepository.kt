package net.thunderbird.feature.ai.internal.backup

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeParseException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import net.thunderbird.feature.ai.briefing.DailyBriefingSettings
import net.thunderbird.feature.ai.briefing.DailyBriefingSettingsRepository
import net.thunderbird.feature.ai.internal.settings.AiSettings
import net.thunderbird.feature.ai.internal.settings.AiSettingsRepository
import net.thunderbird.feature.ai.report.WeeklyReportSettings
import net.thunderbird.feature.ai.report.WeeklyReportSettingsRepository
import net.thunderbird.feature.focus.FocusState
import net.thunderbird.feature.focus.FocusStore
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCandidate
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarCategory
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntries
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntry
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryStatus
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarEntryStore
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarMode
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarSettings
import net.thunderbird.feature.mail.message.autocalendar.AutoCalendarSettingsRepository
import net.thunderbird.feature.mail.message.autocalendar.EmailTask
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStatus
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStore
import net.thunderbird.feature.mail.message.autocalendar.EmailTasks
import net.thunderbird.feature.mail.message.autocalendar.MeetingDetails
import net.thunderbird.feature.mail.message.autocalendar.TaskSettings
import net.thunderbird.feature.mail.message.autocalendar.TaskSettingsRepository
import net.thunderbird.feature.mail.message.followup.FollowUpReminder
import net.thunderbird.feature.mail.message.followup.FollowUpReminderStore
import net.thunderbird.feature.mail.message.replytemplate.ReplyTemplate
import net.thunderbird.feature.mail.message.replytemplate.ReplyTemplateStore
import net.thunderbird.feature.mail.message.rule.MailRuleStore
import net.thunderbird.feature.mail.message.signature.SignatureAccountSource
import net.thunderbird.feature.mail.message.signature.SignatureCatalog
import net.thunderbird.feature.mail.message.signature.SignatureStore
import net.thunderbird.feature.mail.message.subscription.SubscriptionHistoryStore

internal interface MandaiBackupRepository {
    /**
     * @throws IllegalArgumentException when [includeSecrets] is true and [password] is empty.
     */
    suspend fun createBackup(password: String?, includeSecrets: Boolean): String

    suspend fun readBackup(text: String, password: String?): BackupReadResult

    suspend fun restore(payload: BackupPayload)
}

internal sealed interface BackupReadResult {
    data class Success(val payload: BackupPayload, val preview: BackupPreview) : BackupReadResult

    data class Failure(val failure: BackupFailure) : BackupReadResult
}

@Suppress("LongParameterList", "TooManyFunctions")
internal class DefaultMandaiBackupRepository(
    private val aiSettingsRepository: AiSettingsRepository,
    private val autoCalendarSettingsRepository: AutoCalendarSettingsRepository,
    private val autoCalendarEntryStore: AutoCalendarEntryStore,
    private val taskSettingsRepository: TaskSettingsRepository,
    private val emailTaskStore: EmailTaskStore,
    private val replyTemplateStore: ReplyTemplateStore,
    private val followUpReminderStore: FollowUpReminderStore,
    private val briefingSettingsRepository: DailyBriefingSettingsRepository,
    private val mailRuleStore: MailRuleStore,
    private val signatureStore: SignatureStore,
    private val signatureAccountSource: SignatureAccountSource,
    private val subscriptionHistoryStore: SubscriptionHistoryStore,
    private val weeklyReportSettingsRepository: WeeklyReportSettingsRepository,
    private val cipher: BackupCipher,
    private val serializer: MandaiBackupSerializer,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = System::currentTimeMillis,
    private val focusStore: FocusStore? = null,
) : MandaiBackupRepository {

    override suspend fun createBackup(password: String?, includeSecrets: Boolean): String {
        require(!includeSecrets || !password.isNullOrEmpty()) {
            "A password is required to include the secrets"
        }

        val payload = withContext(ioDispatcher) { collect(includeSecrets) }
        val payloadJson = serializer.encodePayload(payload)

        val envelope = if (password.isNullOrEmpty()) {
            BackupEnvelope(
                createdAtMillis = now(),
                encrypted = false,
                payload = payloadJson,
            )
        } else {
            val encrypted = cipher.encrypt(payloadJson.toByteArray(Charsets.UTF_8), password.toCharArray())
            BackupEnvelope(
                createdAtMillis = now(),
                encrypted = true,
                iterations = encrypted.iterations,
                salt = BackupEncoding.encode(encrypted.salt),
                iv = BackupEncoding.encode(encrypted.iv),
                payload = BackupEncoding.encode(encrypted.cipherText),
            )
        }

        return serializer.encodeEnvelope(envelope)
    }

    override suspend fun readBackup(text: String, password: String?): BackupReadResult {
        return try {
            val envelope = serializer.decodeEnvelope(text)
            val payload = serializer.decodePayload(decodePayloadJson(envelope, password))
            validate(payload)
            BackupReadResult.Success(payload, previewOf(payload))
        } catch (e: BackupException) {
            BackupReadResult.Failure(e.failure)
        } catch (_: InvalidBackupContentException) {
            BackupReadResult.Failure(BackupFailure.InvalidFile)
        }
    }

    private fun decodePayloadJson(envelope: BackupEnvelope, password: String?): String {
        if (!envelope.encrypted) return envelope.payload
        if (password.isNullOrEmpty()) throw BackupException(BackupFailure.PasswordRequired)

        val encrypted = envelope.toEncryptedBackup()
        val plain = cipher.decrypt(encrypted, password.toCharArray())
            ?: throw BackupException(BackupFailure.WrongPassword)
        return plain.toString(Charsets.UTF_8)
    }

    override suspend fun restore(payload: BackupPayload) {
        withContext(ioDispatcher) {
            restoreAi(payload)
            payload.autoCalendar?.let { autoCalendar ->
                autoCalendarSettingsRepository.update { autoCalendar.toSettings() }
            }
            restoreAutoCalendarEntries(payload.autoCalendarEntries)
            payload.taskSettings?.let { taskSettings ->
                taskSettingsRepository.update { TaskSettings(enabled = taskSettings.enabled) }
            }
            restoreTasks(payload.tasks)
            restoreReplyTemplates(payload.replyTemplates)
            restoreFollowUps(payload.followUps)
            payload.briefing?.let {
                briefingSettingsRepository.save(
                    DailyBriefingSettings(enabled = it.enabled, hour = it.hour, minute = it.minute),
                )
            }
            payload.mailRules?.let { restoreMailRules(it) }
            payload.signatureCatalogs?.forEach { signatureStore.saveCatalog(it.accountId, it.toCatalog()) }
            payload.cancelledSubscriptions?.let { restoreSubscriptionHistory(it) }
            restoreFocus(payload.focus)
            payload.weeklyReport?.let { weeklyReportSettingsRepository.save(it.toSettings()) }
        }
    }

    private suspend fun restoreMailRules(rules: List<MailRuleBackup>) {
        mailRuleStore.getAll().forEach { mailRuleStore.delete(it.id) }
        rules.forEach { mailRuleStore.save(it.toRule()) }
    }

    private fun restoreSubscriptionHistory(entries: List<CancelledSubscriptionBackup>) {
        subscriptionHistoryStore.clear()
        entries.forEach { subscriptionHistoryStore.record(it.accountId, it.address, it.cancelledAtMillis) }
    }

    private suspend fun restoreFocus(focus: FocusBackup?) {
        val store = focusStore ?: return
        if (focus == null) return
        store.update { current -> focus.applyTo(current) ?: current }
    }

    private suspend fun collect(includeSecrets: Boolean): BackupPayload {
        val ai = aiSettingsRepository.settings.first()
        val autoCalendar = autoCalendarSettingsRepository.settings.first()
        val taskSettings = taskSettingsRepository.settings.first()
        val briefing = briefingSettingsRepository.settings.first()
        val weeklyReport = weeklyReportSettingsRepository.settings.first()

        return BackupPayload(
            ai = ai.toBackup(),
            secrets = if (includeSecrets) ai.toSecretsBackup() else null,
            autoCalendar = autoCalendar.toBackup(),
            autoCalendarEntries = autoCalendarEntryStore.getAll()
                .take(AutoCalendarEntries.MAX_ENTRIES)
                .map { it.toBackup() },
            taskSettings = TaskSettingsBackup(enabled = taskSettings.enabled),
            tasks = emailTaskStore.getAll()
                .take(EmailTasks.MAX_TASKS)
                .map { it.toBackup() },
            replyTemplates = replyTemplateStore.getTemplates().map { it.toBackup() },
            followUps = followUpReminderStore.getAll().map { it.toBackup() },
            briefing = BriefingBackup(enabled = briefing.enabled, hour = briefing.hour, minute = briefing.minute),
            mailRules = mailRuleStore.getAll().map { it.toBackup() },
            signatureCatalogs = collectSignatureCatalogs(),
            cancelledSubscriptions = subscriptionHistoryStore.all().map { it.toBackup() },
            focus = focusStore?.get()?.toBackup(),
            weeklyReport = WeeklyReportBackup(
                enabled = weeklyReport.enabled,
                dayOfWeek = weeklyReport.dayOfWeek,
                hour = weeklyReport.hour,
                minute = weeklyReport.minute,
            ),
        )
    }

    private suspend fun collectSignatureCatalogs(): List<SignatureCatalogBackup> {
        return signatureAccountSource.accounts()
            .map { it.id to signatureStore.getCatalog(it.id) }
            .filter { (_, catalog) -> catalog != SignatureCatalog() }
            .map { (accountId, catalog) -> catalog.toBackup(accountId) }
    }

    private suspend fun restoreAi(payload: BackupPayload) {
        val current = aiSettingsRepository.settings.first()
        val secrets = payload.secrets
        aiSettingsRepository.save(
            AiSettings(
                isEnabled = payload.ai.enabled,
                isThreadSummaryEnabled = payload.ai.threadSummaryEnabled,
                quickRepliesEnabled = payload.ai.quickRepliesEnabled,
                baseUrl = payload.ai.baseUrl,
                model = payload.ai.model,
                apiKey = secrets?.apiKey ?: current.apiKey,
                telegramEnabled = payload.ai.telegramEnabled,
                telegramBotToken = secrets?.telegramBotToken ?: current.telegramBotToken,
                telegramChatId = secrets?.telegramChatId ?: current.telegramChatId,
                monthlyLimitUsd = payload.ai.monthlyLimitUsd?.takeIf { it.isFinite() && it >= 0.0 }
                    ?: current.monthlyLimitUsd,
            ),
        )
    }

    private suspend fun restoreAutoCalendarEntries(entries: List<AutoCalendarEntryBackup>) {
        autoCalendarEntryStore.getAll().forEach {
            autoCalendarEntryStore.remove(it.candidate.accountUuid, it.candidate.messageId)
        }
        entries.forEach {
            autoCalendarEntryStore.put(it.toEntry())
        }
    }

    private suspend fun restoreTasks(tasks: List<EmailTaskBackup>) {
        emailTaskStore.getAll().forEach { emailTaskStore.remove(it.id) }
        if (tasks.isNotEmpty()) {
            emailTaskStore.putAll(tasks.map { it.toTask() })
        }
    }

    private suspend fun restoreReplyTemplates(templates: List<ReplyTemplateBackup>) {
        replyTemplateStore.getTemplates().forEach { replyTemplateStore.delete(it.id) }
        templates.forEach { replyTemplateStore.save(it.toTemplate()) }
    }

    private suspend fun restoreFollowUps(followUps: List<FollowUpBackup>) {
        followUpReminderStore.getAll().forEach { followUpReminderStore.remove(it.key) }
        followUps.forEach { followUpReminderStore.add(it.toReminder()) }
    }

    private fun previewOf(payload: BackupPayload): BackupPreview {
        val sections = buildList {
            add(BackupPreviewSection(BackupSection.Ai, itemCount = 1))
            if (payload.secrets != null) {
                add(BackupPreviewSection(BackupSection.Secrets, itemCount = 1))
            }
            if (payload.autoCalendar != null) {
                add(BackupPreviewSection(BackupSection.AutoCalendar, itemCount = 1))
            }
            add(BackupPreviewSection(BackupSection.AutoCalendarHistory, payload.autoCalendarEntries.size))
            if (payload.taskSettings != null) {
                add(BackupPreviewSection(BackupSection.Tasks, payload.tasks.size))
            }
            add(BackupPreviewSection(BackupSection.ReplyTemplates, payload.replyTemplates.size))
            add(BackupPreviewSection(BackupSection.FollowUps, payload.followUps.size))
            if (payload.briefing != null) {
                add(BackupPreviewSection(BackupSection.Briefing, itemCount = 1))
            }
            payload.mailRules?.let { add(BackupPreviewSection(BackupSection.MailRules, it.size)) }
            payload.signatureCatalogs?.let { catalogs ->
                add(BackupPreviewSection(BackupSection.Signatures, catalogs.sumOf { it.signatures.size }))
            }
            payload.cancelledSubscriptions?.let {
                add(BackupPreviewSection(BackupSection.SubscriptionHistory, it.size))
            }
            payload.focus?.let { add(BackupPreviewSection(BackupSection.Focus, it.vips.size)) }
            if (payload.weeklyReport != null) {
                add(BackupPreviewSection(BackupSection.WeeklyReport, itemCount = 1))
            }
        }
        return BackupPreview(sections = sections, hasSecrets = payload.secrets != null)
    }

    /**
     * Converts every value the restore would use, so a malformed file is refused before the first write.
     */
    private fun validate(payload: BackupPayload) {
        payload.autoCalendar?.toSettings()
        payload.autoCalendarEntries.forEach { it.toEntry() }
        payload.taskSettings?.let { TaskSettings(enabled = it.enabled) }
        payload.tasks.forEach { it.toTask() }
        payload.replyTemplates.forEach { it.toTemplate() }
        payload.followUps.forEach { it.toReminder() }
        payload.briefing?.let { DailyBriefingSettings(enabled = it.enabled, hour = it.hour, minute = it.minute) }
        payload.mailRules?.forEach { it.toRule() }
        payload.signatureCatalogs?.forEach { it.toCatalog() }
        payload.cancelledSubscriptions?.forEach { it.validate() }
        payload.weeklyReport?.toSettings()
        payload.focus?.let { it.applyTo(FocusState()) ?: throw InvalidBackupContentException() }
    }

    private fun WeeklyReportBackup.toSettings(): WeeklyReportSettings {
        val settings = WeeklyReportSettings(enabled = enabled, dayOfWeek = dayOfWeek, hour = hour, minute = minute)
        if (!settings.isValid) throw BackupException(BackupFailure.InvalidFile)
        return settings
    }

    private fun BackupEnvelope.toEncryptedBackup(): EncryptedBackup = EncryptedBackup(
        iterations = iterations ?: throw BackupException(BackupFailure.InvalidFile),
        salt = salt?.let(BackupEncoding::decode) ?: throw BackupException(BackupFailure.InvalidFile),
        iv = iv?.let(BackupEncoding::decode) ?: throw BackupException(BackupFailure.InvalidFile),
        cipherText = BackupEncoding.decode(payload) ?: throw BackupException(BackupFailure.InvalidFile),
    )

    private fun AiSettings.toBackup() = AiBackup(
        enabled = isEnabled,
        threadSummaryEnabled = isThreadSummaryEnabled,
        quickRepliesEnabled = quickRepliesEnabled,
        baseUrl = baseUrl,
        model = model,
        telegramEnabled = telegramEnabled,
        monthlyLimitUsd = monthlyLimitUsd,
    )

    private fun AiSettings.toSecretsBackup() = SecretsBackup(
        apiKey = apiKey,
        telegramBotToken = telegramBotToken,
        telegramChatId = telegramChatId,
    )

    private fun AutoCalendarSettings.toBackup() = AutoCalendarBackup(
        mode = mode.key,
        calendarId = calendarId,
        reminderMinutes = reminderMinutes,
        reminderHour = reminderHour,
        meetingReminderMinutes = meetingReminderMinutes,
        categories = categories.map { it.key },
        intervalMinutes = intervalMinutes,
        includePaymentCode = includePaymentCode,
        enabled = enabled,
        allowedSenders = allowedSenders.toList(),
        ignoredSenders = ignoredSenders.toList(),
    )

    private fun AutoCalendarEntry.toBackup() = AutoCalendarEntryBackup(
        accountUuid = candidate.accountUuid,
        messageId = candidate.messageId,
        category = candidate.category.key,
        dueDate = candidate.dueDate.toString(),
        amountCents = candidate.amountCents,
        issuer = candidate.issuer,
        status = status.name,
        eventId = eventId,
        updatedAtMillis = updatedAtMillis,
        sender = sender,
        subject = subject,
        paymentCode = paymentCode,
        meetingStartTime = candidate.meeting?.startTime?.toString(),
        meetingDurationMinutes = candidate.meeting?.durationMinutes,
        meetingLocation = candidate.meeting?.location,
        meetingUid = candidate.meeting?.uid,
        meetingSequence = candidate.meeting?.sequence,
    )

    private fun EmailTask.toBackup() = EmailTaskBackup(
        id = id,
        accountUuid = accountUuid,
        messageId = messageId,
        description = description,
        dueDate = dueDate?.toString(),
        sender = sender,
        subject = subject,
        status = status.name,
        createdAtMillis = createdAtMillis,
        notifiedForDueDate = notifiedForDueDate?.toString(),
    )

    private fun ReplyTemplate.toBackup() = ReplyTemplateBackup(id = id, title = title, body = body)

    private fun FollowUpReminder.toBackup() = FollowUpBackup(
        key = key,
        accountId = accountId,
        messageIdHeader = messageIdHeader,
        subject = subject,
        dueMillis = dueMillis,
    )

    private fun AutoCalendarBackup.toSettings(): AutoCalendarSettings {
        val mode = AutoCalendarMode.entries.firstOrNull { it.key == this.mode } ?: throw InvalidBackupContentException()
        val categories = categories.map { key ->
            AutoCalendarCategory.fromKey(key) ?: throw InvalidBackupContentException()
        }.toSet()

        return AutoCalendarSettings(
            mode = mode,
            calendarId = calendarId,
            reminderMinutes = reminderMinutes,
            reminderHour = reminderHour,
            meetingReminderMinutes = meetingReminderMinutes,
            categories = categories,
            intervalMinutes = intervalMinutes,
            includePaymentCode = includePaymentCode,
            enabled = enabled,
            allowedSenders = allowedSenders.toSet(),
            ignoredSenders = ignoredSenders.toSet(),
        )
    }

    private fun AutoCalendarEntryBackup.toEntry(): AutoCalendarEntry {
        val category = AutoCalendarCategory.fromKey(category) ?: throw InvalidBackupContentException()
        val dueDate = parseDate(dueDate)
        val status = AutoCalendarEntryStatus.entries.firstOrNull { it.name == this.status }
            ?: throw InvalidBackupContentException()
        val meeting = meetingStartTime?.let {
            MeetingDetails(
                startTime = parseTime(it),
                durationMinutes = meetingDurationMinutes ?: MeetingDetails.DEFAULT_DURATION_MINUTES,
                location = meetingLocation,
                uid = meetingUid,
                sequence = meetingSequence ?: 0,
            )
        }

        return AutoCalendarEntry(
            candidate = AutoCalendarCandidate(
                accountUuid = accountUuid,
                messageId = messageId,
                category = category,
                dueDate = dueDate,
                amountCents = amountCents,
                issuer = issuer,
                meeting = meeting,
            ),
            status = status,
            eventId = eventId,
            updatedAtMillis = updatedAtMillis,
            sender = sender,
            subject = subject,
            paymentCode = paymentCode,
        )
    }

    private fun EmailTaskBackup.toTask(): EmailTask {
        val status = EmailTaskStatus.entries.firstOrNull { it.name == this.status }
            ?: throw InvalidBackupContentException()

        return EmailTask(
            id = id,
            accountUuid = accountUuid,
            messageId = messageId,
            description = description,
            dueDate = dueDate?.let(::parseDate),
            sender = sender,
            subject = subject,
            status = status,
            createdAtMillis = createdAtMillis,
            notifiedForDueDate = notifiedForDueDate?.let(::parseDate),
        )
    }

    private fun ReplyTemplateBackup.toTemplate() = ReplyTemplate(id = id, title = title, body = body)

    private fun FollowUpBackup.toReminder() = FollowUpReminder(
        key = key,
        accountId = accountId,
        messageIdHeader = messageIdHeader,
        subject = subject,
        dueMillis = dueMillis,
    )

    private fun parseDate(text: String): LocalDate = try {
        LocalDate.parse(text)
    } catch (_: DateTimeParseException) {
        throw InvalidBackupContentException()
    }

    private fun parseTime(text: String): LocalTime = try {
        LocalTime.parse(text)
    } catch (_: DateTimeParseException) {
        throw InvalidBackupContentException()
    }
}

internal class InvalidBackupContentException : Exception()
