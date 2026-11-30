package com.fsck.k9.storage.messages

import app.k9mail.legacy.mailstore.LocalMessageLocation
import com.fsck.k9.mailstore.LockableDatabase

/**
 * Read-only queries over the existing `messages`, `threads` and `folders` tables.
 */
internal class ReplyLookupOperations(private val lockableDatabase: LockableDatabase) {

    /**
     * A reply is a received message in the thread below any entry (real or placeholder) of the given `Message-ID`.
     * Replies arriving in other folders hang below a placeholder entry, so entries of every folder are used.
     */
    fun hasReplyTo(messageIdHeader: String): Boolean {
        return lockableDatabase.execute(false) { database ->
            database.rawQuery(
                """
WITH RECURSIVE descendants(id) AS (
    SELECT t.id FROM threads t JOIN messages m ON m.id = t.message_id WHERE m.message_id = ?
    UNION
    SELECT c.id FROM threads c JOIN descendants d ON c.parent = d.id
)
SELECT 1
FROM descendants d
JOIN threads t ON t.id = d.id
JOIN messages m ON m.id = t.message_id
JOIN folders f ON f.id = m.folder_id
WHERE m.empty = 0 AND m.deleted = 0 AND m.message_id != ?
AND f.type NOT IN ('sent', 'drafts', 'outbox', 'trash', 'spam')
LIMIT 1
                """,
                arrayOf(messageIdHeader, messageIdHeader),
            ).use { cursor -> cursor.moveToFirst() }
        }
    }

    fun findMessageLocation(messageIdHeader: String): LocalMessageLocation? {
        return lockableDatabase.execute(false) { database ->
            database.rawQuery(
                """
SELECT m.folder_id, m.uid
FROM messages m
JOIN folders f ON f.id = m.folder_id
WHERE m.message_id = ? AND m.empty = 0 AND m.deleted = 0 AND f.type NOT IN ('outbox', 'drafts')
ORDER BY CASE f.type WHEN 'sent' THEN 0 ELSE 1 END, m.id
LIMIT 1
                """,
                arrayOf(messageIdHeader),
            ).use { cursor ->
                if (cursor.moveToFirst()) LocalMessageLocation(cursor.getLong(0), cursor.getString(1)) else null
            }
        }
    }
}
