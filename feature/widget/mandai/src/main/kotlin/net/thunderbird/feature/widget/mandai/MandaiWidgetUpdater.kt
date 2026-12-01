package net.thunderbird.feature.widget.mandai

import android.content.Context
import androidx.glance.appwidget.updateAll
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import net.thunderbird.components.core.logging.Logger

private const val TAG = "MandaiWidgetUpdater"

/**
 * Redraws every home screen instance. Updates are cheap but can be requested several times while a mailbox sync runs,
 * so only one redraw is in flight at a time.
 */
internal class MandaiWidgetUpdater(
    private val context: Context,
    private val logger: Logger,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val updateInProgress = AtomicBoolean(false)

    @Suppress("TooGenericExceptionCaught")
    fun requestUpdate() {
        if (!updateInProgress.compareAndSet(false, true)) return
        scope.launch {
            try {
                MandaiWidget().updateAll(context)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Only the exception class is logged; widget data is private.
                logger.warn(TAG) { "Could not update the widget: ${e.javaClass.simpleName}" }
            } finally {
                updateInProgress.set(false)
            }
        }
    }
}
