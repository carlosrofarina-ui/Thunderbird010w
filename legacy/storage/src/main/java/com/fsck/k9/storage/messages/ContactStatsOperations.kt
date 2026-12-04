package com.fsck.k9.storage.messages

import android.database.Cursor
import app.k9mail.legacy.mailstore.ContactMessageRowData
import com.fsck.k9.mail.Address
import com.fsck.k9.mailstore.LockableDatabase

/**
 * Read-only query over the existing `messages`, `folders` and `threads` tables for the contact panel.
 *
 * Received messages are dated by their arrival (`internal_date`) and matched by sender; sent messages by their `date`
 * and matched by To, Cc or Bcc. Trash, Spam, Drafts and Outbox are left out, as are deleted messages and thread
 * placeholders. The body is never read; only the subject and the short text preview the client already stored.
 */
internal class ContactStatsOperations(private val lockableDatabase: LockableDatabase) {

    /**
     * Messages with [address] dated since [sinceMillis], plus the newest older one (the last contact), newest first.
     */
    fun getRows(address: String, sinceMillis: Long): List<ContactMessageRowData> {
        val wanted = address.trim().lowercase()
        if (wanted.isEmpty()) return emptyList()

        val all = lockableDatabase.execute(false) { database ->
            database.rawQuery(QUERY, arrayOf("%$wanted%", "%$wanted%", "%$wanted%", "%$wanted%")).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        cursor.toRow(wanted)?.let { add(it) }
                    }
                }
            }
        }
        val inWindow = all.filter { it.dateMillis >= sinceMillis }
        val lastBefore = all.filter { it.dateMillis < sinceMillis }.maxByOrNull { it.dateMillis }
        return inWindow + listOfNotNull(lastBefore)
    }

    private fun Cursor.toRow(wanted: String): ContactMessageRowData? {
        val isSent = getInt(IS_SENT) == 1
        val addresses = if (isSent) getString(TO) + CC_SEPARATOR + getString(CC) + CC_SEPARATOR + getString(BCC)
        else getString(SENDER)
        if (!addresses.matches(wanted)) return null
        val previewIsText = getString(PREVIEW_TYPE) == "text"
        return ContactMessageRowData(
            isSent = isSent,
            dateMillis = getLong(TS),
            threadKey = getLong(THREAD_KEY).toString(),
            messageIdHeader = if (isSent) getString(MESSAGE_ID) else null,
            parentDateMillis = if (isNull(PARENT_TS)) null else getLong(PARENT_TS),
            subject = getString(SUBJECT).orEmpty(),
            snippet = if (previewIsText) getString(PREVIEW).orEmpty().take(SNIPPET_LENGTH) else "",
        )
    }

    private fun String?.matches(wanted: String): Boolean {
        if (isNullOrEmpty()) return false
        return split(CC_SEPARATOR).filter { it.isNotEmpty() }.any { list ->
            Address.unpack(list).any { it.address.equals(wanted, ignoreCase = true) }
        }
    }

    private companion object {
        const val CC_SEPARATOR = "\u0000"
        const val SNIPPET_LENGTH = 160
        const val IS_SENT = 0
        const val TS = 1
        const val SENDER = 2
        const val TO = 3
        const val CC = 4
        const val BCC = 5
        const val SUBJECT = 6
        const val PREVIEW_TYPE = 7
        const val PREVIEW = 8
        const val MESSAGE_ID = 9
        const val THREAD_KEY = 10
        const val PARENT_TS = 11

        const val QUERY = """
SELECT
    CASE WHEN f.type = 'sent' THEN 1 ELSE 0 END AS is_sent,
    CASE WHEN f.type = 'sent' THEN m.date ELSE m.internal_date END AS ts,
    m.sender_list, m.to_list, m.cc_list, m.bcc_list, m.subject, m.preview_type, m.preview, m.message_id,
    COALESCE(t.root, t.id, -m.id) AS thread_key,
    (
        SELECT CASE WHEN pf.type = 'sent' THEN p.date ELSE p.internal_date END
        FROM threads pt
        JOIN messages p ON p.id = pt.message_id
        JOIN folders pf ON pf.id = p.folder_id
        WHERE pt.id = t.parent AND p.empty = 0 AND p.deleted = 0
        AND (pf.type = 'sent') <> (f.type = 'sent')
        AND pf.type NOT IN ('drafts', 'outbox', 'trash', 'spam')
        LIMIT 1
    ) AS parent_ts
FROM messages m
JOIN folders f ON f.id = m.folder_id
LEFT JOIN threads t ON t.message_id = m.id
WHERE m.empty = 0 AND m.deleted = 0 AND f.type NOT IN ('drafts', 'outbox', 'trash', 'spam')
AND (
    (f.type <> 'sent' AND m.sender_list LIKE ?)
    OR (f.type = 'sent' AND (m.to_list LIKE ? OR m.cc_list LIKE ? OR m.bcc_list LIKE ?))
)
ORDER BY ts DESC
LIMIT 600
"""
    }
}
