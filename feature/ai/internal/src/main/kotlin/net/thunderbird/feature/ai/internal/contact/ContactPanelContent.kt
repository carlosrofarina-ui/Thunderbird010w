package net.thunderbird.feature.ai.internal.contact

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import net.thunderbird.components.ui.bolt.atom.CircularProgressIndicator
import net.thunderbird.components.ui.bolt.atom.button.ButtonFilledTonal
import net.thunderbird.components.ui.bolt.atom.button.ButtonOutlined
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextTitleLarge
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.feature.ai.contact.ContactStats
import net.thunderbird.feature.ai.internal.R
import net.thunderbird.feature.ai.internal.contact.ContactPanelContract.Event
import net.thunderbird.feature.ai.internal.contact.ContactPanelContract.State
import net.thunderbird.feature.ai.internal.report.SectionCard
import net.thunderbird.feature.ai.internal.ui.aiErrorMessage

/** The content of the contact panel. Stateless: everything comes from [state] and leaves through callbacks. */
@Composable
@Suppress("LongParameterList")
internal fun ContactPanelContent(
    state: State,
    address: String,
    displayName: String,
    logo: Bitmap?,
    zoneId: ZoneId,
    onEvent: (Event) -> Unit,
    onCompose: () -> Unit,
    onSearch: () -> Unit,
    onAddToContacts: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = BoltTheme.spacings.double, vertical = BoltTheme.spacings.default),
    ) {
        Header(address, displayName, logo)
        when {
            state.isLoading -> Row(horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default)) {
                CircularProgressIndicator(modifier = Modifier.size(BoltTheme.spacings.triple))
                TextBodyMedium(text = stringResource(R.string.ai_internal_contact_loading))
            }

            state.stats == null -> TextBodyMedium(
                text = stringResource(R.string.ai_internal_contact_load_failed),
                color = BoltTheme.colors.error,
            )

            else -> Body(state, state.stats, zoneId, onEvent)
        }
        Actions(onCompose, onSearch, onAddToContacts)
    }
}

@Composable
private fun Header(address: String, displayName: String, logo: Bitmap?) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.double),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(AVATAR_SIZE).clip(CircleShape).background(BoltTheme.colors.secondaryContainer),
        ) {
            if (logo != null) {
                Image(bitmap = logo.asImageBitmap(), contentDescription = null, modifier = Modifier.size(AVATAR_SIZE))
            } else {
                TextTitleLarge(text = ContactIdentity.initial(displayName, address))
            }
        }
        Column {
            TextTitleLarge(
                text = displayName.ifBlank { address },
                modifier = Modifier.testTag(ContactPanelTestTags.NAME),
            )
            TextBodyMedium(text = address, modifier = Modifier.testTag(ContactPanelTestTags.EMAIL))
            ContactIdentity.company(address)?.let { company ->
                TextBodyMedium(
                    text = stringResource(R.string.ai_internal_contact_company, company),
                    modifier = Modifier.testTag(ContactPanelTestTags.COMPANY),
                )
            }
        }
    }
}

@Composable
private fun Body(state: State, stats: ContactStats, zoneId: ZoneId, onEvent: (Event) -> Unit) {
    SectionCard(stringResource(R.string.ai_internal_contact_stats_title)) {
        if (stats.lastContactMillis == null) {
            TextBodyMedium(
                text = stringResource(R.string.ai_internal_contact_no_history),
                modifier = Modifier.testTag(ContactPanelTestTags.NO_HISTORY),
            )
        } else {
            Column(modifier = Modifier.testTag(ContactPanelTestTags.STATS)) {
                StatsLines(stats, zoneId)
            }
        }
    }
    SectionCard(stringResource(R.string.ai_internal_contact_tasks_title)) {
        if (state.tasks.isEmpty()) TextBodyMedium(text = stringResource(R.string.ai_internal_contact_tasks_none))
        state.tasks.take(MAX_LISTED).forEach { TextBodyMedium(text = "• ${it.description}") }
    }
    SectionCard(stringResource(R.string.ai_internal_contact_upcoming_title)) {
        if (state.upcoming.isEmpty()) {
            TextBodyMedium(text = stringResource(R.string.ai_internal_contact_upcoming_none))
        }
        state.upcoming.take(MAX_LISTED).forEach { entry ->
            TextBodyMedium(text = "• ${entry.candidate.dueDate} ${entry.candidate.issuer.ifBlank { entry.subject }}")
        }
    }
    state.isVip?.let { VipRow(it, onEvent) }
    if (state.canSummarize || state.summary != null) SummaryCard(state, zoneId, onEvent)
}

@Composable
private fun VipRow(isVip: Boolean, onEvent: (Event) -> Unit) {
    SectionCard(stringResource(R.string.ai_internal_contact_vip_title)) {
        TextBodyMedium(
            text = stringResource(
                if (isVip) R.string.ai_internal_contact_vip_yes else R.string.ai_internal_contact_vip_no,
            ),
            modifier = Modifier.testTag(ContactPanelTestTags.VIP),
        )
        ButtonOutlined(
            text = stringResource(
                if (isVip) R.string.ai_internal_contact_vip_remove else R.string.ai_internal_contact_vip_add,
            ),
            onClick = { onEvent(Event.OnToggleVip) },
            modifier = Modifier.testTag(ContactPanelTestTags.VIP_TOGGLE),
        )
    }
}

@Composable
private fun StatsLines(stats: ContactStats, zoneId: ZoneId) {
    TextBodyMedium(text = stringResource(R.string.ai_internal_contact_exchanged, stats.exchanged))
    stats.lastContactMillis?.let {
        TextBodyMedium(text = stringResource(R.string.ai_internal_contact_last, formatDate(it, zoneId)))
    }
    stats.myAverageResponseMillis?.let {
        TextBodyMedium(text = stringResource(R.string.ai_internal_contact_my_response, duration(it)))
    }
    stats.theirAverageResponseMillis?.let {
        TextBodyMedium(text = stringResource(R.string.ai_internal_contact_their_response, duration(it)))
    }
    if (stats.waitingOnThem > 0) {
        TextBodyMedium(text = stringResource(R.string.ai_internal_contact_waiting_them, stats.waitingOnThem))
    }
    if (stats.waitingOnMe > 0) {
        TextBodyMedium(text = stringResource(R.string.ai_internal_contact_waiting_me, stats.waitingOnMe))
    }
    if (stats.overdueFollowUps > 0) {
        TextBodyMedium(text = stringResource(R.string.ai_internal_contact_followups, stats.overdueFollowUps))
    }
}

@Composable
private fun SummaryCard(state: State, zoneId: ZoneId, onEvent: (Event) -> Unit) {
    SectionCard(stringResource(R.string.ai_internal_contact_summary_title)) {
        val summary = state.summary
        when {
            state.isSummaryLoading -> {
                val loading = stringResource(R.string.ai_internal_contact_summary_loading)
                TextBodyMedium(text = state.draft.ifBlank { loading })
            }

            summary != null -> {
                TextBodyMedium(text = summary.text, modifier = Modifier.testTag(ContactPanelTestTags.SUMMARY))
                TextBodyMedium(
                    text = stringResource(
                        R.string.ai_internal_contact_summary_date,
                        formatDate(summary.generatedAtMillis, zoneId),
                    ),
                    color = BoltTheme.colors.onSurfaceVariant,
                )
            }
        }
        if (state.needsConsent) {
            TextBodyMedium(
                text = stringResource(R.string.ai_internal_contact_consent),
                modifier = Modifier.testTag(ContactPanelTestTags.CONSENT),
            )
            ButtonFilledTonal(
                text = stringResource(R.string.ai_internal_contact_consent_allow),
                onClick = { onEvent(Event.OnGrantConsent) },
                modifier = Modifier.testTag(ContactPanelTestTags.CONSENT_ALLOW),
            )
        }
        state.summaryError?.let { TextBodyMedium(text = aiErrorMessage(it), color = BoltTheme.colors.error) }
        if (!state.isSummaryLoading && !state.needsConsent) {
            if (summary == null) {
                ButtonFilledTonal(
                    text = stringResource(R.string.ai_internal_contact_summarize),
                    onClick = { onEvent(Event.OnSummarize) },
                    modifier = Modifier.testTag(ContactPanelTestTags.SUMMARIZE),
                )
            } else {
                ButtonOutlined(
                    text = stringResource(R.string.ai_internal_contact_refresh),
                    onClick = { onEvent(Event.OnRefresh) },
                    modifier = Modifier.testTag(ContactPanelTestTags.REFRESH),
                )
            }
        }
    }
}

@Composable
private fun Actions(onCompose: () -> Unit, onSearch: () -> Unit, onAddToContacts: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half)) {
        ButtonOutlined(
            text = stringResource(R.string.ai_internal_contact_action_compose),
            onClick = onCompose,
            modifier = Modifier.fillMaxWidth().testTag(ContactPanelTestTags.COMPOSE),
        )
        ButtonOutlined(
            text = stringResource(R.string.ai_internal_contact_action_search),
            onClick = onSearch,
            modifier = Modifier.fillMaxWidth().testTag(ContactPanelTestTags.SEARCH),
        )
        ButtonOutlined(
            text = stringResource(R.string.ai_internal_contact_action_add),
            onClick = onAddToContacts,
            modifier = Modifier.fillMaxWidth().testTag(ContactPanelTestTags.ADD),
        )
    }
}

@Composable
private fun duration(millis: Long): String {
    val (value, unit) = ContactIdentity.durationParts(millis)
    return stringResource(
        when (unit) {
            ContactIdentity.Unit.Minutes -> R.string.ai_internal_contact_duration_minutes
            ContactIdentity.Unit.Hours -> R.string.ai_internal_contact_duration_hours
            ContactIdentity.Unit.Days -> R.string.ai_internal_contact_duration_days
        },
        value,
    )
}

private fun formatDate(millis: Long, zoneId: ZoneId): String = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    .format(Instant.ofEpochMilli(millis).atZone(zoneId))

private val AVATAR_SIZE = 56.dp
private const val MAX_LISTED = 5
