package net.thunderbird.feature.widget.mandai

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import net.thunderbird.feature.focus.FocusStore

/**
 * Redraws the widget when the focus mode is turned on or off, so its "Focus mode until HH:mm" line is current.
 * The end of a timed focus is covered by the periodic refresh.
 */
class MandaiWidgetFocusObserver internal constructor(
    private val updater: MandaiWidgetUpdater,
    private val focusStore: FocusStore,
) {
    fun start(scope: CoroutineScope) {
        focusStore.state
            .map { Triple(it.manualStartedAtMillis, it.manualEndsAtMillis, it.scheduleSuppressedUntilMillis) }
            .distinctUntilChanged()
            .drop(1)
            .onEach { updater.requestUpdate() }
            .launchIn(scope)
    }
}
