package net.thunderbird.feature.mail.message.rule

/**
 * Reads the Inbox from the local database. Never contacts a server.
 */
interface RuleMailbox {
    /** Accounts that have an Inbox to look at. */
    fun accountUuids(): List<String>

    /** Inbox messages received at or after [sinceMillis], oldest first, at most [limit]. */
    suspend fun findInboxSince(accountUuid: String, sinceMillis: Long, limit: Int): List<RuleMessage>

    /** The newest Inbox messages of the account, newest first, at most [limit]. */
    suspend fun newestInbox(accountUuid: String, limit: Int): List<RuleMessage>
}

/** A message the check already looked at, so it is never evaluated twice. */
data class EvaluatedRuleMessage(
    val accountUuid: String,
    val messageId: String,
    val evaluatedAtMillis: Long,
)

/**
 * Where the periodic check remembers how far it got. Its own ConfigStore; no table of the original app is touched.
 */
interface RuleScanStore {
    suspend fun getCursor(accountUuid: String): Long?

    suspend fun setCursor(accountUuid: String, cursorMillis: Long)

    suspend fun getEvaluated(): List<EvaluatedRuleMessage>

    suspend fun markEvaluated(accountUuid: String, messageIds: Collection<String>, atMillis: Long)
}

/**
 * One action the app applied, with everything needed to undo it.
 *
 * @param sourceFolderId Folder the message was in before the action.
 * @param targetFolderId Folder it moved to, when the action was a move or an archive.
 * @param rfcMessageId `Message-ID` header, used to find the message again after the move changed its UID.
 */
data class RuleHistoryEntry(
    val id: String,
    val ruleId: String,
    val ruleTitle: String,
    val accountUuid: String,
    val messageId: String,
    val messageSubject: String,
    val sender: String,
    val action: RuleAction,
    val sourceFolderId: Long,
    val targetFolderId: Long? = null,
    val rfcMessageId: String? = null,
    val appliedAtMillis: Long,
    val undoneAtMillis: Long? = null,
)

interface RuleHistoryStore {
    /** Newest first. */
    suspend fun getAll(): List<RuleHistoryEntry>

    suspend fun add(entry: RuleHistoryEntry)

    suspend fun markUndone(id: String, atMillis: Long)

    companion object {
        const val MAX_ENTRIES = 500
    }
}

/** What a rule would do to one message; nothing is applied by the preview. */
data class RulePreviewItem(
    val message: RuleMessage,
    val rule: MailRule?,
    val action: RuleAction?,
)

/** Counts only, so it is safe to log. */
data class RuleScanSummary(
    val scanned: Int,
    val applied: Int,
)

/**
 * Classifies a message into a semantic category written by the user, e.g. "nota fiscal" or "newsletter".
 *
 * Returns `null` when the classification could not be done (no consent, no configuration, provider failure), so the
 * caller does not treat it as a negative answer.
 */
interface RuleSemanticClassifier {
    suspend fun matches(
        accountUuid: String,
        category: String,
        senderName: String,
        senderEmail: String,
        subject: String,
        snippet: String,
    ): Boolean?
}
