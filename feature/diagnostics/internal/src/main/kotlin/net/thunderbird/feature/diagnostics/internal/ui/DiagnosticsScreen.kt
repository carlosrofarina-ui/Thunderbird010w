package net.thunderbird.feature.diagnostics.internal.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import java.text.DateFormat
import java.util.Date
import net.thunderbird.components.ui.bolt.PreviewWithThemes
import net.thunderbird.components.ui.bolt.atom.button.ButtonFilled
import net.thunderbird.components.ui.bolt.atom.button.ButtonOutlined
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextBodySmall
import net.thunderbird.components.ui.bolt.atom.text.TextTitleSmall
import net.thunderbird.components.ui.bolt.organism.TopAppBarWithBackButton
import net.thunderbird.components.ui.bolt.template.Scaffold
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.contract.mvi.observe
import net.thunderbird.feature.diagnostics.DiagnosticsErrorKind
import net.thunderbird.feature.diagnostics.internal.R
import net.thunderbird.feature.diagnostics.internal.storage.DiagnosticsEntry
import net.thunderbird.feature.diagnostics.internal.storage.SensitiveDataFilter
import net.thunderbird.feature.diagnostics.internal.ui.DiagnosticsContract.Effect
import net.thunderbird.feature.diagnostics.internal.ui.DiagnosticsContract.Event
import net.thunderbird.feature.diagnostics.internal.ui.DiagnosticsContract.State
import org.koin.compose.viewmodel.koinViewModel
import net.thunderbird.feature.diagnostics.R as ApiR

@Composable
internal fun DiagnosticsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DiagnosticsContract.ViewModel = koinViewModel<DiagnosticsViewModel>(),
) {
    val context = LocalContext.current
    val (state, dispatch) = viewModel.observe { effect ->
        when (effect) {
            Effect.NavigateBack -> onBack()
            is Effect.ShareReport -> shareDiagnostics(context, effect.file)
        }
    }

    Scaffold(
        topBar = {
            TopAppBarWithBackButton(
                title = stringResource(ApiR.string.diagnostics_settings_title),
                onBackClick = { dispatch(Event.OnBackClick) },
            )
        },
        modifier = modifier,
    ) { innerPadding ->
        DiagnosticsContent(
            state = state.value,
            onEvent = { dispatch(it) },
            modifier = Modifier.padding(innerPadding),
        )
    }
}

@Composable
internal fun DiagnosticsContent(
    state: State,
    onEvent: (Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = BoltTheme.spacings.double),
    ) {
        TextBodyMedium(
            text = stringResource(R.string.diagnostics_internal_intro),
            modifier = Modifier.padding(horizontal = BoltTheme.spacings.double),
        )
        DiagnosticsActions(state = state, onEvent = onEvent)
        when {
            state.isLoading -> TextBodyMedium(
                text = stringResource(R.string.diagnostics_internal_loading),
                modifier = Modifier
                    .padding(horizontal = BoltTheme.spacings.double)
                    .testTag(DiagnosticsTestTags.LOADING),
            )

            state.entries.isEmpty() -> TextBodyMedium(
                text = stringResource(R.string.diagnostics_internal_empty),
                modifier = Modifier
                    .padding(horizontal = BoltTheme.spacings.double)
                    .testTag(DiagnosticsTestTags.EMPTY),
            )

            else -> state.entries.forEachIndexed { index, entry ->
                DiagnosticsEntryItem(entry = entry, index = index)
            }
        }
    }
}

@Composable
private fun DiagnosticsActions(
    state: State,
    onEvent: (Event) -> Unit,
) {
    val hasEntries = state.entries.isNotEmpty() && !state.isLoading
    Row(
        horizontalArrangement = Arrangement.spacedBy(BoltTheme.spacings.default),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = BoltTheme.spacings.double),
    ) {
        ButtonFilled(
            text = stringResource(R.string.diagnostics_internal_share),
            onClick = { onEvent(Event.OnShareClick) },
            enabled = hasEntries,
            modifier = Modifier.testTag(DiagnosticsTestTags.SHARE),
        )
        ButtonOutlined(
            text = stringResource(R.string.diagnostics_internal_clear),
            onClick = { onEvent(Event.OnClearClick) },
            enabled = hasEntries,
            modifier = Modifier.testTag(DiagnosticsTestTags.CLEAR),
        )
    }
}

@Composable
private fun DiagnosticsEntryItem(entry: DiagnosticsEntry, index: Int) {
    Column(
        verticalArrangement = Arrangement.spacedBy(BoltTheme.spacings.half),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = BoltTheme.spacings.double)
            .testTag(DiagnosticsTestTags.ENTRY_PREFIX + index),
    ) {
        TextTitleSmall(text = "${kindLabel(entry.kind)}: ${entry.exceptionType}")
        TextBodySmall(text = formatDate(entry.timestampMillis))
        TextBodyMedium(text = SensitiveDataFilter.firstLine(entry.message, entry.exceptionType))
    }
}

@Composable
private fun kindLabel(kind: DiagnosticsErrorKind): String = stringResource(
    when (kind) {
        DiagnosticsErrorKind.Crash -> R.string.diagnostics_internal_kind_crash
        DiagnosticsErrorKind.Error -> R.string.diagnostics_internal_kind_error
    },
)

private fun formatDate(timestampMillis: Long): String {
    val format = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
    return format.format(Date(timestampMillis))
}

internal object DiagnosticsTestTags {
    const val LOADING = "DiagnosticsLoading"
    const val EMPTY = "DiagnosticsEmpty"
    const val SHARE = "DiagnosticsShare"
    const val CLEAR = "DiagnosticsClear"
    const val ENTRY_PREFIX = "DiagnosticsEntry"
}

@PreviewLightDark
@Composable
private fun DiagnosticsContentPreview() {
    PreviewWithThemes {
        DiagnosticsContent(
            state = State(
                isLoading = false,
                entries = listOf(
                    DiagnosticsEntry(
                        timestampMillis = 1_700_000_000_000,
                        kind = DiagnosticsErrorKind.Crash,
                        exceptionType = "java.lang.IllegalStateException",
                        message = "Something went wrong",
                        stackTrace = "at example.Class.method(Class.kt:1)",
                    ),
                ),
            ),
            onEvent = {},
        )
    }
}
