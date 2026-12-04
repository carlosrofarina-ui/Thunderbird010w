package net.thunderbird.feature.ai.internal.focus

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.launch
import net.thunderbird.components.ui.bolt.atom.button.ButtonFilledTonal
import net.thunderbird.feature.ai.internal.R
import net.thunderbird.feature.focus.FocusActions
import net.thunderbird.feature.focus.FocusStore
import org.koin.compose.koinInject

/**
 * One-tap focus toggle for the AssistAI hub: starts with the last chosen duration, or turns focus off. The full
 * choices (duration, schedule, VIPs) are in the focus screen and the quick settings tile.
 */
@Composable
internal fun FocusQuickButton(
    modifier: Modifier = Modifier,
    store: FocusStore = koinInject(),
    actions: FocusActions = koinInject(),
) {
    val state by store.state.collectAsState()
    val scope = rememberCoroutineScope()
    val isOn = state.manualStartedAtMillis != null
    ButtonFilledTonal(
        text = stringResource(
            if (isOn) R.string.ai_internal_focus_quick_off else R.string.ai_internal_focus_quick_on,
        ),
        onClick = { scope.launch { if (isOn) actions.stop() else actions.start(state.lastDuration) } },
        modifier = modifier.fillMaxWidth(),
    )
}
