package com.fsck.k9.storage.messages

import android.database.sqlite.SQLiteDatabase
import assertk.assertThat
import assertk.assertions.containsExactlyInAnyOrder
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import com.fsck.k9.storage.RobolectricTest
import org.junit.After
import org.junit.Before
import org.junit.Test

class WeeklyStatsOperationsTest : RobolectricTest() {
    private lateinit var sqliteDatabase: SQLiteDatabase
    private lateinit var operations: WeeklyStatsOperations

    @Before
    fun setUp() {
        sqliteDatabase = createDatabase()
        operations = WeeklyStatsOperations(createLockableDatabaseMock(sqliteDatabase))
    }

    @After
    fun tearDown() {
        sqliteDatabase.close()
    }

    private fun rows(from: Long = 0, to: Long = 10_000) = operations.getRows(from, to)

    @Test
    fun `received messages are dated by arrival and sent messages by their date`() {
        val inbox = sqliteDatabase.createFolder(type = "inbox")
        val sent = sqliteDatabase.createFolder(type = "sent")
        sqliteDatabase.createMessage(inbox, date = 1, internalDate = 500, senderList = "ana@x.com", uid = "1")
        sqliteDatabase.createMessage(sent, date = 700, internalDate = 9_999, senderList = "me@x.com", uid = "2")

        val result = rows()

        assertThat(result.map { it.isSent to it.dateMillis }).containsExactlyInAnyOrder(false to 500L, true to 700L)
    }

    @Test
    fun `sender is the first address, without the display name`() {
        val inbox = sqliteDatabase.createFolder(type = "inbox")
        sqliteDatabase.createMessage(
            inbox,
            internalDate = 5,
            senderList = com.fsck.k9.mail.Address.pack(arrayOf(com.fsck.k9.mail.Address("ana@x.com", "Ana"))),
            uid = "1",
        )

        assertThat(rows().single().senderAddress).isEqualTo("ana@x.com")
    }

    @Test
    fun `trash, spam, drafts, outbox, deleted and placeholder messages are ignored`() {
        listOf("trash", "spam", "drafts", "outbox").forEach { type ->
            val folder = sqliteDatabase.createFolder(type = type)
            sqliteDatabase.createMessage(folder, internalDate = 5, date = 5, uid = type)
        }
        val inbox = sqliteDatabase.createFolder(type = "inbox")
        sqliteDatabase.createMessage(inbox, internalDate = 5, deleted = true, uid = "d")
        sqliteDatabase.createMessage(inbox, internalDate = 5, empty = true, uid = "e")
        sqliteDatabase.createMessage(inbox, internalDate = 5, uid = "ok")

        assertThat(rows()).hasSize(1)
    }

    @Test
    fun `messages outside the interval are left out and the end is exclusive`() {
        val inbox = sqliteDatabase.createFolder(type = "inbox")
        listOf(99L, 100L, 199L, 200L).forEach { sqliteDatabase.createMessage(inbox, internalDate = it, uid = "$it") }

        assertThat(rows(100, 200).map { it.dateMillis }).containsExactlyInAnyOrder(100L, 199L)
    }

    @Test
    fun `a sent reply knows when the received message it answers arrived`() {
        val inbox = sqliteDatabase.createFolder(type = "inbox")
        val sent = sqliteDatabase.createFolder(type = "sent")
        val original = sqliteDatabase.createMessage(inbox, internalDate = 100, uid = "1")
        val reply = sqliteDatabase.createMessage(sent, date = 300, uid = "2")
        val originalThread = sqliteDatabase.createThread(original)
        sqliteDatabase.createThread(reply, root = originalThread, parent = originalThread)

        val sentRow = rows(from = 250).single()

        assertThat(sentRow.isSent).isEqualTo(true)
        assertThat(sentRow.parentArrivalMillis).isEqualTo(100L)
    }

    @Test
    fun `a sent message without a received parent has no arrival time`() {
        val sent = sqliteDatabase.createFolder(type = "sent")
        val own = sqliteDatabase.createMessage(sent, date = 300, uid = "2")
        sqliteDatabase.createThread(own)

        assertThat(rows().single().parentArrivalMillis).isNull()
    }

    @Test
    fun `a parent in the trash does not count as the answered message`() {
        val trash = sqliteDatabase.createFolder(type = "trash")
        val sent = sqliteDatabase.createFolder(type = "sent")
        val original = sqliteDatabase.createMessage(trash, internalDate = 100, uid = "1")
        val reply = sqliteDatabase.createMessage(sent, date = 300, uid = "2")
        val originalThread = sqliteDatabase.createThread(original)
        sqliteDatabase.createThread(reply, root = originalThread, parent = originalThread)

        assertThat(rows().single().parentArrivalMillis).isNull()
    }
}
