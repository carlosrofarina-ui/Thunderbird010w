package net.thunderbird.feature.ai.internal.report

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.collections.immutable.toImmutableList
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextDisplaySmall
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.feature.ai.internal.R
import net.thunderbird.feature.ai.report.WeeklyAccountMetrics
import net.thunderbird.feature.ai.report.WeeklyReport

@Composable
internal fun MailCard(report: WeeklyReport, metrics: WeeklyAccountMetrics, showComparison: Boolean) {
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
internal fun ChartCard(metrics: WeeklyAccountMetrics) {
    val labels = DayOfWeek.entries.map { it.getDisplayName(TextStyle.NARROW, Locale.getDefault()) }
    SectionCard(stringResource(R.string.ai_internal_weekly_chart_title)) {
        WeeklyBarChart(
            values = metrics.receivedPerDay.toImmutableList(),
            labels = labels.toImmutableList(),
            modifier = Modifier.fillMaxWidth().testTag(WeeklyReportTestTags.CHART),
        )
    }
}

@Composable
internal fun SendersCard(metrics: WeeklyAccountMetrics) {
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
internal fun ResponseCard(metrics: WeeklyAccountMetrics) {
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
internal fun ActivityCard(report: WeeklyReport) {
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
