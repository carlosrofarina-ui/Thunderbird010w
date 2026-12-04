package com.fsck.k9.storage.messages

import android.database.Cursor
import app.k9mail.legacy.mailstore.WeeklyMessageRowData
import com.fsck.k9.mail.Address
import com.fsck.k9.mailstore.LockableDatabase

/**
 * Read-only query over the existing `messages`, `folders` and `threads` tables for the weekly report.
 *
 * Received messages are dated by their arrival (`internal_date`), sent messages by their `date`. Trash, Spam, Drafts
 * and Outbox are left out, as are deleted messages and thread placeholders.
 */
internal class WeeklyStatsOperations(private val lockableDatabase: LockableDatabase) {

    /** Rows whose date is in `[fromMillis, toMillis)`. Never returns subjects or bodies. */
    fun getRows(fromMillis: Long, toMillis: Long): List<WeeklyMessageRowData> {
        return lockableDatabase.execute(false) { database ->
            database.rawQuery(
                """
SELECT is_sent, ts, sender_list, parent_arrival FROM (
    SELECT
        CASE WHEN f.type = 'sent' THEN 1 ELSE 0 END AS is_sent,
        CASE WHEN f.type = 'sent' THEN m.date ELSE m.internal_date END AS ts,
        m.sender_list AS sender_list,
        (
            SELECT p.internal_date
            FROM threads t
            JOIN threads pt ON pt.id = t.parent
            JOIN messages p ON p.id = pt.message_id
            JOIN folders pf ON pf.id = p.folder_id
            WHERE t.message_id = m.id AND p.empty = 0 AND p.deleted = 0
            AND pf.type NOT IN ('sent', 'drafts', 'outbox', 'trash', 'spam')
            LIMIT 1
        ) AS parent_arrival
    FROM messages m
    JOIN folders f ON f.id = m.folder_id
    WHERE m.empty = 0 AND m.deleted = 0 AND f.type NOT IN ('drafts', 'outbox', 'trash', 'spam')
)
WHERE ts >= CAST(? AS INTEGER) AND ts < CAST(? AS INTEGER)
                """,
                arrayOf(fromMillis.toString(), toMillis.toString()),
            ).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(
                            WeeklyMessageRowData(
                                isSent = cursor.getInt(0) == 1,
                                dateMillis = cursor.getLong(1),
                                senderAddress = firstAddress(cursor.getString(2)),
                                parentArrivalMillis = cursor.getLongOrNull(PARENT_ARRIVAL_COLUMN),
                            ),
                        )
                    }
                }
            }
        }
    }

    private fun Cursor.getLongOrNull(column: Int): Long? = if (isNull(column)) null else getLong(column)

    private fun firstAddress(senderList: String?): String {
        if (senderList.isNullOrEmpty()) return ""
        return Address.unpack(senderList).firstOrNull()?.address.orEmpty()
    }
}

private const val PARENT_ARRIVAL_COLUMN = 3
