package net.thunderbird.feature.mail.message.autocalendar

import java.time.LocalDate

internal class FakeTaskMailbox : TaskMailbox {
    var accounts: List<String> = listOf("acc")
    val messages = mutableListOf<ScannedMessage>()

    override fun accountUuids(): List<String> = accounts

    override suspend fun findInboxSince(accountUuid: String, sinceMillis: Long, limit: Int): List<ScannedMessage> =
        messages
            .filter { it.accountUuid == accountUuid && it.dateMillis >= sinceMillis }
            .sortedBy { it.dateMillis }
            .take(limit)
}

internal class FakeTaskScanStore : TaskScanStore {
    private val cursors = mutableMapOf<String, Long>()
    private val pending = mutableListOf<PendingBillMessage>()
    private val evaluated = mutableListOf<EvaluatedMessage>()

    override suspend fun getCursor(accountUuid: String): Long? = cursors[accountUuid]

    override suspend fun setCursor(accountUuid: String, cursorMillis: Long) {
        cursors[accountUuid] = cursorMillis
    }

    override suspend fun getPending(): List<PendingBillMessage> = pending.toList()

    override suspend fun addPending(message: PendingBillMessage) {
        if (pending.none { it.accountUuid == message.accountUuid && it.messageId == message.messageId }) {
            pending += message
        }
    }

    override suspend fun removePending(accountUuid: String, messageId: String) {
        pending.removeAll { it.accountUuid == accountUuid && it.messageId == messageId }
    }

    override suspend fun getEvaluated(): List<EvaluatedMessage> = evaluated.toList()

    override suspend fun markEvaluated(accountUuid: String, messageIds: Collection<String>, atMillis: Long) {
        messageIds.forEach { messageId ->
            evaluated.removeAll { it.accountUuid == accountUuid && it.messageId == messageId }
            evaluated += EvaluatedMessage(accountUuid, messageId, atMillis)
        }
    }
}

internal class FakeEmailTaskStore : EmailTaskStore {
    private val tasks = mutableListOf<EmailTask>()

    override suspend fun getAll(): List<EmailTask> = tasks.toList()

    override suspend fun get(id: String): EmailTask? = tasks.firstOrNull { it.id == id }

    override suspend fun putAll(tasks: List<EmailTask>) {
        val merged = EmailTasks.merge(existing = this.tasks, incoming = tasks)
        this.tasks.clear()
        this.tasks += merged
    }

    override suspend fun updateStatus(id: String, status: EmailTaskStatus) {
        val index = tasks.indexOfFirst { it.id == id }
        if (index >= 0) tasks[index] = tasks[index].copy(status = status)
    }

    override suspend fun markNotified(ids: Collection<String>, dueDate: LocalDate) {
        ids.forEach { id ->
            val index = tasks.indexOfFirst { it.id == id && it.dueDate == dueDate }
            if (index >= 0) tasks[index] = tasks[index].copy(notifiedForDueDate = dueDate)
        }
    }

    override suspend fun remove(id: String) {
        tasks.removeAll { it.id == id }
    }
}

internal class FakeTaskMessageSource : BillMessageSource {
    val loads = mutableMapOf<String, BillMessageLoad>()

    override suspend fun load(accountUuid: String, messageId: String): BillMessageLoad =
        loads[messageId] ?: BillMessageLoad.Unavailable
}

internal class FakeTaskExtractor : TaskExtractor {
    val results = mutableMapOf<String, TaskExtraction>()
    val calls = mutableListOf<String>()

    override suspend fun extract(accountUuid: String, message: BillMessage, today: LocalDate): TaskExtraction {
        calls += message.text
        return results[message.text] ?: TaskExtraction.NoTasks
    }
}
