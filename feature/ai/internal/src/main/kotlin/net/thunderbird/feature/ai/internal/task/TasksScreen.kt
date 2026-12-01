package net.thunderbird.feature.ai.internal.task

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import java.time.format.DateTimeFormatter
import net.thunderbird.components.ui.bolt.atom.button.ButtonOutlined
import net.thunderbird.components.ui.bolt.atom.card.CardOutlined
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextTitleMedium
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.feature.ai.internal.R
import net.thunderbird.feature.mail.message.autocalendar.EmailTask
import net.thunderbird.feature.mail.message.autocalendar.EmailTaskStatus

@Composable
internal fun TasksContent(
    state: TaskListContract.State,
    onEvent: (TaskListContract.Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        contentPadding = PaddingValues(BoltTheme.spacings.double),
        modifier = modifier
            .fillMaxWidth()
            .testTag(TaskListTestTags.LIST),
    ) {
        if (state.tasks.isEmpty()) {
            item {
                TextBodyMedium(text = stringResource(R.string.ai_internal_tasks_empty))
            }
        } else {
            items(state.tasks, key = { it.id }) { task ->
                TaskCard(task = task, onEvent = onEvent)
            }
        }
    }
}

@Composable
private fun TaskCard(
    task: EmailTask,
    onEvent: (TaskListContract.Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    CardOutlined(modifier = modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
            modifier = Modifier.padding(BoltTheme.spacings.double),
        ) {
            TextTitleMedium(
                text = task.description,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            val due = task.dueDate?.format(DATE_FORMAT)
            if (due != null) {
                TextBodyMedium(text = stringResource(R.string.ai_internal_tasks_due, due))
            }
            if (task.sender.isNotBlank() || task.subject.isNotBlank()) {
                TextBodyMedium(
                    text = listOf(task.sender, task.subject).filter { it.isNotBlank() }.joinToString(" · "),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half)) {
                if (task.status == EmailTaskStatus.Open) {
                    ButtonOutlined(
                        text = stringResource(R.string.ai_internal_tasks_done),
                        onClick = { onEvent(TaskListContract.Event.OnDoneClick(task.id)) },
                        modifier = Modifier.testTag(TaskListTestTags.DONE),
                    )
                } else {
                    ButtonOutlined(
                        text = stringResource(R.string.ai_internal_tasks_reopen),
                        onClick = { onEvent(TaskListContract.Event.OnReopenClick(task.id)) },
                        modifier = Modifier.testTag(TaskListTestTags.REOPEN),
                    )
                }
                if (task.messageId.isNotBlank()) {
                    ButtonOutlined(
                        text = stringResource(R.string.ai_internal_tasks_open_email),
                        onClick = { onEvent(TaskListContract.Event.OnOpenEmailClick(task.messageId)) },
                        modifier = Modifier.testTag(TaskListTestTags.OPEN_EMAIL),
                    )
                }
                ButtonOutlined(
                    text = stringResource(R.string.ai_internal_tasks_delete),
                    onClick = { onEvent(TaskListContract.Event.OnDeleteClick(task.id)) },
                    modifier = Modifier.testTag(TaskListTestTags.DELETE),
                )
            }
        }
    }
}

private val DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy")

internal object TaskListTestTags {
    const val LIST = "TaskList"
    const val DONE = "TaskListDone"
    const val REOPEN = "TaskListReopen"
    const val OPEN_EMAIL = "TaskListOpenEmail"
    const val DELETE = "TaskListDelete"
}
