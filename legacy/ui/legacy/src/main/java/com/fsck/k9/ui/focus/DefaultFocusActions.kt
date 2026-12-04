package com.fsck.k9.ui.focus

import net.thunderbird.feature.focus.FocusActions
import net.thunderbird.feature.focus.FocusController
import net.thunderbird.feature.focus.FocusDuration

internal class DefaultFocusActions(
    private val controller: FocusController,
    private val scheduler: FocusScheduler,
    private val exitNotifier: FocusExitNotifier,
    private val clock: () -> Long = System::currentTimeMillis,
) : FocusActions {

    override suspend fun start(duration: FocusDuration) {
        val now = clock()
        controller.start(duration, now)
        val end = controller.effectiveEndMillis(now)
        if (end != null && end != FocusController.NOT_ACTIVE) {
            scheduler.scheduleEnd(end, now)
        } else {
            scheduler.cancelEnd()
        }
    }

    override suspend fun stop() {
        scheduler.cancelEnd()
        controller.stop(clock())?.let(exitNotifier::show)
    }
}
