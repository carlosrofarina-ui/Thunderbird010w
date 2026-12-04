package com.fsck.k9.storage.messages

import android.database.sqlite.SQLiteDatabase
import assertk.assertThat
import assertk.assertions.containsExactlyInAnyOrder
import assertk.assertions.hasSize
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import com.fsck.k9.mail.Address
import com.fsck.k9.mailstore.DatabasePreviewType
import com.fsck.k9.storage.RobolectricTest
import org.junit.After
import org.junit.Before
import org.junit.Test

class ContactStatsOperationsTest : RobolectricTest() {
    private lateinit var sqliteDatabase: SQLiteDatabase
    private lateinit var operations: ContactStatsOperations

    private val ana = "ana@x.com"

    @Before
    fun setUp() {
        sqliteDatabase = createDatabase()
        operations = ContactStatsOperations(createLockableDatabaseMock(sqliteDatabase))
    }

    @After
    fun tearDown() {
        sqliteDatabase.close()
    }

    private fun pack(vararg addresses: String) = Address.pack(addresses.map { Address(it) }.toTypedArray())

    private fun rows(address: String = ana, since: Long = 0) = operations.getRows(address, since)

    @Test
    fun `received from the contact and sent to the contact in to or cc are both found`() {
        val inbox = sqliteDatabase.createFolder(type = "inbox")
        val sent = sqliteDatabase.createFolder(type = "sent")
        sqliteDatabase.createMessage(inbox, internalDate = 100, senderList = pack("ANA@x.com"), uid = "1")
        sqliteDatabase.createMessage(sent, date = 200, toList = pack("ana@x.com"), uid = "2")
        sqliteDatabase.createMessage(sent, date = 300, toList = pack("bob@x.com"), ccList = pack(ana), uid = "3")
        sqliteDatabase.createMessage(inbox, internalDate = 400, senderList = pack("bob@x.com"), uid = "4")

        assertThat(rows().map { it.isSent to it.dateMillis })
            .containsExactlyInAnyOrder(false to 100L, true to 200L, true to 300L)
    }

    @Test
    fun `a longer address that contains the contact is not the contact`() {
        val inbox = sqliteDatabase.createFolder(type = "inbox")
        sqliteDatabase.createMessage(inbox, internalDate = 100, senderList = pack("banana@x.com"), uid = "1")
        sqliteDatabase.createMessage(inbox, internalDate = 100, senderList = pack("ana@x.com.br"), uid = "2")

        assertThat(rows()).hasSize(0)
    }

    @Test
    fun `trash, spam, drafts, outbox, deleted and placeholder messages are ignored`() {
        listOf("trash", "spam", "drafts", "outbox").forEach { type ->
            val folder = sqliteDatabase.createFolder(type = type)
            sqliteDatabase.createMessage(folder, internalDate = 5, date = 5, senderList = pack(ana), uid = type)
        }
        val inbox = sqliteDatabase.createFolder(type = "inbox")
        sqliteDatabase.createMessage(inbox, internalDate = 5, deleted = true, senderList = pack(ana), uid = "d")
        sqliteDatabase.createMessage(inbox, internalDate = 5, empty = true, senderList = pack(ana), uid = "e")
        sqliteDatabase.createMessage(inbox, internalDate = 5, senderList = pack(ana), uid = "ok")

        assertThat(rows()).hasSize(1)
    }

    @Test
    fun `subject and a text preview cut at 160 characters, nothing for other preview types`() {
        val inbox = sqliteDatabase.createFolder(type = "inbox")
        sqliteDatabase.createMessage(
            inbox, internalDate = 2, senderList = pack(ana), uid = "1", subject = "Proposta",
            previewType = DatabasePreviewType.TEXT, preview = "a".repeat(300),
        )
        sqliteDatabase.createMessage(
            inbox, internalDate = 1, senderList = pack(ana), uid = "2", subject = "Cifrada",
            previewType = DatabasePreviewType.ENCRYPTED, preview = "segredo",
        )

        val result = rows().associateBy { it.subject }

        assertThat(result.getValue("Proposta").snippet).isEqualTo("a".repeat(160))
        assertThat(result.getValue("Cifrada").snippet).isEqualTo("")
    }

    @Test
    fun `replies know the date of the message on the other side and the thread is shared`() {
        val inbox = sqliteDatabase.createFolder(type = "inbox")
        val sent = sqliteDatabase.createFolder(type = "sent")
        val original = sqliteDatabase.createMessage(inbox, internalDate = 100, senderList = pack(ana), uid = "1")
        val reply = sqliteDatabase.createMessage(
            sent, date = 300, toList = pack(ana), uid = "2", messageIdHeader = "<r@me>",
        )
        val answer = sqliteDatabase.createMessage(inbox, internalDate = 500, senderList = pack(ana), uid = "3")
        val root = sqliteDatabase.createThread(original)
        val replyThread = sqliteDatabase.createThread(reply, root = root, parent = root)
        sqliteDatabase.createThread(answer, root = root, parent = replyThread)

        val result = rows().associateBy { it.dateMillis }

        assertThat(result.getValue(300).parentDateMillis).isEqualTo(100L)
        assertThat(result.getValue(300).messageIdHeader).isEqualTo("<r@me>")
        assertThat(result.getValue(500).parentDateMillis).isEqualTo(300L)
        assertThat(result.getValue(100).parentDateMillis).isNull()
        assertThat(result.values.map { it.threadKey }.toSet()).hasSize(1)
    }

    @Test
    fun `only the newest message before the window is kept, as the last contact`() {
        val inbox = sqliteDatabase.createFolder(type = "inbox")
        listOf(10L, 20L, 500L).forEach {
            sqliteDatabase.createMessage(inbox, internalDate = it, senderList = pack(ana), uid = "$it")
        }

        assertThat(rows(since = 100).map { it.dateMillis }).containsExactlyInAnyOrder(20L, 500L)
    }
}
