package net.thunderbird.feature.ai.internal.backup

import kotlinx.serialization.Serializable

internal object MandaiBackupFormat {
    const val ID = "mandai-backup"
    const val VERSION = 1
    const val FILE_MIME_TYPE = "application/json"
    const val FILE_EXTENSION = "json"
    const val MAX_FILE_BYTES = 2 * 1024 * 1024
}

/**
 * Wrapper written to the file. When [encrypted] is true, [payload] is the Base64 of the AES-GCM cipher text and
 * [iterations], [salt] and [iv] describe how to derive the key and decrypt it. When it is false, [payload] is the
 * JSON of [BackupPayload].
 */
@Serializable
internal data class BackupEnvelope(
    val format: String = MandaiBackupFormat.ID,
    val version: Int = MandaiBackupFormat.VERSION,
    val createdAtMillis: Long,
    val encrypted: Boolean,
    val iterations: Int? = null,
    val salt: String? = null,
    val iv: String? = null,
    val payload: String,
)

/**
 * Everything the MandAI settings screen can restore. [secrets] is only present when the user asked to include the API
 * key and tokens and set a password.
 */
@Serializable
internal data class BackupPayload(
    val ai: AiBackup,
    val secrets: SecretsBackup? = null,
    val autoCalendar: AutoCalendarBackup? = null,
    val autoCalendarEntries: List<AutoCalendarEntryBackup> = emptyList(),
    val taskSettings: TaskSettingsBackup? = null,
    val tasks: List<EmailTaskBackup> = emptyList(),
    val replyTemplates: List<ReplyTemplateBackup> = emptyList(),
    val followUps: List<FollowUpBackup> = emptyList(),
    val briefing: BriefingBackup? = null,
    // Null in backups made before these sections existed; restoring those leaves what is installed untouched.
    val mailRules: List<MailRuleBackup>? = null,
    val signatureCatalogs: List<SignatureCatalogBackup>? = null,
    val cancelledSubscriptions: List<CancelledSubscriptionBackup>? = null,
    val focus: FocusBackup? = null,
    val weeklyReport: WeeklyReportBackup? = null,
)

@Serializable
internal data class AiBackup(
    val enabled: Boolean,
    val threadSummaryEnabled: Boolean,
    val quickRepliesEnabled: Boolean,
    val baseUrl: String,
    val model: String,
    val telegramEnabled: Boolean,
    // Null in backups made before the limit existed; restoring those keeps the limit already installed.
    val monthlyLimitUsd: Double? = null,
)

@Serializable
internal data class SecretsBackup(
    val apiKey: String = "",
    val telegramBotToken: String = "",
    val telegramChatId: String = "",
)

@Serializable
internal data class AutoCalendarBackup(
    val mode: String,
    val calendarId: Long? = null,
    val reminderMinutes: List<Int> = emptyList(),
    val reminderHour: Int = 9,
    val meetingReminderMinutes: List<Int> = emptyList(),
    val categories: List<String> = emptyList(),
    val intervalMinutes: Int = 60,
    val includePaymentCode: Boolean = false,
    val enabled: Boolean = false,
    val allowedSenders: List<String> = emptyList(),
    val ignoredSenders: List<String> = emptyList(),
)

@Serializable
internal data class AutoCalendarEntryBackup(
    val accountUuid: String,
    val messageId: String,
    val category: String,
    val dueDate: String,
    val amountCents: Long? = null,
    val issuer: String = "",
    val status: String,
    val eventId: Long? = null,
    val updatedAtMillis: Long,
    val sender: String = "",
    val subject: String = "",
    val paymentCode: String? = null,
    val meetingStartTime: String? = null,
    val meetingDurationMinutes: Int? = null,
    val meetingLocation: String? = null,
    val meetingUid: String? = null,
    val meetingSequence: Int? = null,
)

@Serializable
internal data class TaskSettingsBackup(
    val enabled: Boolean,
)

@Serializable
internal data class EmailTaskBackup(
    val id: String,
    val accountUuid: String,
    val messageId: String,
    val description: String,
    val dueDate: String? = null,
    val sender: String,
    val subject: String,
    val status: String,
    val createdAtMillis: Long,
    val notifiedForDueDate: String? = null,
)

@Serializable
internal data class ReplyTemplateBackup(
    val id: String,
    val title: String,
    val body: String,
)

@Serializable
internal data class FollowUpBackup(
    val key: String,
    val accountId: String,
    val messageIdHeader: String,
    val subject: String,
    val dueMillis: Long,
)

@Serializable
internal data class WeeklyReportBackup(
    val enabled: Boolean,
    val dayOfWeek: Int,
    val hour: Int,
    val minute: Int,
)

@Serializable
internal data class BriefingBackup(
    val enabled: Boolean,
    val hour: Int,
    val minute: Int,
)

internal enum class BackupSection {
    Ai,
    Secrets,
    AutoCalendar,
    AutoCalendarHistory,
    Tasks,
    ReplyTemplates,
    FollowUps,
    Briefing,
    MailRules,
    Signatures,
    SubscriptionHistory,
    Focus,
    WeeklyReport,
}

internal data class BackupPreviewSection(
    val section: BackupSection,
    val itemCount: Int,
)

internal data class BackupPreview(
    val sections: List<BackupPreviewSection>,
    val hasSecrets: Boolean,
)

/** Reasons a backup file can be refused or an operation can fail. They map to user-facing texts in the screen. */
internal sealed interface BackupFailure {
    data object InvalidFile : BackupFailure

    data object UnsupportedVersion : BackupFailure

    data object PasswordRequired : BackupFailure

    data object WrongPassword : BackupFailure

    data object IoError : BackupFailure
}
