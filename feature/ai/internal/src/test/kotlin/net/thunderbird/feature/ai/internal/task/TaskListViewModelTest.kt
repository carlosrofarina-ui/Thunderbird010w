package net.thunderbird.feature.ai.internal.task

import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.hasSize
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import java.time.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import net.thunderbird.components.ui.testing.coroutines.MainDispatcherHelper
import net.thunderbird.feature.ai.internal.task.TaskListContract.Effect
import net.thunderbird.feature.ai.internal.task.TaskListContract.Event
import net.thunderbird.feature.mail.message.autocalendar.EmailTask
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStatus
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStore
import net.thunderbird.feature.mail.message.autocalendar.EmailTasks

@OptIn(ExperimentalCoroutinesApi::class)
class TaskListViewModelTest {

    private val mainDispatcher = MainDispatcherHelper(UnconfinedTestDispatcher())
    private val store = FakeTaskListStore()

    @BeforeTest
    fun setUp() {
        mainDispatcher.setUp()
    }

    @AfterTest
    fun tearDown() {
        mainDispatcher.tearDown()
    }

    @Test
    fun `should load the open tasks first`() = runTest {
        store.tasks += task("Feita", status = EmailTaskStatus.Done)
        store.tasks += task("Sem prazo")
        store.tasks += task("Com prazo", dueDate = LocalDate.of(2026, 12, 5))

        val testSubject = createTestSubject()

        assertThat(testSubject.state.value.tasks.map { it.description })
            .containsExactly("Com prazo", "Sem prazo", "Feita")
        assertThat(testSubject.state.value.isLoading).isFalse()
    }

    @Test
    fun `should mark a task as done`() = runTest {
        store.tasks += task("Enviar proposta")

        val testSubject = createTestSubject()
        testSubject.event(Event.OnDoneClick(EmailTasks.id("acc", "m1", "Enviar proposta")))

        assertThat(store.tasks.single().status).isEqualTo(EmailTaskStatus.Done)
        assertThat(testSubject.state.value.tasks.single().status).isEqualTo(EmailTaskStatus.Done)
    }

    @Test
    fun `should reopen a task`() = runTest {
        store.tasks += task("Enviar proposta", status = EmailTaskStatus.Done)

        val testSubject = createTestSubject()
        testSubject.event(Event.OnReopenClick(EmailTasks.id("acc", "m1", "Enviar proposta")))

        assertThat(store.tasks.single().status).isEqualTo(EmailTaskStatus.Open)
        assertThat(testSubject.state.value.tasks.single().status).isEqualTo(EmailTaskStatus.Open)
    }

    @Test
    fun `should delete a task`() = runTest {
        store.tasks += task("Enviar proposta")

        val testSubject = createTestSubject()
        testSubject.event(Event.OnDeleteClick(EmailTasks.id("acc", "m1", "Enviar proposta")))

        assertThat(store.tasks).isEmpty()
        assertThat(testSubject.state.value.tasks).isEmpty()
    }

    @Test
    fun `should open the origin email`() = runTest {
        val testSubject = createTestSubject()

        testSubject.effect.test {
            testSubject.event(Event.OnOpenEmailClick("m1"))

            assertThat(awaitItem()).isEqualTo(Effect.OpenEmail("m1"))
        }
    }

    @Test
    fun `should ignore opening an email when the task has none`() = runTest {
        val testSubject = createTestSubject()

        testSubject.effect.test {
            testSubject.event(Event.OnOpenEmailClick(""))

            expectNoEvents()
        }
    }

    @Test
    fun `should hide the loading state when there are no tasks`() = runTest {
        val testSubject = createTestSubject()

        assertThat(testSubject.state.value.tasks).hasSize(0)
        assertThat(testSubject.state.value.isLoading).isFalse()
    }

    private fun createTestSubject() = TaskListViewModel(store = store)

    private fun task(
        description: String,
        dueDate: LocalDate? = null,
        status: EmailTaskStatus = EmailTaskStatus.Open,
    ) = EmailTask(
        id = EmailTasks.id("acc", "m1", description),
        accountUuid = "acc",
        messageId = "m1",
        description = description,
        dueDate = dueDate,
        sender = "Ana",
        subject = "Assunto",
        status = status,
        createdAtMillis = 1L,
    )
}

private class FakeTaskListStore : EmailTaskStore {
    val tasks = mutableListOf<EmailTask>()

    override suspend fun getAll(): List<EmailTask> = tasks.toList()

    override suspend fun get(id: String): EmailTask? = tasks.firstOrNull { it.id == id }

    override suspend fun putAll(tasks: List<EmailTask>) {
        this.tasks += tasks
    }

    override suspend fun updateStatus(id: String, status: EmailTaskStatus) {
        val index = tasks.indexOfFirst { it.id == id }
        if (index >= 0) tasks[index] = tasks[index].copy(status = status)
    }

    override suspend fun markNotified(ids: Collection<String>, dueDate: LocalDate) = Unit

    override suspend fun remove(id: String) {
        tasks.removeAll { it.id == id }
    }
}
