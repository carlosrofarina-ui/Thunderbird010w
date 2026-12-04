package net.thunderbird.feature.ai.internal.usage

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import net.thunderbird.components.ui.bolt.atom.button.ButtonFilled
import net.thunderbird.components.ui.bolt.atom.button.ButtonOutlined
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextTitleMedium
import net.thunderbird.components.ui.bolt.molecule.input.TextInput
import net.thunderbird.components.ui.bolt.organism.TopAppBarWithBackButton
import net.thunderbird.components.ui.bolt.template.Scaffold
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.contract.mvi.observe
import net.thunderbird.feature.ai.AiPurpose
import net.thunderbird.feature.ai.internal.R
import net.thunderbird.feature.ai.internal.usage.AiUsageContract.Effect
import net.thunderbird.feature.ai.internal.usage.AiUsageContract.Event
import net.thunderbird.feature.ai.internal.usage.AiUsageContract.State
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun AiUsageScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AiUsageContract.ViewModel = koinViewModel<AiUsageViewModel>(),
) {
    val (state, dispatch) = viewModel.observe { effect ->
        when (effect) {
            Effect.NavigateBack -> onBack()
            Effect.Cleared -> Unit
        }
    }

    Scaffold(
        topBar = {
            TopAppBarWithBackButton(
                title = stringResource(R.string.ai_internal_usage_title),
                onBackClick = { dispatch(Event.OnBackClick) },
            )
        },
        modifier = modifier,
    ) { innerPadding ->
        AiUsageContent(
            state = state.value,
            onEvent = { dispatch(it) },
            modifier = Modifier.padding(innerPadding),
        )
    }
}

@Composable
internal fun AiUsageContent(
    state: State,
    onEvent: (Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(vertical = BoltTheme.spacings.double),
    ) {
        TextBodyMedium(
            text = stringResource(R.string.ai_internal_usage_intro),
            modifier = Modifier.padding(horizontal = BoltTheme.spacings.double),
        )
        UsageOverview(state = state)
        UsageSections(state = state)
        UsageLimitSection(state = state, onEvent = onEvent)
    }
}

@Composable
private fun UsageOverview(state: State) {
    Column(verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default)) {
        TextTitleMedium(
            text = stringResource(R.string.ai_internal_usage_month_total, formatUsd(state.totalUsd)),
            modifier = Modifier
                .padding(horizontal = BoltTheme.spacings.double)
                .testTag(AiUsageTestTags.TOTAL),
        )
        when {
            state.isLimitReached -> TextBodyMedium(
                text = stringResource(R.string.ai_internal_usage_limit_reached),
                modifier = Modifier
                    .padding(horizontal = BoltTheme.spacings.double)
                    .testTag(AiUsageTestTags.LIMIT_REACHED),
            )

            state.isWarning -> TextBodyMedium(
                text = stringResource(R.string.ai_internal_usage_warning),
                modifier = Modifier
                    .padding(horizontal = BoltTheme.spacings.double)
                    .testTag(AiUsageTestTags.WARNING),
            )
        }
    }
}

@Composable
private fun UsageSections(state: State) {
    Column(verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default)) {
        val purposeItems = mutableListOf<UsageItem>()
        for (item in state.byPurpose) {
            purposeItems.add(
                UsageItem(
                    label = stringResource(item.purpose.labelResource),
                    value = item.costUsd,
                    detail = stringResource(R.string.ai_internal_usage_calls, item.calls),
                ),
            )
        }
        UsageSection(
            title = stringResource(R.string.ai_internal_usage_by_function),
            emptyText = stringResource(R.string.ai_internal_usage_empty),
            items = purposeItems.toImmutableList(),
        )

        val dayItems = mutableListOf<UsageItem>()
        for (item in state.byDay) {
            dayItems.add(
                UsageItem(
                    label = LocalDate.ofEpochDay(item.epochDay).format(DAY_FORMATTER),
                    value = item.costUsd,
                    detail = null,
                ),
            )
        }
        UsageSection(
            title = stringResource(R.string.ai_internal_usage_by_day),
            emptyText = stringResource(R.string.ai_internal_usage_empty),
            items = dayItems.toImmutableList(),
        )
    }
}

@Composable
private fun UsageLimitSection(state: State, onEvent: (Event) -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        modifier = Modifier.padding(horizontal = BoltTheme.spacings.double),
    ) {
        TextTitleMedium(text = stringResource(R.string.ai_internal_usage_limit_title))
        TextBodyMedium(text = stringResource(R.string.ai_internal_usage_limit_text))
        TextInput(
            onTextChange = { onEvent(Event.OnLimitChange(it)) },
            text = state.limitInput,
            label = stringResource(R.string.ai_internal_usage_limit_label),
            errorMessage = if (state.isLimitInvalid) {
                stringResource(R.string.ai_internal_usage_limit_error)
            } else {
                null
            },
            modifier = Modifier.testTag(AiUsageTestTags.LIMIT_INPUT),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default)) {
            ButtonFilled(
                text = stringResource(R.string.ai_internal_usage_save_limit),
                onClick = { onEvent(Event.OnSaveLimitClick) },
                modifier = Modifier.testTag(AiUsageTestTags.SAVE_LIMIT),
            )
            ButtonOutlined(
                text = stringResource(R.string.ai_internal_usage_clear),
                onClick = { onEvent(Event.OnClearClick) },
                modifier = Modifier.testTag(AiUsageTestTags.CLEAR),
            )
        }
    }
}

private data class UsageItem(val label: String, val value: Double, val detail: String?)

@Composable
private fun UsageSection(
    title: String,
    emptyText: String,
    items: ImmutableList<UsageItem>,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        modifier = Modifier.padding(horizontal = BoltTheme.spacings.double),
    ) {
        TextTitleMedium(text = title)
        if (items.isEmpty()) {
            TextBodyMedium(text = emptyText)
            return@Column
        }

        val max = items.maxOf { it.value }.coerceAtLeast(0.0000001)
        items.forEach { item ->
            Column(verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    TextBodyMedium(text = item.label, modifier = Modifier.weight(1f))
                    TextBodyMedium(text = formatUsd(item.value))
                }
                item.detail?.let { detail ->
                    TextBodyMedium(text = detail)
                }
                UsageBar(fraction = (item.value / max).toFloat().coerceIn(0f, 1f))
            }
        }
    }
}

@Composable
private fun UsageBar(fraction: Float) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(BAR_HEIGHT)
            .clip(RoundedCornerShape(BAR_HEIGHT))
            .background(BoltTheme.colors.surfaceContainerHigh),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .fillMaxHeight()
                .clip(RoundedCornerShape(BAR_HEIGHT))
                .background(BoltTheme.colors.primary),
        )
    }
}

internal fun formatUsd(value: Double): String = String.format(Locale.US, "US$ %.2f", value)

private val AiPurpose.labelResource: Int
    get() = when (this) {
        AiPurpose.Summary -> R.string.ai_internal_usage_purpose_summary
        AiPurpose.ThreadSummary -> R.string.ai_internal_usage_purpose_thread_summary
        AiPurpose.Compose -> R.string.ai_internal_usage_purpose_compose
        AiPurpose.CalendarEvent -> R.string.ai_internal_usage_purpose_calendar
        AiPurpose.AutoCalendar -> R.string.ai_internal_usage_purpose_auto_calendar
        AiPurpose.Translate -> R.string.ai_internal_usage_purpose_translate
        AiPurpose.QuickReply -> R.string.ai_internal_usage_purpose_quick_reply
        AiPurpose.Tasks -> R.string.ai_internal_usage_purpose_tasks
        AiPurpose.Briefing -> R.string.ai_internal_usage_purpose_briefing
        AiPurpose.Copilot -> R.string.ai_internal_usage_purpose_copilot
        AiPurpose.Search -> R.string.ai_internal_usage_purpose_search
        AiPurpose.Rules -> R.string.ai_internal_usage_purpose_rules
        AiPurpose.Attachment -> R.string.ai_internal_usage_purpose_attachment
        AiPurpose.Phishing -> R.string.ai_internal_usage_purpose_phishing
        AiPurpose.Signature -> R.string.ai_internal_usage_purpose_signature
        AiPurpose.Report -> R.string.ai_internal_usage_purpose_report
        AiPurpose.Contact -> R.string.ai_internal_usage_purpose_contact
        AiPurpose.Voice -> R.string.ai_internal_usage_purpose_voice
        AiPurpose.Focus -> R.string.ai_internal_usage_purpose_focus
        AiPurpose.ConnectionTest -> R.string.ai_internal_usage_purpose_connection_test
        AiPurpose.General -> R.string.ai_internal_usage_purpose_general
    }

internal object AiUsageTestTags {
    const val TOTAL = "AiUsageTotal"
    const val WARNING = "AiUsageWarning"
    const val LIMIT_REACHED = "AiUsageLimitReached"
    const val LIMIT_INPUT = "AiUsageLimitInput"
    const val SAVE_LIMIT = "AiUsageSaveLimit"
    const val CLEAR = "AiUsageClear"
}

private val DAY_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM")
private val BAR_HEIGHT = 6.dp
