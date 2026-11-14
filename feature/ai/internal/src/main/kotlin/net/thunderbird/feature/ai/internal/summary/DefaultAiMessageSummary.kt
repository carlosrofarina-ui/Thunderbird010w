package net.thunderbird.feature.ai.internal.summary

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.tooling.preview.PreviewLightDark
import net.thunderbird.components.ui.bolt.PreviewWithThemes
import net.thunderbird.components.ui.bolt.atom.CircularProgressIndicator
import net.thunderbird.components.ui.bolt.atom.button.ButtonIcon
import net.thunderbird.components.ui.bolt.atom.button.ButtonOutlined
import net.thunderbird.components.ui.bolt.atom.icon.Icon
import net.thunderbird.components.ui.bolt.atom.icon.Icons
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextTitleMedium
import net.thunderbird.components.ui.bolt.atom.text.TextTitleSmall
import net.thunderbird.components.ui.bolt.organism.AlertDialog
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.contract.mvi.observeWithoutEffect
import net.thunderbird.feature.ai.AiMessageSummary
import net.thunderbird.feature.ai.internal.R
import net.thunderbird.feature.ai.internal.summary.AiSummaryContract.Event
import net.thunderbird.feature.ai.internal.summary.AiSummaryContract.Phase
import net.thunderbird.feature.ai.internal.summary.AiSummaryContract.State
import net.thunderbird.feature.ai.internal.ui.aiErrorMessage
import org.koin.compose.viewmodel.koinViewModel

internal class DefaultAiMessageSummary : AiMessageSummary {
    @Composable
    override fun Content(
        accountId: String,
        messageKey: String,
        subject: String?,
        textProvider: () -> String,
        modifier: Modifier,
    ) {
        val viewModel: AiSummaryContract.ViewModel = koinViewModel<AiSummaryViewModel>(key = messageKey)
        val (state, dispatch) = viewModel.observeWithoutEffect()

        AiSummaryContent(
            state = state.value,
            onSummarizeClick = { dispatch(Event.OnSummarizeClick(accountId, subject, textProvider)) },
            onEvent = { dispatch(it) },
            modifier = modifier,
        )
    }
}

@Composable
internal fun AiSummaryContent(
    state: State,
    onSummarizeClick: () -> Unit,
    onEvent: (Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!state.isAvailable) return

    Column(
        modifier = modifier.padding(horizontal = BoltTheme.spacings.double, vertical = BoltTheme.spacings.half),
    ) {
        if (state.phase == Phase.Idle) {
            AiSummarizeButton(
                onClick = onSummarizeClick,
                modifier = Modifier.testTag(AiSummaryTestTags.SUMMARIZE),
            )
        } else {
            AiSummaryCard(state = state, onSummarizeClick = onSummarizeClick, onEvent = onEvent)
        }
    }

    if (state.isConsentDialogVisible) {
        AlertDialog(
            title = stringResource(R.string.ai_internal_consent_title),
            text = stringResource(R.string.ai_internal_consent_text),
            confirmText = stringResource(R.string.ai_internal_consent_accept),
            onConfirmClick = { onEvent(Event.OnConsentAccept) },
            onDismissRequest = { onEvent(Event.OnConsentDecline) },
            dismissText = stringResource(R.string.ai_internal_consent_decline),
            onDismissClick = { onEvent(Event.OnConsentDecline) },
        )
    }
}

@Composable
private fun AiSummaryCard(
    state: State,
    onSummarizeClick: () -> Unit,
    onEvent: (Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
        modifier = modifier
            .fillMaxWidth()
            .aiSurface()
            .padding(BoltTheme.spacings.double),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        ) {
            AiSparkleIcon(modifier = Modifier.size(20.dp))
            TextTitleSmall(
                text = stringResource(R.string.ai_internal_summary_title),
                modifier = Modifier.weight(1f),
            )
            if (state.phase == Phase.Running) {
                CircularProgressIndicator(modifier = Modifier.size(BoltTheme.spacings.triple))
            }
            ButtonIcon(
                onClick = { onEvent(Event.OnCloseClick) },
                imageVector = Icons.Outlined.Close,
                contentDescription = stringResource(R.string.ai_internal_summary_close),
            )
        }
        if (state.summary.isNotEmpty()) {
            TextBodyMedium(
                text = state.summary,
                modifier = Modifier.testTag(AiSummaryTestTags.SUMMARY),
            )
        }
        if (state.phase is Phase.Failed) {
            TextBodyMedium(
                text = aiErrorMessage(state.phase.error) + state.errorDetail?.let { " ($it)" }.orEmpty(),
                color = BoltTheme.colors.error,
                modifier = Modifier.testTag(AiSummaryTestTags.ERROR),
            )
            ButtonOutlined(
                text = stringResource(R.string.ai_internal_summary_retry),
                onClick = onSummarizeClick,
            )
        }
    }
}

private val AiGradientColors = listOf(
    Color(0xFFE7358F),
    Color(0xFF7A3CF0),
    Color(0xFF2CC9C9),
)

private val AiShape = RoundedCornerShape(16.dp)

/** Rounded surface with the MandAI gradient border, shared by the summarize button and the summary card. */
@Composable
private fun Modifier.aiSurface(): Modifier = this
    .clip(AiShape)
    .background(BoltTheme.colors.surfaceContainerHigh)
    .border(width = 1.dp, brush = Brush.linearGradient(AiGradientColors), shape = AiShape)

@Composable
private fun AiSparkleIcon(modifier: Modifier = Modifier) {
    Icon(
        imageVector = ImageVector.vectorResource(R.drawable.ai_internal_ic_sparkle),
        tint = Color.White,
        modifier = modifier
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                drawRect(brush = Brush.linearGradient(AiGradientColors), blendMode = BlendMode.SrcAtop)
            },
    )
}

@Composable
private fun AiSummarizeButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.oneHalf),
        modifier = modifier
            .fillMaxWidth()
            .aiSurface()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = BoltTheme.spacings.double, vertical = BoltTheme.spacings.oneHalf),
    ) {
        AiSparkleIcon(modifier = Modifier.size(24.dp))
        TextTitleMedium(
            text = stringResource(R.string.ai_internal_summary_action),
            color = BoltTheme.colors.onSurface,
        )
    }
}

internal object AiSummaryTestTags {
    const val SUMMARIZE = "AiSummarySummarize"
    const val SUMMARY = "AiSummarySummary"
    const val ERROR = "AiSummaryError"
}

@PreviewLightDark
@Composable
private fun AiSummaryContentPreview() {
    PreviewWithThemes {
        AiSummaryContent(
            state = State(isAvailable = true, phase = Phase.Done, summary = "• First point\n• Second point"),
            onSummarizeClick = {},
            onEvent = {},
        )
    }
}
