package net.thunderbird.feature.ai.internal.report

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import net.thunderbird.components.ui.bolt.atom.button.ButtonFilledTonal
import net.thunderbird.components.ui.bolt.atom.button.ButtonOutlined
import net.thunderbird.components.ui.bolt.atom.card.CardOutlined
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextDisplaySmall
import net.thunderbird.components.ui.bolt.atom.text.TextTitleMedium
import net.thunderbird.components.ui.bolt.organism.TopAppBarWithBackButton
import net.thunderbird.components.ui.bolt.template.Scaffold
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.contract.mvi.observe
import net.thunderbird.feature.ai.internal.R
import net.thunderbird.feature.ai.internal.report.WeeklyReportContract.Event
import net.thunderbird.feature.ai.internal.ui.aiErrorMessage
import net.thunderbird.feature.ai.report.WeeklyAccountMetrics
import net.thunderbird.feature.ai.report.WeeklyReport
import net.thunderbird.feature.ai.report.WeeklyReportSettings
import org.koin.compose.viewmodel.koinViewModel

internal object WeeklyReportTestTags {
    const val LIST = "WeeklyReportList"
    const val EMPTY = "WeeklyReportEmpty"
    const val RECEIVED = "WeeklyReportReceived"
    const val SENT = "WeeklyReportSent"
    const val CHART = "WeeklyReportChart"
    const val INSIGHT = "WeeklyReportInsight"
    const val GENERATE = "WeeklyReportGenerate"
    const val TOGGLE = "WeeklyReportToggle"
}

@Composable
internal fun WeeklyReportScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: WeeklyReportContract.ViewModel = koinViewModel<WeeklyReportViewModel>(),
) {
    val (state, dispatch) = viewModel.observe { }

    Scaffold(
        topBar = {
            TopAppBarWithBackButton(
                title = stringResource(R.string.ai_internal_weekly_title),
                onBackClick = onBack,
            )
        },
        modifier = modifier,
    ) { innerPadding ->
        WeeklyReportContent(
            state = state.value,
            onSelectAccount = { dispatch(Event.OnSelectAccount(it)) },
            onGenerateInsight = { dispatch(Event.OnGenerateInsight) },
            onEvent = dispatch,
            modifier = Modifier.padding(innerPadding),
        )
    }
}

@Composable
internal fun WeeklyReportContent(
    state: WeeklyReportContract.State,
    onSelectAccount: (String?) -> Unit,
    onGenerateInsight: () -> Unit,
    modifier: Modifier = Modifier,
    onEvent: (Event) -> Unit = {},
) {
    val report = state.report
    val metrics = state.visibleMetrics
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        contentPadding = PaddingValues(BoltTheme.spacings.double),
        modifier = modifier.fillMaxWidth().testTag(WeeklyReportTestTags.LIST),
    ) {
        when {
            state.isLoading -> item { TextBodyMedium(text = stringResource(R.string.ai_internal_weekly_loading)) }

            report == null || metrics == null -> item {
                TextBodyMedium(text = stringResource(R.string.ai_internal_weekly_failed))
            }

            else -> {
                item { RangeTitle(report) }
                if (report.perAccount.size > 1) {
                    item { AccountSelector(state, onSelectAccount) }
                }
                if (report.isEmpty) {
                    item {
                        TextBodyMedium(
                            text = stringResource(R.string.ai_internal_weekly_empty),
                            modifier = Modifier.testTag(WeeklyReportTestTags.EMPTY),
                        )
                    }
                }
                item { MailCard(report, metrics, showComparison = state.selectedAccountId == null) }
                item { ChartCard(metrics) }
                item { SendersCard(metrics) }
                item { ResponseCard(metrics) }
                item { ActivityCard(report) }
                item { InsightCard(state, onGenerateInsight) }
                item { NotificationCard(state.settings, onEvent) }
            }
        }
    }
}

@Composable
private fun RangeTitle(report: WeeklyReport) {
    val format = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    val zone = ZoneId.systemDefault()
    val start = Instant.ofEpochMilli(report.window.startMillis).atZone(zone).toLocalDate()
    val end = Instant.ofEpochMilli(report.window.endMillis - 1).atZone(zone).toLocalDate()
    TextTitleMedium(text = stringResource(R.string.ai_internal_weekly_range, format.format(start), format.format(end)))
}

@Composable
private fun AccountSelector(state: WeeklyReportContract.State, onSelect: (String?) -> Unit) {
    val report = state.report ?: return
    Row(
        horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
        modifier = Modifier.horizontalScroll(rememberScrollState()),
    ) {
        val total = stringResource(R.string.ai_internal_weekly_all_accounts)
        AccountChip(total, selected = state.selectedAccountId == null) { onSelect(null) }
        report.perAccount.keys.forEach { id ->
            val name = state.accountNames[id]?.takeIf { it.isNotBlank() }
                ?: stringResource(R.string.ai_internal_weekly_account_fallback)
            AccountChip(name, selected = state.selectedAccountId == id) { onSelect(id) }
        }
    }
}

@Composable
private fun AccountChip(text: String, selected: Boolean, onClick: () -> Unit) {
    if (selected) ButtonFilledTonal(text = text, onClick = onClick) else ButtonOutlined(text = text, onClick = onClick)
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    CardOutlined(modifier = Modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
            modifier = Modifier.padding(BoltTheme.spacings.double),
        ) {
            TextTitleMedium(text = title)
            content()
        }
    }
}

@Composable
private fun MailCard(report: WeeklyReport, metrics: WeeklyAccountMetrics, showComparison: Boolean) {
    SectionCard(stringResource(R.string.ai_internal_weekly_mail_title)) {
        Row(horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.quadruple)) {
            BigNumber(
                label = stringResource(R.string.ai_internal_weekly_received),
                value = metrics.received,
                previous = report.previousTotal.received.takeIf { showComparison },
                tag = WeeklyReportTestTags.RECEIVED,
            )
            BigNumber(
                label = stringResource(R.string.ai_internal_weekly_sent),
                value = metrics.sent,
                previous = report.previousTotal.sent.takeIf { showComparison },
                tag = WeeklyReportTestTags.SENT,
            )
        }
    }
}

@Composable
private fun BigNumber(label: String, value: Int, previous: Int?, tag: String) {
    Column(modifier = Modifier.testTag(tag)) {
        TextDisplaySmall(text = value.toString())
        TextBodyMedium(text = label)
        if (previous != null) {
            TextBodyMedium(
                text = stringResource(R.string.ai_internal_weekly_vs_previous, signed(value - previous)),
                color = BoltTheme.colors.onSurfaceVariant,
            )
        }
    }
}

private fun signed(delta: Int): String = if (delta > 0) "+$delta" else delta.toString()

@Composable
private fun ChartCard(metrics: WeeklyAccountMetrics) {
    val labels = DayOfWeek.entries.map { it.getDisplayName(TextStyle.NARROW, Locale.getDefault()) }
    SectionCard(stringResource(R.string.ai_internal_weekly_chart_title)) {
        WeeklyBarChart(
            values = metrics.receivedPerDay,
            labels = labels,
            modifier = Modifier.fillMaxWidth().testTag(WeeklyReportTestTags.CHART),
        )
    }
}

@Composable
private fun SendersCard(metrics: WeeklyAccountMetrics) {
    SectionCard(stringResource(R.string.ai_internal_weekly_senders_title)) {
        if (metrics.topSenders.isEmpty()) {
            TextBodyMedium(text = stringResource(R.string.ai_internal_weekly_senders_none))
        }
        metrics.topSenders.forEach { sender ->
            TextBodyMedium(text = stringResource(R.string.ai_internal_weekly_sender_line, sender.address, sender.count))
        }
    }
}

@Composable
private fun ResponseCard(metrics: WeeklyAccountMetrics) {
    SectionCard(stringResource(R.string.ai_internal_weekly_response_title)) {
        val average = metrics.averageResponseMillis
        TextBodyMedium(
            text = if (average == null) {
                stringResource(R.string.ai_internal_weekly_response_none)
            } else {
                durationText(average)
            },
        )
        TextBodyMedium(text = stringResource(R.string.ai_internal_weekly_unanswered, metrics.unanswered))
    }
}

@Composable
private fun durationText(millis: Long): String {
    val minutes = millis / MILLIS_PER_MINUTE
    val hours = minutes / MINUTES_PER_HOUR
    val rest = minutes % MINUTES_PER_HOUR
    return when {
        hours == 0L -> stringResource(R.string.ai_internal_weekly_duration_minutes, minutes)
        rest == 0L -> stringResource(R.string.ai_internal_weekly_duration_hours, hours)
        else -> stringResource(R.string.ai_internal_weekly_duration_hours_minutes, hours, rest)
    }
}

private const val MILLIS_PER_MINUTE = 60_000L
private const val MINUTES_PER_HOUR = 60L

@Composable
private fun ActivityCard(report: WeeklyReport) {
    SectionCard(stringResource(R.string.ai_internal_weekly_activity_title)) {
        TextBodyMedium(
            text = stringResource(
                R.string.ai_internal_weekly_tasks_line,
                report.tasksCreated,
                report.tasksCompleted,
                signed(report.tasksCreated - report.previousTasksCreated),
            ),
        )
        TextBodyMedium(text = stringResource(R.string.ai_internal_weekly_newsletters_line, report.newslettersCancelled))
        TextBodyMedium(text = stringResource(R.string.ai_internal_weekly_rules_line, report.rulesApplied))
        TextBodyMedium(
            text = stringResource(
                R.string.ai_internal_weekly_ai_line,
                String.format(Locale.US, "%.2f", report.aiCostUsd),
                String.format(Locale.US, "%.2f", report.previousAiCostUsd),
            ),
        )
    }
}

@Composable
private fun InsightCard(state: WeeklyReportContract.State, onGenerate: () -> Unit) {
    if (!state.canGenerateInsight) return

    SectionCard(stringResource(R.string.ai_internal_weekly_insight_title)) {
        when {
            state.insight.isNotBlank() -> TextBodyMedium(
                text = state.insight,
                modifier = Modifier.testTag(WeeklyReportTestTags.INSIGHT),
            )

            state.isInsightLoading -> TextBodyMedium(text = stringResource(R.string.ai_internal_weekly_insight_loading))

            state.needsConsent -> TextBodyMedium(text = stringResource(R.string.ai_internal_weekly_insight_consent))

            state.insightError != null -> TextBodyMedium(
                text = aiErrorMessage(state.insightError),
                color = BoltTheme.colors.error,
            )
        }
        if (!state.isInsightLoading) {
            ButtonOutlined(
                text = stringResource(R.string.ai_internal_weekly_insight_generate),
                onClick = onGenerate,
                modifier = Modifier.testTag(WeeklyReportTestTags.GENERATE),
            )
        }
    }
}

@Composable
private fun NotificationCard(settings: WeeklyReportSettings, onEvent: (Event) -> Unit) {
    SectionCard(stringResource(R.string.ai_internal_weekly_notification_title)) {
        TextBodyMedium(text = stringResource(R.string.ai_internal_weekly_notification_description))
        val toggle = if (settings.enabled) {
            R.string.ai_internal_weekly_notification_turn_off
        } else {
            R.string.ai_internal_weekly_notification_turn_on
        }
        ButtonOutlined(
            text = stringResource(toggle),
            onClick = { onEvent(Event.OnToggleNotification(!settings.enabled)) },
            modifier = Modifier.testTag(WeeklyReportTestTags.TOGGLE),
        )
        if (settings.enabled) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                DayOfWeek.entries.forEach { day ->
                    val name = day.getDisplayName(TextStyle.SHORT, Locale.getDefault())
                    AccountChip(name, selected = settings.dayOfWeek == day.value) {
                        onEvent(Event.OnSelectDay(day.value))
                    }
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ButtonOutlined(text = "−", onClick = { onEvent(Event.OnShiftHour(-1)) })
                TextTitleMedium(text = String.format(Locale.ROOT, "%02d:%02d", settings.hour, settings.minute))
                ButtonOutlined(text = "+", onClick = { onEvent(Event.OnShiftHour(1)) })
            }
        }
    }
}
