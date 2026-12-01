package net.thunderbird.feature.mail.message.rule

/** Result of applying one rule action to one message. */
sealed interface RuleExecution {
    data class Applied(
        val targetFolderId: Long? = null,
        val rfcMessageId: String? = null,
    ) : RuleExecution

    /** The move target was not found in the account. Nothing was changed. */
    data object FolderNotFound : RuleExecution

    /** The message no longer exists locally. Nothing was changed. */
    data object MessageNotFound : RuleExecution

    data object Failed : RuleExecution
}

enum class RuleUndoResult {
    Undone,
    NotFound,
    Failed,
}

/**
 * Applies and undoes the actions of the rules. Only moves, marks as read, stars and archives; it never deletes or
 * sends a message.
 */
interface RuleActionExecutor {
    suspend fun execute(message: RuleMessage, action: RuleAction): RuleExecution

    suspend fun undo(entry: RuleHistoryEntry): RuleUndoResult
}
