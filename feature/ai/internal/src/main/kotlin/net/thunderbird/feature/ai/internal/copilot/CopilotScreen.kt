package net.thunderbird.feature.ai.internal.copilot

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import net.thunderbird.components.ui.bolt.PreviewWithThemes
import net.thunderbird.components.ui.bolt.atom.card.CardOutlined
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextTitleLarge
import net.thunderbird.components.ui.bolt.atom.text.TextTitleMedium
import net.thunderbird.components.ui.bolt.molecule.input.TextInput
import net.thunderbird.components.ui.bolt.organism.TopAppBarWithBackButton
import net.thunderbird.components.ui.bolt.template.Scaffold
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.feature.ai.internal.R

@Composable
internal fun CopilotScreen(
    onBack: () -> Unit,
    onShortcutClick: (CopilotShortcut) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        topBar = {
            TopAppBarWithBackButton(
                title = stringResource(R.string.ai_internal_copilot_title),
                onBackClick = onBack,
            )
        },
        modifier = modifier,
    ) { innerPadding ->
        CopilotContent(
            onShortcutClick = onShortcutClick,
            modifier = Modifier.padding(innerPadding),
        )
    }
}

@Composable
internal fun CopilotContent(
    onShortcutClick: (CopilotShortcut) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(BoltTheme.spacings.double),
    ) {
        TextTitleLarge(text = stringResource(R.string.ai_internal_copilot_greeting))
        CopilotShortcut.entries.forEach { shortcut ->
            CopilotShortcutCard(shortcut = shortcut, onClick = { onShortcutClick(shortcut) })
        }
        TextInput(
            onTextChange = {},
            label = stringResource(R.string.ai_internal_copilot_ask),
            isEnabled = false,
            contentPadding = PaddingValues(),
            modifier = Modifier.testTag(CopilotTestTags.ASK),
        )
        TextBodyMedium(text = stringResource(R.string.ai_internal_copilot_coming_soon))
    }
}

@Composable
private fun CopilotShortcutCard(
    shortcut: CopilotShortcut,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CardOutlined(
        onClick = if (shortcut.isAvailable) onClick else null,
        modifier = modifier
            .fillMaxWidth()
            .testTag(CopilotTestTags.shortcut(shortcut)),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
            modifier = Modifier.padding(BoltTheme.spacings.double),
        ) {
            TextTitleMedium(text = stringResource(shortcut.titleRes))
            TextBodyMedium(
                text = if (shortcut.isAvailable) {
                    stringResource(shortcut.descriptionRes)
                } else {
                    stringResource(R.string.ai_internal_copilot_coming_soon)
                },
            )
        }
    }
}

private val CopilotShortcut.titleRes: Int
    get() = when (this) {
        CopilotShortcut.ImportantMail -> R.string.ai_internal_copilot_important
        CopilotShortcut.PendingReplies -> R.string.ai_internal_copilot_pending
        CopilotShortcut.Unsubscribe -> R.string.ai_internal_copilot_unsubscribe
        CopilotShortcut.ReadReceipts -> R.string.ai_internal_copilot_read_receipts
    }

private val CopilotShortcut.descriptionRes: Int
    get() = when (this) {
        CopilotShortcut.ImportantMail -> R.string.ai_internal_copilot_important_description
        CopilotShortcut.PendingReplies -> R.string.ai_internal_copilot_pending_description
        CopilotShortcut.Unsubscribe -> R.string.ai_internal_copilot_unsubscribe_description
        CopilotShortcut.ReadReceipts -> R.string.ai_internal_copilot_read_receipts_description
    }

internal object CopilotTestTags {
    const val ASK = "CopilotAsk"

    fun shortcut(shortcut: CopilotShortcut) = "CopilotShortcut${shortcut.name}"
}

@PreviewLightDark
@Composable
private fun CopilotContentPreview() {
    PreviewWithThemes {
        CopilotContent(onShortcutClick = {})
    }
}
